#!/usr/bin/env bash
# Step 2 helper for dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md (Session 2, 2026-12-23).
# One-shot host op on kafkaqa01: give kafka.service + akhq.service read access to
# /etc/ssl/live and /etc/ssl/archive (0750 root:ssl-cert, privkey.pem 0640 root:ssl-cert)
# with additive systemd drop-ins. kafka.service / akhq.service are NOT touched.
# Same convention as /etc/systemd/system/otelcol-contrib.service.d/zz-locus.conf.
#
#   sudo bash kafkaqa01-ssl-cert-dropin.sh            # writes drop-ins + daemon-reload + verify
#   sudo bash kafkaqa01-ssl-cert-dropin.sh --restart  # ... then bounce kafka + akhq + group proof
#   sudo bash kafkaqa01-ssl-cert-dropin.sh --revert   # removes drop-ins, daemon-reload, bounce

set -euo pipefail

GROUP='ssl-cert'
UNITS=(kafka akhq)

case "${1:-}" in
  '')        ACTION=apply ;;
  --restart) ACTION=restart ;;
  --revert)  ACTION=revert ;;
  *) echo "usage: sudo bash $0 [--restart|--revert]" >&2; exit 2 ;;
esac

[[ ${EUID:-$(id -u)} -eq 0 ]] || { echo "run as root: sudo bash $0" >&2; exit 1; }
getent group "$GROUP" >/dev/null || { echo "group '$GROUP' missing on this host" >&2; exit 1; }

# --- drop-in handling -------------------------------------------------------
write_dropin() {
  local dir="/etc/systemd/system/${1}.service.d"
  install -d -m 0755 "$dir"
  cat > "${dir}/zz-ssl-cert.conf" <<'EOF'
# Read access to /etc/ssl/live + /etc/ssl/archive (0750 root:ssl-cert, privkey 0640 root:ssl-cert).
# Added 2026-12-23. Delete this file, daemon-reload and restart to undo.
[Service]
SupplementaryGroups=ssl-cert
EOF
  chmod 0644 "${dir}/zz-ssl-cert.conf"
  echo "wrote ${dir}/zz-ssl-cert.conf"
}

remove_dropin() {
  local dir="/etc/systemd/system/${1}.service.d"
  rm -f "${dir}/zz-ssl-cert.conf"
  rmdir --ignore-fail-on-non-empty "$dir" 2>/dev/null || true
  echo "removed ${dir}/zz-ssl-cert.conf"
}

# --- verification helpers ---------------------------------------------------
show_unit() {
  echo "--- $1"
  systemctl show "$1" -p User -p Group -p SupplementaryGroups -p DropInPaths | sed 's/^/    /'
}

bounce() {
  local u _
  for u in "${UNITS[@]}"; do
    echo "restarting $u (kafka = broker bounce, 1 of 3 QA brokers) ..."
    systemctl restart "$u"
  done
  for u in "${UNITS[@]}"; do
    for _ in $(seq 1 30); do
      systemctl is-active --quiet "$u" && break
      sleep 2
    done
    echo "$u: $(systemctl is-active "$u")"
  done
}

prove() {
  local u pid gid
  gid="$(getent group "$GROUP" | cut -d: -f3)"
  for u in "${UNITS[@]}"; do
    pid="$(systemctl show -p MainPID --value "$u")"
    echo "--- $u MainPID=${pid}"
    if [[ -n "$pid" && "$pid" != 0 && -r "/proc/${pid}/status" ]]; then
      grep '^Groups' "/proc/${pid}/status" | sed 's/^/    /'
    else
      echo "    not running"
    fi
  done
  echo "ssl-cert gid = ${gid} (must appear in every Groups line above)"
}

# --- main -------------------------------------------------------------------
case "$ACTION" in
  apply)
    for u in "${UNITS[@]}"; do write_dropin "$u"; done
    systemctl daemon-reload
    for u in "${UNITS[@]}"; do show_unit "$u"; done
    echo
    echo "no restart done yet. Next: sudo bash $0 --restart"
    ;;
  restart)
    for u in "${UNITS[@]}"; do write_dropin "$u"; done
    systemctl daemon-reload
    bounce
    prove
    ;;
  revert)
    for u in "${UNITS[@]}"; do remove_dropin "$u"; done
    systemctl daemon-reload
    bounce
    prove
    ;;
esac
