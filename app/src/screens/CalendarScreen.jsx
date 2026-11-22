import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useApp } from '../store'
import { SOURCES, sourceById, iso, addDays, startOfToday, dmon, parse } from '../data/seed'
import { AppBar, BottomNav, IcLeft, IcRight } from '../components/ui'

const DOW = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']

const barStyle = (srcId) => {
  const s = sourceById(srcId)
  const map = {
    'src-direct': ['var(--green-bg)', 'var(--green)'],
    'src-mmt': ['var(--red-bg)', 'var(--red)'],
    'src-agoda': ['var(--purple-bg)', 'var(--purple)'],
    'src-booking': ['var(--blue-bg)', 'var(--blue)'],
    'src-goibibo': ['var(--amber-bg)', 'var(--amber)'],
    'src-airbnb': ['var(--pink-bg)', 'var(--pink)'],
    'src-other': ['#eef1f6', 'var(--muted)'],
  }
  const [bg, fg] = map[s.cls] || map['src-other']
  return { background: bg, color: fg }
}

const shortName = (n) => {
  const p = n.trim().split(/\s+/)
  return p.length > 1 ? `${p[0][0]}. ${p[p.length - 1]}` : n
}

export default function CalendarScreen() {
  const nav = useNavigate()
  const { rooms, bookings, license } = useApp()
  const [offset, setOffset] = useState(0)
  const readonly = license === 'readonly'

  const days = useMemo(() => {
    const base = addDays(startOfToday(), offset * 7)
    return Array.from({ length: 7 }, (_, i) => addDays(base, i))
  }, [offset])

  const first = iso(days[0])
  const lastExclusive = iso(addDays(days[6], 1))
  const today = iso(startOfToday())

  const live = bookings.filter((b) => b.status !== 'cancelled' && b.status !== 'noshow')

  return (
    <div className="screen">
      <AppBar
        title="Calendar"
        right={
          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
            <button className="iconbtn ghost" onClick={() => setOffset(offset - 1)}><IcLeft /></button>
            <span style={{ fontSize: 13.5, fontWeight: 600, whiteSpace: 'nowrap' }}>
              {dmon(first)}–{dmon(iso(days[6]))}
            </span>
            <button className="iconbtn ghost" onClick={() => setOffset(offset + 1)}><IcRight /></button>
          </div>
        }
      />

      <div className="scroll pad pad-b-nav">
        <div className="cal">
          <div className="calhead">
            <div>Room</div>
            {days.map((d) => {
              const k = iso(d)
              return (
                <div key={k} className={k === today ? 'today' : ''}>
                  {DOW[d.getDay()]}<br />{d.getDate()}
                </div>
              )
            })}
          </div>

          {rooms.map((room) => {
            const bars = live
              .filter((b) => b.rooms.includes(room.no) && b.checkIn < lastExclusive && b.checkOut > first)
              .map((b) => {
                const s = Math.max(0, Math.round((parse(b.checkIn) - parse(first)) / 86400000))
                const e = Math.min(7, Math.round((parse(b.checkOut) - parse(first)) / 86400000))
                return { b, s, span: Math.max(1, e - s) }
              })

            const occupied = new Set()
            bars.forEach(({ s, span }) => { for (let i = s; i < s + span; i++) occupied.add(i) })
            const firstFree = [...Array(7).keys()].find((i) => !occupied.has(i))

            return (
              <div className="calrow" key={room.no}>
                <div className="calroom">{room.no}</div>
                {days.map((d) => <div className="calcell" key={iso(d)} />)}

                {bars.map(({ b, s, span }) => (
                  <button
                    key={b.id}
                    className="calbar"
                    style={{
                      ...barStyle(b.source),
                      left: `calc(46px + (100% - 46px) * ${s / 7} + 3px)`,
                      width: `calc((100% - 46px) * ${span / 7} - 6px)`,
                    }}
                    onClick={() => nav('/booking/' + b.id)}
                    title={`${b.guest} · ${dmon(b.checkIn)}–${dmon(b.checkOut)}`}
                  >
                    {shortName(b.guest)}
                  </button>
                ))}

                {!readonly && firstFree !== undefined && (
                  <button
                    className="calplus"
                    style={{ left: `calc(46px + (100% - 46px) * ${firstFree / 7} + 4px)` }}
                    onClick={() => nav(`/new?room=${room.no}&date=${iso(days[firstFree])}`)}
                    title="Book this room"
                  >+</button>
                )}
              </div>
            )
          })}
        </div>

        <div className="legend">
          {SOURCES.filter((s) => ['direct', 'mmt', 'agoda', 'booking'].includes(s.id)).map((s) => (
            <span key={s.id} className={'badge ' + s.cls}>{s.name}</span>
          ))}
        </div>
        <div className="hint">Tap a booking to open it. Tap an empty cell to book that room and date.</div>
        {offset !== 0 && <button className="btn link" onClick={() => setOffset(0)}>Back to this week</button>}
      </div>

      <BottomNav />
    </div>
  )
}
