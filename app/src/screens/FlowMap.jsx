import { useNavigate } from 'react-router-dom'

const COLS = [
  {
    title: 'Launch',
    nodes: [
      { to: '/splash', b: 'Splash', s: 'checks setup + license', e: 'setup done? · license status?' },
      { to: '/lock', b: 'PIN lock', s: 'auto-locks after 5 min idle', e: 'PIN ok → Dashboard' },
      { to: '/disabled', b: 'App disabled', s: 'blocked or read-only', e: 'license disabled' },
    ],
  },
  {
    title: 'First-run setup',
    nodes: [
      { to: '/setup/owner', b: 'Setup · owner', s: 'name, mobile, PIN', e: 'step 1 of 3' },
      { to: '/setup/hotel', b: 'Setup · hotel', s: 'profile, times, sources', e: 'step 2 of 3' },
      { to: '/setup/rooms', b: 'Setup · rooms', s: 'up to 20 rooms', e: 'step 3 → Dashboard' },
    ],
  },
  {
    title: 'Daily use (bottom nav)',
    nodes: [
      { to: '/home', b: 'Dashboard', s: 'arrivals, departures, free rooms', e: 'home tab' },
      { to: '/bookings', b: 'Bookings', s: 'upcoming · in-house · past', e: 'bookings tab' },
      { to: '/calendar', b: 'Room calendar', s: 'rooms × next 14 days', e: 'calendar tab' },
      { to: '/more', b: 'More', s: 'hotel, rooms, users, sources', e: 'more tab' },
      { to: '/reports', b: 'Reports', s: 'occupancy, revenue by source', e: 'More › Reports' },
    ],
  },
  {
    title: 'Booking lifecycle',
    nodes: [
      { to: '/new', b: 'Add booking', s: 'source, OTA ref, free rooms', e: '+ Booking' },
      { to: '/bookings', b: 'Booking detail', s: 'payments, call, WhatsApp', e: 'open a booking' },
      { to: '/bookings', b: 'Check-in', s: 'ID proof, guests, advance', e: 'detail → check in' },
      { to: '/bookings', b: 'Check-out', s: 'charges, balance, payment', e: 'detail → check out' },
      { to: '/bookings', b: 'Bill PDF', s: 'share on WhatsApp or print', e: 'after settle' },
      { to: '/bookings', b: 'Cancelled / no-show', s: 'rooms released', e: 'detail → cancel' },
    ],
  },
]

export default function FlowMap() {
  const nav = useNavigate()
  return (
    <div className="flowpage">
      <div className="flowwrap">
        <button className="btn link" onClick={() => nav('/home')}>&larr; Back to the app</button>
        <h1 style={{ margin: '8px 0 2px', fontSize: 26 }}>App navigation flow</h1>
        <p style={{ margin: 0, color: 'var(--muted)' }}>From first launch to check-out. Click any box to jump to that screen.</p>

        {COLS.map((c) => (
          <div key={c.title}>
            <h3 style={{ margin: '26px 0 0', fontSize: 15, color: 'var(--navy)' }}>{c.title}</h3>
            <div className="flowgrid">
              {c.nodes.map((n) => (
                <button key={n.b} className="flownode" onClick={() => nav(n.to)}>
                  <b>{n.b}</b>
                  <span>{n.s}</span>
                  <span className="edge">{n.e}</span>
                </button>
              ))}
            </div>
          </div>
        ))}

        <p style={{ marginTop: 32, color: 'var(--muted)', fontSize: 13 }}>
          UI prototype — no server, no real data. Everything resets with the Reset demo button.
        </p>
      </div>
    </div>
  )
}
