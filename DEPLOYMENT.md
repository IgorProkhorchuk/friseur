# Deployment Guide

## CI/CD and Environments
- **Testing**: `infra/docker/testing/docker-compose.yml` spins up Postgres + the app (expects an image tag `friseur:test`). Ansible playbooks in `infra/ansible-playbooks/start-testing.yml` and `stop-testing.yml` start/stop the stack on host group `cutbyme`.
- **Production-like**: `infra/docker/main/docker-compose.yml` is the reference for a two-service stack (Postgres + app). Build or supply an image before running (see [Setup guide](SETUP.md)).
- **Current GitHub Actions pipeline**: pushes to `main` and `testing` run `mvn clean verify`, then run booking integration tests against an isolated PostgreSQL 16 service with Flyway enabled. The JAR, `.env`, Compose file and Dockerfile are uploaded over SSH.
- **Production** (`main`): create a PostgreSQL backup, rebuild/start Compose, then independently compare the running `/app/app.jar` SHA-256 with the CI artifact. Docker exec commands in the SSH script must use `</dev/null` so they cannot consume the rest of the script.
- **Testing**: artifact upload is automatic; starting the stack remains a manual action via Compose/Ansible. The workflow intentionally restarts only production.

## Required secrets / config
- `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`
- `REMEMBER_ME_KEY` (long random secret used to sign remember-me cookies).
- `SESSION_SECURE_COOKIE=true` and `REMEMBER_ME_SECURE_COOKIE=true` in HTTPS environments.
- `SERVER_PORT` (exposed as 8080 in Dockerfile; map as needed).
- Optional: `LOGGING_FILE_NAME` if the default `/var/log/friseur/application.log` is not writable; ensure the host mount path exists (`/var/log/friseur-*` in compose files).
- If using a registry: credentials for `docker login <registry>`.

## Promoting changes to production
1. Validate changes on `devel`/`testing` and merge to `main`.
2. GitHub Actions tests, uploads, backs up PostgreSQL and rebuilds production from the uploaded JAR.
3. Check both the deployment result and the `Verify deployed JAR` step. A successful upload alone does not update a running container.
4. Flyway applies migrations at startup. `V2__unique_slot_times.sql` adds unique/non-null slot times and optimistic-lock versions, and converts blank phone numbers to NULL. It preserves bookings and deliberately fails if duplicate/null slot times already exist; resolve such data before deploying rather than deleting bookings automatically.

## Apache reverse proxy (Friseur virtual hosts only)
- Compose binds Friseur ports to loopback (`127.0.0.1:8080` and `127.0.0.1:8081`) and enables `SERVER_FORWARD_HEADERS_STRATEGY=native`. Direct JAR runs default to ignoring proxy headers.
- Install `infra/apache/friseur-proxy-headers.conf` as `/etc/httpd/friseur-proxy-headers.conf` (outside `conf.d`). Include it **inside only** the `*:443` virtual hosts for `cut-by-me.de` and `testingpage.cut-by-me.de`:
  ```apache
  Include /etc/httpd/friseur-proxy-headers.conf
  ```
- Ensure `headers_module` is loaded. The include overwrites HTTPS scheme/port headers at the trusted proxy, so Spring keeps login redirects on HTTPS.
- Back up those two virtual-host files, inspect the diff and run `sudo httpd -t` and `sudo httpd -S` before any graceful reload. Keep the global Apache settings and other virtual hosts unchanged. Afterward compare responses from the other hosted applications with the pre-change baseline.
- Check that an anonymous request to `https://cut-by-me.de/user/appointments/dashboard` redirects to an **HTTPS** login URL. Staging may intentionally return 503 while its container is stopped.

## Manual server update (containerized)
1. SSH to the host.
2. Stop current stack (optional for zero-downtime, update in-place with `up -d --build`):
   ```bash
   docker compose -f infra/docker/main/docker-compose.yml down
   ```
3. Build/pull the new image (example):
   ```bash
   docker build -t friseur:prod -f infra/docker/app/Dockerfile .
   # or docker pull <registry>/friseur:<tag>
   ```
4. Start stack with env file in place:
   ```bash
   docker compose -f infra/docker/main/docker-compose.yml \
     --env-file infra/docker/main/.env up -d
   ```
5. Verify: `curl -f http://localhost:8080/actuator/health` and hit the UI.

## Manual server update (jar only)
1. Copy `target/friseur-0.9.jar` to the server.
2. Export env vars (DB, remember-me key, port).
3. Run:
   ```bash
   java -jar -XX:MaxRAMPercentage=75.0 friseur-0.9.jar
   ```
4. Use a process manager (systemd/supervisor) for restarts and log rotation.

## Rollback steps
- **Containers**: `docker compose -f infra/docker/main/docker-compose.yml down` then `docker compose ... up -d` with the previous image tag (keep older tags in the registry). If volumes are intact, data persists.
- **Jar**: restart with the prior jar build; no DB rollback is performed automatically—restore from backup if a migration broke compatibility.

## Monitoring endpoints
- `/actuator/health` (with probes), `/actuator/info`
- `/actuator/metrics` and `/actuator/prometheus` for scraping
- `/actuator/health/liveness` and `/actuator/health/readiness` (enabled via probes)
- Logs: mounted to `/var/log/friseur/` in Docker; ensure host path is writable and rotated.
