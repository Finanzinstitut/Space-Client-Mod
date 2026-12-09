#!/usr/bin/env bash
# Space Client server: installs or updates everything on this machine.
#
#   curl -fsSL https://raw.githubusercontent.com/Finanzinstitut/Space-Client-Mod/main/server/install.sh | sudo bash
#
# Running it again updates to the newest version and keeps the data.
# Optional, before "sudo bash": TWITCH_CLIENT_ID=... (a Twitch app's Client ID).
set -euo pipefail

HOST="${SPACE_HOST:-92-5-178-223.sslip.io}"
PORT="${SPACE_PORT:-9443}"
APP=/opt/spaceclient-server
DATA=/var/lib/spaceclient-server
CONF=/etc/spaceclient-server
ENV_FILE=$CONF/server.env
REPO_TAR=https://codeload.github.com/Finanzinstitut/Space-Client-Mod/tar.gz/refs/heads/main

say()  { printf '\n\033[1;36m== %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m!! %s\033[0m\n' "$*"; }

[ "$(id -u)" = 0 ] || { echo "Bitte mit sudo starten."; exit 1; }

# ------------------------------------------------------------------ Node
say "Node.js"
need_node=1
if command -v node >/dev/null 2>&1; then
  v=$(node -p 'process.versions.node.split(".").map(Number)' | tr -d '[] ')
  major=${v%%,*}; rest=${v#*,}; minor=${rest%%,*}
  if [ "$major" -gt 22 ] || { [ "$major" -eq 22 ] && [ "$minor" -ge 13 ]; }; then need_node=0; fi
fi
if [ $need_node = 1 ]; then
  if command -v apt-get >/dev/null 2>&1; then
    apt-get update -y
    apt-get install -y curl ca-certificates openssl tar
    curl -fsSL https://deb.nodesource.com/setup_24.x | bash -
    apt-get install -y nodejs
  elif command -v dnf >/dev/null 2>&1; then
    dnf install -y curl ca-certificates openssl tar
    curl -fsSL https://rpm.nodesource.com/setup_24.x | bash -
    dnf install -y nodejs
  else
    echo "Weder apt noch dnf gefunden - Node.js 24 bitte selbst installieren."; exit 1
  fi
fi
node --version

# ------------------------------------------------------------------ code
say "Programm herunterladen"
tmp=$(mktemp -d)
curl -fsSL "$REPO_TAR" | tar -xz -C "$tmp"
src=$(find "$tmp" -maxdepth 1 -mindepth 1 -type d | head -1)
mkdir -p "$APP.new"
cp -r "$src/server" "$APP.new/server"
mkdir -p "$APP.new/worker"
cp -r "$src/worker/friends" "$APP.new/worker/friends"
rm -rf "$APP.old"; [ -d "$APP" ] && mv "$APP" "$APP.old"
mv "$APP.new" "$APP"
rm -rf "$tmp" "$APP.old"

id spaceclient >/dev/null 2>&1 || useradd --system --home "$DATA" --shell /usr/sbin/nologin spaceclient
mkdir -p "$DATA" "$CONF/tls"
chown -R spaceclient:spaceclient "$DATA"
chown root:spaceclient "$CONF" "$CONF/tls"; chmod 750 "$CONF" "$CONF/tls"

# ------------------------------------------------------------------ certificate
# Port 80 and 443 belong to the panel that already runs here, and it holds a
# certificate for $HOST. A certificate is good for every port of its name, so
# the same one is used for $PORT; this copies it (and does so again every day,
# for renewals).
say "Zertifikat fuer $HOST"
cat > "$APP/refresh-cert.sh" <<EOF
#!/usr/bin/env bash
set -u
HOST="$HOST"; OUT="$CONF/tls"
EOF
cat >> "$APP/refresh-cert.sh" <<'EOF'
best=""; best_end=0
# Every openssl call gets an empty passphrase and no stdin: an encrypted key
# file among the .pem files would otherwise sit waiting for one
while IFS= read -r -d '' crt <&3; do
  openssl x509 -in "$crt" -passin pass: -noout -checkend 0 >/dev/null 2>&1 </dev/null || continue
  openssl x509 -in "$crt" -passin pass: -noout -ext subjectAltName 2>/dev/null </dev/null | grep -q "DNS:$HOST" || continue
  end=$(date -d "$(openssl x509 -in "$crt" -passin pass: -noout -enddate </dev/null 2>/dev/null | cut -d= -f2)" +%s 2>/dev/null || echo 0)
  [ "$end" -gt "$best_end" ] || continue
  pub=$(openssl x509 -in "$crt" -passin pass: -noout -pubkey 2>/dev/null </dev/null)
  # The key beside it, or in the same file
  for key in "$crt" "$(dirname "$crt")"/*; do
    [ -f "$key" ] || continue
    [ "$key" = "$crt" ] || case "$key" in *key*|*.key) ;; *) continue ;; esac
    [ "$(openssl pkey -in "$key" -passin pass: -pubout 2>/dev/null </dev/null)" = "$pub" ] || continue
    best="$crt|$key"; best_end=$end; break
  done
done 3< <(find / \( -path /proc -o -path /sys -o -path /dev -o -path /run -o -path /usr -o -path /snap -o -path /var/lib/docker -o -path '/home/*/.cache' -o -path "$OUT" \) -prune -o \
           -type f \( -name '*.pem' -o -name '*.crt' -o -name '*.cer' \) -size -64k -print0 2>/dev/null)

if [ -z "$best" ]; then
  echo "no certificate for $HOST found"
  exit 2
fi
crt=${best%%|*}; key=${best#*|}
if ! cmp -s "$crt" "$OUT/cert.pem" || ! cmp -s "$key" "$OUT/key.pem"; then
  install -m 0640 -o root -g spaceclient "$crt" "$OUT/cert.pem"
  install -m 0640 -o root -g spaceclient "$key" "$OUT/key.pem"
  echo "certificate taken from $crt"
fi
EOF
chmod 755 "$APP/refresh-cert.sh"

tls_ok=1
if ! "$APP/refresh-cert.sh"; then
  tls_ok=0
  if [ ! -s "$CONF/tls/cert.pem" ]; then
    # Something to start with, so the service runs; the game will not trust it
    # and keeps using the old servers until a real certificate is in place
    openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj "/CN=$HOST" \
      -keyout "$CONF/tls/key.pem" -out "$CONF/tls/cert.pem" >/dev/null 2>&1
    chown root:spaceclient "$CONF/tls/"*.pem; chmod 640 "$CONF/tls/"*.pem
  fi
fi

# ------------------------------------------------------------------ settings
say "Einstellungen"
touch "$ENV_FILE"
get() { grep -E "^$1=" "$ENV_FILE" | tail -1 | cut -d= -f2- || true; }
IMPORT_KEY=$(get IMPORT_KEY); [ -n "$IMPORT_KEY" ] || IMPORT_KEY=$(openssl rand -hex 32)
TWITCH=${TWITCH_CLIENT_ID:-$(get TWITCH_CLIENT_ID)}

# Hosted worlds: players connect here. 25565 lets friends type the address
# without a port; if something else already uses it, the next free one.
TUNNEL_PORT=${SPACE_TUNNEL_PORT:-$(get TUNNEL_PORT)}
if [ -z "$TUNNEL_PORT" ]; then
  for candidate in $(seq 25565 25580); do
    if ! ss -ltnH "sport = :$candidate" 2>/dev/null | grep -q .; then TUNNEL_PORT=$candidate; break; fi
  done
fi
cat > "$ENV_FILE" <<EOF
PORT=$PORT
DATA_DIR=$DATA
TLS_CERT=$CONF/tls/cert.pem
TLS_KEY=$CONF/tls/key.pem
IMPORT_KEY=$IMPORT_KEY
TWITCH_CLIENT_ID=$TWITCH
PUBLIC_HOST=$HOST
TUNNEL_PORT=$TUNNEL_PORT
NODE_ENV=production
EOF
chown root:spaceclient "$ENV_FILE"; chmod 640 "$ENV_FILE"

# ------------------------------------------------------------------ service
say "Dienst"
cat > /etc/systemd/system/spaceclient-server.service <<EOF
[Unit]
Description=Space Client server (friends, badges, lyrics cache, hosted worlds)
After=network-online.target
Wants=network-online.target

[Service]
User=spaceclient
Group=spaceclient
EnvironmentFile=$ENV_FILE
WorkingDirectory=$APP/server
ExecStart=$(command -v node) --disable-warning=ExperimentalWarning src/main.mjs
Restart=always
RestartSec=2
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=$DATA
MemoryMax=512M

[Install]
WantedBy=multi-user.target
EOF
cat > /etc/systemd/system/spaceclient-cert.service <<EOF
[Unit]
Description=Copy the certificate for $HOST to the Space Client server
[Service]
Type=oneshot
ExecStart=$APP/refresh-cert.sh
EOF
cat > /etc/systemd/system/spaceclient-cert.timer <<EOF
[Unit]
Description=Daily certificate refresh for the Space Client server
[Timer]
OnCalendar=daily
RandomizedDelaySec=1h
Persistent=true
[Install]
WantedBy=timers.target
EOF
systemctl daemon-reload
systemctl enable --now spaceclient-cert.timer >/dev/null
systemctl enable spaceclient-server >/dev/null
systemctl restart spaceclient-server

# ------------------------------------------------------------------ firewall
# Oracle's images reject every port but 22 in iptables, on top of the cloud
# firewall (the security list), which only the Oracle console can open.
say "Firewall (Ports $PORT und $TUNNEL_PORT)"
if command -v firewall-cmd >/dev/null 2>&1 && firewall-cmd --state >/dev/null 2>&1; then
  for p in $PORT $TUNNEL_PORT; do firewall-cmd --permanent --add-port=$p/tcp >/dev/null; done
  firewall-cmd --reload >/dev/null
elif command -v iptables >/dev/null 2>&1; then
  for p in $PORT $TUNNEL_PORT; do
    if ! iptables -C INPUT -p tcp --dport $p -m state --state NEW -j ACCEPT 2>/dev/null; then
      iptables -I INPUT 1 -p tcp --dport $p -m state --state NEW -j ACCEPT
    fi
  done
  if command -v netfilter-persistent >/dev/null 2>&1; then netfilter-persistent save >/dev/null 2>&1 || true
  elif [ -d /etc/iptables ]; then iptables-save > /etc/iptables/rules.v4
  fi
fi

# ------------------------------------------------------------------ check
say "Test"
ok=0
for i in $(seq 1 15); do
  if curl -fsSk "https://127.0.0.1:$PORT/health" >/dev/null 2>&1; then ok=1; break; fi
  sleep 1
done
if [ $ok = 1 ]; then
  echo "Dienst laeuft: $(curl -fsSk "https://127.0.0.1:$PORT/health")"
else
  warn "Der Dienst antwortet nicht. Log: journalctl -u spaceclient-server -n 50"
fi

echo
echo "================================================================"
echo " Space Client server: https://$HOST:$PORT"
echo " Gehostete Welten:    <code>.$HOST$([ "$TUNNEL_PORT" = 25565 ] || echo ":$TUNNEL_PORT")"
echo "================================================================"
if [ $tls_ok = 0 ]; then
  warn "Kein Zertifikat fuer $HOST gefunden. Der Dienst laeuft, aber das Spiel"
  warn "vertraut ihm so nicht und nutzt weiter die alten Server. Sag Claude:"
  warn "\"kein Zertifikat gefunden\"."
fi
echo
echo " Noch zwei Dinge, die nur du machen kannst:"
echo
echo " 1) Oracle-Konsole: Networking -> Virtual Cloud Networks -> dein Netz"
echo "    -> Security Lists -> Default -> Add Ingress Rule (je eine, falls noch nicht da):"
echo "    Source CIDR 0.0.0.0/0, IP Protocol TCP, Destination Port $PORT"
echo "    Source CIDR 0.0.0.0/0, IP Protocol TCP, Destination Port $TUNNEL_PORT  (gehostete Welten)"
echo
echo " 2) Freunde-Daten von Cloudflare holen (einmal): auf GitHub unter"
echo "    Space-Client-Mod -> Settings -> Secrets and variables -> Actions"
echo "    ein Secret SPACE_SERVER_IMPORT_KEY anlegen mit diesem Wert:"
echo
echo "      $IMPORT_KEY"
echo
echo "    Danach: Actions -> Move friends to own server -> Run workflow."
echo "    Den Wert niemandem schicken, auch nicht Claude."
echo
