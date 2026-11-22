import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useApp } from '../store'
import { SOURCES, MAX_ROOMS } from '../data/seed'
import { AppBar, BottomNav, Sheet, IcCloud, ModalBar } from '../components/ui'

const Row = ({ title, sub, onClick }) => (
  <button className="row" onClick={onClick}>
    <div>
      <div style={{ fontWeight: 600 }}>{title}</div>
      {sub && <div className="row-sub">{sub}</div>}
    </div>
    <div className="spacer" />
    <span className="chev">&rsaquo;</span>
  </button>
)

export default function More() {
  const nav = useNavigate()
  const { rooms, hotel, owner, backups, autoBackup, patch, say, license } = useApp()
  const [restore, setRestore] = useState(null)

  return (
    <div className="screen">
      <AppBar title="More" eyebrow={hotel.name} />

      <div className="scroll pad pad-b-nav">
        <div className="rowlist">
          <Row title="Hotel profile" sub={hotel.address} onClick={() => nav('/settings/hotel')} />
          <Row title="Rooms" sub={`${rooms.length} / ${MAX_ROOMS}`} onClick={() => nav('/settings/rooms')} />
          <Row title="Users & PIN" sub={`Owner · ${owner.name}`} onClick={() => say('Users & PIN — not in this UI demo')} />
          <Row title="Booking sources & commission" sub={SOURCES.filter((s) => hotel.sources.includes(s.id)).map((s) => s.name).join(' · ')} onClick={() => nav('/settings/sources')} />
          <Row title="Reports" sub="Occupancy, revenue by source" onClick={() => nav('/reports')} />
        </div>

        <div className="section-title">Google Drive backup</div>
        <div className="card card-pad">
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <span style={{ color: 'var(--navy)' }}><IcCloud /></span>
            <div>
              <div style={{ fontWeight: 600, fontSize: 14 }}>owner@gmail.com</div>
              <div className="row-sub">Last backup {backups[0]?.at.toLowerCase()}</div>
            </div>
          </div>
          <div className="hr" />
          <label className="check">
            <input type="checkbox" checked={autoBackup} onChange={(e) => patch({ autoBackup: e.target.checked })} />
            Daily auto backup (Wi-Fi or data)
          </label>
          <button className="btn ghost block" style={{ marginTop: 12 }} onClick={() => say('Backing up… done')}>
            Back up now
          </button>
        </div>

        <div className="section-title">Restore from a backup</div>
        <div className="rowlist">
          {backups.map((b) => (
            <div className="row" key={b.at}>
              <div>
                <div style={{ fontWeight: 600 }}>{b.at}</div>
                <div className="row-sub">{b.size} · {b.count.toLocaleString('en-IN')} bookings</div>
              </div>
              <div className="spacer" />
              <button className="btn ghost sm" onClick={() => setRestore(b)}>Restore</button>
            </div>
          ))}
        </div>
        <div className="hint">
          The last 7 backups are kept. Restoring replaces all data on this phone and asks for the owner PIN.
        </div>

        <div className="section-title">Demo tools</div>
        <div className="rowlist">
          <Row title="App navigation flow" sub="The whole flow on one page" onClick={() => nav('/flow')} />
          <Row title="Lock the app" sub="Shows the PIN screen" onClick={() => { patch({ unlocked: false }); nav('/lock') }} />
          <Row title="Run setup wizard again" sub="First-launch experience" onClick={() => { patch({ setupDone: false }); nav('/setup/owner') }} />
        </div>
        {license === 'readonly' && (
          <div className="hint err" style={{ marginTop: 10 }}>Read-only mode: Add and Edit are hidden.</div>
        )}
      </div>

      {restore && (
        <Sheet title="Restore this backup?" onClose={() => setRestore(null)}>
          <p className="hint" style={{ marginTop: 0 }}>
            {restore.at} · {restore.count.toLocaleString('en-IN')} bookings. This replaces all data on this phone.
          </p>
          <input className="input" type="password" placeholder="Owner PIN" style={{ marginBottom: 12 }} />
          <button className="btn primary block" onClick={() => { setRestore(null); say('Restored from ' + restore.at) }}>
            Restore now
          </button>
          <button className="btn link block" onClick={() => setRestore(null)}>Cancel</button>
        </Sheet>
      )}

      <BottomNav />
    </div>
  )
}

/* ============ Settings: hotel profile ============ */
export function HotelProfile() {
  const nav = useNavigate()
  const { hotel, patch, say } = useApp()
  const [h, setH] = useState(hotel)
  const set = (k) => (e) => setH({ ...h, [k]: e.target.value })
  return (
    <div className="screen">
      <ModalBar back title="Hotel profile" />
      <div className="scroll pad">
        <div className="card card-pad">
          <div className="field"><label className="label">Hotel name</label><input className="input" value={h.name} onChange={set('name')} /></div>
          <div className="field"><label className="label">Address</label><textarea className="input" value={h.address} onChange={set('address')} /></div>
          <div className="field"><label className="label">Front desk phone</label><input className="input" value={h.phone} onChange={set('phone')} /></div>
          <div className="field"><label className="label">GSTIN</label><input className="input" value={h.gstin} onChange={set('gstin')} /></div>
          <div className="grid2">
            <div className="field"><label className="label">Check-in</label><input className="input" value={h.checkInTime} onChange={set('checkInTime')} /></div>
            <div className="field"><label className="label">Check-out</label><input className="input" value={h.checkOutTime} onChange={set('checkOutTime')} /></div>
          </div>
        </div>
      </div>
      <div className="footerbar">
        <button className="btn primary block" onClick={() => { patch({ hotel: h }); say('Hotel profile saved'); nav(-1) }}>Save</button>
      </div>
    </div>
  )
}

/* ============ Settings: rooms ============ */
export function RoomsSettings() {
  const nav = useNavigate()
  const { rooms, addRooms, removeRoom } = useApp()
  const [no, setNo] = useState('')
  const [type, setType] = useState('Standard')
  const [rate, setRate] = useState('')
  const full = rooms.length >= MAX_ROOMS

  return (
    <div className="screen">
      <ModalBar back title="Rooms" right={<span className="hint">{rooms.length} / {MAX_ROOMS}</span>} />
      <div className="scroll pad">
        <div className="card card-pad">
          <div className="card-title">Add a room</div>
          <div className="grid2">
            <div className="field"><label className="label">Room no.</label><input className="input" value={no} onChange={(e) => setNo(e.target.value)} /></div>
            <div className="field"><label className="label">{'Rate (₹)'}</label><input className="input" value={rate} onChange={(e) => setRate(e.target.value.replace(/\D/g, ''))} /></div>
          </div>
          <div className="field">
            <label className="label">Type</label>
            <select className="input" value={type} onChange={(e) => setType(e.target.value)}>
              <option>Standard</option><option>Deluxe</option><option>Suite</option><option>Family</option>
            </select>
          </div>
          <button className="btn ghost block" disabled={full || !no || !rate}
            onClick={() => { addRooms([{ no, type, rate: Number(rate) }]); setNo(''); setRate('') }}>
            {full ? `Limit of ${MAX_ROOMS} rooms reached` : 'Add room'}
          </button>
        </div>

        <div className="section-title">All rooms</div>
        <div className="rowlist">
          {rooms.map((r) => (
            <div className="row" key={r.no}>
              <div className="roomchip" style={{ width: 42 }}>{r.no}</div>
              <div>
                <div style={{ fontWeight: 600 }}>{r.type}</div>
                <div className="row-sub">{'₹'}{r.rate.toLocaleString('en-IN')} / night</div>
              </div>
              <div className="spacer" />
              <button className="btn link" style={{ color: 'var(--red)' }} onClick={() => removeRoom(r.no)}>Remove</button>
            </div>
          ))}
        </div>
      </div>
      <div className="footerbar"><button className="btn primary block" onClick={() => nav(-1)}>Done</button></div>
    </div>
  )
}

/* ============ Settings: sources & commission ============ */
export function SourcesSettings() {
  const { hotel, patch, say } = useApp()
  const nav = useNavigate()
  const [comm, setComm] = useState(Object.fromEntries(SOURCES.map((s) => [s.id, s.commission])))

  return (
    <div className="screen">
      <ModalBar back title="Booking sources" />
      <div className="scroll pad">
        <div className="card card-pad">
          <div className="card-title">Sources this hotel uses</div>
          <div className="chips">
            {SOURCES.filter((s) => s.id !== 'other').map((s) => (
              <button key={s.id} className={'chip' + (hotel.sources.includes(s.id) ? ' on' : '')}
                onClick={() => patch({
                  hotel: {
                    ...hotel,
                    sources: hotel.sources.includes(s.id) ? hotel.sources.filter((x) => x !== s.id) : [...hotel.sources, s.id],
                  },
                })}>{s.name}</button>
            ))}
          </div>
        </div>

        <div className="section-title">Commission %</div>
        <div className="rowlist">
          {SOURCES.filter((s) => hotel.sources.includes(s.id)).map((s) => (
            <div className="row" key={s.id}>
              <span className={'badge ' + s.cls}>{s.name}</span>
              <div className="spacer" />
              <input className="input" style={{ width: 86, textAlign: 'right' }} inputMode="numeric"
                value={comm[s.id]} onChange={(e) => setComm({ ...comm, [s.id]: e.target.value.replace(/\D/g, '') })} />
              <span className="row-sub">%</span>
            </div>
          ))}
        </div>
        <div className="hint">Commission is used in Reports to show net revenue per source.</div>
      </div>
      <div className="footerbar">
        <button className="btn primary block" onClick={() => { say('Commission saved'); nav(-1) }}>Save</button>
      </div>
    </div>
  )
}
