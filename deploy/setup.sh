#!/usr/bin/env bash
# One-time setup of a fresh Ubuntu 24.04 server (Oracle Cloud Always Free), then start the app.
# Run on the server:  bash setup.sh
# Safe to run again: it skips what is already done. To update later, run deploy/update.sh.
set -euo pipefail

REPO=https://github.com/nitinjanath/InternshipRadar.git
DIR="$HOME/InternshipRadar"

echo "== 1/6 Installing Docker and git"
if ! command -v docker >/dev/null; then
  sudo apt-get update -y
  sudo apt-get install -y docker.io docker-compose-v2 git curl iptables-persistent
  sudo usermod -aG docker "$USER"
fi

echo "== 2/6 Opening ports 80 and 443 in the server's own firewall"
# Oracle's Ubuntu images block everything but SSH in iptables, on top of the cloud security list.
# New rules go just before the image's final "reject everything else" rule, or at the end if there is none.
for port in 80 443; do
  if ! sudo iptables -C INPUT -p tcp --dport "$port" -m state --state NEW -j ACCEPT 2>/dev/null; then
    reject=$(sudo iptables -L INPUT --line-numbers -n | awk '$2 == "REJECT" {print $1; exit}')
    if [ -n "$reject" ]; then
      sudo iptables -I INPUT "$reject" -p tcp --dport "$port" -m state --state NEW -j ACCEPT
    else
      sudo iptables -A INPUT -p tcp --dport "$port" -m state --state NEW -j ACCEPT
    fi
  fi
done
sudo netfilter-persistent save >/dev/null

echo "== 3/6 Getting the code"
if [ ! -d "$DIR/.git" ]; then
  git clone "$REPO" "$DIR"
fi
cd "$DIR/deploy"

echo "== 4/6 Settings (deploy/.env)"
if [ ! -f .env ]; then
  cp .env.production.example .env
  ip=$(curl -fsS https://api.ipify.org)
  sed -i "s|^SITE_ADDRESS=.*|SITE_ADDRESS=${ip//./-}.sslip.io|" .env
  sed -i "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(openssl rand -hex 24)|" .env
  chmod 600 .env
  echo "Brevo SMTP settings (Settings -> SMTP & API -> SMTP in Brevo). Typing is hidden for the key."
  read -rp "  SMTP login (…@smtp-brevo.com): " smtp_user
  read -rsp "  SMTP key: " smtp_key; echo
  read -rp "  Verified sender email: " sender
  sed -i "s|^SMTP_USERNAME=.*|SMTP_USERNAME=${smtp_user}|" .env
  sed -i "s|^SMTP_PASSWORD=.*|SMTP_PASSWORD=${smtp_key}|" .env
  sed -i "s|^MAIL_FROM=.*|MAIL_FROM=Internship Radar <${sender}>|" .env
fi
site=$(grep '^SITE_ADDRESS=' .env | cut -d= -f2)

echo "== 5/6 Building and starting (the first build takes several minutes)"
sudo docker compose -f docker-compose.prod.yml up -d --build

if grep -q '^COMPOSE_PROFILES=embeddings' .env; then
  echo "   Downloading the embedding model"
  sudo docker compose -f docker-compose.prod.yml exec -T ollama ollama pull nomic-embed-text
fi

echo "== 6/6 Nightly database backup at 03:30"
( crontab -l 2>/dev/null | grep -v 'deploy/backup.sh'; echo "30 3 * * * $DIR/deploy/backup.sh >> $HOME/radar-backup.log 2>&1" ) | crontab -

echo
echo "Done. Open https://${site} (the certificate can take a minute the first time)."
