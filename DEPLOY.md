# Deploying on the EC2 box

Two pieces land on the same host and are reached through the nginx container
that is already there:

| Piece | Where it runs | How it is reached |
| --- | --- | --- |
| `backend/` | on the host, port 8080 | nginx proxies `/api/` to it |
| `admin/` | nowhere — it is static files | nginx serves them at `/admin/` |

They share one origin, `https://direco.co.in`, and that is the point: the admin
key never crosses an origin, so the backend needs no CORS rules at all.

## Backend

**1. Build and copy.**

```powershell
cd backend; mvn -B clean package
```

Copy to the host:

```
/home/ubuntu/hotelbook/
  hotelbook-backend-1.0.0.jar
  run.sh                      <- from backend/deploy/
  .env
  backups/
```

**2. Write `.env` beside the jar.** Start from `backend/.env.example`. For this
host:

```
DB_URL=jdbc:postgresql://localhost:5432/kstay
DB_USER=postgres
DB_PASSWORD=...
SERVER_CONTEXT_PATH=/api
ADMIN_API_KEY=...
BACKUP_STORAGE_DIR=/home/ubuntu/hotelbook/backups
BACKUP_KEEP_PER_HOTEL=7
```

`localhost:5432` because the Postgres container publishes that port on this
host — no round trip out through the internet gateway, and 5432 need not be
open to the world.

**3. Start it.**

```
chmod +x /home/ubuntu/hotelbook/run.sh
/home/ubuntu/hotelbook/run.sh
```

The script changes into its own directory before starting Java, so it can be
invoked from anywhere and still find the `.env` beside the jar. Run it in the
foreground the first time and read what it prints.

To leave it running after you log out:

```
cd /home/ubuntu/hotelbook
nohup ./run.sh > hotelbook.log 2>&1 &
echo $! > hotelbook.pid
```

The script ends in `exec java`, so the JVM replaces the shell and `$!` is the
Java process itself — not a wrapper that would leave an orphan behind.

```
kill "$(cat hotelbook.pid)"      # stop it
tail -f hotelbook.log            # watch it
```

Prefer the pid file to `pkill -f hotelbook-backend`: a pattern match will also
hit an editor or a tail that happens to mention the name. If you would rather it came back
after a reboot, `backend/deploy/hotelbook-backend.service` is a systemd unit
that does the same thing — its `WorkingDirectory` plays the role the script's
`cd` plays here.

**4. Check the output before anything else.**

```
head -30 /home/ubuntu/hotelbook/hotelbook.log
```

It now says where its settings came from. You want:

```
working directory: /home/ubuntu/hotelbook
read settings from /home/ubuntu/hotelbook/.env
  DB_URL: set
  ADMIN_API_KEY: set
```

`no .env at ...` means the unit's `WorkingDirectory` is wrong, and everything
downstream will look broken in confusing ways — every admin call answering 401
is the usual symptom.

## Admin console

**1. Build it** with `VITE_API_BASE` empty, which is the default:

```powershell
cd admin; npm ci; npm run build
```

Do **not** set `VITE_API_BASE` to `https://direco.co.in`. The browser would
then call the API cross-origin and be blocked, because the backend has no CORS
configuration. Empty keeps every request relative to whatever origin served the
page, which is the whole design.

**2. Copy `admin/dist/` to the host**, e.g. `/home/ubuntu/hotelbook-admin/dist`.

**3. Mount it into the nginx container.** It cannot see host paths otherwise —
add to the nginx service in `docker-compose.yml`, alongside the existing dist
mounts:

```yaml
- /home/ubuntu/hotelbook-admin/dist:/var/www/hotelbook-admin/dist
```

then `docker compose up -d nginx`.

**4. Serve it.** In the nginx config:

```nginx
location /admin/ {
    alias /var/www/hotelbook-admin/dist/;
    try_files $uri $uri/ /admin/index.html;
}
```

`try_files` falling back to `index.html` is what stops a refresh on a deep link
404ing. The `/admin/` here must match `VITE_BASE_PATH` in `admin/.env`, or the
built asset URLs point at the wrong place.

## The proxy block

The one already in place, plus the lines backups need:

```nginx
location /api/ {
    proxy_pass http://host.docker.internal:8080/api/;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;

    # Without this nginx caps a request body at 1 MB and every backup upload
    # fails with 413, while licence checks keep working — so the app looks
    # healthy until someone needs their data back.
    client_max_body_size 210m;
    proxy_request_buffering off;
    proxy_read_timeout 300s;
    proxy_send_timeout 300s;
}
```

That `proxy_pass` ends in `/api/`, so the prefix is forwarded rather than
stripped, which is why the service sets `SERVER_CONTEXT_PATH=/api`.

## Before calling it done

- **Close port 8080 in the security group.** It is currently reachable from the
  internet, serving the whole API unencrypted with nginx bypassed — admin keys
  and hotel keys travel in clear on that route.
- **Check the certificate chain.** It is ECDSA only, ending at ISRG Root X2,
  with no RSA fallback. Android devices older than roughly 14 may not trust
  that root, and `minSdk` is 29 — a phone that cannot complete the handshake
  keeps running on its cached licence and never tells anyone.
- **Rotate `ADMIN_API_KEY`** if it has ever been pasted into a chat, a ticket
  or a terminal someone else can read.

## Checking it works

```
curl -i https://direco.co.in/api/v1/license?hotelId=probe&deviceId=t&app=3
```

`404` with an empty body is success — the request reached the licence handler
and that hotel does not exist. Then open `https://direco.co.in/admin/` and sign
in with the admin key.
