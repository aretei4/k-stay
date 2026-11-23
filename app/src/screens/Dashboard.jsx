import { useNavigate } from 'react-router-dom'
import { useApp } from '../store'
import { money, ddow, startOfToday, iso } from '../data/seed'
import { AppBar, BottomNav, Fab, SourceBadge, IcSearch } from '../components/ui'

export default function Dashboard() {
  const nav = useNavigate()
  const app = useApp()
  const { rooms, arrivals, departures, inhouse, freeTonight, hotel, balance, license } = app
  const readonly = license === 'readonly'

  const occupied = rooms.length - freeTonight.length
  const pct = rooms.length ? Math.round((occupied / rooms.length) * 100) : 0

  return (
    <div className="screen">
      <AppBar
        eyebrow={hotel.name}
        title={`Today · ${ddow(iso(startOfToday())).replace(',', '')}`}
        right={<button className="iconbtn" onClick={() => nav('/bookings')}><IcSearch /></button>}
      />

      <div className="scroll pad pad-b-nav pad-b-fab">
        <div className="tiles">
          <div className="tile"><div className="label">Arrivals</div><div className="value">{arrivals.length}</div></div>
          <div className="tile"><div className="label">Departures</div><div className="value">{departures.length}</div></div>
          <div className="tile"><div className="label">In-house</div><div className="value">{inhouse.length}</div></div>
          <div className="tile filled">
            <div className="label">Free tonight</div>
            <div className="value">{freeTonight.length} <small>of {rooms.length}</small></div>
          </div>
        </div>

        <div className="card card-pad" style={{ marginTop: 12 }}>
          <div style={{ display: 'flex', alignItems: 'center' }}>
            <span style={{ fontSize: 14 }}>Occupancy tonight</span>
            <span style={{ marginLeft: 'auto', fontWeight: 700 }}>{pct}%</span>
          </div>
          <div className="bar-track"><div className="bar-fill" style={{ width: pct + '%' }} /></div>
        </div>

        <div className="section-title">Arrivals today</div>
        <div className="rowlist">
          {arrivals.length === 0 && <div className="empty">No arrivals left for today</div>}
          {arrivals.map((b) => (
            <button key={b.id} className="booking" onClick={() => nav('/booking/' + b.id)}>
              <div className="roomchip">{b.rooms.join(', ')}</div>
              <div>
                <div className="name">{b.guest}</div>
                <div className="meta">{b.nights} night{b.nights > 1 ? 's' : ''} · {b.adults} adult{b.adults > 1 ? 's' : ''}</div>
              </div>
              <div className="right"><SourceBadge id={b.source} /></div>
            </button>
          ))}
        </div>

        <div className="section-title">Departures today</div>
        <div className="rowlist">
          {departures.length === 0 && <div className="empty">No departures today</div>}
          {departures.map((b) => {
            const { due } = balance(b)
            return (
              <div key={b.id} className="booking">
                <div className="roomchip">{b.rooms.join(', ')}</div>
                <div>
                  <div className="name">{b.guest}</div>
                  <div className={due > 0 ? 'due' : 'meta'}>
                    {due > 0 ? `Balance due ${money(due)}` : 'Fully paid'}
                  </div>
                </div>
                <div className="right">
                  {!readonly && (
                    <button className="btn link" onClick={() => nav('/checkout/' + b.id)}>Check out</button>
                  )}
                </div>
              </div>
            )
          })}
        </div>

        <div className="section-title">In-house</div>
        <div className="rowlist">
          {inhouse.length === 0 && <div className="empty">No guests in-house</div>}
          {inhouse.map((b) => (
            <button key={b.id} className="booking" onClick={() => nav('/booking/' + b.id)}>
              <div className="roomchip">{b.rooms.join(', ')}</div>
              <div>
                <div className="name">{b.guest}</div>
                <div className="meta">Out {ddow(b.checkOut)}</div>
              </div>
              <div className="right"><SourceBadge id={b.source} /></div>
            </button>
          ))}
        </div>
      </div>

      {!readonly && <Fab onClick={() => nav('/new')} />}
      <BottomNav />
    </div>
  )
}
