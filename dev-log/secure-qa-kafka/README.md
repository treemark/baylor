# secure-qa-kafka

- `qa-kafka-tls-and-auth.md` — QA Kafka: HTTPS for HTTP interfaces first, then SASL username/password
- `kafkaqa01-ssl-cert-dropin.sh` — Step 2 helper: systemd drop-in giving `kafka`/`akhq` read access to `/etc/ssl/live` (run as root on kafkaqa01)
- `kafkaqa01-akhq-tls.sh` — Step 3 helper: AKHQ HTTPS hard cutover (8443, PKCS12) + backup/verify/revert
- `vpn-mtu-blackhole-kafkaqa01.md` — MTU/VPN diagnosis (for IT): why HTTPS :8443 times out over the VPN
- `qa-kafka-sasl-plan.md` — Step 5 SASL plan (SCRAM-SHA-512 on :9093, one shared credential)
