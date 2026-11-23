import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useApp } from '../store'
import { SOURCES, money, dayLabel, dmon } from '../data/seed'
import { AppBar, BottomNav, Fab, SourceBadge, IcSearch } from '../components/ui'

const TABS = [
  { id: 'upcoming', label: 'Upcoming' },
  { id: 'inhouse', label: 'In-house' },
  { id: 'past', label: 'Past' },
  { id: 'cancelled', label: 'Cancelled' },
]

export default function Bookings() {
  const nav = useNavigate()
  const { bookings, balance, license } = useApp()
  const [tab, setTab] = useState('upcoming')
  const [src, setSrc] = useState('all')
  const [q, setQ] = useState('')
  const [searching, setSearching] = useState(false)
  const readonly = license === 'readonly'

  const list = useMemo(() => {
    let out = bookings.filter((b) => (tab === 'cancelled' ? (b.status === 'cancelled' || b.status === 'noshow') : b.status === tab))
    if (src !== 'all') out = out.filter((b) => b.source === src)
    if (q.trim()) {
      const s = q.trim().toLowerCase()
      out = out.filter((b) =>
        b.guest.toLowerCase().includes(s) || b.mobile.includes(s) ||
        b.rooms.join(',').includes(s) || (b.otaRef || '').toLowerCase().includes(s))
    }
    return out.sort((a, b) => (tab === 'past' ? b.checkIn.localeCompare(a.checkIn) : a.checkIn.localeCompare(b.checkIn)))
  }, [bookings, tab, src, q])

  const groups = useMemo(() => {
    const m = new Map()
    list.forEach((b) => {
      const key = tab === 'past' ? b.checkOut : b.checkIn
      if (!m.has(key)) m.set(key, [])
      m.get(key).push(b)
    })
    return [...m.entries()]
  }, [list, tab])

  return (
    <div className="screen">
      <AppBar
        title="Bookings"
        right={<button className="iconbtn" onClick={() => setSearching((v) => !v)}><IcSearch /></button>}
      />

      {searching && (
        <div style={{ padding: '10px 16px', background: '#fff', borderBottom: '1px solid var(--line)' }}>
          <input className="input" autoFocus placeholder="Name, mobile, room or OTA ref"
            value={q} onChange={(e) => setQ(e.target.value)} />
        </div>
      )}

      <div className="tabs">
        {TABS.map((t) => (
          <button key={t.id} className={'tab' + (tab === t.id ? ' on' : '')} onClick={() => setTab(t.id)}>{t.label}</button>
        ))}
      </div>

      <div className="scrollchips">
        <button className={'chip sm' + (src === 'all' ? ' on' : '')} onClick={() => setSrc('all')}>All sources</button>
        {SOURCES.filter((s) => s.id !== 'other').map((s) => (
          <button key={s.id} className={'chip sm' + (src === s.id ? ' on' : '')} onClick={() => setSrc(s.id)}>{s.name}</button>
        ))}
      </div>

      <div className="scroll pad pad-b-nav pad-b-fab">
        {groups.length === 0 && <div className="empty">Nothing here yet</div>}
        {groups.map(([day, items]) => (
          <div key={day}>
            <div className="daygroup">{dayLabel(day)}</div>
            <div className="rowlist">
              {items.map((b) => {
                const { due } = balance(b)
                return (
                  <button key={b.id} className="booking" onClick={() => nav('/booking/' + b.id)}>
                    <div style={{ flex: 1 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <span className="name">{b.guest}</span>
                        <SourceBadge id={b.source} />
                      </div>
                      <div className="meta">
                        {dmon(b.checkIn)}–{dmon(b.checkOut)} · {b.nights} night{b.nights > 1 ? 's' : ''} · Room{b.rooms.length > 1 ? 's' : ''} {b.rooms.join(', ')}
                      </div>
                      <div className={due > 0 ? 'due' : 'meta'} style={{ marginTop: 2 }}>
                        {b.status === 'cancelled' ? 'Cancelled · rooms released'
                          : b.prepaid ? 'OTA prepaid'
                            : due > 0 ? `Balance ${money(due)}` : 'Paid in full'}
                      </div>
                    </div>
                    <div className="right"><div className="amt">{money(b.total)}</div></div>
                  </button>
                )
              })}
            </div>
          </div>
        ))}
      </div>

      {!readonly && <Fab onClick={() => nav('/new')} />}
      <BottomNav />
    </div>
  )
}
