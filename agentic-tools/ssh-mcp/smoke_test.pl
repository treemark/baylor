#!/usr/bin/env perl
# Offline smoke test for server.pl. No network, no real hosts, no credentials.
# Run:  perl smoke_test.pl

use strict;
use warnings;
use IPC::Open3 qw(open3);
use IO::Select;
use JSON::PP ();
use File::Temp qw(tempdir);
use File::Spec;
use File::Basename qw(dirname);

my $here   = dirname(File::Spec->rel2abs(__FILE__));
my $server = File::Spec->catfile($here, 'server.pl');
my $dir    = tempdir(CLEANUP => 1);
my $cfg    = File::Spec->catfile($dir, 'ssh-hosts.json');

my $J = JSON::PP->new->utf8;
open(my $cfh, '>:raw', $cfg) or die "cannot write temp config: $!";
print $cfh JSON::PP->new->canonical->encode({
    defaults => { keyFile => 'ssh/id_ed25519', knownHostsFile => 'ssh/known_hosts', auditDir => 'audit' },
    hosts    => {
        kafkaqa01 => {
            hostname => '10.27.117.54', port => 22, user => 'testuser',
            environment => 'qa', description => 'smoke-test entry', readOnly => JSON::PP::true,
        },
        nouser => {
            hostname => '10.27.117.55',
            environment => 'qa', description => 'username-agnostic entry', readOnly => JSON::PP::true,
        },
    },
});
close $cfh;

# Fake ssh binaries so the test never touches the network.
my $fakessh = File::Spec->catfile($dir, 'fakessh');
open(my $ffh, '>:raw', $fakessh) or die "cannot write fake ssh: $!";
print $ffh "#!/bin/sh\ncase \"\$*\" in *SLEEP*) sleep 30 ;; esac\necho \"fake-ssh \$*\"\necho \"fake-err\" 1>&2\nexit 0\n";
close $ffh;
chmod 0755, $fakessh or die "chmod fake ssh: $!";

local $ENV{BAYLOR_SSH_CONFIG} = $cfg;
local $ENV{BAYLOR_SSH_BIN}    = $fakessh;
my ($in, $out);
# Cygwin perl gives open3 no stderr handle; child stderr goes to our stderr.
my $pid = open3($in, $out, undef, $^X, $server);
binmode($in,  ':raw');
binmode($out, ':raw');
my $sel = IO::Select->new($out);
my $buf = '';

sub pump {
    my ($timeout) = @_;
    my @ready = $sel->can_read($timeout);
    for my $fh (@ready) {
        my $chunk;
        my $n = sysread($fh, $chunk, 65536);
        next unless $n;
        $buf .= $chunk;
    }
    return scalar(@ready);
}

sub send_msg {
    my ($obj) = @_;
    print $in $J->encode($obj), "\n";
}

sub recv_line {
    my ($timeout) = @_;
    my $deadline = time() + ($timeout // 15);
    while (1) {
        if ($buf =~ s/^(.*?)\n//) { return $J->decode($1); }
        last if time() > $deadline;
        pump(1);
    }
    return undef;
}

my $fail = 0;
sub ok {
    my ($cond, $name) = @_;
    print(($cond ? 'PASS' : 'FAIL') . "  $name\n");
    $fail++ unless $cond;
}

send_msg({ jsonrpc => '2.0', id => 1, method => 'initialize',
           params => { protocolVersion => '2025-06-18', capabilities => {}, clientInfo => { name => 'smoke', version => '0' } } });
my $r = recv_line();
ok($r && ($r->{id} // -1) == 1 && ($r->{result}{protocolVersion} // '') eq '2025-06-18'
   && ($r->{result}{serverInfo}{name} // '') eq 'baylor-ssh', 'initialize handshake');

send_msg({ jsonrpc => '2.0', method => 'notifications/initialized' });
send_msg({ jsonrpc => '2.0', id => 2, method => 'ping' });
$r = recv_line();
ok($r && ($r->{id} // -1) == 2, 'notification produced no reply, ping answered');

send_msg({ jsonrpc => '2.0', id => 3, method => 'tools/list' });
$r = recv_line();
my %tools = map { $_->{name} => $_ } @{ $r->{result}{tools} // [] };
ok($tools{ssh_list_hosts} && $tools{ssh_exec}, 'tools/list exposes ssh_list_hosts + ssh_exec');
ok(($tools{ssh_exec}{inputSchema}{required}[0] // '') eq 'host', 'ssh_exec schema requires host');

send_msg({ jsonrpc => '2.0', id => 4, method => 'tools/call',
           params => { name => 'ssh_list_hosts', arguments => {} } });
$r = recv_line();
my $list = eval { $J->decode($r->{result}{content}[0]{text}) };
my %by = map { $_->{alias} => $_ } @{ $list->{hosts} // [] };
ok($list && ($list->{count} // 0) == 2 && $by{kafkaqa01}{readOnly}
   && $by{kafkaqa01}{destination} eq 'testuser@10.27.117.54'
   && $by{nouser}{destination} eq '10.27.117.55' && !defined $by{nouser}{port},
   'ssh_list_hosts: alias data, destination, optional user/port');

send_msg({ jsonrpc => '2.0', id => 5, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'nope', command => 'hostname' } } });
$r = recv_line();
ok($r && $r->{result}{isError} && $r->{result}{content}[0]{text} =~ /unknown host alias/, 'unknown alias rejected');

send_msg({ jsonrpc => '2.0', id => 6, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'kafkaqa01', command => 'rm -rf /tmp/x' } } });
$r = recv_line();
ok($r && $r->{result}{isError} && $r->{result}{content}[0]{text} =~ /readOnly host/, 'readOnly host blocks non-allowlisted command');

send_msg({ jsonrpc => '2.0', id => 7, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'kafkaqa01', command => 'cat /etc/hostname > /tmp/x' } } });
$r = recv_line();
ok($r && $r->{result}{isError} && $r->{result}{content}[0]{text} =~ /metacharacters/, 'readOnly host blocks shell metacharacters');

send_msg({ jsonrpc => '2.0', id => 8, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'kafkaqa01', command => 'cat /etc/hostname | wc -l' } } });
$r = recv_line();
ok($r && $r->{result}{isError}, 'readOnly host blocks pipes');

send_msg({ jsonrpc => '2.0', id => 9, method => 'no/such_method' });
$r = recv_line();
ok($r && ($r->{error}{code} // 0) == -32601, 'unknown method returns -32601');

send_msg({ jsonrpc => '2.0', id => 10, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'kafkaqa01', command => 'hostname' } } });
$r = recv_line(30);
my $p = eval { $J->decode($r->{result}{content}[0]{text}) };
ok($p && ($p->{exit_code} // -1) == 0 && ($p->{stdout} // '') =~ /fake-ssh/
   && ($p->{stdout} // '') =~ /StrictHostKeyChecking=yes/
   && ($p->{stderr} // '') =~ /fake-err/, 'allowlisted command runs via ssh wrapper, stderr captured');

send_msg({ jsonrpc => '2.0', id => 13, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'nouser', command => 'hostname' } } });
$r = recv_line(30);
$p = eval { $J->decode($r->{result}{content}[0]{text}) };
ok($p && ($p->{exit_code} // -1) == 0 && ($p->{stdout} // '') =~ / 10\.27\.117\.55 hostname\s*\z/
   && ($p->{stdout} // '') !~ /\@/ && ($p->{stdout} // '') !~ /-p /,
   'no user/port: bare destination passed to ssh, no -p, no user@');

send_msg({ jsonrpc => '2.0', id => 11, method => 'tools/call',
           params => { name => 'ssh_exec', arguments => { host => 'kafkaqa01', command => 'echo SLEEP', timeout_s => 1 } } });
$r = recv_line(40);
$p = eval { $J->decode($r->{result}{content}[0]{text}) };
ok($p && $p->{timed_out}, 'timeout_s kills a hung command (timed_out true)');

send_msg({ jsonrpc => '2.0', id => 12, method => 'tools/call', params => { name => 'bogus_tool', arguments => {} } });
$r = recv_line();
ok($r && ($r->{error}{code} // 0) == -32602, 'unknown tool returns -32602');

close $in;
waitpid($pid, 0);
print $fail ? "\n$fail check(s) FAILED\n" : "\nall checks passed\n";
exit($fail ? 1 : 0);
