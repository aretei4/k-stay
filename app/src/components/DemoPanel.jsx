import { useLocation, useNavigate } from 'react-router-dom'
import { useApp } from '../store'

const JUMPS = [
  ['Splash', '/splash'],
  ['Setup · owner', '/setup/owner'],
  ['Setup · hotel', '/setup/hotel'],
  ['Setup · rooms', '/setup/rooms'],
  ['PIN lock', '/lock'],
  ['Dashboard', '/home'],
  ['Bookings', '/bookings'],
  ['Room calendar', '/calendar'],
  ['New booking', '/new'],
  ['More & backup', '/more'],
  ['Reports', '/reports'],
  ['App disabled', '/disabled'],
  ['Flow map', '/flow'],
]

export default function DemoPanel() {
  const nav = useNavigate()
  const { pathname } = useLocation()
  const { license, patch, reset, arrivals, departures, inhouse } = useApp()

  const first = arrivals[0] || inhouse[0]
  const out = departures[0] || inhouse[0]

  return (
    <aside className="side">
      <div className="card card-pad">
        <h4>Hotel Booking Manager</h4>
        <p className="muted">UI prototype · v01 flow. No backend — demo data only.</p>

        <div className="grp">
          <span className="label">Jump to a screen</span>
          <div className="sidebtns">
            {JUMPS.map(([label, to]) => (
              <button key={to} className={'sidebtn' + (pathname === to ? ' on' : '')} onClick={() => nav(to)}>{label}</button>
            ))}
          </div>
        </div>

        <div className="grp">
          <span className="label">Guided journey</span>
          <div className="sidebtns">
            <button className="sidebtn" disabled={!first} onClick={() => first && nav('/checkin/' + first.id)}>
              Check in {first ? first.guest : '—'}
            </button>
            <button className="sidebtn" disabled={!out} onClick={() => out && nav('/checkout/' + out.id)}>
              Check out {out ? out.guest : '—'}
            </button>
          </div>
        </div>

        <div className="grp">
          <span className="label">License state</span>
          <div className="sidebtns">
            {[['active', 'Active'], ['readonly', 'Read-only'], ['blocked', 'Blocked']].map(([id, label]) => (
              <button key={id} className={'sidebtn' + (license === id ? ' on' : '')}
                onClick={() => { patch({ license: id }); nav(id === 'blocked' ? '/disabled' : '/home') }}>
                {label}
              </button>
            ))}
          </div>
        </div>

        <button className="btn ghost block sm" onClick={() => { reset(); nav('/splash') }}>Reset demo data</button>
      </div>
    </aside>
  )
}
