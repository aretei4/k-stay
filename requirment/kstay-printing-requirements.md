# K-Stay – Bill Printing Requirements

| | |
| --- | --- |
| **App** | K-Stay – Hotel Booking Manager (`com.khaga.mobile.kstay`) |
| **Feature** | Print guest bills on Bluetooth and Wi-Fi printers |
| **Version** | Draft 1.0 · 25 Nov 2026 |
| **Owner** | Subash Rout |
| **Related** | Requirements doc FR-9 (Check-out), FR-15 (Bill printing) |

---

## 1. Goal

Front-desk staff can hand the guest a printed bill at check-out, without internet, using whichever printer the hotel already has:

- a small **Bluetooth thermal receipt printer** (58 mm or 80 mm)
- a **Wi-Fi / LAN thermal receipt printer**
- a **normal Wi-Fi printer** (inkjet or laser, A4 / A5)

Sharing the bill as a PDF (WhatsApp, email) stays available alongside printing.

## 2. Scope

**In scope**
- Printing the final bill at check-out, and reprinting from any past booking
- Printing an advance receipt when a payment is recorded
- Printer setup, test print, default printer
- Receipt layout (58 / 80 mm) and A4 / A5 PDF layout

**Out of scope (v1)**
- USB / OTG printers
- Cloud printing, or printing from a remote location
- Printing reports, registers or the room calendar
- Cash drawer, barcode or QR-code payment printing (can be added later)

## 3. User stories

| ID | As a… | I want to… | So that… |
| --- | --- | --- | --- |
| US-1 | Front-desk staff | tap **Print** at check-out | the guest gets a paper bill straight away |
| US-2 | Front-desk staff | reprint a bill from a past booking | a guest who lost it can get a copy |
| US-3 | Owner | set up the hotel's printer once | staff don't have to choose a printer each time |
| US-4 | Owner | run a test print | I know the printer works before guests arrive |
| US-5 | Front-desk staff | see a clear message when printing fails | I can fix it (turn printer on, reconnect) and retry |
| US-6 | Owner | choose what appears on the bill (logo, GSTIN, footer) | the bill matches my hotel's style and tax needs |

## 4. Functional requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| PR-1 | Check-out screen shows **Print** and **Share** buttons. **Print** uses the default printer; long-press or menu opens the printer chooser | Must |
| PR-2 | Booking detail screen has **Print bill** (after check-out) and **Print receipt** (for advance payments) | Must |
| PR-3 | Support Bluetooth Classic thermal printers using ESC/POS over SPP | Must |
| PR-4 | Support Wi-Fi / LAN thermal printers using ESC/POS over raw TCP (default port 9100) | Must |
| PR-5 | Support normal printers through the Android Print Framework (`PrintManager`) using the bill PDF | Must |
| PR-6 | Printer settings screen (More › Printer): printer type, device / IP / port, paper width, copies, logo on/off, GSTIN on/off, footer text, ₹ or "Rs." | Must |
| PR-7 | **Test print** button prints a sample receipt with hotel name, date and printer details | Must |
| PR-8 | Every print is logged on the booking (time, printer, copies, user) | Should |
| PR-9 | Any print after the first is marked **DUPLICATE** | Should |
| PR-10 | Number of copies 1–3 (for example guest copy + office copy) | Should |
| PR-11 | Print the hotel logo as a raster image on receipt printers | Could |
| PR-12 | Remember the last used printer per phone | Should |
| PR-13 | Printing never blocks check-out: a booking can be checked out even if printing fails | Must |

## 5. Printer types and connection

| Type | Connection | Setup needed | Permission |
| --- | --- | --- | --- |
| Bluetooth thermal (58 / 80 mm) | Bluetooth Classic, SPP UUID `00001101-0000-1000-8000-00805F9B34FB` | Pair the printer in Android Bluetooth settings, then pick it in K-Stay | `BLUETOOTH_CONNECT` (Android 12+), asked when Bluetooth is first chosen |
| Wi-Fi / LAN thermal | TCP socket to `IP:9100` | Printer and phone on the same Wi-Fi; enter IP (and port if not 9100) | `INTERNET` (already present) |
| Normal Wi-Fi printer | Android Print Framework | A print service on the phone (built-in Default Print Service, Mopria, or the maker's plugin) | None extra |

Notes:
- Listing **paired** devices needs only `BLUETOOTH_CONNECT`. The app does **not** scan for new devices, so it needs no `BLUETOOTH_SCAN` and no location permission.
- For Android 11 and lower, declare `BLUETOOTH` and `BLUETOOTH_ADMIN` with `android:maxSdkVersion="30"`.
- Suggest a fixed IP (DHCP reservation in the router) for Wi-Fi receipt printers, so the address doesn't change.

```xml
<!-- AndroidManifest.xml -->
<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" android:maxSdkVersion="30" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.INTERNET" />
<uses-feature android:name="android.hardware.bluetooth" android:required="false" />
```

## 6. Bill content

| Section | Fields | Notes |
| --- | --- | --- |
| Header | Hotel logo (optional), hotel name, address, phone, GSTIN (optional) | From hotel profile |
| Bill info | Bill no., bill date and time, "DUPLICATE" when reprinted | Bill no. format `KS-YYMM-0001`, unique per hotel |
| Guest | Guest name, mobile, booking source and OTA ref (if any) | Mobile can be masked: `98XXXXXX21` |
| Stay | Room no(s)., check-in date and time, check-out date and time, nights, guests | |
| Charges | Room: nights × rate per room; food, laundry, extra bed, other | One line each, amount right-aligned |
| Totals | Subtotal, discount, tax lines (when GST invoice is on), **Total** | Tax rates come from settings, not hard-coded |
| Payments | Each payment: date, mode (Cash / UPI / Card / OTA prepaid), amount; **Balance** | Balance 0 → "PAID" |
| Footer | Footer text, "Thank you, visit again" default | Owner-editable |

### 6.1 Sample 58 mm receipt (32 characters per line)

```
       SEA VIEW RESIDENCY
   Station Road, Bhubaneswar
      Ph: +91 9XXXXXXXXX
     GSTIN: 21XXXXXXXXXXXXX
--------------------------------
Bill: KS-2611-0042   25-11-2026
Time: 11:05 AM
--------------------------------
Guest : Anil Das
Mobile: 98XXXXXX21
Room  : 102 (Standard)
In    : 20-11-2026 12:00 PM
Out   : 22-11-2026 11:05 AM
Nights: 2       Guests: 2
--------------------------------
Room 2 x 1,500          3,000.00
Food                      600.00
Laundry                   200.00
Discount                 -200.00
--------------------------------
TOTAL               Rs. 3,600.00
Paid (UPI) 20-11        1,800.00
Paid (UPI) 22-11        1,800.00
BALANCE                     0.00
             PAID
--------------------------------
     Thank you, visit again
```

80 mm printers use the same layout at 48 characters per line, with a wider item column.

### 6.2 A4 / A5 PDF bill

- Same content as the receipt, laid out as an invoice table.
- Generated with Android `PdfDocument` (or a small layout-to-PDF helper), saved in app-private storage.
- The same PDF is used for **Share** and for normal printers via `PrintManager`.

## 7. Printer settings screen (More › Printer)

| Setting | Values | Default |
| --- | --- | --- |
| Printer type | Bluetooth receipt · Wi-Fi receipt · Normal printer (Android) | Normal printer |
| Bluetooth device | List of paired devices | — |
| IP address / port | e.g. `192.168.1.50` / `9100` | port 9100 |
| Paper width | 58 mm (32 chars) · 80 mm (48 chars) | 58 mm |
| PDF paper size | A4 · A5 | A5 |
| Copies | 1 – 3 | 1 |
| Print logo | On / Off | Off |
| Print GSTIN | On / Off | On if GSTIN is set |
| Currency symbol | ₹ · Rs. | Rs. (safe on most thermal printers) |
| Code page | Printer default · PC437 · PC858 · custom number | Printer default |
| Footer text | Free text, max 2 lines | "Thank you, visit again" |
| Cut paper after print | On / Off (if the printer has a cutter) | On |
| **Test print** | Button | — |

## 8. Technical design

### 8.1 Components

```
ui/checkout/CheckOutFragment ── PrintViewModel ── PrintBillUseCase
                                                     │
                                  BillRenderer ──────┤ (BillData → receipt text / PDF)
                                                     │
                          PrinterRepository ── BillPrinter (interface)
                                                 ├─ BluetoothEscPosPrinter
                                                 ├─ NetworkEscPosPrinter
                                                 └─ AndroidPdfPrinter
```

```kotlin
data class BillData(
    val hotel: HotelInfo, val billNo: String, val printedAt: Instant,
    val guest: GuestInfo, val stay: StayInfo,
    val lines: List<BillLine>, val discount: Long, val taxes: List<TaxLine>,
    val payments: List<PaymentLine>, val footer: String, val duplicate: Boolean
)  // amounts in paise

interface BillPrinter {
    suspend fun print(bill: BillData, settings: PrinterSettings): PrintResult
    suspend fun testPrint(settings: PrinterSettings): PrintResult
}

sealed interface PrintResult {
    data object Success : PrintResult
    data class Failed(val reason: PrintError) : PrintResult
}

enum class PrintError { PERMISSION_DENIED, BLUETOOTH_OFF, DEVICE_NOT_FOUND,
                        CONNECTION_TIMEOUT, PRINTER_ERROR, CANCELLED }
```

### 8.2 ESC/POS basics (thermal printers)

| Action | Bytes |
| --- | --- |
| Initialise | `1B 40` |
| Align left / centre / right | `1B 61 00` / `1B 61 01` / `1B 61 02` |
| Bold on / off | `1B 45 01` / `1B 45 00` |
| Double height + width / normal | `1D 21 11` / `1D 21 00` |
| Select code page n | `1B 74 n` |
| Feed n lines | `1B 64 n` |
| Partial cut | `1D 56 42 00` |
| Raster image (logo) | `1D 76 30 00 xL xH yL yH` + bitmap data |

- Build the receipt as text with fixed-width columns, then wrap with the commands above.
- Encode text with the printer's code page (default ASCII). Replace ₹ with "Rs." unless the user picks a code page that has it.
- Send in chunks of about 512 bytes with a short delay; some cheap Bluetooth printers drop data if sent too fast.

### 8.3 Bluetooth printing flow

1. Check `BLUETOOTH_CONNECT` permission; request it if missing, with a short explanation ("to print bills on your Bluetooth printer").
2. Check Bluetooth is on; if not, ask the user to turn it on (`ACTION_REQUEST_ENABLE`).
3. Get the saved device from `bondedDevices` by MAC address.
4. `createRfcommSocketToServiceRecord(SPP_UUID)` → `connect()` on `Dispatchers.IO`, 10 s timeout.
5. Write ESC/POS bytes, flush, wait about 300 ms, close the socket.

### 8.4 Wi-Fi receipt printing flow

1. Open `Socket()`; `connect(InetSocketAddress(ip, port), 5000)`.
2. Write ESC/POS bytes, flush, close.
3. On failure, show "Printer not reachable at 192.168.1.50 — check it is on and on the same Wi-Fi".

### 8.5 Normal printer flow

1. Generate the PDF (A4 / A5) from `BillData`.
2. `PrintManager.print("K-Stay bill KS-2611-0042", PdfPrintDocumentAdapter(file), attrs)`.
3. Android shows its print dialog; staff choose the printer and copies.

### 8.6 Data model changes

```sql
-- printer settings: stored as JSON in app_meta (key = 'printer_settings'),
-- or as rows in a small table if more printers are needed later.

CREATE TABLE bill (
  id            INTEGER PRIMARY KEY,
  booking_id    INTEGER NOT NULL REFERENCES booking(id),
  bill_no       TEXT    NOT NULL UNIQUE,      -- KS-YYMM-0001
  created_at    INTEGER NOT NULL,
  total_paise   INTEGER NOT NULL
);

CREATE TABLE print_log (
  id            INTEGER PRIMARY KEY,
  bill_id       INTEGER NOT NULL REFERENCES bill(id),
  printed_at    INTEGER NOT NULL,
  printer_type  TEXT    NOT NULL,             -- BT_ESC_POS / NET_ESC_POS / ANDROID_PDF
  printer_name  TEXT,
  copies        INTEGER NOT NULL DEFAULT 1,
  user_id       INTEGER REFERENCES user(id),
  is_duplicate  INTEGER NOT NULL DEFAULT 0
);
```

Room migration: add both tables in the next schema version; existing checked-out bookings get a bill row created on first print.

## 9. Error handling

| Situation | Message to staff | Action |
| --- | --- | --- |
| Bluetooth permission denied | "Allow Nearby devices to print on your Bluetooth printer." | Open app settings |
| Bluetooth off | "Turn on Bluetooth to print." | System enable dialog |
| No printer set up | "No printer set up yet." | Open Printer settings |
| Device not paired / not found | "Printer not found. Pair it in Bluetooth settings." | Open Bluetooth settings |
| Connection timeout | "Couldn't reach the printer. Check it's on and nearby." | Retry |
| Wi-Fi printer unreachable | "Printer not reachable at {ip}. Check it's on the same Wi-Fi." | Retry · Edit IP |
| Paper out / printer error (if reported) | "Printer reported an error. Check paper and cover." | Retry |
| Any failure | Check-out still completes | Offer **Share PDF** instead |

## 10. Non-functional requirements

| ID | Requirement |
| --- | --- |
| PN-1 | Works with no internet (Bluetooth or local Wi-Fi only) |
| PN-2 | Receipt starts printing within 3 s of tapping Print on a paired, switched-on printer |
| PN-3 | Printing runs off the main thread; the UI shows a progress state and never freezes |
| PN-4 | No bill data is sent anywhere except the chosen printer |
| PN-5 | Same bill data produces identical totals on receipt, PDF and screen (one `BillRenderer`) |
| PN-6 | Amounts stored and calculated in paise; formatted only when rendering |

## 11. Testing

**Printers to test with (buy or borrow at least one of each):**
- 58 mm Bluetooth thermal printer (common low-cost models sold for shops)
- 80 mm Wi-Fi / LAN thermal printer
- A Wi-Fi inkjet or laser printer with Mopria support

**Test cases:**

| # | Case | Expected |
| --- | --- | --- |
| T1 | Test print on each printer type | Sample receipt / page prints correctly |
| T2 | Print bill with 1 room, 2 nights, 3 extra charges, discount, 2 payments | All lines and totals match the check-out screen |
| T3 | Multi-room booking | Each room on its own line |
| T4 | Long guest / hotel names | Text wraps, nothing cut off at 32 / 48 chars |
| T5 | Reprint | "DUPLICATE" printed; print_log has 2 rows |
| T6 | Printer off | Timeout error within 10 s; Retry works after turning on |
| T7 | Bluetooth permission denied, then granted | Clear message; printing works after granting |
| T8 | Wi-Fi printer IP changed | Error with Edit IP option |
| T9 | GST invoice on / off | Tax lines and GSTIN appear only when on |
| T10 | ₹ vs Rs. setting | Correct symbol, no garbage characters |
| T11 | 2 copies | Two receipts, both logged |
| T12 | Check-out with printer failure | Booking is checked out; Share PDF offered |

## 12. Acceptance criteria

- [ ] Staff can print a correct bill at check-out on a 58 mm Bluetooth printer, an 80 mm Wi-Fi printer and a normal Wi-Fi printer
- [ ] Reprints from past bookings are marked DUPLICATE and logged
- [ ] Printer settings and Test print work for all three types
- [ ] All failures show a clear message, and check-out never gets stuck
- [ ] Only `BLUETOOTH_CONNECT` is added as a new runtime permission
- [ ] Privacy policy and Play Data safety form mention Bluetooth printing

## 13. Open questions

- [ ] Which printer models does the first hotel already own?
- [ ] Should advance receipts print automatically when a payment is saved, or only on request?
- [ ] Bill number series: one series for all bills, or reset each financial year (April)?
- [ ] Should the bill show the guest's ID number? (Recommended: no.)
