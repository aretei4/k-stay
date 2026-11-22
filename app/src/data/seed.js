// Demo data for the UI prototype. No backend — everything lives in memory
// (and is mirrored to localStorage so a refresh keeps the demo state).

export const SOURCES = [
  { id: 'direct', name: 'Direct', cls: 'src-direct', commission: 0 },
  { id: 'mmt', name: 'MMT', cls: 'src-mmt', commission: 18 },
  { id: 'agoda', name: 'Agoda', cls: 'src-agoda', commission: 15 },
  { id: 'booking', name: 'Booking.com', cls: 'src-booking', commission: 15 },
  { id: 'goibibo', name: 'Goibibo', cls: 'src-goibibo', commission: 16 },
  { id: 'airbnb', name: 'Airbnb', cls: 'src-airbnb', commission: 14 },
  { id: 'other', name: 'Other', cls: 'src-other', commission: 0 },
]

export const sourceById = (id) => SOURCES.find((s) => s.id === id) || SOURCES[6]

export const MAX_ROOMS = 20

/* ---------- date helpers ---------- */
export const startOfToday = () => {
  const d = new Date()
  d.setHours(0, 0, 0, 0)
  return d
}
export const addDays = (date, n) => {
  const d = new Date(date)
  d.setDate(d.getDate() + n)
  d.setHours(0, 0, 0, 0)
  return d
}
export const iso = (d) => {
  const x = new Date(d)
  return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`
}
export const parse = (s) => {
  const [y, m, d] = s.split('-').map(Number)
  return new Date(y, m - 1, d)
}
const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const DOW = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
export const dmon = (s) => { const d = parse(s); return `${d.getDate()} ${MON[d.getMonth()]}` }
export const ddow = (s) => { const d = parse(s); return `${DOW[d.getDay()]}, ${d.getDate()} ${MON[d.getMonth()]}` }
export const dayLabel = (s) => {
  const t = iso(startOfToday())
  if (s === t) return `Today · ${dmon(s)}`
  if (s === iso(addDays(startOfToday(), 1))) return `Tomorrow · ${dmon(s)}`
  if (s === iso(addDays(startOfToday(), -1))) return `Yesterday · ${dmon(s)}`
  return `${DOW[parse(s).getDay()]} · ${dmon(s)}`
}
export const nightsBetween = (a, b) => Math.max(1, Math.round((parse(b) - parse(a)) / 86400000))
export const money = (n) => '₹' + Number(n || 0).toLocaleString('en-IN')

/* ---------- rooms ---------- */
export const seedRooms = () => {
  const rooms = []
  for (let n = 101; n <= 110; n++) rooms.push({ no: String(n), type: 'Standard', rate: 1500 })
  rooms.push({ no: '201', type: 'Deluxe', rate: 2200 })
  rooms.push({ no: '202', type: 'Suite', rate: 3500 })
  return rooms
}

/* ---------- bookings ---------- */
let seq = 1000
export const nextId = () => 'BK' + ++seq

const mk = (o) => ({
  id: nextId(),
  otaRef: '',
  children: 0,
  notes: '',
  charges: [],
  payments: [],
  idProof: null,
  dayUse: false,
  ...o,
  nights: nightsBetween(o.checkIn, o.checkOut),
})

export const seedBookings = () => {
  const t = startOfToday()
  const d = (n) => iso(addDays(t, n))
  return [
    // --- arrivals today ---
    mk({
      guest: 'Rahul Mehta', mobile: '98XXXXXX21', source: 'mmt', otaRef: 'NH7841203365',
      rooms: ['104'], checkIn: d(0), checkOut: d(2), adults: 2,
      total: 3000, status: 'upcoming', prepaid: true,
      payments: [{ date: d(-2), mode: 'OTA prepaid (MMT)', amount: 3000 }],
      notes: 'Late arrival around 9 PM. Wants ground floor.',
    }),
    mk({
      guest: 'Priya Nair', mobile: '99XXXXXX04', source: 'agoda', otaRef: 'AG-55120934',
      rooms: ['201'], checkIn: d(0), checkOut: d(1), adults: 1,
      total: 2200, status: 'upcoming', prepaid: true,
      payments: [{ date: d(-1), mode: 'OTA prepaid (Agoda)', amount: 2200 }],
    }),
    mk({
      guest: 'Suresh Patra', mobile: '97XXXXXX77', source: 'direct',
      rooms: ['107', '108'], checkIn: d(0), checkOut: d(3), adults: 3,
      total: 9000, status: 'upcoming',
      payments: [{ date: d(-3), mode: 'UPI', amount: 3000 }],
    }),
    // --- in-house ---
    mk({
      guest: 'Anil Das', mobile: '90XXXXXX18', source: 'direct',
      rooms: ['102'], checkIn: d(-2), checkOut: d(0), adults: 2,
      total: 3000, status: 'inhouse',
      payments: [{ date: d(-2), mode: 'UPI', amount: 1800 }],
      charges: [{ label: 'Food', amount: 600 }, { label: 'Laundry', amount: 200 }, { label: 'Discount', amount: -200 }],
      idProof: { type: 'Aadhaar', number: 'XXXX XXXX 4417' },
    }),
    mk({
      guest: 'K. Rao', mobile: '93XXXXXX55', source: 'direct',
      rooms: ['101'], checkIn: d(-1), checkOut: d(2), adults: 2,
      total: 4500, status: 'inhouse',
      payments: [{ date: d(-1), mode: 'Cash', amount: 4500 }],
      idProof: { type: 'Driving licence', number: 'OD02 2019 004417' },
    }),
    mk({
      guest: 'J. Singh', mobile: '88XXXXXX30', source: 'agoda', otaRef: 'AG-55119088',
      rooms: ['105'], checkIn: d(-1), checkOut: d(3), adults: 2,
      total: 6000, status: 'inhouse', prepaid: true,
      payments: [{ date: d(-4), mode: 'OTA prepaid (Agoda)', amount: 6000 }],
      idProof: { type: 'Aadhaar', number: 'XXXX XXXX 9021' },
    }),
    mk({
      guest: 'T. Bose', mobile: '87XXXXXX12', source: 'booking', otaRef: 'BK-4471209',
      rooms: ['109'], checkIn: d(-1), checkOut: d(4), adults: 2,
      total: 7500, status: 'inhouse',
      payments: [{ date: d(-1), mode: 'Card', amount: 3000 }],
      idProof: { type: 'Passport', number: 'M44XXXX1' },
    }),
    // --- upcoming ---
    mk({
      guest: 'Meera Iyer', mobile: '96XXXXXX62', source: 'booking', otaRef: 'BK-4471533',
      rooms: ['202'], checkIn: d(1), checkOut: d(2), adults: 2,
      total: 3500, status: 'upcoming',
    }),
    mk({
      guest: 'V. Shah', mobile: '95XXXXXX09', source: 'mmt', otaRef: 'NH7841299120',
      rooms: ['101'], checkIn: d(4), checkOut: d(6), adults: 2,
      total: 3000, status: 'upcoming', prepaid: true,
      payments: [{ date: d(-1), mode: 'OTA prepaid (MMT)', amount: 3000 }],
    }),
    mk({
      guest: 'N. Behera', mobile: '94XXXXXX41', source: 'goibibo', otaRef: 'GI-2290183',
      rooms: ['106'], checkIn: d(2), checkOut: d(5), adults: 1,
      total: 4500, status: 'upcoming',
    }),
    // --- past ---
    mk({
      guest: 'D. Sahoo', mobile: '91XXXXXX73', source: 'direct',
      rooms: ['103'], checkIn: d(-5), checkOut: d(-3), adults: 2,
      total: 3000, status: 'past',
      payments: [{ date: d(-3), mode: 'Cash', amount: 3000 }],
    }),
    mk({
      guest: 'L. Mohanty', mobile: '89XXXXXX26', source: 'mmt', otaRef: 'NH7841100233',
      rooms: ['110'], checkIn: d(-6), checkOut: d(-5), adults: 1,
      total: 1500, status: 'past', prepaid: true,
      payments: [{ date: d(-8), mode: 'OTA prepaid (MMT)', amount: 1500 }],
    }),
    mk({
      guest: 'R. Khan', mobile: '92XXXXXX87', source: 'agoda', otaRef: 'AG-55100210',
      rooms: ['202'], checkIn: d(-4), checkOut: d(-2), adults: 2,
      total: 7000, status: 'past', prepaid: true,
      payments: [{ date: d(-6), mode: 'OTA prepaid (Agoda)', amount: 7000 }],
    }),
    // --- cancelled ---
    mk({
      guest: 'S. Tripathy', mobile: '98XXXXXX34', source: 'booking', otaRef: 'BK-4470021',
      rooms: ['106'], checkIn: d(-1), checkOut: d(1), adults: 2,
      total: 3000, status: 'cancelled',
    }),
  ]
}

export const seedHotel = {
  name: 'Hotel Sea Pearl',
  address: 'Plot 221, Beach Road, Puri, Odisha 752001',
  phone: '06752 240 221',
  gstin: '21AABCS1429K1Z7',
  checkInTime: '12:00 PM',
  checkOutTime: '11:00 AM',
  sources: ['direct', 'mmt', 'agoda', 'booking'],
}

export const seedOwner = { name: 'Subash Rout', mobile: '9861 0XX XXX', pin: '1234' }

export const seedBackups = [
  { at: 'Today, 2:15 AM', size: '3.4 MB', count: 1204 },
  { at: 'Yesterday, 2:10 AM', size: '3.4 MB', count: 1198 },
  { at: '20 Nov, 2:12 AM', size: '3.3 MB', count: 1186 },
]
