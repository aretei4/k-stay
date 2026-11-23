import { useNavigate, useParams } from 'react-router-dom'
import { useApp } from '../store'
import { money, dmon, ddow, iso, startOfToday } from '../data/seed'
import { ModalBar, IcChat } from '../components/ui'

export default function Bill() {
  const { id } = useParams()
  const nav = useNavigate()
  const { bookings, hotel, rooms, balance, say } = useApp()
  const b = bookings.find((x) => x.id === id)

  if (!b) return <div className="screen"><ModalBar back title="Bill" /><div className="empty">Booking not found.</div></div>

  const { gross, paid, due } = balance(b)
  const rate = rooms.find((r) => r.no === b.rooms[0])?.rate || Math.round(b.total / Math.max(1, b.nights * b.rooms.length))
  const gstRate = b.gstInvoice ? 12 : 0
  const taxable = gstRate ? Math.round(gross / (1 + gstRate / 100)) : gross
  const tax = gross - taxable

  return (
    <div className="screen">
      <ModalBar back title="Bill" />
      <div className="scroll pad">
        <div className="bill">
          <h3>{hotel.name}</h3>
          <div className="muted">{hotel.address}</div>
          <div className="muted">Phone {hotel.phone}{b.gstInvoice && hotel.gstin ? ` · GSTIN ${hotel.gstin}` : ''}</div>

          <div style={{ display: 'flex', marginTop: 14, fontSize: 12.5 }}>
            <div>
              <div className="muted">Bill to</div>
              <div style={{ fontWeight: 700, fontSize: 14 }}>{b.guest}</div>
              {b.mobile && <div className="muted">{b.mobile}</div>}
            </div>
            <div style={{ marginLeft: 'auto', textAlign: 'right' }}>
              <div className="muted">{b.gstInvoice ? 'Tax invoice' : 'Bill'} no.</div>
              <div style={{ fontWeight: 700 }}>{b.id}</div>
              <div className="muted">{dmon(iso(startOfToday()))}</div>
            </div>
          </div>

          <div style={{ marginTop: 12, fontSize: 12.5 }} className="muted">
            Room {b.rooms.join(', ')} · {ddow(b.checkIn)} to {ddow(b.checkOut)} · {b.nights} night{b.nights > 1 ? 's' : ''} · {b.adults} adult{b.adults > 1 ? 's' : ''}
          </div>

          <table>
            <tbody>
              <tr>
                <td>Room charges ({b.nights * b.rooms.length} {'×'} {money(rate)})</td>
                <td>{money(b.total)}</td>
              </tr>
              {(b.charges || []).map((c, i) => (
                <tr key={i}>
                  <td>{c.label}</td>
                  <td style={{ color: c.amount < 0 ? 'var(--green)' : 'inherit' }}>{c.amount < 0 ? '− ' : ''}{money(Math.abs(c.amount))}</td>
                </tr>
              ))}
              {gstRate > 0 && (
                <>
                  <tr><td className="muted">Taxable value</td><td className="muted">{money(taxable)}</td></tr>
                  <tr><td className="muted">GST @ {gstRate}%</td><td className="muted">{money(tax)}</td></tr>
                </>
              )}
              <tr className="total"><td>Total</td><td>{money(gross)}</td></tr>
              {(b.payments || []).map((p, i) => (
                <tr key={'p' + i}><td className="muted">{dmon(p.date)} · {p.mode}</td><td className="muted">{money(p.amount)}</td></tr>
              ))}
              <tr className="total">
                <td>{due > 0 ? 'Balance due' : 'Paid in full'}</td>
                <td>{due > 0 ? money(due) : money(paid)}</td>
              </tr>
            </tbody>
          </table>

          <div className="muted" style={{ marginTop: 14, textAlign: 'center' }}>
            Thank you for staying with us.
          </div>
        </div>

        <div className="hint" style={{ textAlign: 'center' }}>
          The PDF is saved on the phone and can be shared or printed.
        </div>
      </div>

      <div className="footerbar">
        <div className="btnrow">
          <button className="btn ghost" onClick={() => say('Sent to printer')}>Print</button>
          <button className="btn primary" onClick={() => say(b.mobile ? 'Shared on WhatsApp to ' + b.mobile : 'Shared on WhatsApp')}>
            <IcChat /> Share on WhatsApp
          </button>
        </div>
        <button className="btn link block" onClick={() => nav('/home')}>Back to dashboard</button>
      </div>
    </div>
  )
}
