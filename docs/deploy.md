# Deploying Internship Radar on Oracle Cloud's free tier

The whole app (Postgres, the app, HTTPS, optionally Ollama) runs on one free Oracle Cloud server with
`deploy/docker-compose.prod.yml`. It costs nothing on the Always Free tier. Allow about an hour the first time.

## 1. Brevo, for alert emails (10 minutes)

1. Sign up at https://www.brevo.com (free plan: 300 emails a day, no card).
2. **Senders, Domains & Dedicated IPs → Senders → Add a sender** with an address you own, and confirm the
   email Brevo sends. This is who alerts come from.
3. **Settings → SMTP & API → SMTP**: note the **login** (ends in `@smtp-brevo.com`) and create an
   **SMTP key**. Keep the key private; you'll paste it into the server in step 4, never into git.

Gmail and Outlook may file mail from a free-mail sender sent through Brevo as spam at first; ask friends to
mark the first alert "not spam". A domain of your own (verified in Brevo) fixes this for good.

## 2. Oracle Cloud server (20 minutes)

1. Sign up at https://www.oracle.com/cloud/free/. A card is needed to verify you; Always Free resources
   are not charged. Pick a home region near you (it can't be changed later).
2. **Compute → Instances → Create instance**:
   - Image: **Canonical Ubuntu 24.04**.
   - Shape: **Ampere → VM.Standard.A1.Flex**, **2 OCPUs, 12 GB** (the Always Free allowance).
     If Oracle says it is out of capacity, try another availability domain or try again later.
   - Networking: create a new virtual cloud network with a **public subnet** and **assign a public IPv4 address**.
   - SSH keys: **Generate a key pair for me** and download the private key (or paste your own public key).
3. Open the web ports: on the instance page click the **subnet → default security list → Add Ingress Rules**:
   source `0.0.0.0/0`, TCP, destination port `80`; and the same again for port `443`.
4. Note the instance's **public IP address**.

## 3. Connect to the server

On your Mac (replace the key path and the IP):

```sh
chmod 600 ~/Downloads/ssh-key-*.key
ssh -i ~/Downloads/ssh-key-*.key ubuntu@YOUR.PUBLIC.IP
```

## 4. Install and start (one command, on the server)

```sh
curl -fsSL https://raw.githubusercontent.com/nitinjanath/InternshipRadar/main/deploy/setup.sh -o setup.sh
bash setup.sh
```

It installs Docker, opens ports 80/443 in the server's own firewall, downloads the code, writes
`deploy/.env` (a random database password, and your site address as `YOUR-IP.sslip.io`), asks for the
Brevo login, key and sender, builds and starts everything, and schedules a nightly database backup.
The first build takes about 10 minutes on the free server. Then open `https://YOUR-IP-WITH-DASHES.sslip.io`.

[sslip.io](https://sslip.io) turns an IP into a free hostname (no signup), which Let's Encrypt accepts, so
the site gets real HTTPS. With a domain of your own, point it at the IP and set `SITE_ADDRESS` in
`~/InternshipRadar/deploy/.env`, then run `deploy/update.sh`.

## Day to day

| Task | On the server |
|---|---|
| Update to the latest code | `bash ~/InternshipRadar/deploy/update.sh` |
| See logs | `cd ~/InternshipRadar/deploy && sudo docker compose -f docker-compose.prod.yml logs -f app` |
| Is it healthy? | open `https://YOUR-SITE/api/health` |
| Change watched companies | edit `~/InternshipRadar/config/companies.yml` (applies at the next fetch) |
| Backups | nightly at 03:30 in `~/radar-backups/` (last 7 kept); restore steps in `deploy/backup.sh` |
| Turn on embedding-v2 | in `deploy/.env` uncomment `COMPOSE_PROFILES=embeddings` and `EMBEDDING_PROVIDER=ollama`, run `update.sh`, then `sudo docker compose -f docker-compose.prod.yml exec ollama ollama pull nomic-embed-text` |
| Chrome extension | in its Options, set the address to `https://YOUR-SITE` (Chrome asks once for permission) |

## What's exposed

Only ports 80 and 443 (Caddy) and 22 (SSH). Postgres has no public port. Cookies are marked Secure, and
Caddy adds HSTS. Anyone with the link can create an account; each account sees only its own data.
