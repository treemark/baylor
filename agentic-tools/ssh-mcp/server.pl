#!/usr/bin/env perl
# baylor-ssh: MCP stdio server giving agents allowlisted SSH access.
# Runtime: Perl 5 core modules only (JSON::PP, IPC::Open3, IO::Select, File::Spec).
# Config:  $BAYLOR_SSH_CONFIG, else $HOME/.baylor-agentic/ssh-hosts.json
# Env:     BAYLOR_SSH_BIN / BAYLOR_TIMEOUT_BIN override the ssh / timeout binaries.

use strict;
use warnings;
use JSON::PP ();
use IPC::Open3 qw(open3);
use IO::Select;
use File::Spec;
use File::Path ();
use File::Basename qw(dirname);
use POSIX qw(strftime);
use Time::HiRes ();

my $SERVER_NAME    = 'baylor-ssh';
my $SERVER_VERSION = '0.1.0';
my @PROTOCOLS      = ('2024-11-05', '2025-03-26', '2025-06-18');
my $DEFAULT_PROTO  = '2025-06-18';
my $MAX_TIMEOUT    = 600;

my $DECODE = JSON::PP->new->utf8;
my $ENCODE = JSON::PP->new->ascii->canonical;

binmode(STDIN,  ':raw');
binmode(STDOUT, ':raw');
$| = 1;

# Read-only guardrail: first-token allowlist plus a few subcommand rules.
# A guardrail, not a sandbox: readOnly hosts are still reachable by root-level
# mistakes if the config is edited. Keep it conservative.
my %RO_ALLOW = map { $_ => 1 } qw(
    ls ll cat head tail grep egrep fgrep zcat wc stat file df du free uptime
    uname hostname whoami id date ps pgrep pstree ss netstat ip echo sort uniq
    cut tr dmesg lsblk mount lsof nproc lscpu vmstat iostat getent dig nslookup
    systemctl journalctl
);
my %RO_SYSTEMCTL = map { $_ => 1 } qw(
    status is-active is-failed is-enabled list-units list-timers show cat
);
my $RO_JOURNAL_BAD = qr/^--(vacuum|rotate|flush|sync|relinquish|setup-keys|update-catalog)/;

sub config_path {
    return $ENV{BAYLOR_SSH_CONFIG} if $ENV{BAYLOR_SSH_CONFIG};
    my $home = $ENV{HOME} || $ENV{USERPROFILE} || '.';
    return File::Spec->catfile($home, '.baylor-agentic', 'ssh-hosts.json');
}

sub is_abs {
    my ($p) = @_;
    return $p =~ m{^[A-Za-z]:[\\/]} || $p =~ m{^[\\/]} ? 1 : 0;
}

sub under_base {
    my ($base, $p) = @_;
    if ($p =~ m{^~[\\/]}) {
        my $home = $ENV{HOME} || $ENV{USERPROFILE} || '.';
        (my $rest = $p) =~ s{^~[\\/]}{};
        return File::Spec->catfile($home, $rest);
    }
    return is_abs($p) ? $p : File::Spec->catfile($base, $p);
}

# Resolve a keyFile setting. Empty, "none" or "ssh-config" means: pass no -i and
# let ssh use its own identity resolution (ssh_config, agent, default keys).
sub expand_key {
    my ($base, $p) = @_;
    return '' if !defined $p || $p =~ /^\s*(none|ssh-config)?\s*$/i;
    return under_base($base, $p);
}

sub resolve_bin {
    my ($env, $cands, $fallback) = @_;
    return $ENV{$env} if $ENV{$env} && -f $ENV{$env};
    for my $c (@$cands) { return $c if -f $c; }
    return $fallback;
}

sub load_config {
    my $path = config_path();
    return (undef, "config not found: $path") unless -f $path;
    open(my $fh, '<:raw', $path) or return (undef, "cannot read config: $path ($!)");
    local $/;
    my $raw = <$fh>;
    close $fh;
    my $j = eval { $DECODE->decode($raw) };
    return (undef, "config is not valid JSON: $path") unless $j && ref $j eq 'HASH';
    my $base = dirname($path);
    my $d    = ref $j->{defaults} eq 'HASH' ? $j->{defaults} : {};
    my %cfg  = (
        path             => $path,
        ssh_bin          => resolve_bin('BAYLOR_SSH_BIN', ['C:/Program Files/Git/usr/bin/ssh.exe'], 'ssh'),
        timeout_bin      => resolve_bin('BAYLOR_TIMEOUT_BIN', ['C:/Program Files/Git/usr/bin/timeout.exe'], 'timeout'),
        sh_bin           => resolve_bin('BAYLOR_SH_BIN', ['C:/Program Files/Git/usr/bin/sh.exe', '/bin/sh'], 'sh'),
        key_file         => expand_key($base, $d->{keyFile} // '~/.ssh/baylor-agent_ed25519'),
        known_hosts_file => under_base($base, $d->{knownHostsFile}   // 'ssh/known_hosts'),
        audit_dir        => under_base($base, $d->{auditDir}         // 'audit'),
        connect_timeout  => int($d->{connectTimeoutSec} // 10),
        timeout          => int($d->{timeoutSec}        // 60),
        max_out          => int($d->{maxOutputBytes}    // 65536),
        hosts            => {},
    );
    my $h = ref $j->{hosts} eq 'HASH' ? $j->{hosts} : {};
    for my $alias (sort keys %$h) {
        my $e = $h->{$alias};
        next unless ref $e eq 'HASH' && $e->{hostname};
        $cfg{hosts}{$alias} = {
            hostname    => $e->{hostname},
            port        => $e->{port} ? int($e->{port}) : 0,       # 0 = let ssh decide
            user        => $e->{user} // '',                        # '' = let ssh decide (config / local login)
            key_file    => (exists $e->{keyFile} ? expand_key($base, $e->{keyFile}) : undef),  # undef = defaults
            environment => $e->{environment} // '',
            description => $e->{description} // '',
            read_only   => $e->{readOnly} ? 1 : 0,
        };
    }
    return (\%cfg, undef);
}

# Returns undef if allowed, else a reason string.
sub ro_violation {
    my ($cmd) = @_;
    my $c = $cmd;
    $c =~ s/^\s+//;
    return 'multi-line commands are not allowed on a readOnly host' if $c =~ /[\r\n]/;
    return 'shell metacharacters (>, <, ;, &, |, backticks, $(...)) are not allowed on a readOnly host'
        if $c =~ /[><;&|`]|\$\(/;
    my @w = split /\s+/, $c;
    my $first = shift(@w) // '';
    $first =~ s{.*/}{};
    if ($first eq 'systemctl') {
        my ($sub) = grep { !/^-/ } @w;
        return "systemctl '$sub' is not allowed on a readOnly host"
            unless defined $sub && $RO_SYSTEMCTL{$sub};
        return undef;
    }
    if ($first eq 'journalctl') {
        for my $w (@w) {
            return "journalctl option '$w' is not allowed on a readOnly host" if $w =~ $RO_JOURNAL_BAD;
        }
        return undef;
    }
    return "'$first' is not in the readOnly allowlist" unless $RO_ALLOW{$first};
    return undef;
}

sub audit {
    my ($cfg, $rec) = @_;
    my $dir = $cfg->{audit_dir};
    eval { File::Path::make_path($dir) } unless -d $dir;
    my $file = File::Spec->catfile($dir, 'ssh-' . strftime('%Y%m%d', gmtime) . '.jsonl');
    open(my $fh, '>>:raw', $file) or return;
    my %row = (ts => strftime('%Y-%m-%dT%H:%M:%SZ', gmtime), %$rec);
    print $fh $ENCODE->encode(\%row), "\n";
    close $fh;
}

sub destination {
    my ($host) = @_;
    return length($host->{user}) ? $host->{user} . '@' . $host->{hostname} : $host->{hostname};
}

sub build_cmd {
    my ($cfg, $host, $command, $timeout) = @_;
    my $key = defined $host->{key_file} ? $host->{key_file} : $cfg->{key_file};
    my @ssh = ($cfg->{ssh_bin});
    push @ssh, ('-i', $key, '-o', 'IdentitiesOnly=yes') if length $key;
    push @ssh,
        '-o', 'UserKnownHostsFile=' . $cfg->{known_hosts_file},
        '-o', 'BatchMode=yes',
        '-o', 'ConnectTimeout=' . $cfg->{connect_timeout},
        '-o', 'StrictHostKeyChecking=yes',
        '-o', 'LogLevel=ERROR';
    push @ssh, ('-p', $host->{port}) if $host->{port};
    push @ssh, destination($host), $command;
    return ($cfg->{timeout_bin}, '--kill-after=5', $timeout, @ssh) if $cfg->{timeout_bin};
    return @ssh;
}

sub tool_ssh_exec {
    my ($args) = @_;
    my ($cfg, $err) = load_config();
    return text_result($err, 1) if $err;
    my $alias   = $args->{host}    // '';
    my $command = $args->{command} // '';
    my $host = $cfg->{hosts}{$alias};
    return text_result("unknown host alias '$alias' (call ssh_list_hosts)", 1) unless $host;
    return text_result('command must be a non-empty string', 1) unless $command =~ /\S/;
    my $timeout = int($args->{timeout_s} // $cfg->{timeout});
    $timeout = 1   if $timeout < 1;
    $timeout = $MAX_TIMEOUT if $timeout > $MAX_TIMEOUT;
    if ($host->{read_only}) {
        my $why = ro_violation($command);
        return text_result("readOnly host '$alias': $why", 1) if $why;
    }

    my @cmd = build_cmd($cfg, $host, $command, $timeout);
    # Cygwin perl gives open3 no stderr handle, so route stderr to a temp file
    # with a shell that execs the argv unchanged ("$@" keeps quoting exact).
    my $errfile = File::Spec->catfile(File::Spec->tmpdir, "baylor-ssh-$$-" . int(rand(1e9)) . '.err');
    my @full = ($cfg->{sh_bin}, '-c', 'exec "$@" 2>"$BAYLOR_SSH_ERR"', 'sh', @cmd);
    my $t0  = Time::HiRes::time();
    my ($in, $out);
    local $ENV{BAYLOR_SSH_ERR} = $errfile;
    my $pid = eval { open3($in, $out, undef, @full) };
    return text_result("failed to spawn ssh: $@", 1) unless $pid;
    close $in;

    my ($so, $se) = ('', '');
    my ($tro, $tre, $killed) = (0, 0, 0);
    my $cap = $cfg->{max_out};
    my $sel = IO::Select->new($out);
    my $deadline = time() + $timeout + 20;
    while ($sel->count) {
        my @ready = $sel->can_read(1);
        if (!@ready) {
            if (time() > $deadline) { kill 'KILL', $pid; $killed = 1; last; }
            next;
        }
        for my $fh (@ready) {
            my $buf;
            my $n = sysread($fh, $buf, 65536);
            if (!defined $n || $n == 0) { $sel->remove($fh); close $fh; next; }
            if (length($so) < $cap) {
                my $room = $cap - length($so);
                $so .= substr($buf, 0, $room);
                $tro = 1 if length($buf) > $room;
            } else {
                $tro = 1;
            }
        }
    }
    waitpid($pid, 0);
    my $exit = ($? >> 8);
    if (open(my $efh, '<:raw', $errfile)) {
        local $/;
        my $slurp = <$efh>;
        close $efh;
        $se  = substr($slurp, 0, $cap);
        $tre = 1 if length($slurp) > $cap;
    }
    unlink $errfile;
    my $timed_out = ($killed || $exit == 124 || $exit == 137) ? 1 : 0;
    my $dur = int((Time::HiRes::time() - $t0) * 1000);

    audit($cfg, {
        host => $alias, hostname => $host->{hostname}, user => $host->{user},
        command => $command, exit_code => $exit, timed_out => $timed_out,
        duration_ms => $dur, truncated => ($tro || $tre) ? 1 : 0,
        stdout_bytes => length($so), stderr_bytes => length($se),
    });

    my $payload = {
        host        => $alias,
        hostname    => $host->{hostname},
        user        => $host->{user},
        exit_code   => $exit,
        timed_out   => $timed_out ? JSON::PP::true : JSON::PP::false,
        duration_ms => $dur,
        truncated   => ($tro || $tre) ? JSON::PP::true : JSON::PP::false,
        stdout      => $so,
        stderr      => $se,
    };
    return text_result($ENCODE->encode($payload), 0);
}

sub tool_list_hosts {
    my ($cfg, $err) = load_config();
    return text_result($err, 1) if $err;
    my @list;
    for my $alias (sort keys %{ $cfg->{hosts} }) {
        my $h = $cfg->{hosts}{$alias};
        push @list, {
            alias       => $alias,
            hostname    => $h->{hostname},
            port        => $h->{port} || JSON::PP::null,
            user        => $h->{user},
            destination => destination($h),
            environment => $h->{environment},
            description => $h->{description},
            readOnly    => $h->{read_only} ? JSON::PP::true : JSON::PP::false,
        };
    }
    return text_result($ENCODE->encode({ count => scalar(@list), hosts => \@list }), 0);
}

sub tool_defs {
    return [
        {
            name        => 'ssh_list_hosts',
            description => 'List SSH host aliases this agent may reach (from the local allowlist config). '
                         . 'Returns alias, hostname, destination, user, port, environment, description and readOnly. '
                         . 'An empty user means ssh picks the login identity itself (from ~/.ssh/config or the local login). '
                         . 'Call this before ssh_exec; ssh_exec only accepts these aliases.',
            inputSchema => { type => 'object', properties => {}, additionalProperties => JSON::PP::false },
        },
        {
            name        => 'ssh_exec',
            description => 'Run one non-interactive shell command on an allowlisted host via SSH, '
                         . 'authenticating as the operator with the configured key (default ~/.ssh/baylor-agent_ed25519). '
                         . 'Password prompts are disabled (BatchMode) so it never hangs. '
                         . 'Returns JSON: exit_code, timed_out, duration_ms, truncated, stdout, stderr. '
                         . 'readOnly hosts reject shell metacharacters and anything outside a small '
                         . 'command allowlist. Every call is appended to the local audit log.',
            inputSchema => {
                type       => 'object',
                properties => {
                    host      => { type => 'string', description => 'Host alias from ssh_list_hosts, e.g. kafkaqa01' },
                    command   => { type => 'string', description => 'Command line passed to the remote shell (single line on readOnly hosts)' },
                    timeout_s => { type => 'integer', description => "Kill after this many seconds (default 60, max $MAX_TIMEOUT)", minimum => 1, maximum => $MAX_TIMEOUT },
                },
                required             => ['host', 'command'],
                additionalProperties => JSON::PP::false,
            },
        },
    ];
}

sub text_result {
    my ($text, $is_err) = @_;
    return {
        content => [ { type => 'text', text => $text } ],
        isError => $is_err ? JSON::PP::true : JSON::PP::false,
    };
}

sub rpc_result { my ($id, $result) = @_; return { jsonrpc => '2.0', id => $id, result => $result } }
sub rpc_error  { my ($id, $code, $message) = @_; return { jsonrpc => '2.0', id => $id, error => { code => $code, message => $message } } }

sub send_msg {
    my ($obj) = @_;
    my $line = eval { $ENCODE->encode($obj) };
    return unless defined $line;
    eval { print STDOUT $line, "\n"; 1 };
}

sub dispatch {
    my ($method, $params, $id) = @_;
    $params = {} unless ref $params eq 'HASH';
    if ($method eq 'initialize') {
        my $req   = $params->{protocolVersion} // '';
        my $proto = (grep { $_ eq $req } @PROTOCOLS) ? $req : $DEFAULT_PROTO;
        return rpc_result($id, {
            protocolVersion => $proto,
            capabilities    => { tools => { listChanged => JSON::PP::false } },
            serverInfo      => { name => $SERVER_NAME, version => $SERVER_VERSION },
            instructions    => 'Call ssh_list_hosts first; ssh_exec accepts only those aliases. '
                             . 'Prefer readOnly hosts and non-mutating commands; confirm with the user before changing anything.',
        });
    }
    return rpc_result($id, {}) if $method eq 'ping';
    return rpc_result($id, { tools => tool_defs() }) if $method eq 'tools/list';
    if ($method eq 'tools/call') {
        my $name = $params->{name} // '';
        my $args = ref $params->{arguments} eq 'HASH' ? $params->{arguments} : {};
        return rpc_result($id, tool_list_hosts($args)) if $name eq 'ssh_list_hosts';
        return rpc_result($id, tool_ssh_exec($args))  if $name eq 'ssh_exec';
        return rpc_error($id, -32602, "unknown tool: $name");
    }
    return rpc_error($id, -32601, "method not found: $method");
}

while (defined(my $line = <STDIN>)) {
    $line =~ s/[\r\n]+\z//;
    next if $line =~ /^\s*$/;
    my $msg = eval { $DECODE->decode($line) };
    if (!$msg || ref $msg ne 'HASH') {
        send_msg({ jsonrpc => '2.0', id => undef, error => { code => -32700, message => 'parse error' } });
        next;
    }
    my $id = $msg->{id};
    next unless defined $id;    # notifications (e.g. notifications/initialized) need no reply
    my $method = $msg->{method} // '';
    my $res = eval { dispatch($method, $msg->{params}, $id) };
    if ($@) {
        my $e = $@;
        $e =~ s/\s+$//;
        $res = rpc_error($id, -32603, "internal error: $e");
    }
    send_msg($res);
}
