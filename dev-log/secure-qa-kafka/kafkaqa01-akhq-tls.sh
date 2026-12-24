#!/usr/bin/env bash
# Step 3 helper for dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md (Session 3, 2026-12-23).
# One-shot host op on kafkaqa01: hard cutover AKHQ to HTTPS on 8443 via a PKCS12 keystore.
# No akhq.jar inspection needed. Reads the live cert at /etc/ssl/live/wildcard.baylorgenetics.com.
#
#   sudo bash kafkaqa01-akhq-tls.sh            # build .p12, backup+edit application.yml, restart, verify
#   sudo bash kafkaqa01-akhq-tls.sh --verify   # curl checks only (no changes)
#   sudo bash kafkaqa01-akhq-tls.sh --revert   # restore backup, remove .p12/.pass, restart, verify

set -euo pipefail

PORT=8443
FQDN=holv-kafkaqa01.baylorgenetics.com
APP=/opt/akhq/application.yml
BAK=/opt/akhq/application.yml.bak-ssl
P12=/opt/akhq/akhq-tls.p12
PASSFILE=/opt/akhq/akhq-tls.pass
CERT=/etc/ssl/live/wildcard.baylorgenetics.com/cert.pem
CHAIN=/etc/ssl/live/wildcard.baylorgenetics.com/chain.pem
KEY=/etc/ssl/live/wildcard.baylorgenetics.com/privkey.pem
MARKER='step3-ssl'

case "${1:-}" in
  '')       ACTION=apply ;;
  --verify) ACTION=verify ;;
  --revert) ACTION=revert ;;
  *) echo "usage: sudo bash $0 [--verify|--revert]" >&2; exit 2 ;;
esac

[[ ${EUID:-$(id -u)} -eq 0 ]] || { echo "run as root: sudo bash $0" >&2; exit 1; }
command -v openssl >/dev/null || { echo "openssl not found" >&2; exit 1; }
[[ -r "$CERT" && -r "$KEY" && -r "$CHAIN" ]] || { echo "cert/key/chain unreadable: $CERT" >&2; exit 1; }

get_or_create_pass() {
  if [[ -r "$PASSFILE" ]]; then
    tr -d '[:space:]' < "$PASSFILE"
  else
    local p
    p="$(openssl rand -hex 24)"
    umask 077
    printf '%s\n' "$p" > "$PASSFILE"
    printf '%s' "$p"
  fi
}

build_p12() {
  local pass="$1"
  openssl pkcs12 -export -name akhq \
    -in "$CERT" -inkey "$KEY" -certfile "$CHAIN" \
    -keypbe aes-256-cbc -certpbe aes-256-cbc -macalg sha256 \
    -out "$P12" -passout "pass:${pass}"
  chown kafka:kafka "$P12"
  chmod 640 "$P12"
  echo "built $P12"
}

apply_yaml() {
  local pass="$1"
  if grep -q "$MARKER" "$APP"; then
    echo "$APP already contains $MARKER (skipping edit)"
    return 0
  fi
  [[ -e "$BAK" ]] || cp -p "$APP" "$BAK"
  awk -v pass="$pass" -v port="$PORT" -v p12="$P12" -v marker="$MARKER" '
    /^micronaut:$/ && !done {
      print
      print "  # " marker ": hard cutover TLS (PKCS12) - added by kafkaqa01-akhq-tls.sh"
      print "  server:"
      print "    port: " port
      print "    ssl:"
      print "      enabled: true"
      print "      key-store:"
      print "        path: file:" p12
      print "        type: PKCS12"
      print "        password: \"" pass "\""
      done=1
      next
    }
    { print }
  ' "$APP" > "$APP.tmp" && mv "$APP.tmp" "$APP"
  chown kafka:kafka "$APP"
  chmod 644 "$APP"
  echo "edited $APP (backup at $BAK)"
}

restart_akhq() {
  echo "restarting akhq ..."
  systemctl restart akhq
  local u
  for _ in $(seq 1 30); do
    systemctl is-active --quiet akhq && break
    sleep 2
  done
  u="$(systemctl is-active akhq)"
  echo "akhq: $u"
  if [[ "$u" != "active" ]]; then
    echo "AKHQ did not become active; last log lines:"
    journalctl -u akhq -n 30 --no-pager || true
    exit 1
  fi
}

verify() {
  if ! command -v curl >/dev/null; then
    echo "curl not installed; verify from your workstation:"
    echo "  curl -sk -o /dev/null -w '%{http_code}' https://$FQDN:$PORT/ui/qa-cluster/topic"
    echo "  curl -s  -o /dev/null -w '%{http_code}' http://10.27.117.54:8080/ui/qa-cluster/topic"
    return 0
  fi
  local https_code http_code
  https_code="$(curl -sk -o /dev/null -w '%{http_code}' --max-time 10 "https://$FQDN:$PORT/ui/qa-cluster/topic" || true)"
  http_code="$(curl -s  -o /dev/null -w '%{http_code}' --max-time 10 "http://10.27.117.54:8080/ui/qa-cluster/topic" || true)"
  echo "https://$FQDN:$PORT/ui/qa-cluster/topic -> $https_code (expect 302/200)"
  echo "http://10.27.117.54:8080/ui/qa-cluster/topic -> $http_code (expect 000/refused)"
}

revert() {
  if [[ -e "$BAK" ]]; then
    cp -p "$BAK" "$APP"
    echo "restored $APP from $BAK"
  else
    echo "no backup $BAK; left $APP unchanged"
  fi
  rm -f "$P12" "$PASSFILE"
  echo "removed $P12 and $PASSFILE"
  restart_akhq
  verify
}

case "$ACTION" in
  apply)
    PASS="$(get_or_create_pass)"
    build_p12 "$PASS"
    apply_yaml "$PASS"
    restart_akhq
    verify
    ;;
  verify)
    verify
    ;;
  revert)
    revert
    ;;
esac
