#!/usr/bin/env bash
# Dumps the database to ~/radar-backups/radar-YYYY-MM-DD.sql.gz and keeps the last 7. Run nightly by cron.
# Restore: gunzip -c FILE | sudo docker compose -f docker-compose.prod.yml exec -T db psql -U radar -d radar
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p "$HOME/radar-backups"
sudo docker compose -f docker-compose.prod.yml exec -T db pg_dump -U radar -d radar | gzip > "$HOME/radar-backups/radar-$(date +%F).sql.gz"
ls -1t "$HOME"/radar-backups/radar-*.sql.gz | tail -n +8 | xargs -r rm --
echo "$(date -Is) backup ok"
