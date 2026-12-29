# secure-qa-kafka

- `qa-kafka-tls-and-auth.md` — QA Kafka: HTTPS for HTTP interfaces first, then SASL username/password
- `kafkaqa01-ssl-cert-dropin.sh` — Step 2 helper: systemd drop-in giving `kafka`/`akhq` read access to `/etc/ssl/live` (run as root on kafkaqa01)
- `kafkaqa01-akhq-tls.sh` — Step 3 helper: AKHQ HTTPS hard cutover (8443, PKCS12) + backup/verify/revert
- `vpn-mtu-blackhole-kafkaqa01.md` — MTU/VPN diagnosis (for IT): why HTTPS :8443 times out over the VPN
- `qa-kafka-sasl-plan.md` — Step 5 SASL plan (SCRAM-SHA-512 on :9093, one shared credential) + client credential-storage findings
- `qa-kafka-keyvault-credentials.md` — Azure Key Vault as the credential system of record (broker + client pull-at-deploy plan, IT request K1 + PIM-group shortcut, rotation runbook K6); Azure Arc on HOLV-WEBQA02 investigated and ruled out for now
- `webqa02-azure-arc-findings.md` — Azure Arc on HOLV-WEBQA02: agent inventory, `/var/opt/azcmagent` layout, managed identity, root-only token path, unknowns, verdict
- `qa-kafka-credential-model-options.md` — options for broker/client credential acquisition once hosts pull from Key Vault via Arc (helper vs env-var vs Connect provider vs hybrid)
