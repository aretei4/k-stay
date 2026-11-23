# K-Stay — offline hotel booking manager (Android)

`com.khaga.mobile.kstay` — the Android app from *K-Stay – Hotel Booking Manager:
Android App Design v01*. One small hotel, up to 20 rooms, owner plus front-desk
staff on one shared phone or tablet. Everything except Google Drive backup and
the licence check works with no internet.

Kotlin · XML layouts with ViewBinding · Room · MVVM · Hilt · Navigation Component ·
single Activity · WorkManager. No Compose.

## Build and run

```powershell
.\gradlew assembleDebug
```

```powershell
.\gradlew testDebugUnitTest
```

Needs JDK 17 and Android SDK 35. `local.properties` points at the SDK and is not
checked in. The instrumented tests (`connectedDebugAndroidTest`) need a device or
emulator — the migration test opens a real on-disk database.

## What is implemented

| ID | Feature | Where |
| --- | --- | --- |
| FR-1 | First-run setup: owner, PIN, hotel profile | `ui/setup` |
| FR-2 | Rooms, bulk range add, 20-room cap | `ui/setup`, `ui/settings/RoomsFragment` |
| FR-3 | PIN unlock, 5-minute idle lock, staff users | `ui/lock`, `data/repository/AuthRepository` |
| FR-4 | Dashboard: arrivals, departures, in-house, free rooms, occupancy | `ui/dashboard` |
| FR-5 | Add / edit booking | `ui/booking/BookingFormFragment`, `domain/usecase/CreateBooking` |
| FR-6 | Availability: only free rooms offered, overlaps blocked | `domain/usecase/CheckAvailability`, `BookingDao.overlapCount` |
| FR-7 | Confirmed → Checked-in → Checked-out, Cancelled, No-show | `domain/usecase`, `ui/booking/BookingDetailFragment` |
| FR-8 | Check-in: ID type and number, front and back ID photos, arrival time, guests | `ui/checkin` |
| FR-8a | ID photos go through the ML Kit document scanner: edge detection, auto-capture, crop | `ui/checkin/CheckInFragment` |
| FR-9 | Check-out: charges, discount, balance, payment mode, bill PDF | `ui/checkout`, `util/BillPdfGenerator` |
| FR-10 | Search and filters by name, mobile, OTA ref, source, status | `ui/booking/BookingListFragment`, `BookingDao.search` |
| FR-11 | Reports: occupancy, revenue by source, commission, dues, ID proofs held, CSV | `ui/reports`, `util/CsvExporter` |
| FR-12 | Booking sources and commission % | `ui/settings/SourcesFragment` |
| FR-13 | Google Drive backup and restore, daily WorkManager job | `data/backup` |
| FR-14 | Settings hub | `ui/settings` |

The remote-disable hook (NFR-10) ships as `LicenseChecker` with
`NoOpLicenseChecker` bound in Hilt; `MainActivity` observes `LicenseRepository.access`
and sends DISABLED to the app-disabled screen, while READ_ONLY hides every add and
edit control but leaves backup and export working.

## Data

Ten Room tables, dates as epoch-day `Long`, money as paise `Long`. Schemas are
exported to `app/schemas` and checked in, and release builds have no destructive
fallback — the phone holds the only copy of a hotel's data. Schema v2 added
`guest.id_photo_back_path`; every version since v1 has a migration in
`data/local/migration/Migrations.kt` and a case in `MigrationTest`.

An ID photo is written straight into app-private storage, so it never reaches
the shared gallery. Reports lists every guest whose photos are still held and
deletes the files along with the columns, so nothing lingers on disk or in the
next backup.

Capture goes through the ML Kit document scanner
(`play-services-mlkit-document-scanner`), which finds the card's edges, waits
for a sharp frame and returns a cropped, deskewed page. It brings its own
camera UI, which is why this app still declares no `CAMERA` permission. Play
services downloads the scanner module the first time it is used, so a phone
that has never been online, or has no Play services at all, falls back to
`ACTION_IMAGE_CAPTURE` with a message saying so — the stay still gets its ID
proof (NFR-1).

The overlap rule is the half-open interval from the design doc, so the check-out
day is free for the next arrival:

```sql
WHERE br.room_id = :roomId
  AND b.status IN ('CONFIRMED','CHECKED_IN')
  AND br.check_in_date < :out
  AND br.check_out_date > :in
  AND br.booking_id != :excludeBookingId
```

## Tests

`testDebugUnitTest` runs 35 tests, Robolectric where Android APIs are involved:

- `OverlapRuleTest` — the availability rule as plain arithmetic
- `BookingDaoTest` — the same rule against real SQLite, plus free-room lookup,
  release on cancel, self-exclusion when editing, duplicate OTA ref
- `MoneyTest` / `DatesTest` — paise arithmetic and night counts
- `CreateBookingTest` — an OTA booking saves without a guest mobile, a direct one
  does not, and two number-less OTA guests stay separate people
- `IdProofsTest` — both sides of an ID are stored, only guests whose photos are
  still held are listed, and deleting takes the files too
- `PinHasherTest` — salted PBKDF2, PIN never recoverable from the hash

`MigrationTest` lives in `androidTest` because it needs a device; it upgrades a
v1 database and checks the guest's front photo survives.

## Before the first real build

- **Google Drive backup needs an OAuth client.** Create one in Google Cloud for
  `com.khaga.mobile.kstay` with the signing certificate SHA-1 and enable the Drive
  API; until then authorisation fails and Settings › Backup shows the error.
  **Export to file** produces the same encrypted zip through the share sheet and
  needs no Google account, so backup is never blocked on this.
- **Release signing** is not configured; `assembleRelease` produces an unsigned APK.
- **The document scanner module** is fetched by Play services on first use, which
  needs one internet connection and Google Play services on the device. Without
  either, check-in quietly falls back to the plain camera.
- The backup AES key is derived from the owner PIN plus the hotel id and is kept in
  `EncryptedSharedPreferences` after an unlock, so the nightly job can run without
  anyone typing a PIN. A restore always derives the key from the PIN typed at that
  moment.

## Open questions from the design doc

The doc ticks all five but does not write the answers down, so the build follows
what the rest of the doc says, and these are the readings to confirm:

1. **Staff users in v1** — yes, FR-3 and the `user.role` column. Staff can take
   bookings and run check-in and check-out; settings, rooms, users and backup are
   owner-only.
2. **GST invoice** — both. The bill prints as a simple receipt, and the GST switch
   on check-out adds the GSTIN and a 12% tax split. The rate is a constant in
   `BillPdfGenerator` and should be confirmed.
3. **Hourly or day-use booking** — not in v1. The schema stores dates as epoch days
   and the overlap rule needs `check_out > check_in`, so a same-day stay has no
   place to live yet. Adding it means an hourly variant of the rule.
4. **Group bookings** — yes, one booking can hold several rooms, as `booking_room`
   already allowed.
5. **Tablet landscape** — the layouts are responsive rather than a separate
   `layout-sw600dp` set. A dedicated tablet layout is still open.
