# classlink-backend

REST API for **ClassLink**, a multi-tenant management system for Sri Lankan tuition institutes.
Each institute gets its own subdomain (`royal.class.asell.me`), and its data is kept separate
in a shared MySQL database using Hibernate's `@TenantId`.

- Frontend: [classlink-frontend](https://github.com/Ratchet3064/classlink-frontend)
- Live: https://class.asell.me

## Tech

Spring Boot 3.5 · Java 17 · Spring Security · Spring Data JPA (Hibernate 6) · Flyway · MySQL 8 ·
JUnit 5 + Testcontainers · Docker · GitHub Actions · GHCR

## Run locally

Requirements: JDK 17, Docker Desktop.

```bash
cp .env.example .env            # then set the passwords
docker compose --env-file .env -f infra/docker-compose.yml up -d mysql
./mvnw spring-boot:run
curl http://localhost:8080/api/health      # {"status":"UP","database":"UP"}
```

Run the frontend (`npm run dev` in classlink-frontend) and open http://localhost:5173.
Institutes will be at `http://<slug>.localhost:5173`.

## Tests

```bash
./mvnw verify
```

Integration tests start a real MySQL with Testcontainers (skipped if Docker is not running).

## Project structure

```
src/main/java/me/asell/classlink/
  ClassLinkApplication.java
  config/     SecurityConfig
  health/     HealthController  (GET /api/health)
src/main/resources/
  application.yml
  db/migration/                 Flyway migrations
infra/
  docker-compose.yml            MySQL + backend (local dev uses only MySQL)
  nginx.conf                    VPS reverse proxy + static frontend
Dockerfile                      2-stage build (JDK 17 -> JRE 17)
.github/workflows/ci-cd.yml     test -> image -> deploy
```

More packages arrive milestone by milestone; see `../docs/architecture.md`.

## Configuration

All settings come from environment variables, listed in `.env.example`. Locally they are read
from `.env` (git-ignored). On the VPS they are in `/opt/classlink/.env`.

## Deployment

Pushing to `main` runs `.github/workflows/ci-cd.yml`:

1. `./mvnw verify`
2. Build the Docker image and push `ghcr.io/ratchet3064/classlink-backend:<sha>` and `:latest`
3. Copy `infra/docker-compose.yml` to `/opt/classlink` on the VPS
4. `docker compose pull backend && docker compose up -d` (Flyway migrates on startup)
5. Wait for `https://class.asell.me/api/health` to answer

GitHub secrets: `VPS_HOST`, `VPS_USER`, `VPS_SSH_KEY` (private key of the deploy user).
Steps 2–5 only run when the repository variable `DEPLOY_ENABLED` is `true`
(Settings → Secrets and variables → Actions → Variables). Until then the deploy job is skipped,
and tests still run on every push.

### One-time VPS setup (Ubuntu)

```bash
# 1. Software
sudo apt update && sudo apt install -y nginx certbot python3-certbot-dns-cloudflare rsync
curl -fsSL https://get.docker.com | sh

# 2. Deploy user (used by GitHub Actions for both repos)
sudo adduser --disabled-password deploy
sudo usermod -aG docker deploy
sudo mkdir -p /opt/classlink /var/www/classlink
sudo chown deploy:deploy /opt/classlink /var/www/classlink
#    add the deploy public key to /home/deploy/.ssh/authorized_keys

# 3. DNS on Cloudflare (DNS only / grey cloud):
#    A  class    -> <VPS IP>
#    A  *.class  -> <VPS IP>

# 4. Wildcard certificate (Cloudflare API token with Zone:DNS:Edit on asell.me)
sudo mkdir -p /root/.secrets
echo "dns_cloudflare_api_token = <TOKEN>" | sudo tee /root/.secrets/cloudflare.ini
sudo chmod 600 /root/.secrets/cloudflare.ini
sudo certbot certonly --dns-cloudflare \
  --dns-cloudflare-credentials /root/.secrets/cloudflare.ini \
  -d class.asell.me -d '*.class.asell.me' \
  --deploy-hook "systemctl reload nginx"
#    certbot's systemd timer renews automatically: check with  sudo certbot renew --dry-run

# 5. nginx
sudo cp infra/nginx.conf /etc/nginx/sites-available/classlink
sudo ln -s /etc/nginx/sites-available/classlink /etc/nginx/sites-enabled/classlink
sudo nginx -t && sudo systemctl reload nginx

# 6. Production settings: create /opt/classlink/.env from .env.example with strong passwords
#    and APP_BASE_DOMAIN=class.asell.me
```

Why Let's Encrypt and not Cloudflare SSL: Cloudflare's free certificate covers only one level of
subdomain (`*.asell.me`), and institutes live two levels down (`royal.class.asell.me`).
