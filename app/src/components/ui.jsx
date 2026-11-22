import { useNavigate, useLocation } from 'react-router-dom'
import { sourceById } from '../data/seed'

/* ---------------- icons (inline, no icon lib) ---------------- */
const I = (p) => ({ width: 22, height: 22, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 1.9, strokeLinecap: 'round', strokeLinejoin: 'round', ...p })

export const IcHome = (p) => (<svg {...I(p)}><path d="M3 10.2 12 3l9 7.2V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" /></svg>)
export const IcList = (p) => (<svg {...I(p)}><path d="M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01" /></svg>)
export const IcCal = (p) => (<svg {...I(p)}><rect x="3" y="5" width="18" height="16" rx="2" /><path d="M3 10h18M8 3v4M16 3v4" /></svg>)
export const IcMore = (p) => (<svg {...I(p)}><circle cx="5" cy="12" r="1.4" fill="currentColor" /><circle cx="12" cy="12" r="1.4" fill="currentColor" /><circle cx="19" cy="12" r="1.4" fill="currentColor" /></svg>)
export const IcSearch = (p) => (<svg {...I(p)} width={19} height={19}><circle cx="11" cy="11" r="7" /><path d="m20 20-3.2-3.2" /></svg>)
export const IcClose = (p) => (<svg {...I(p)} width={20} height={20}><path d="M6 6l12 12M18 6 6 18" /></svg>)
export const IcBack = (p) => (<svg {...I(p)} width={20} height={20}><path d="M15 5l-7 7 7 7" /></svg>)
export const IcPhone = (p) => (<svg {...I(p)} width={17} height={17}><path d="M5 3h3.5l1.5 4-2 1.5a12 12 0 0 0 5.5 5.5L15 12l4 1.5V17a2 2 0 0 1-2.2 2A15.8 15.8 0 0 1 3 5.2 2 2 0 0 1 5 3z" /></svg>)
export const IcChat = (p) => (<svg {...I(p)} width={17} height={17}><path d="M21 11.5a8 8 0 0 1-11.8 7L3 20.5l2-5.7A8 8 0 1 1 21 11.5z" /></svg>)
export const IcLeft = (p) => (<svg {...I(p)} width={19} height={19}><path d="M15 5l-7 7 7 7" /></svg>)
export const IcRight = (p) => (<svg {...I(p)} width={19} height={19}><path d="m9 5 7 7-7 7" /></svg>)
export const IcCloud = (p) => (<svg {...I(p)} width={19} height={19}><path d="M7 18a4 4 0 0 1-.4-8A6 6 0 0 1 18 9.5a3.8 3.8 0 0 1-.7 8.5z" /></svg>)
export const IcCam = (p) => (<svg {...I(p)} width={22} height={22}><rect x="3" y="7" width="18" height="13" rx="2" /><circle cx="12" cy="13.5" r="3.4" /><path d="M9 7l1.3-2.2h3.4L15 7" /></svg>)

/* ---------------- building blocks ---------------- */
export function SourceBadge({ id }) {
  const s = sourceById(id)
  return <span className={'badge ' + s.cls}>{s.name}</span>
}

export function StatusBadge({ status }) {
  const map = { upcoming: ['Confirmed', ''], inhouse: ['In-house', 'inhouse'], past: ['Checked out', 'past'], cancelled: ['Cancelled', 'cancelled'], noshow: ['No-show', 'cancelled'] }
  const [label, cls] = map[status] || ['Confirmed', '']
  return <span className={'status ' + cls}>{label}</span>
}

export function AppBar({ eyebrow, title, right }) {
  return (
    <div className="appbar">
      <div>
        {eyebrow && <div className="eyebrow">{eyebrow}</div>}
        <h1>{title}</h1>
      </div>
      <div className="spacer" />
      {right}
    </div>
  )
}

export function ModalBar({ title, onClose, back, right }) {
  const nav = useNavigate()
  return (
    <div className="modal-bar">
      <button className="iconbtn ghost" onClick={onClose || (() => nav(-1))} aria-label="Close">
        {back ? <IcBack /> : <IcClose />}
      </button>
      <h2>{title}</h2>
      <div className="spacer" />
      {right}
    </div>
  )
}

export function Field({ label, hint, hintClass, children }) {
  return (
    <div className="field">
      {label && <label className="label">{label}</label>}
      {children}
      {hint && <div className={'hint ' + (hintClass || '')}>{hint}</div>}
    </div>
  )
}

export function Boxed({ label, value }) {
  return (
    <div className="boxed">
      <div className="label">{label}</div>
      <div className="val">{value}</div>
    </div>
  )
}

export function KV({ k, v, strong, right }) {
  return (
    <div className="kv">
      <div className="k">{k}</div>
      <div className={'v' + (strong ? ' strong' : '')}>{v}</div>
      {right && <><div className="spacer" />{right}</>}
    </div>
  )
}

export function Stepper({ value, onChange, min = 0, max = 20 }) {
  return (
    <div className="stepper">
      <button onClick={() => onChange(Math.max(min, value - 1))}>&minus;</button>
      <span className="n">{value}</span>
      <button onClick={() => onChange(Math.min(max, value + 1))}>+</button>
    </div>
  )
}

export function Sheet({ title, onClose, children }) {
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet" onClick={(e) => e.stopPropagation()}>
        <div className="grab" />
        {title && <h3>{title}</h3>}
        {children}
      </div>
    </div>
  )
}

/* ---------------- bottom navigation ---------------- */
const TABS = [
  { to: '/home', label: 'Home', Icon: IcHome },
  { to: '/bookings', label: 'Bookings', Icon: IcList },
  { to: '/calendar', label: 'Calendar', Icon: IcCal },
  { to: '/more', label: 'More', Icon: IcMore },
]

export function BottomNav() {
  const nav = useNavigate()
  const { pathname } = useLocation()
  return (
    <nav className="bottomnav">
      {TABS.map(({ to, label, Icon }) => {
        const on = pathname.startsWith(to)
        return (
          <button key={to} className={'navitem' + (on ? ' on' : '')} onClick={() => nav(to)}>
            <Icon width={21} height={21} />
            {label}
          </button>
        )
      })}
    </nav>
  )
}

export function Fab({ onClick, children = 'Booking' }) {
  return (
    <button className="fab" onClick={onClick}>
      <span style={{ fontSize: 19, lineHeight: 1 }}>+</span> {children}
    </button>
  )
}
