# K-Stay – Hotel Booking Manager: Android App Design

Nov 22, 2026 · @Subash

## Overview & scope

K-Stay (package com.khaga.mobile.kstay) is an offline Android app for one small hotel (up to 20 rooms). It keeps every booking in one place, whether it came direct or from an OTA such as MakeMyTrip or Agoda, and runs check-in and check-out.

- **Users:** the hotel owner and front-desk staff on one shared Android phone or tablet.
- **Booking sources:** Direct (walk-in, phone, WhatsApp), MakeMyTrip, Goibibo, Agoda, Booking.com, Airbnb, plus any custom source the owner adds.
- **How OTA bookings get in:** staff enter them by hand from the OTA extranet or email. Because the app is offline, it has no API sync with the OTAs.
- **Out of scope for v1:** channel manager or OTA API sync, online payments, multiple hotels per install, a guest-facing app.
- **Tech:** Kotlin, XML layouts, Room (SQLite), MVVM, Google Drive backup, and a hook for remote disable.

## Functional requirements

The first launch runs a one-time setup: create the owner user and the hotel profile. After that, the app always opens on the booking dashboard.

| ID | Feature | Details |
| --- | --- | --- |
| FR-1 | First-run setup | Owner name, mobile, 4–6 digit PIN; hotel name, address, GSTIN (optional), phone, check-in/out times (default 12:00/11:00) |
| FR-2 | Room setup | Add up to 20 rooms: number, type (Standard/Deluxe/Suite), base rate per night, max guests, active flag. A 21st room is blocked with a message |
| FR-3 | Login / lock | PIN unlock on app open and after 5 min idle; optional staff users with a limited role |
| FR-4 | Dashboard | Today's arrivals, departures, in-house guests, rooms free tonight, occupancy %; a 7–14 day room × date grid |
| FR-5 | Add / edit booking | Source, OTA booking ID, guest name, mobile, guests, room(s), check-in and check-out dates, rate, total, advance paid, payment mode, notes |
| FR-6 | Availability check | Overlapping bookings on the same room are blocked; only free rooms are offered for the chosen dates |
| FR-7 | Booking status | Confirmed → Checked-in → Checked-out; also Cancelled and No-show |
| FR-8 | Check-in | ID type and number, ID photo (optional, from camera), actual arrival time, extra guests |
| FR-9 | Check-out | Extra charges (food, laundry, extra bed), discount, final amount, balance collected, payment mode; printable/shareable bill (PDF) |
| FR-10 | Search & filters | By guest name, mobile, OTA booking ID, date range, source, status |
| FR-11 | Reports | Occupancy, revenue by source (Direct vs MMT vs Agoda), OTA commission estimate, pending balances; export as CSV |
| FR-12 | Source master | Edit the list of booking sources and each source's commission % |
| FR-13 | Backup & restore | Manual and scheduled backup to Google Drive; restore on a new phone |
| FR-14 | Settings | Hotel profile, rooms, users, sources, backup schedule, app lock |

## Non-functional requirements

Every feature except backup and the remote status check must work with no internet.

| ID | Area | Requirement |
| --- | --- | --- |
| NFR-1 | Offline | All CRUD, search and reports run against the local DB; the network is used only for Drive backup and the status check |
| NFR-2 | Platform | Android 8.0+ (minSdk 26), targetSdk 35; phone and 7–10" tablet layouts |
| NFR-3 | UI | XML layouts with ViewBinding, Material Components 3, RecyclerView + ListAdapter; no Compose |
| NFR-4 | Language | Kotlin, coroutines + Flow |
| NFR-5 | Database | SQLite via Room, with versioned migrations and no destructive fallback in release builds |
| NFR-6 | Architecture | MVVM: Activity/Fragment → ViewModel → Repository → DAO; Hilt for DI; Navigation Component, single Activity |
| NFR-7 | Performance | Dashboard loads in under 1 s with 5 years of data (about 10k bookings); indexes on date and room columns |
| NFR-8 | Security | PIN stored as a salted hash; optional SQLCipher encryption of the DB; ID photos kept in app-private storage |
| NFR-9 | Backup | Google Drive (appDataFolder); daily auto backup via WorkManager when online; keep the last 7 backups |
| NFR-10 | Remote control | Pluggable license/status check; locks or makes the app read-only when the status is disabled (see Remote disable hook) |
| NFR-11 | Reliability | Writes run in Room transactions; booking and payment writes are atomic |
| NFR-12 | Localisation | English first; strings in resources so Hindi or Odia can be added; INR currency format |

**NFR-13 — Future online services (interface now, implementation later).** v1 is fully offline. Every planned online call sits behind a Kotlin interface with an offline or no-op default bound in Hilt. Adding a server later means writing one new class and changing one Hilt binding. Screens, ViewModels and the Room schema stay unchanged.

| Interface | v1 default | Future online implementation |
| --- | --- | --- |
| `LicenseChecker` | `NoOpLicenseChecker` (always ACTIVE) | Spring Boot API or Firebase Remote Config for remote disable / read-only |
| `ChannelManagerClient` | `NoOpChannelManagerClient` (no sync) | Channel manager API (pull booking changes, ack, push availability), direct or through a Spring Boot relay |
| `BackupDataSource` | `DriveBackupDataSource` (Google Drive) | Own server backup on AWS |
| `NotificationSender` | `ShareIntentSender` (WhatsApp/SMS via share sheet) | Server-sent SMS or WhatsApp Business API for booking confirmations |

Rules for these interfaces:

- Calls are `suspend` functions that return a result type. They never throw to the UI, and they never block an offline workflow.
- Outgoing changes go to a local `sync_queue` table first and are sent by a WorkManager job when the network is available, with retry and backoff.
- Incoming data is matched on a stable external ID (for example source + OTA booking ID), so receiving the same change twice is harmless.
- Credentials are stored in `EncryptedSharedPreferences`, never in the APK. Base URLs and enable flags live in `app_meta` or a settings screen.
- Each online feature has an on/off flag. With the flag off, the app behaves exactly as v1.

## Architecture

The app follows MVVM with one-way data flow. Fragments send user actions to a ViewModel, which calls repositories and exposes `StateFlow` that the Fragment renders.

&#91;embedded content: MVVM layers · UI → ViewModel → Repository → data sources\]

Only the repositories know where data lives. Swapping the license backend or adding SQLCipher changes one class.

```text
com.khaga.mobile.kstay
├─ HotelApp.kt               // @HiltAndroidApp
├─ ui/
│  ├─ MainActivity.kt         // NavHost + bottom nav + license gate
│  ├─ setup/  lock/  dashboard/  booking/  checkin/  checkout/
│  ├─ calendar/  reports/  settings/  backup/  disabled/
│  └─ common/                 // adapters, BindingFragment, UiState
├─ domain/
│  ├─ model/                  // Booking, Room, Guest ... (UI models)
│  └─ usecase/                // CreateBooking, CheckIn, CheckOut, CheckAvailability
├─ data/
│  ├─ local/  (AppDatabase, entity/, dao/, migration/, Converters)
│  ├─ backup/ (DriveBackupDataSource, DbSnapshotter, BackupWorker)
│  ├─ license/(LicenseChecker, NoOpLicenseChecker, LicenseWorker)
│  └─ repository/             // BookingRepository, RoomRepository ...
└─ di/                        // DatabaseModule, RepositoryModule, LicenseModule
```

## Database schema

The schema has ten Room tables. Dates are stored as epoch-day `Long` and money as paise `Long`, so date sorting and totals stay exact.

| Table | Key columns | Notes |
| --- | --- | --- |
| `hotel` | id, name, address, phone, gstin, check\_in\_time, check\_out\_time, created\_at | Exactly one row |
| `user` | id, name, mobile, pin\_hash, pin\_salt, role (OWNER/STAFF), active | Owner created at first run |
| `room` | id, room\_no (unique), type, base\_rate, max\_guests, active, sort\_order | App enforces at most 20 rows |
| `booking_source` | id, name, commission\_pct, is\_ota, active | Seeded: Direct, MMT, Goibibo, Agoda, Booking.com, Airbnb |
| `guest` | id, name, mobile, email, id\_type, id\_number, id\_photo\_path, address | Reused across stays by mobile number |
| `booking` | id, booking\_no, source\_id, ota\_ref, guest\_id, check\_in\_date, check\_out\_date, adults, children, status, total\_amount, advance\_amount, notes, created\_by, created\_at, updated\_at | status: CONFIRMED, CHECKED\_IN, CHECKED\_OUT, CANCELLED, NO\_SHOW |
| `booking_room` | id, booking\_id, room\_id, rate\_per\_night, check\_in\_date, check\_out\_date | One booking can hold several rooms; the overlap check runs on this table |
| `charge` | id, booking\_id, type (ROOM/FOOD/LAUNDRY/EXTRA\_BED/OTHER/DISCOUNT), amount, note, created\_at | Added at check-out |
| `payment` | id, booking\_id, amount, mode (CASH/UPI/CARD/OTA\_PREPAID), paid\_at, note | Advance and final settlement |
| `app_meta` | key, value | schema version, last backup time, license status cache, device id |

**Indexes:** `booking_room(room_id, check_in_date, check_out_date)`, `booking(check_in_date)`, `booking(status)`, `booking(ota_ref)`, `guest(mobile)`.

**Overlap rule.** A new stay `[in, out)` clashes when another active stay on the same room matches this query. Check-out day is free for a new arrival.

```sql
SELECT COUNT(*) FROM booking_room br
JOIN booking b ON b.id = br.booking_id
WHERE br.room_id = :roomId
  AND b.status IN ('CONFIRMED','CHECKED_IN')
  AND br.check_in_date < :out
  AND br.check_out_date > :in
  AND br.booking_id != :excludeBookingId
```

## Screens & navigation

The app uses one Activity with a bottom navigation bar (Dashboard, Bookings, Calendar, Reports, More). Setup and Lock sit outside it.

| # | Screen (Fragment) | Layout | Purpose |
| --- | --- | --- | --- |
| 1 | Splash | `fragment_splash.xml` | Checks setup done, license status, lock |
| 2 | Setup wizard (3 steps) | `fragment_setup_owner/hotel/rooms.xml` | Owner, hotel, rooms (≤20) |
| 3 | PIN lock | `fragment_lock.xml` | Unlock with PIN |
| 4 | Dashboard | `fragment_dashboard.xml` | Today cards: arrivals, departures, in-house, free rooms, occupancy; quick "+ Booking" FAB |
| 5 | Booking list | `fragment_booking_list.xml` | Tabs: Upcoming, In-house, Past, Cancelled; search + source filter chips |
| 6 | Add/Edit booking | `fragment_booking_form.xml` | Source dropdown, OTA ref, guest lookup by mobile, date range picker, free-room picker, amounts |
| 7 | Booking detail | `fragment_booking_detail.xml` | Summary, payments, charges; actions: Check-in, Check-out, Cancel, No-show, Call, WhatsApp |
| 8 | Check-in | `fragment_check_in.xml` | ID type/number, ID photo, guests, advance |
| 9 | Check-out | `fragment_check_out.xml` | Charges, discount, balance, payment mode, generate bill PDF |
| 10 | Room calendar | `fragment_calendar.xml` | Grid of 20 rooms × 14 days, colour by source; tap a free cell to book |
| 11 | Reports | `fragment_reports.xml` | Occupancy, revenue by source, pending dues; CSV export |
| 12 | More / Settings | `fragment_settings.xml` | Hotel, rooms, users, sources, backup, lock, about |
| 13 | Backup & restore | `fragment_backup.xml` | Google sign-in, Backup now, auto-backup toggle, backup list, Restore |
| 14 | App disabled | `fragment_app_disabled.xml` | Shown when remote status is disabled; contact info, Retry |

## Key flows

A booking moves Confirmed → Checked-in → Checked-out. A Confirmed booking can also end as Cancelled or No-show, and either of those frees its rooms.

**First launch**

1. Splash finds no `hotel` row and opens the Setup wizard.
2. Step 1: owner name, mobile, PIN (entered twice); the PIN is saved as a hash.
3. Step 2: hotel details and check-in/out times.
4. Step 3: add rooms (bulk add, e.g. 101–110 Standard at ₹1,500); the counter shows x/20.
5. Booking sources are seeded, and the app asks whether to connect Google Drive now or later.
6. The app opens the Dashboard, which is empty and shows a prompt to add the first booking.

**Add booking (direct or OTA)**

1. Tap + Booking, then pick a source. For an OTA source, the OTA booking ID field becomes required.
2. Pick dates; the app lists only rooms that pass the overlap rule.
3. Enter the mobile; an existing guest auto-fills.
4. Rate defaults to the room's base rate × nights and can be edited (OTA net rate). Enter the advance or mark it "OTA prepaid".
5. Save in one transaction: `guest` upsert, `booking`, `booking_room`, `payment`. A duplicate `ota_ref` for the same source is rejected.

**Check-in**

1. Open a booking from Today's arrivals, then tap Check-in.
2. Capture the ID type, number and an optional photo; update the guest count.
3. Status becomes CHECKED\_IN and the actual time is saved. An early check-in on a room still occupied is blocked.

**Check-out**

1. Tap Check-out on an in-house booking.
2. Add charges or a discount; the app shows total, paid and balance.
3. Collect the balance and pick the payment mode. Status becomes CHECKED\_OUT and the room is free.
4. Generate the bill PDF, then share it on WhatsApp or print it.

**Cancel / no-show:** keep the booking for reports and record any retained amount as a payment. The rooms are released.

## Google Drive backup & restore

Backups go to the owner's own Google Drive, in the hidden `appDataFolder`. The app needs no server, and users can't delete the files by accident.

- **Sign-in:** Google Sign-In (Credential Manager) with the `drive.appdata` scope only.
- **What is backed up:** one zip holding a Room DB snapshot and the `id_photos/` folder. The zip is AES-encrypted with a key derived from the owner PIN plus the hotel id, so a leaked file is unreadable.
- **Snapshot:** run `PRAGMA wal_checkpoint(FULL)`, then copy `hotel.db` to cache, zip it, encrypt it, and upload through the Drive REST API v3 (multipart).
- **Naming:** `hotelbk_<hotelId>_<yyyyMMdd_HHmm>_v<schemaVersion>.zip`. Keep the latest 7 and delete older ones after each upload.
- **Schedule:** a WorkManager `PeriodicWorkRequest` runs every 24 h with constraints network connected and battery not low. A manual "Backup now" is also available. The last success time is stored in `app_meta` and shown on Settings, which warns after 3 days without a backup.
- **Restore:** sign in, list backups, pick one, download, decrypt (asks for the PIN), and check the schema version. The app closes the DB, swaps the file, runs Room migrations if the backup is older, then restarts.
- **Fallback:** "Export to file" uses the system share sheet for an emergency copy, through the same zip and encryption.
- **Classes:** `BackupRepository`, `DriveBackupDataSource`, `DbSnapshotter`, `BackupWorker`, `RestoreUseCase`, `BackupViewModel`.

## Remote disable hook

v1 ships only an interface plus a local cached status, so a backend (Spring Boot or Firebase) can be plugged in later with no UI or DB changes.

```kotlin
enum class AppAccess { ACTIVE, READ_ONLY, DISABLED }

data class LicenseStatus(
    val access: AppAccess,
    val message: String?,      // shown on the disabled screen
    val validUntil: Long?,     // epoch millis, optional expiry
    val checkedAt: Long
)

interface LicenseChecker {            // swap the implementation later
    suspend fun fetchStatus(deviceId: String, hotelId: String): LicenseStatus
}

class NoOpLicenseChecker : LicenseChecker {  // v1 default: always ACTIVE
    override suspend fun fetchStatus(deviceId: String, hotelId: String) =
        LicenseStatus(AppAccess.ACTIVE, null, null, System.currentTimeMillis())
}
```

- **`LicenseRepository`** caches the last status in `app_meta` (signed with an HMAC so a root user can't simply edit it) and exposes `StateFlow<AppAccess>`.
- **When it checks:** on app start and every 12 h through WorkManager, only when online. With no network, the cached status is used.
- **Grace period:** if no successful check happens for N days (config, e.g. 30), the app can move to READ\_ONLY. In v1 this is off.
- **Enforcement:** `MainActivity` observes the status. DISABLED navigates to the App disabled screen and clears the back stack. READ\_ONLY hides add and edit actions, but backup and export stay allowed so data is never held hostage.
- **Device identity:** a random UUID made at first run and stored in `app_meta`, with the hotel id. A future server can map device → customer.
- **Future backend options:** `GET /api/license/status?deviceId=&hotelId=` on your Spring Boot/AWS stack, or Firebase Remote Config keyed by device id. Both only need a new `LicenseChecker` implementation bound in Hilt.

## Milestones & open questions

The build runs in five phases, each ending in an installable APK.

1. **Foundation:** project setup, Hilt, Room entities and DAOs, migrations, setup wizard, PIN lock.
2. **Bookings:** room and source masters, add/edit booking, overlap check, booking list, search.
3. **Front desk:** dashboard, room calendar grid, check-in with ID photo, check-out, bill PDF.
4. **Backup & reports:** Google Drive backup and restore, WorkManager schedule, reports, CSV export.
5. **Hardening:** license hook, READ\_ONLY mode, encryption, tests (DAO, overlap, migration), release build.

**Open questions**

- [x] Should staff users exist in v1, or only the owner PIN?
- [x] Is GST invoice format needed on the bill (GSTIN, HSN/SAC, tax split), or a simple receipt?
- [x] Is an hourly or day-use booking needed, or always per night?
- [x] Should one booking be allowed to hold several rooms (group booking)? The schema already supports it.
- [x] Is a tablet landscape layout required at launch?
