# VPN MTU black-hole reaching HOLV-KAFKAQA01 — evidence for IT

## Summary

After enabling HTTPS on an internal web UI (AKHQ) hosted on `holv-kafkaqa01.baylorgenetics.com`
(10.27.117.54) and serving it on port **8443**, a workstation connected over the Baylor VPN can
no longer reach it: the TCP connection opens, but the TLS handshake stalls and the request times
out. The same UI is reachable from the host itself, and port 8443 is reachable (TCP connect
succeeds) from the VPN workstation. The failure is a **path-MTU black hole** on the VPN route:
packets larger than ~1400 bytes are silently dropped, and path-MTU discovery is not working.

This is a network/VPN configuration issue, not an application or certificate problem. It will
affect any service on this host that sends responses larger than ~1400 bytes to VPN-connected
clients (the HTTPS UI today, and Kafka's encrypted listener in future).

## Affected endpoint

- Host: `holv-kafkaqa01.baylorgenetics.com` (10.27.117.54)
- Service: HTTPS web UI on **8443** (plain HTTP on 8080 was previously in use)
- Client: Windows workstation on the Baylor VPN (example DNS server `HOWV-ADPRD02` 10.27.119.31)

## Symptom

`curl https://holv-kafkaqa01.baylorgenetics.com:8443/...` from the VPN workstation times out
(exit code 28). The TCP connection is established but the server never returns its TLS
`ServerHello`.

## Evidence

### 1. DNS is fine (rules out name resolution)

```
> nslookup 10.27.117.54
Name:    holv-kafkaqa01.baylorgenetics.com
Address: 10.27.117.54

> nslookup holv-kafkaqa01.baylorgenetics.com
Name:    holv-kafkaqa01.baylorgenetics.com
Address: 10.27.117.54
```

Forward and reverse DNS both resolve correctly; the FQDN is present in the server certificate's
subject-alternative names, so the hostname is not the issue.

### 2. TCP connect succeeds (rules out a blocked or closed port)

```
$ for p in 8080 8443 9092; do (timeout 4 bash -c "</dev/tcp/10.27.117.54/$p" 2>/dev/null \
  && echo "$p OPEN" || echo "$p CLOSED/TIMEOUT"); done
8080 OPEN
8443 OPEN
9092 OPEN
```

Port 8443 accepts connections from the VPN workstation.

### 3. The TLS handshake stalls after the ClientHello

`curl -v` (Windows schannel) shows the client sends its `ClientHello` (480 bytes) and then never
receives the server's `ServerHello`:

```
* Trying 10.27.117.54:8443...
* Host holv-kafkaqa01.baylorgenetics.com:8443 was resolved.
* schannel: sending initial handshake data: sending 480 bytes.
* schannel: sent initial handshake data: sent 480 bytes
* schannel: failed to receive handshake, need more data
... (repeats)
* Connection timed out after 5012 milliseconds
```

An independent `openssl s_client` from the same workstation shows the identical stall (it
connects, then never receives the `ServerHello`). This is therefore not specific to one TLS
client library.

### 4. The server works when reached from the host itself

`curl` to `https://holv-kafkaqa01.baylorgenetics.com:8443/...` run **on** the host returns HTTP
200. The server and its TLS configuration are correct; the failure is on the network path.

### 5. Don't-fragment ping sweep pinpoints the MTU (decisive)

```
> ping -n 1 -l 800  -f 10.27.117.54   # OK
> ping -n 1 -l 1200 -f 10.27.117.54   # OK
> ping -n 1 -l 1350 -f 10.27.117.54   # OK
> ping -n 1 -l 1400 -f 10.27.117.54   # FAILS: "Packet needs to be fragmented but DF set."
> ping -n 1 -l 1472 -f 10.27.117.54   # FAILS: "Packet needs to be fragmented but DF set."
```

Packets up to ~1350 bytes pass; 1400 bytes and above are dropped. This is the classic signature
of a reduced-MTU tunnel (VPN overhead) with broken path-MTU discovery — the ICMP "fragmentation
needed" message that should tell the sender to use a smaller packet is being filtered somewhere
along the path.

### 6. Host interface is standard 1500 MTU (no tunnel on the host)

```
$ grep -H . /sys/class/net/*/mtu
/sys/class/net/ens33/mtu:1500
/sys/class/net/lo/mtu:65536
```

The host's only interface is `ens33` at the normal 1500 MTU, and there is no VPN/tunnel interface
on the host — the reduced-MTU tunnel is on the client/access side.

## Why this breaks TLS but not small traffic

The TLS `ServerHello` plus the server certificate chain is several KB. The server, assuming a
1500 MTU, sends it in TCP segments of up to 1460 bytes (1500-byte IP packets). Those segments
exceed the ~1400-byte effective path MTU and are dropped. Small packets — the TCP handshake
(SYN/ACK) and the client's 480-byte `ClientHello` — fit under the limit and get through, which
is why the connection appears to "connect" and then hang.

## Recommended fix

1. **Preferred (network team):** enable TCP MSS clamping (or correct the MTU) on the VPN
   concentrator/gateway so TCP sessions traversing the tunnel negotiate an MSS that fits the
   tunnel MTU (advertise MSS ≈ tunnel MTU − 40, i.e. ~1360 for a 1400-byte tunnel). This fixes
   the issue for all clients at once.
2. **Interim (host side):** on the affected host, enable TCP MTU black-hole detection
   (`net.ipv4.tcp_mtu_probing=1`) or add an MSS clamp rule
   (`iptables -t mangle ... -j TCPMSS --clamp-mss-to-pmtu`). This makes the host reduce its
   segment size automatically once the black hole is detected.
3. **Workaround (single client):** lower the VPN adapter MTU on the workstation to 1400
   (`Set-NetIPInterface -InterfaceIndex <idx> -NlMtuBytes 1400`).

## Scope note

The trigger here was enabling HTTPS on port 8443, but the underlying problem is not specific to
that service or port: any VPN-connected client transferring more than ~1400 bytes at once to or
from this host (or other hosts behind the same tunnel) can hit it. Kafka's encrypted listener
(planned, port 9093) would be affected the same way.
