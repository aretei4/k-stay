import { useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useApp } from '../store'
import { SOURCES, iso, addDays, startOfToday, ddow, nightsBetween, money } from '../data/seed'
import { ModalBar, Field, Boxed } from '../components/ui'

export default function NewBooking() {
  const nav = useNavigate()
  const [sp] = useSearchParams()
  const { hotel, rooms, roomsFreeFor, addBooking, say, bookings } = useApp()

  const startDate = sp.get('date') || iso(startOfToday())
  const preRoom = sp.get('room')

  const [source, setSource] = useState('direct')
  const [otaRef, setOtaRef] = useState('')
  const [mode, setMode] = useState('nightly')
  const [ci, setCi] = useState(startDate)
  const [co, setCo] = useState(iso(addDays(new Date(startDate), 2)))
  const [picked, setPicked] = useState(preRoom ? [preRoom] : [])
  const [showAll, setShowAll] = useState(false)
  const [mobile, setMobile] = useState('')
  const [name, setName] = useState('')
  const [total, setTotal] = useState('')
  const [advance, setAdvance] = useState('')
  const [prepaid, setPrepaid] = useState(false)
  const [adults, setAdults] = useState(2)

  const nights = mode === 'dayuse' ? 1 : nightsBetween(ci, co)
  const free = useMemo(() => roomsFreeFor(ci, mode === 'dayuse' ? iso(addDays(new Date(ci), 1)) : co), [roomsFreeFor, ci, co, mode])
  const freeNos = free.map((r) => r.no)
  const visible = showAll ? free : free.slice(0, 4)

  const returning = useMemo(() => {
    if (mobile.length < 6) return 0
    return bookings.filter((b) => b.mobile.replace(/\D/g, '').slice(-4) === mobile.replace(/\D/g, '').slice(-4) && b.status === 'past').length
  }, [mobile, bookings])

  // suggested total from room rates
  const suggested = picked.reduce((sum, no) => {
    const r = rooms.find((x) => x.no === no)
    return sum + (r ? r.rate * nights : 0)
  }, 0)

  const isOta = source !== 'direct' && source !== 'other'
  // An OTA usually masks the guest's number; the OTA booking ID identifies the
  // stay instead. A number that is given is still checked either way.
  const mobileOk = isOta
    ? (!mobile.trim() || mobile.trim().length >= 10)
    : mobile.trim().length >= 10
  const ready = picked.length > 0 && name.trim() && mobileOk && (!isOta || otaRef.trim())

  const save = () => {
    const b = addBooking({
      guest: name.trim(),
      mobile: mobile.trim(),
      source,
      otaRef: otaRef.trim(),
      rooms: picked,
      checkIn: ci,
      checkOut: mode === 'dayuse' ? iso(addDays(new Date(ci), 1)) : co,
      adults,
      children: 0,
      total: Number(total || suggested),
      advance: Number(advance || 0),
      prepaid,
      dayUse: mode === 'dayuse',
    })
    say('Booking saved')
    nav('/booking/' + b.id, { replace: true })
  }

  return (
    <div className="screen">
      <ModalBar title="New booking" onClose={() => nav(-1)} />
      <div className="scroll pad">
        {/* --- source --- */}
        <div className="card card-pad">
          <div className="card-title">Source</div>
          <div className="chips">
            {SOURCES.filter((s) => hotel.sources.includes(s.id) || s.id === 'other').map((s) => (
              <button key={s.id} className={'chip' + (source === s.id ? ' on' : '')} onClick={() => setSource(s.id)}>{s.name}</button>
            ))}
          </div>
          {isOta && (
            <div style={{ marginTop: 12 }}>
              <Field label={`${SOURCES.find((s) => s.id === source).name} booking ID (required)`}>
                <input className="input" value={otaRef} onChange={(e) => setOtaRef(e.target.value)} placeholder="NH7841203365" />
              </Field>
            </div>
          )}
        </div>

        {/* --- stay --- */}
        <div className="card card-pad">
          <div style={{ display: 'flex', alignItems: 'center', marginBottom: 12 }}>
            <div className="card-title" style={{ margin: 0 }}>Stay</div>
            <div className="spacer" style={{ flex: 1 }} />
            <div className="seg">
              <button className={mode === 'nightly' ? 'on' : ''} onClick={() => setMode('nightly')}>Nightly</button>
              <button className={mode === 'dayuse' ? 'on' : ''} onClick={() => setMode('dayuse')}>Day-use</button>
            </div>
          </div>

          <div className="grid2">
            <Field label="Check-in">
              <input className="input" type="date" value={ci} onChange={(e) => {
                setCi(e.target.value)
                if (e.target.value >= co) setCo(iso(addDays(new Date(e.target.value), 1)))
              }} />
            </Field>
            {mode === 'nightly' ? (
              <Field label={`Check-out · ${nights} night${nights > 1 ? 's' : ''}`}>
                <input className="input" type="date" value={co} min={iso(addDays(new Date(ci), 1))}
                  onChange={(e) => setCo(e.target.value)} />
              </Field>
            ) : (
              <Boxed label="Day-use" value={ddow(ci).split(',')[1]?.trim() || ci} />
            )}
          </div>

          <div className="label" style={{ marginTop: 10 }}>Free for these dates ({free.length})</div>
          <div className="chips">
            {visible.map((r) => (
              <button key={r.no} className={'chip' + (picked.includes(r.no) ? ' on' : '')}
                onClick={() => setPicked(picked.includes(r.no) ? picked.filter((x) => x !== r.no) : [...picked, r.no])}>
                {r.no}
              </button>
            ))}
            {!showAll && free.length > 4 && (
              <button className="chip" style={{ borderStyle: 'dashed' }} onClick={() => setShowAll(true)}>+{free.length - 4} more</button>
            )}
            {free.length === 0 && <div className="hint err">No rooms free for these dates</div>}
          </div>
          {picked.some((p) => !freeNos.includes(p)) && (
            <div className="hint err">Room {picked.filter((p) => !freeNos.includes(p)).join(', ')} is no longer free for these dates</div>
          )}
        </div>

        {/* --- guest --- */}
        <div className="card card-pad">
          <div className="card-title">Guest</div>
          <div className="grid2">
            <Field label={isOta ? 'Mobile (optional)' : 'Mobile'}>
              <input className="input" inputMode="numeric" value={mobile} onChange={(e) => setMobile(e.target.value)} placeholder="98XXXXXX21" />
            </Field>
            <Field label="Name">
              <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Guest name" />
            </Field>
          </div>
          {returning > 0 && <div className="hint ok">Returning guest · {returning} earlier stay{returning > 1 ? 's' : ''}</div>}
          <div className="label" style={{ marginTop: 10 }}>Adults</div>
          <div className="chips">
            {[1, 2, 3, 4, 5, 6].map((n) => (
              <button key={n} className={'chip sm' + (adults === n ? ' on' : '')} onClick={() => setAdults(n)}>{n}</button>
            ))}
          </div>
        </div>

        {/* --- money --- */}
        <div className="card card-pad">
          <div className="grid2">
            <Field label={'Total (₹)'} hint={suggested ? `Rack rate ${money(suggested)}` : null}>
              <input className="input" inputMode="numeric" value={total}
                onChange={(e) => setTotal(e.target.value.replace(/\D/g, ''))}
                placeholder={suggested ? String(suggested) : '0'} />
            </Field>
            <Field label={'Advance (₹)'}>
              <input className="input" inputMode="numeric" value={advance}
                onChange={(e) => setAdvance(e.target.value.replace(/\D/g, ''))} placeholder="0" />
            </Field>
          </div>
          {isOta && (
            <label className="check" style={{ marginTop: 6 }}>
              <input type="checkbox" checked={prepaid} onChange={(e) => {
                setPrepaid(e.target.checked)
                if (e.target.checked) setAdvance(total || String(suggested))
              }} />
              Prepaid to {SOURCES.find((s) => s.id === source).name}
            </label>
          )}
        </div>
      </div>

      <div className="footerbar">
        <button className="btn primary block" disabled={!ready} onClick={save}>Save booking</button>
      </div>
    </div>
  )
}
