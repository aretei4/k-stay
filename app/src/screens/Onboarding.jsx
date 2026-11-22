import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useApp } from '../store'
import { SOURCES, MAX_ROOMS } from '../data/seed'
import { AppBar, Field, ModalBar } from '../components/ui'

/* ============ Splash ============ */
export function Splash() {
  const nav = useNavigate()
  const { setupDone, license } = useApp()
  useEffect(() => {
    const t = setTimeout(() => {
      if (license === 'blocked') nav('/disabled', { replace: true })
      else if (!setupDone) nav('/setup/owner', { replace: true })
      else nav('/lock', { replace: true })
    }, 1300)
    return () => clearTimeout(t)
  }, [nav, setupDone, license])

  return (
    <div className="screen">
      <div className="splash">
        <div className="logo">H</div>
        <h2>Hotel Booking Manager</h2>
        <p>Checking setup and license…</p>
        <div className="dots3"><i /><i /><i /></div>
      </div>
    </div>
  )
}

/* ============ Setup step 1 — owner ============ */
export function SetupOwner() {
  const nav = useNavigate()
  const { owner, patch } = useApp()
  const [name, setName] = useState(owner.name || '')
  const [mobile, setMobile] = useState(owner.mobile || '')
  const [pin, setPin] = useState('')
  const [pin2, setPin2] = useState('')

  const pinOk = pin.length >= 4 && pin.length <= 6
  const match = pinOk && pin === pin2
  const ready = name.trim() && mobile.trim().length >= 10 && match

  return (
    <div className="screen">
      <AppBar eyebrow="Step 1 of 3" title="Welcome" />
      <div className="scroll pad">
        <div className="card card-pad">
          <div className="card-title">Create the owner account</div>
          <p className="hint" style={{ marginTop: 0, marginBottom: 14 }}>
            The owner can change settings, rooms, users and backups.
          </p>
          <Field label="Your name">
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Full name" />
          </Field>
          <Field label="Mobile number">
            <input className="input" value={mobile} onChange={(e) => setMobile(e.target.value)} placeholder="10-digit mobile" inputMode="numeric" />
          </Field>
        </div>

        <div className="card card-pad">
          <div className="card-title">Set a PIN</div>
          <p className="hint" style={{ marginTop: 0, marginBottom: 14 }}>
            4 to 6 digits. You&apos;ll use it to open the app and to restore backups.
          </p>
          <div className="grid2">
            <Field label="PIN">
              <input className="input" type="password" inputMode="numeric" maxLength={6}
                value={pin} onChange={(e) => setPin(e.target.value.replace(/\D/g, ''))} />
            </Field>
            <Field label="Confirm PIN">
              <input className="input" type="password" inputMode="numeric" maxLength={6}
                value={pin2} onChange={(e) => setPin2(e.target.value.replace(/\D/g, ''))} />
            </Field>
          </div>
          {pin2.length > 0 && (
            <div className={'hint ' + (match ? 'ok' : 'err')}>{match ? 'PINs match' : 'PINs do not match yet'}</div>
          )}
        </div>

        <div className="card card-pad">
          <div style={{ fontWeight: 600, fontSize: 14 }}>Moving to a new phone?</div>
          <button className="btn link" onClick={() => nav('/more')}>Restore from Google Drive instead</button>
        </div>
      </div>
      <div className="footerbar">
        <button className="btn primary block" disabled={!ready}
          onClick={() => { patch({ owner: { name, mobile, pin } }); nav('/setup/hotel') }}>
          Next: hotel details
        </button>
      </div>
    </div>
  )
}

/* ============ Setup step 2 — hotel ============ */
export function SetupHotel() {
  const nav = useNavigate()
  const { hotel, patch } = useApp()
  const [h, setH] = useState(hotel)
  const set = (k) => (e) => setH({ ...h, [k]: e.target.value })
  const toggleSrc = (id) => setH({
    ...h,
    sources: h.sources.includes(id) ? h.sources.filter((x) => x !== id) : [...h.sources, id],
  })

  return (
    <div className="screen">
      <ModalBar back title="Hotel details" onClose={() => nav(-1)} right={<span className="hint">Step 2 of 3</span>} />
      <div className="scroll pad">
        <p className="hint" style={{ marginTop: 0 }}>
          These show on bills and are used for check-in and check-out times.
        </p>
        <div className="card card-pad">
          <Field label="Hotel name"><input className="input" value={h.name} onChange={set('name')} /></Field>
          <Field label="Address"><textarea className="input" value={h.address} onChange={set('address')} /></Field>
          <Field label="Front desk phone"><input className="input" value={h.phone} onChange={set('phone')} /></Field>
          <Field label="GSTIN (optional)"><input className="input" value={h.gstin} onChange={set('gstin')} /></Field>
        </div>

        <div className="card card-pad">
          <div className="card-title">Standard times</div>
          <div className="grid2">
            <Field label="Check-in"><input className="input" value={h.checkInTime} onChange={set('checkInTime')} /></Field>
            <Field label="Check-out"><input className="input" value={h.checkOutTime} onChange={set('checkOutTime')} /></Field>
          </div>
        </div>

        <div className="card card-pad">
          <div className="card-title">Where do bookings come from?</div>
          <div className="chips">
            {SOURCES.filter((s) => s.id !== 'other').map((s) => (
              <button key={s.id} className={'chip' + (h.sources.includes(s.id) ? ' on' : '')} onClick={() => toggleSrc(s.id)}>
                {s.name}
              </button>
            ))}
          </div>
          <div className="hint">Set commission % per source later in More › Booking sources.</div>
        </div>
      </div>
      <div className="footerbar">
        <button className="btn primary block" disabled={!h.name.trim()}
          onClick={() => { patch({ hotel: h }); nav('/setup/rooms') }}>
          Next: add rooms
        </button>
      </div>
    </div>
  )
}

/* ============ Setup step 3 — rooms ============ */
export function SetupRooms() {
  const nav = useNavigate()
  const { rooms, addRooms, removeRoom, patch, say } = useApp()
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [type, setType] = useState('Standard')
  const [rate, setRate] = useState('')

  const a = parseInt(from, 10), b = parseInt(to, 10)
  const count = Number.isFinite(a) && Number.isFinite(b) && b >= a ? b - a + 1 : 0
  const room = rooms.length
  const canAdd = count > 0 && rate && room + count <= MAX_ROOMS

  const groups = []
  rooms.forEach((r) => {
    const last = groups[groups.length - 1]
    if (last && last.type === r.type && last.rate === r.rate && Number(r.no) === Number(last.end) + 1) last.end = r.no
    else groups.push({ start: r.no, end: r.no, type: r.type, rate: r.rate })
  })

  return (
    <div className="screen">
      <ModalBar back title="Add your rooms" onClose={() => nav(-1)} right={<span className="hint">Step 3 of 3</span>} />
      <div className="scroll pad">
        <p className="hint" style={{ marginTop: 0 }}>
          Add rooms one by one or as a range. You can change them later in Settings.
        </p>
        <div className="card card-pad">
          <div className="card-title">Add a range</div>
          <div className="grid2">
            <Field label="From room no."><input className="input" value={from} onChange={(e) => setFrom(e.target.value)} inputMode="numeric" placeholder="101" /></Field>
            <Field label="To room no."><input className="input" value={to} onChange={(e) => setTo(e.target.value)} inputMode="numeric" placeholder="110" /></Field>
          </div>
          <div className="grid2">
            <Field label="Room type">
              <select className="input" value={type} onChange={(e) => setType(e.target.value)}>
                <option>Standard</option><option>Deluxe</option><option>Suite</option><option>Family</option>
              </select>
            </Field>
            <Field label={'Rate / night (₹)'}><input className="input" value={rate} onChange={(e) => setRate(e.target.value.replace(/\D/g, ''))} inputMode="numeric" placeholder="1500" /></Field>
          </div>
          <button className="btn ghost block" disabled={!canAdd} style={{ marginTop: 10 }}
            onClick={() => {
              const list = []
              for (let n = a; n <= b; n++) list.push({ no: String(n), type, rate: Number(rate) })
              addRooms(list)
              setFrom(''); setTo(''); setRate('')
            }}>
            {count ? `Add ${count} room${count > 1 ? 's' : ''}` : 'Add rooms'}
          </button>
        </div>

        <div className="section-title" style={{ display: 'flex' }}>
          Your rooms <span style={{ marginLeft: 'auto', color: room >= MAX_ROOMS ? 'var(--red)' : 'var(--muted)', fontWeight: 600 }}>{room} / {MAX_ROOMS}</span>
        </div>
        <div className="rowlist">
          {groups.length === 0 && <div className="empty">No rooms yet</div>}
          {groups.map((g) => (
            <div className="row" key={g.start}>
              <div>
                <div style={{ fontWeight: 600 }}>{g.start === g.end ? g.start : `${g.start}–${g.end}`}</div>
                <div className="row-sub">{g.type} · {'₹'}{g.rate.toLocaleString('en-IN')}</div>
              </div>
              <div className="spacer" />
              <button className="btn link" style={{ color: 'var(--red)' }}
                onClick={() => { for (let n = Number(g.start); n <= Number(g.end); n++) removeRoom(String(n)) }}>
                Remove
              </button>
            </div>
          ))}
        </div>
        <div className="hint">The app allows up to {MAX_ROOMS} rooms. After that, Add is turned off.</div>
      </div>
      <div className="footerbar">
        <button className="btn primary block" disabled={room === 0}
          onClick={() => { patch({ setupDone: true, unlocked: true }); say('Setup complete'); nav('/home', { replace: true }) }}>
          Finish setup
        </button>
      </div>
    </div>
  )
}

/* ============ PIN lock ============ */
export function PinLock() {
  const nav = useNavigate()
  const { hotel, owner, patch, license } = useApp()
  const [pin, setPin] = useState('')
  const [err, setErr] = useState(false)

  const press = (d) => {
    if (pin.length >= 6) return
    const next = pin + d
    setPin(next)
    setErr(false)
    if (next.length === (owner.pin || '1234').length) {
      setTimeout(() => {
        if (next === (owner.pin || '1234')) {
          patch({ unlocked: true })
          nav(license === 'blocked' ? '/disabled' : '/home', { replace: true })
        } else { setErr(true); setPin('') }
      }, 160)
    }
  }

  return (
    <div className="screen">
      <div className="pinwrap">
        <div style={{ fontSize: 13, color: 'var(--muted)' }}>{hotel.name}</div>
        <div style={{ fontWeight: 700, fontSize: 17, marginTop: 4 }}>Enter your PIN to continue</div>

        <div className="pindots">
          {[0, 1, 2, 3].map((i) => <div key={i} className={'pindot' + (pin.length > i ? ' on' : '')} />)}
        </div>
        {err && <div className="hint err" style={{ marginTop: -18, marginBottom: 14 }}>Wrong PIN, try again</div>}

        <div className="keypad">
          {[1, 2, 3, 4, 5, 6, 7, 8, 9].map((n) => (
            <button key={n} className="key" onClick={() => press(String(n))}>{n}</button>
          ))}
          <button className="key flat" onClick={() => nav('/more')}>Forgot?</button>
          <button className="key" onClick={() => press('0')}>0</button>
          <button className="key flat" onClick={() => setPin(pin.slice(0, -1))}>&#9003;</button>
        </div>

        <div className="hint" style={{ marginTop: 20 }}>Demo PIN: <b>{owner.pin || '1234'}</b></div>
        <button className="btn link" onClick={() => nav('/more')}>Forgot PIN? Restore from backup</button>
      </div>
    </div>
  )
}

/* ============ App disabled ============ */
export function Disabled() {
  const nav = useNavigate()
  const { license, patch, say } = useApp()
  return (
    <div className="screen">
      <div className="scroll pad" style={{ display: 'flex', alignItems: 'center' }}>
        <div style={{ width: '100%' }}>
          <div className="card card-pad" style={{ textAlign: 'center', padding: 24 }}>
            <div style={{ width: 54, height: 54, borderRadius: 999, background: 'var(--red-bg)', color: 'var(--red)', display: 'grid', placeItems: 'center', margin: '0 auto 14px', fontSize: 26 }}>!</div>
            <h2 style={{ margin: '0 0 8px', fontSize: 19 }}>App access is paused</h2>
            <p className="hint" style={{ fontSize: 13.5 }}>
              This app has been disabled by the administrator. Your bookings are safe on this phone.
            </p>
          </div>

          <div className="card card-pad">
            <div className="card-title">Contact for help</div>
            <div style={{ fontWeight: 600 }}>Support desk · +91 98610 00000</div>
          </div>

          <div style={{ display: 'grid', gap: 10, marginTop: 14 }}>
            <button className="btn primary block" onClick={() => {
              if (license === 'blocked') say('Still disabled — contact support')
              else nav('/home', { replace: true })
            }}>Check again</button>
            <button className="btn ghost block" onClick={() => say('Backup uploaded to Google Drive')}>Back up my data</button>
            <button className="btn link" onClick={() => { patch({ license: 'readonly' }); nav('/home', { replace: true }) }}>
              Open in read-only mode (demo)
            </button>
          </div>
          <div className="hint" style={{ textAlign: 'center' }}>
            In read-only mode the app opens normally but hides Add and Edit.
          </div>
        </div>
      </div>
    </div>
  )
}
