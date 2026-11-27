# hotelbook-admin

The licence console for the K-Stay backend. React 19 + Vite, no router, no
state library — it is one screen over three endpoints.

## Run it

```powershell
npm install
npm run dev
```

Then open http://localhost:5174/admin/ with the backend running on 8080. Vite
proxies `/api` to it, so the browser only ever sees one origin.

## Deploy it

```powershell
npm run build
```

`dist/` is static. Serve it from the **same origin as the API**, under `/admin/`:

```nginx
location /admin/ {
    alias /var/www/hotelbook-admin/dist/;
    try_files $uri $uri/ /admin/index.html;
}

location /api/ {
    proxy_pass http://host.docker.internal:8080/api/;
    # … the headers and client_max_body_size from backend/README.md
}
```

Same origin is a deliberate constraint, not laziness. The console holds the
admin key, which can suspend or re-enable every hotel. Keeping it same-origin
means the key is never sent cross-origin, the backend needs no CORS rules at
all, and there is no preflight surface. Serving this from a different host
would mean opening CORS on the one endpoint that must not be widely reachable.

The `base: '/admin/'` in `vite.config.js` must match the nginx location, or the
built asset URLs will 404.

## About the key

- Typed on entry, held in `sessionStorage`, gone when the tab closes.
  `localStorage` would leave it on the machine indefinitely.
- It is never written to a file and never leaves the origin it was typed into.
- A rejected key and a server with no key configured **both** answer 401 — the
  backend does not distinguish, so neither can this console. If sign-in keeps
  failing, check the service log says `ADMIN_API_KEY: set`.

## What it deliberately does not do

- **No delete.** The API has no endpoint for it; `DISABLED` is what removing a
  licence means. The provisioning form says so, because a typo in a licence id
  is permanent.
- **No polling of the licence endpoint.** Every call to `/v1/license` is
  recorded against the hotel, so a console that polled it would pollute the
  audit trail it exists to show.

## The last-seen column

`GET /v1/admin/hotels` returns `lastSeenAt` and `deviceCount`, joined from
`license_check`. The console colours it: black within a day, amber past one,
red past two, and red **never** for a hotel no phone has ever checked in for.

This is the column that tells you whether a licence is doing anything.
`Changed` only records when *you* last set it — a hotel whose phones cannot
reach the server shows `active` forever and keeps working on its cached
answer. "Never" means the licence has never taken effect at all.
