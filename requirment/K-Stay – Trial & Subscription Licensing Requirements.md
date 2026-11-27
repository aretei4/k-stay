# K-Stay – Trial & Subscription Licensing Requirements

Nov 27, 2026 · @Subash

## Summary and business rules

Every new hotel gets K-Stay free for 2 months. After that the app turns read-only until the admin grants paid months from a React admin page. This replaces the v1 no-op license hook (requirements doc NFR-13) with a real license server on direco.in.

| # | Rule |
| --- | --- |
| BR-1 | The trial is **60 days** from the hotel's first registration with the server. The length is a server setting, not hard-coded in the app |
| BR-2 | During the trial and paid period the app works fully (**Active**) |
| BR-3 | When both the trial and paid period have ended, the app turns **Read-only**: view bookings, search, reports, backup and export all work; add, edit, check-in and check-out are blocked |
| BR-4 | The admin grants access in **whole months** (1, 3, 6, 12 or any number). New end date = the later of today and the current end date, plus N months |
| BR-5 | The admin can also force **Read-only** or **Disabled** at any time, and undo it |
| BR-6 | The license is **per hotel**. Each hotel can have up to \[N\] registered devices (owner to decide; default 2) |
| BR-7 | Data is never deleted or locked away because of license status. Backup and export always work, even when Disabled |
| BR-8 | The app warns staff 7 days before the trial or paid period ends. It shows no price, payment link or renew contact; the admin contacts the owner outside the app (Admin React page › Expiring soon) |
| BR-9 | Payment is collected outside the app in v1 (UPI or bank transfer). The admin records the payment reference when granting months |

**Status is worked out on the server** from these fields, in this order:

1. `disabled = true` → **DISABLED**
2. `forced_read_only = true` → **READ\_ONLY**
3. today < `trial_ends_at` → **TRIAL**
4. today < `paid_until` → **ACTIVE**
5. otherwise → **READ\_ONLY**

The app gets back the status plus the dates, so it can expire on its own when offline (see Android app behaviour).

## License lifecycle

A hotel moves between four states. Only the admin page grants paid months or disables a hotel; trial and paid periods end on their own dates.

&#91;embedded content: License lifecycle · 4 states\]

Granting months always works from Trial, Active or Read-only. The admin can also force Read-only at any time, which behaves like Read-only above until removed.

## Android app behaviour

The app needs the internet once, at setup, to start the trial. After that it keeps working offline and expires on its own date, even without reaching the server.

**Registration (end of the setup wizard)**

1. After the Owner, Hotel and Rooms steps, the app sends the hotel name, city, owner name, owner mobile and the device ID to `POST /api/license/register`.
2. The server creates the hotel (or links a new device to an existing hotel with the same owner mobile) and returns the signed license.
3. If the phone is offline, the app shows "Connect to the internet once to start your free trial" with a **Retry** button. Setup data entered so far is kept.
4. Reinstalling or moving to a new phone with the same owner mobile does **not** restart the trial; the server finds the existing hotel.

**Saved license on the phone**

| Field | Use |
| --- | --- |
| `status`, `trialEndsAt`, `paidUntil`, `message` | Decide what the app allows |
| `serverTime` | The server's clock at the last check, used to detect a phone clock set backwards |
| `signature` | Ed25519 signature from the server; the app checks it with a public key built into the APK |
| `lastSuccessAt`, `lastAttemptAt` | Sync status shown on the License screen |
| `maxSeenTime` | The latest time the app has ever seen (phone or server), stored to defeat clock rollback |

**Checking and expiring**

- The app checks the server when it opens and every 12 hours in the background, only when online. A failed check keeps the saved license.
- The app works out its own effective date as the later of the phone clock and `maxSeenTime`. If that date passes `trialEndsAt` and `paidUntil`, the app switches to Read-only by itself, with no server needed.
- Setting the phone clock backwards doesn't help, because `maxSeenTime` never goes down.
- When the admin grants months, the hotel sees it at the next online check. Staff can also tap **Refresh license** on the License screen.

**What staff see**

| State | Banner on Dashboard | Blocked actions |
| --- | --- | --- |
| Trial, more than 7 days left | Small grey chip "Free trial · 23 days left" | None |
| Trial or paid, 7 days or less left | Amber banner "Your plan ends on 22 Jan" | None |
| Active (paid) | None (end date on the License screen) | None |
| Read-only | Red banner "Read-only: plan ended on 22 Jan**" with a Refresh button** | Add / edit booking, check-in, check-out, room and settings changes |
| Disabled | Full-screen "App access is paused" (existing design) | Everything except backup and export |

In Read-only, blocked buttons stay visible but greyed out. Tapping one explains why ("This hotel's plan has ended, so the app is read-only"), so staff understand rather than think the app is broken.

**New License screen (More › License)**

- Plan: Free trial / Paid / Read-only / Disabled
- Valid until: date, and days left
- Hotel ID and device ID (for support calls), with a copy button
- Last checked: "Today, 4:12 PM"
- Button**: Refresh license. No price, payment or renew link anywhere in the app**

**Code changes**

- Replace `NoOpLicenseChecker` with `RemoteLicenseChecker` in the Hilt module.
- `LicenseRepository` exposes `StateFlow<LicenseState>`; ViewModels read `canEdit` from it instead of checking status themselves.
- `LicenseWorker` (WorkManager, every 12 h, network required) refreshes the license.

## Server API (Spring Boot)

A small `kstay-license` service on your existing AWS setup behind nginx, at `https://direco.in/kstay/api/`. App endpoints are called by phones; admin endpoints only by the React admin page.

**App endpoints**

| Method & path | Request | Response |
| --- | --- | --- |
| `POST /api/license/register` | deviceId, hotelName, city, ownerName, ownerMobile, appVersion | Signed license (below) |
| `GET /api/license/status?deviceId=&hotelId=` | — | Signed license |

Signed license response:

```json
{
  "hotelId": "H-000123",
  "status": "TRIAL",
  "trialEndsAt": "2027-01-26",
  "paidUntil": null,
  "serverTime": "2026-11-27T11:45:00Z",
  "message": null,
  "maxDevices": 2,
  "signature": "base64-ed25519-signature-of-the-fields-above"
}
```

- Rate limit: 30 requests per device per hour.
- An unknown device returns 404. The app keeps its saved license; errors and timeouts never change status on the phone.
- A device beyond the hotel's device limit returns 409 with a message for staff.

**Admin endpoints** (JWT login, role ADMIN)

| Method & path | Purpose |
| --- | --- |
| `POST /api/admin/auth/login` | Admin login; returns a short-lived token |
| `GET /api/admin/hotels?status=&q=&expiringInDays=&page=` | List and search hotels |
| `GET /api/admin/hotels/{id}` | Hotel detail: owner, devices, dates, status |
| `POST /api/admin/hotels/{id}/grant` | Body: `months` (1–24), `paymentRef`, `amount`, `note`. Extends `paid_until` by the rule in BR-4 |
| `POST /api/admin/hotels/{id}/read-only` | Body: `on` true/false, `reason` |
| `POST /api/admin/hotels/{id}/disable` | Body: `on` true/false, `reason`, `message` shown on the phone |
| `POST /api/admin/hotels/{id}/trial` | Body: `extraDays`. Extends the trial, for example for a demo |
| `DELETE /api/admin/hotels/{id}/devices/{deviceId}` | Remove a lost phone so a new one can register |
| `GET /api/admin/hotels/{id}/events` | Full history of grants, changes and registrations |
| `GET /api/admin/dashboard` | Counts: in trial, active, read-only, disabled, expiring in 7 days |

**Grant months, worked out on the server**

```java
// paid months start after whatever access the hotel already has
LocalDate base = latest(today, hotel.trialEndsAt, hotel.paidUntil);
hotel.paidUntil = base.plusMonths(months);   // e.g. trial ends 26 Jan + 3 months = 26 Apr
events.add(GRANT, months, paymentRef, amount, adminId);
```

So a hotel that pays during its trial keeps the remaining free days, and a hotel that renews early keeps its remaining paid days. A hotel that renews after going read-only starts its months from today.

## Database tables (PostgreSQL)

Four tables on the license server. Dates are stored in UTC; the admin page shows them in IST.

```sql
CREATE TABLE ks_hotel (
  id                BIGSERIAL PRIMARY KEY,
  hotel_code        TEXT UNIQUE NOT NULL,          -- H-000123, shown to staff
  hotel_name        TEXT NOT NULL,
  city              TEXT,
  owner_name        TEXT NOT NULL,
  owner_mobile      TEXT NOT NULL UNIQUE,          -- finds the hotel on reinstall
  trial_ends_at     DATE NOT NULL,
  paid_until        DATE,
  forced_read_only  BOOLEAN NOT NULL DEFAULT FALSE,
  disabled          BOOLEAN NOT NULL DEFAULT FALSE,
  disabled_message  TEXT,
  max_devices       INT NOT NULL DEFAULT 2,
  notes             TEXT,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ks_device (
  id            BIGSERIAL PRIMARY KEY,
  hotel_id      BIGINT NOT NULL REFERENCES ks_hotel(id),
  device_id     UUID NOT NULL UNIQUE,
  app_version   TEXT,
  first_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  last_seen_at  TIMESTAMPTZ,
  removed_at    TIMESTAMPTZ
);

CREATE TABLE ks_license_event (                  -- audit trail, never updated or deleted
  id          BIGSERIAL PRIMARY KEY,
  hotel_id    BIGINT NOT NULL REFERENCES ks_hotel(id),
  event_type  TEXT NOT NULL,   -- REGISTER, GRANT, TRIAL_EXTEND, READ_ONLY_ON/OFF, DISABLE_ON/OFF, DEVICE_REMOVE
  months      INT,
  amount_inr  NUMERIC(10,2),
  payment_ref TEXT,
  old_value   TEXT,
  new_value   TEXT,
  note        TEXT,
  admin_id    BIGINT REFERENCES ks_admin(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ks_admin (
  id             BIGSERIAL PRIMARY KEY,
  email          TEXT UNIQUE NOT NULL,
  password_hash  TEXT NOT NULL,                  -- bcrypt / argon2
  totp_secret    TEXT,                           -- two-step login
  active         BOOLEAN NOT NULL DEFAULT TRUE,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ON ks_hotel (paid_until);
CREATE INDEX ON ks_hotel (trial_ends_at);
CREATE INDEX ON ks_license_event (hotel_id, created_at DESC);
```

Create `ks_admin` before `ks_license_event` in the migration (Flyway), because the event table references it.

## Admin React page

A private web page at `https://direco.in/kstay/admin`, built with React + TypeScript, served by the same nginx. Only admins can log in. Its main job is the **Grant months** action.

**1. Login**

- Email, password, then a 6-digit code from an authenticator app.
- Session ends after 30 minutes idle.

**2. Dashboard**

- Count cards: In trial · Active (paid) · Expiring in 7 days · Read-only · Disabled. Clicking a card filters the hotel list.
- "Expiring soon" list: hotels whose trial or paid period ends in the next 7 days, with a **WhatsApp** button that opens a renewal message to the owner.

**3. Hotel list**

| Column | Notes |
| --- | --- |
| Hotel | Name, hotel code, city |
| Owner | Name, mobile (click to call or WhatsApp) |
| Status | Coloured chip: Trial / Active / Read-only / Disabled |
| Valid until | Trial end or paid-until date, with days left |
| Devices | Count, e.g. 1 / 2 |
| Last seen | Most recent check-in from any device |
| Actions | **Grant months**, open detail |

Search by hotel name, code, owner name or mobile. Filters: status, city, expiring within N days. Sort by valid-until (default, soonest first).

**4. Grant months dialog**

- Months: quick buttons **1 · 3 · 6 · 12**, or type any number from 1 to 24.
- Amount (₹) and payment reference (UPI ID / transaction number), both required.
- Note (optional).
- Live preview before saving: "Valid until 26 Jan 2027 → **26 Apr 2027**".
- **Confirm** saves it and adds a GRANT event. A success message shows the new date and a button to send the owner a WhatsApp confirmation.

**5. Hotel detail**

- Header: hotel name, code, status chip, valid-until date.
- Owner and hotel details (editable: name, city, owner name; owner mobile with confirmation).
- Devices: device ID, app version, first and last seen, **Remove** button.
- License controls:
  - **Grant months** (dialog above)
  - **Extend trial** by N days
  - **Set read-only now** / **Remove read-only**, with a reason
  - **Disable** / **Enable**, with a reason and the message shown on the phone
  - **Max devices** (1–5)
- History: every event with date, admin, months, amount, payment reference and note. Export as CSV.

**6. Payments report**

- Grants per month: count and total amount, filterable by date range. Export as CSV for accounts.

**Tech notes**

- React 18 + TypeScript, React Router, TanStack Query for API calls, a simple component library (e.g. MUI or shadcn/ui).
- Every action that changes a license asks for confirmation, and the server re-checks the admin token on each call.
- Dates shown in IST, formatted as 26 Jan 2027.

## Security, privacy and Play Store changes

This feature sends hotel and owner details to your server for the first time, so the privacy policy and the Play Data safety form must change before release.

**Security**

- HTTPS only; the app pins nothing but rejects plain HTTP.
- License responses are signed with an Ed25519 private key kept only on the server. The public key is built into the app, so a fake server can't unlock or lock hotels.
- Admin login: hashed passwords (bcrypt or Argon2), authenticator-app code, 30-minute idle timeout, login attempt limit.
- Admin API is reachable only through `/kstay/api/admin/` and can be further restricted by IP in nginx.
- Every license change is written to `ks_license_event` and never edited or deleted.
- No guest data is ever sent to the server: only hotel name, city, owner name, owner mobile, device ID and app version.

**Privacy policy updates** (kstay-privacy-policy.html)

- Replace "We, the developer, do not receive any information" with a section listing exactly what the license server receives: hotel name, city, owner name and mobile, device ID, app version, and the times the app checked its license.
- Purpose: managing the free trial and subscription, and contacting the owner about renewal.
- Retention: kept while the hotel uses K-Stay and for \[N\] years after, for accounting.
- State clearly that guest details, bookings and ID proofs stay on the phone and in the owner's Google Drive.

**Play Console updates**

- **Data safety:** declare that the app collects *Name* and *Phone number* (owner) and *Device or other IDs*, for *App functionality* and *Account management*, encrypted in transit, not shared with third parties.
- **App access:** reviewers must be able to test. Either keep test accounts in long trial, or give reviewers a demo hotel code that the server always treats as Active.
- **Payments policy:** Google Play lists business productivity software among purchases that must use Google Play's billing system, and apps may not lead users inside the app to another way to pay. Outside the app (email, WhatsApp messages you send, sales visits) you are free to offer subscriptions and prices ([Play Payments policy FAQ](https://support.google.com/googleplay/android-developer/answer/10281818)). In India, Google also allows an alternative billing system alongside Play's, through its alternative billing APIs ([Play Help](https://support.google.com/googleplay/android-developer/answer/13306652)). Decision (27 Nov 2026): option (a). The two options were: (a) keep the app free of any renew, price or payment wording, showing only a neutral "Plan ended — read-only" message and the hotel ID, and handle renewals entirely outside the app; or (b) add Google Play Billing subscriptions, optionally with India alternative billing. **So the app shows plan status and the hotel ID only; renewals are arranged entirely outside the app**.

## Acceptance criteria and open questions

**Acceptance criteria**

- [ ] A new hotel registers once online and gets a 60-day trial; the Dashboard shows days left
- [x] Reinstalling with the same owner mobile keeps the original trial end date
- [ ] With the phone offline, the app turns read-only on its own when the trial or paid period ends
- [ ] Setting the phone clock backwards does not bring back full access
- [x] In read-only, viewing, search, reports, backup and export work; add, edit, check-in and check-out are blocked with a clear message
- [x] Granting 3 months on the admin page moves "valid until" correctly (from the later of today, trial end and paid-until) and the phone becomes Active at its next online check or **Refresh license**
- [ ] Read-only and Disable from the admin page reach the phone within 12 hours online, and can be undone
- [x] Server down or timing out never changes status on the phone
- [ ] Every admin action appears in the hotel's history with admin, date, months, amount and payment reference
- [ ] Privacy policy, Data safety form and the Play payments choice are updated before release

**Open questions**

- [ ] Play payments: decided, option (a) — renewals only outside the app
- [ ] Price per month, and any discount for 6 or 12 months?
- [ ] Devices per hotel: is 2 the right default?
- [ ] Existing hotels already using K-Stay before this release: give them a fresh 60-day trial, or a fixed end date?
- [x] Should the trial need internet at setup, or allow a short offline grace (for example 7 days) before registration?
- [x] How long to keep hotel records after a hotel stops using K-Stay?
- [ ] Send automatic renewal reminders (WhatsApp or SMS from the server) 7 days before expiry, or only from the admin page?
