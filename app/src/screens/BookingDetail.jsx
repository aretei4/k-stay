import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useApp } from '../store'
import { sourceById, money, ddow, dmon, iso, startOfToday } from '../data/seed'
import { ModalBar, SourceBadge, StatusBadge, KV, Sheet, IcPhone, IcChat } from '../components/ui'

export default function BookingDetail() {
  const { id } = useParams()
  const nav = useNavigate()
  const { bookings, hotel, balance, updateBooking, say, license } = useApp()
  const [confirm, setConfirm] = useState(null)
  const b = bookings.find((x) => x.id === id)
  const readonly = license === 'readonly'

  if (!b) {
    return (
      <div className="screen">
        <ModalBar back title="Booking" />
        <div className="empty">This booking no longer exists.</div>
      </div>
    )
  }

  const { gross, paid, due } = balance(b)
  const today = iso(startOfToday())
  const canCheckIn = b.status === 'upcoming' && b.checkIn <= today
  const canCheckOut = b.status === 'inhouse'
  const active = b.status === 'upcoming' || b.status === 'inhouse'

  return (
    <div className="screen">
      <ModalBar
        back
        title="Booking"
        right={!readonly && active ? <button className="btn link" onClick={() => say('Edit — not in this UI demo')}>Edit</button> : null}
      />

      <div className="scroll pad">
        <div className="card card-pad">
          <div style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 8 }}>
            <StatusBadge status={b.status} />
            <SourceBadge id={b.source} />
            {b.otaRef && <span className="hint" style={{ margin: 0 }}>{sourceById(b.source).name} · {b.otaRef}</span>}
          </div>
          <div style={{ fontSize: 20, fontWeight: 700 }}>{b.guest}</div>
          <div className="row-sub">{b.mobile || 'No mobile on file'}</div>
          {b.mobile && (
            <div style={{ display: 'flex', gap: 10, marginTop: 12 }}>
              <button className="btn ghost sm" style={{ flex: 1 }} onClick={() => say('Calling ' + b.guest)}><IcPhone /> Call</button>
              <button className="btn ghost sm" style={{ flex: 1 }} onClick={() => say('Opening WhatsApp')}><IcChat /> WhatsApp</button>
            </div>
          )}
        </div>

        <div className="card card-pad">
          <KV k="Check-in" v={`${ddow(b.checkIn)} · ${hotel.checkInTime}`} />
          <KV k="Check-out" v={`${ddow(b.checkOut)} · ${hotel.checkOutTime}`} />
          <KV k={b.rooms.length > 1 ? 'Rooms' : 'Room'} v={b.rooms.join(', ')} />
          <KV k="Nights" v={b.dayUse ? 'Day-use' : b.nights} />
          <KV k="Guests" v={`${b.adults} adult${b.adults > 1 ? 's' : ''}${b.children ? ` · ${b.children} children` : ''}`} />
          {b.idProof && <KV k="ID proof" v={`${b.idProof.type} · ${b.idProof.number}`} />}
        </div>

        <div className="card card-pad">
          <div className="card-title">Payment</div>
          <KV k="Total" v={money(gross)} strong />
          <KV k="Paid" v={money(paid)} />
          <KV k="Balance" v={money(due)} strong />
          {(b.payments || []).length > 0 && <div className="hr" />}
          {(b.payments || []).map((p, i) => (
            <div key={i} style={{ display: 'flex', fontSize: 13, color: 'var(--muted)', padding: '3px 0' }}>
              <span>{dmon(p.date)} · {p.mode}</span>
              <span style={{ marginLeft: 'auto', color: 'var(--ink)', fontWeight: 600 }}>{money(p.amount)}</span>
            </div>
          ))}
          {(b.charges || []).length > 0 && (
            <>
              <div className="hr" />
              {b.charges.map((c, i) => (
                <div key={i} style={{ display: 'flex', fontSize: 13, color: 'var(--muted)', padding: '3px 0' }}>
                  <span>{c.label}</span>
                  <span style={{ marginLeft: 'auto', color: 'var(--ink)', fontWeight: 600 }}>{c.amount < 0 ? '− ' : ''}{money(Math.abs(c.amount))}</span>
                </div>
              ))}
            </>
          )}
        </div>

        {b.notes && (
          <div className="card card-pad">
            <div className="card-title">Notes</div>
            <div style={{ fontSize: 14 }}>{b.notes}</div>
          </div>
        )}

        {b.status === 'past' && (
          <button className="btn ghost block" style={{ marginTop: 12 }} onClick={() => nav('/bill/' + b.id)}>View bill</button>
        )}
      </div>

      {!readonly && active && (
        <div className="footerbar">
          {canCheckIn && <button className="btn primary block" onClick={() => nav('/checkin/' + b.id)}>Check in</button>}
          {canCheckOut && <button className="btn primary block" onClick={() => nav('/checkout/' + b.id)}>Check out</button>}
          {!canCheckIn && !canCheckOut && (
            <div className="hint" style={{ textAlign: 'center', marginTop: 0, marginBottom: 10 }}>
              Check-in opens on {dmon(b.checkIn)}
            </div>
          )}
          <div className="btnrow" style={{ marginTop: 10 }}>
            <button className="btn danger" onClick={() => setConfirm('cancel')}>Cancel booking</button>
            {b.status === 'upcoming' && <button className="btn ghost" onClick={() => setConfirm('noshow')}>Mark no-show</button>}
          </div>
        </div>
      )}

      {confirm && (
        <Sheet
          title={confirm === 'cancel' ? 'Cancel this booking?' : 'Mark as no-show?'}
          onClose={() => setConfirm(null)}
        >
          <p className="hint" style={{ marginTop: 0 }}>
            Room{b.rooms.length > 1 ? 's' : ''} {b.rooms.join(', ')} will be released for {dmon(b.checkIn)}–{dmon(b.checkOut)}.
            {paid > 0 && ` ${money(paid)} already collected stays on the booking for your records.`}
          </p>
          <button className="btn primary block" onClick={() => {
            updateBooking(b.id, { status: confirm === 'cancel' ? 'cancelled' : 'noshow' })
            setConfirm(null)
            say(confirm === 'cancel' ? 'Booking cancelled · rooms released' : 'Marked no-show · rooms released')
            nav('/bookings')
          }}>
            {confirm === 'cancel' ? 'Yes, cancel booking' : 'Yes, mark no-show'}
          </button>
          <button className="btn link block" onClick={() => setConfirm(null)}>Keep booking</button>
        </Sheet>
      )}
    </div>
  )
}
