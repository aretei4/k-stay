import { useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useApp } from '../store'
import { money, dmon, iso, startOfToday } from '../data/seed'
import { ModalBar, SourceBadge, Sheet, Field } from '../components/ui'

const MODES = ['Cash', 'UPI', 'Card', 'Bank transfer']

export default function CheckOut() {
  const { id } = useParams()
  const nav = useNavigate()
  const { bookings, rooms, hotel, updateBooking, say } = useApp()
  const b = bookings.find((x) => x.id === id)

  const [charges, setCharges] = useState(b?.charges || [])
  const [mode, setMode] = useState('Cash')
  const [gst, setGst] = useState(false)
  const [adding, setAdding] = useState(false)
  const [label, setLabel] = useState('')
  const [amount, setAmount] = useState('')
  const [discount, setDiscount] = useState(false)

  const base = useMemo(() => {
    if (!b) return 0
    return b.total
  }, [b])

  if (!b) return <div className="screen"><ModalBar back title="Check out" /><div className="empty">Booking not found.</div></div>

  const extras = charges.reduce((n, c) => n + c.amount, 0)
  const gross = base + extras
  const paid = (b.payments || []).reduce((n, p) => n + p.amount, 0)
  const due = gross - paid
  const rate = rooms.find((r) => r.no === b.rooms[0])?.rate || Math.round(base / Math.max(1, b.nights * b.rooms.length))

  return (
    <div className="screen">
      <ModalBar back title={`Check out · Room ${b.rooms.join(', ')}`} />
      <div className="scroll pad">
        <div className="card card-pad">
          <div style={{ display: 'flex', alignItems: 'center' }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 16 }}>{b.guest}</div>
              <div className="row-sub">{dmon(b.checkIn)}–{dmon(b.checkOut)} · {b.nights} night{b.nights > 1 ? 's' : ''}</div>
            </div>
            <div style={{ marginLeft: 'auto' }}><SourceBadge id={b.source} /></div>
          </div>
        </div>

        <div className="card card-pad">
          <div style={{ display: 'flex', padding: '5px 0', fontSize: 14 }}>
            <span>Room · {b.nights * b.rooms.length} {'×'} {money(rate)}</span>
            <span style={{ marginLeft: 'auto', fontWeight: 600 }}>{money(base)}</span>
          </div>
          {charges.map((c, i) => (
            <div key={i} style={{ display: 'flex', padding: '5px 0', fontSize: 14, alignItems: 'center' }}>
              <span>{c.label}</span>
              <span style={{ marginLeft: 'auto', fontWeight: 600, color: c.amount < 0 ? 'var(--green)' : 'inherit' }}>
                {c.amount < 0 ? '− ' : ''}{money(Math.abs(c.amount))}
              </span>
              <button className="btn link" style={{ marginLeft: 10, color: 'var(--muted)' }}
                onClick={() => setCharges(charges.filter((_, j) => j !== i))}>Remove</button>
            </div>
          ))}
          <button className="btn link" onClick={() => setAdding(true)}>+ Add charge or discount</button>
          <div className="hr" />
          <div style={{ display: 'flex', fontSize: 16, fontWeight: 700 }}>
            <span>Total</span><span style={{ marginLeft: 'auto' }}>{money(gross)}</span>
          </div>
        </div>

        <div className="card card-pad">
          {(b.payments || []).map((p, i) => (
            <div key={i} style={{ display: 'flex', fontSize: 14, padding: '4px 0' }}>
              <span className="row-sub">{p.mode}</span>
              <span style={{ marginLeft: 'auto', fontWeight: 600 }}>{money(p.amount)}</span>
            </div>
          ))}
          <div className="hr" />
          <div style={{ display: 'flex', fontSize: 16, fontWeight: 700, color: due > 0 ? 'var(--red)' : 'var(--green)' }}>
            <span>{due > 0 ? 'Balance to collect' : due < 0 ? 'Refund due' : 'Nothing to collect'}</span>
            <span style={{ marginLeft: 'auto' }}>{money(Math.abs(due))}</span>
          </div>
        </div>

        {due > 0 && (
          <div className="card card-pad">
            <div className="card-title">Collected by</div>
            <div className="chips">
              {MODES.map((m) => (
                <button key={m} className={'chip' + (mode === m ? ' on' : '')} onClick={() => setMode(m)}>{m}</button>
              ))}
            </div>
          </div>
        )}

        <div className="card card-pad">
          <label className="check">
            <input type="checkbox" checked={gst} onChange={(e) => setGst(e.target.checked)} />
            GST invoice (uses hotel GSTIN)
          </label>
          {gst && <div className="hint">{hotel.gstin || 'No GSTIN saved in Hotel profile'}</div>}
        </div>
      </div>

      <div className="footerbar">
        <div className="btnrow">
          <button className="btn ghost" onClick={() => nav('/bill/' + b.id)}>Bill PDF</button>
          <button className="btn primary" onClick={() => {
            const payments = [...(b.payments || [])]
            if (due > 0) payments.push({ date: iso(startOfToday()), mode, amount: due })
            updateBooking(b.id, { status: 'past', charges, payments, gstInvoice: gst })
            say(`${b.guest} checked out${due > 0 ? ` · ${money(due)} collected` : ''}`)
            nav('/bill/' + b.id, { replace: true })
          }}>
            Settle &amp; check out
          </button>
        </div>
      </div>

      {adding && (
        <Sheet title="Add charge or discount" onClose={() => setAdding(false)}>
          <div className="chips" style={{ marginBottom: 12 }}>
            <button className={'chip sm' + (!discount ? ' on' : '')} onClick={() => setDiscount(false)}>Charge</button>
            <button className={'chip sm' + (discount ? ' on' : '')} onClick={() => setDiscount(true)}>Discount</button>
          </div>
          <div className="chips" style={{ marginBottom: 12 }}>
            {['Food', 'Laundry', 'Extra bed', 'Minibar', 'Late check-out'].map((p) => (
              <button key={p} className="chip sm" onClick={() => setLabel(p)}>{p}</button>
            ))}
          </div>
          <Field label="Label"><input className="input" value={label} onChange={(e) => setLabel(e.target.value)} placeholder="Food" /></Field>
          <Field label={'Amount (₹)'}><input className="input" inputMode="numeric" value={amount} onChange={(e) => setAmount(e.target.value.replace(/\D/g, ''))} /></Field>
          <button className="btn primary block" disabled={!label.trim() || !amount} style={{ marginTop: 10 }}
            onClick={() => {
              setCharges([...charges, { label: label.trim(), amount: (discount ? -1 : 1) * Number(amount) }])
              setLabel(''); setAmount(''); setDiscount(false); setAdding(false)
            }}>Add</button>
        </Sheet>
      )}
    </div>
  )
}
