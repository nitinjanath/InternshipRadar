#!/usr/bin/env bash
# Pull the latest code and rebuild. Run on the server: bash ~/InternshipRadar/deploy/update.sh
set -euo pipefail
cd "$(dirname "$0")"
git pull --ff-only
sudo docker compose -f docker-compose.prod.yml up -d --build
sudo docker image prune -f >/dev/null
echo "Updated."
