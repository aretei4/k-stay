# Hotel Booking Manager — UI flow demo

A clickable React prototype of the *Hotel Booking Manager – UX & Flow v01* spec.
**UI only** — no backend, no database, no API. All data is demo data held in memory
(mirrored to `localStorage` so a refresh keeps your place; it re-seeds each new day).

## Run locally

```powershell
npm install
npm run dev
```

Opens on http://localhost:5173

## Build for a demo server

```powershell
npm run build
```

Everything the client needs ends up in `dist/` — plain static files.
`base` is `./` and routing uses hash URLs (`/#/home`), so `dist/` works from **any**
path on any static host with no server rewrite rules.

Preview the production build exactly as the client will see it:

```powershell
npm run preview -- --host
```

### Deploy options

| Host | Steps |
| --- | --- |
| Netlify / Vercel / Cloudflare Pages | drag-and-drop the `dist` folder, or connect the repo with build `npm run build`, publish dir `dist` |
| GitHub Pages | push `dist` to the `gh-pages` branch — hash routing needs no 404 fallback |
| nginx / Apache / IIS | copy `dist` into the web root. No rewrite rules needed |
| Any machine on the office LAN | `npm run build; npx serve dist -l 8080` then share `http://<your-ip>:8080` |

## What is in the demo

Screens follow the 14 pages of the spec:

- **Launch** — splash (setup + license check), PIN lock (demo PIN `1234`), app-disabled screen
- **Setup wizard** — owner + PIN, hotel details & sources, rooms (20-room cap enforced)
- **Dashboard** — arrivals, departures, in-house, free tonight, occupancy bar
- **Bookings** — upcoming / in-house / past / cancelled, source filter, search
- **Room calendar** — rooms × 7 days, colour-coded by source, tap a bar to open, tap `+` to book
- **More** — hotel profile, rooms, sources & commission, Google Drive backup & restore
- **Reports** — occupancy, revenue and commission by source
- **Booking lifecycle** — new booking → detail → check-in (ID proof) → check-out (charges,
  balance, payment mode) → bill PDF → WhatsApp share; cancel / no-show release the rooms
- **Flow map** — `/#/flow`, the whole navigation flow on one page, every box clickable

## Driving the demo

On a desktop screen the app renders inside a phone frame with a **demo panel** on the left:

- jump straight to any screen
- one-click "check in / check out this guest" journeys
- flip the license between **Active / Read-only / Blocked** to show the admin kill-switch
- reset the demo data

On a phone or a narrow window the panel disappears and the app goes full screen, so the
client can open the same URL on their own phone and it looks like the real app.

## Structure

```
src/
  data/seed.js        demo hotel, rooms, bookings, date & money helpers
  store.jsx           app state + derived values (occupancy, free rooms, balances)
  components/ui.jsx   app bar, bottom nav, badges, sheets, icons
  components/DemoPanel.jsx
  screens/            one file per area of the flow
  styles.css          design tokens taken from the spec mockups
```

## Notes for the build phase

Anything that needs a device or a server is stubbed with a toast: camera capture, calling,
WhatsApp share, printing, Google Drive backup/restore and PDF generation. Everything else
— validation, room availability, balances, status transitions, the 20-room cap — is live,
so the screens behave the way the real app should.
