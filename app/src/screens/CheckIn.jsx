import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useApp } from '../store'
import { dmon } from '../data/seed'
import { ModalBar, Field, Stepper, SourceBadge, IcCam } from '../components/ui'

const ID_TYPES = ['Aadhaar', 'Driving licence', 'Passport', 'Voter ID', 'PAN']

const Photo = ({ on, set, label }) => (
  <button
    onClick={() => set(!on)}
    style={{
      flex: 1, height: 96, borderRadius: 10, border: '1px dashed var(--line-strong)',
      background: on ? 'var(--green-bg)' : 'var(--card)', color: on ? 'var(--green)' : 'var(--muted)',
      display: 'grid', placeItems: 'center', gap: 4, fontSize: 12.5,
    }}>
    <IcCam />
    {on ? 'Captured' : label}
  </button>
)

export default function CheckIn() {
  const { id } = useParams()
  const nav = useNavigate()
  const { bookings, updateBooking, say } = useApp()
  const b = bookings.find((x) => x.id === id)

  const [idType, setIdType] = useState(b?.idProof?.type || 'Aadhaar')
  const [idNo, setIdNo] = useState(b?.idProof?.number || '')
  const [front, setFront] = useState(false)
  const [back, setBack] = useState(false)
  const [adults, setAdults] = useState(b?.adults || 1)
  const [children, setChildren] = useState(b?.children || 0)
  const [time] = useState(() => new Date().toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit', hour12: true }))

  if (!b) return <div className="screen"><ModalBar back title="Check in" /><div className="empty">Booking not found.</div></div>

  const ready = idNo.trim().length >= 4 && front

  return (
    <div className="screen">
      <ModalBar back title={`Check in · Room ${b.rooms.join(', ')}`} />
      <div className="scroll pad">
        <div className="card card-pad">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 16 }}>{b.guest}</div>
              <div className="row-sub">{dmon(b.checkIn)}–{dmon(b.checkOut)} · {b.nights} night{b.nights > 1 ? 's' : ''}</div>
            </div>
            <div style={{ marginLeft: 'auto' }}><SourceBadge id={b.source} /></div>
          </div>
        </div>

        <div className="card card-pad">
          <div className="card-title">ID proof</div>
          <div className="grid2">
            <Field label="ID type">
              <select className="input" value={idType} onChange={(e) => setIdType(e.target.value)}>
                {ID_TYPES.map((t) => <option key={t}>{t}</option>)}
              </select>
            </Field>
            <Field label="ID number">
              <input className="input" value={idNo} onChange={(e) => setIdNo(e.target.value)} placeholder="XXXX XXXX 4417" />
            </Field>
          </div>
          <div style={{ display: 'flex', gap: 10, marginTop: 4 }}>
            <Photo on={front} set={setFront} label="Front photo" />
            <Photo on={back} set={setBack} label="Back photo" />
          </div>
          <div className="hint">Photos stay on this phone and go into the encrypted backup.</div>
        </div>

        <div className="card card-pad">
          <div className="card-title">Guests</div>
          <div style={{ display: 'flex', alignItems: 'center', padding: '4px 0' }}>
            <span style={{ fontSize: 14.5 }}>Adults</span>
            <div style={{ marginLeft: 'auto' }}><Stepper value={adults} onChange={setAdults} min={1} max={12} /></div>
          </div>
          <div className="hr" />
          <div style={{ display: 'flex', alignItems: 'center', padding: '4px 0' }}>
            <span style={{ fontSize: 14.5 }}>Children</span>
            <div style={{ marginLeft: 'auto' }}><Stepper value={children} onChange={setChildren} min={0} max={12} /></div>
          </div>
        </div>

        <div className="card card-pad">
          <div className="card-title">Arrival time</div>
          <div style={{ fontWeight: 600 }}>Now · {time}</div>
        </div>
      </div>

      <div className="footerbar">
        <button className="btn primary block" disabled={!ready} onClick={() => {
          updateBooking(b.id, {
            status: 'inhouse', adults, children,
            idProof: { type: idType, number: idNo },
            arrivedAt: time,
          })
          say(`${b.guest} checked in · Room ${b.rooms.join(', ')}`)
          nav('/booking/' + b.id, { replace: true })
        }}>
          Confirm check-in
        </button>
        {!ready && <div className="hint" style={{ textAlign: 'center' }}>Add the ID number and front photo to continue</div>}
      </div>
    </div>
  )
}
