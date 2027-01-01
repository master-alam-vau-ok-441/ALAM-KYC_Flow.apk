#!/usr/bin/env bash
set -euo pipefail

DOMAIN="${1:-your-vps.example.com}"
EMAIL="${2:-admin@${DOMAIN}}"
APP_DIR="/opt/kycflow"
WEB_DIR="${APP_DIR}/www"
MODELS_DIR="${APP_DIR}/models"
OUTPUT_DIR="${APP_DIR}/outputs"
CERT_FULLCHAIN="/etc/letsencrypt/live/${DOMAIN}/fullchain.pem"
CERT_PRIVKEY="/etc/letsencrypt/live/${DOMAIN}/privkey.pem"
INSWAPPER_URL="${INSWAPPER_MODEL_URL:-}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

mkdir -p "${WEB_DIR}" "${MODELS_DIR}" "${OUTPUT_DIR}"
cd "${APP_DIR}"

if command -v apt-get >/dev/null 2>&1; then
  apt-get update -y
  DEBIAN_FRONTEND=noninteractive apt-get install -y nginx certbot python3-certbot-nginx ffmpeg python3-venv curl
fi

[ -f "${SCRIPT_DIR}/www/deepfake.html" ] && cp -f "${SCRIPT_DIR}/www/deepfake.html" "${WEB_DIR}/deepfake.html"
[ -f "${SCRIPT_DIR}/server.py" ] && cp -f "${SCRIPT_DIR}/server.py" "${APP_DIR}/server.py"
[ -f "${SCRIPT_DIR}/worker.py" ] && cp -f "${SCRIPT_DIR}/worker.py" "${APP_DIR}/worker.py"
[ -f "${SCRIPT_DIR}/requirements.txt" ] && cp -f "${SCRIPT_DIR}/requirements.txt" "${APP_DIR}/requirements.txt"

python3 -m venv "${APP_DIR}/venv"
"${APP_DIR}/venv/bin/pip" install --upgrade pip
"${APP_DIR}/venv/bin/pip" install -r "${APP_DIR}/requirements.txt"

if [ -n "${INSWAPPER_URL}" ] && [ ! -f "${MODELS_DIR}/inswapper_128.onnx" ]; then
  curl -fSL "${INSWAPPER_URL}" -o "${MODELS_DIR}/inswapper_128.onnx" || true
fi

cat <<'EOF' > /etc/systemd/system/kycflow-api.service
[Unit]
Description=KYC Flow Deepfake API
After=network.target

[Service]
Type=simple
WorkingDirectory=/opt/kycflow
ExecStart=/opt/kycflow/venv/bin/uvicorn server:app --host 127.0.0.1 --port 8000
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now kycflow-api.service

cat <<EOF > /etc/nginx/sites-available/kycflow
server {
    listen 80;
    server_name ${DOMAIN};

    location /api/deepfake/ {
        proxy_pass http://127.0.0.1:8000;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        client_max_body_size 50m;
    }
}
EOF
ln -sf /etc/nginx/sites-available/kycflow /etc/nginx/sites-enabled/kycflow
nginx -t && systemctl reload nginx

if [ ! -f "${CERT_FULLCHAIN}" ] || [ ! -f "${CERT_PRIVKEY}" ]; then
  certbot --nginx --non-interactive --agree-tos -m "${EMAIL}" -d "${DOMAIN}" --redirect || true
fi

if [ -f "${CERT_FULLCHAIN}" ] && [ -f "${CERT_PRIVKEY}" ]; then
  cat <<EOF > /etc/nginx/sites-available/kycflow
server {
    listen 80;
    server_name ${DOMAIN};
    return 301 https://\$host\$request_uri;
}

server {
    listen 443 ssl http2;
    server_name ${DOMAIN};

    ssl_certificate ${CERT_FULLCHAIN};
    ssl_certificate_key ${CERT_PRIVKEY};

    location /api/deepfake/ {
        proxy_pass http://127.0.0.1:8000;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        client_max_body_size 50m;
    }
}
EOF
  ln -sf /etc/nginx/sites-available/kycflow /etc/nginx/sites-enabled/kycflow
  nginx -t && systemctl reload nginx
fi

echo "--- Preflight check ---"
curl -i -s -X OPTIONS \
  -H "Origin: capacitor://localhost" \
  -H "Access-Control-Request-Method: POST" \
  "http://127.0.0.1:8000/api/deepfake/generate" | head -n 15
