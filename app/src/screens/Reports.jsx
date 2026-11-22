import { useMemo, useState } from 'react'
import { useApp } from '../store'
import { sourceById, money, iso, addDays, startOfToday, dmon } from '../data/seed'
import { ModalBar } from '../components/ui'

const RANGES = [
  { id: 7, label: 'Last 7 days' },
  { id: 30, label: 'Last 30 days' },
  { id: 90, label: 'This quarter' },
]

export default function Reports() {
  const { bookings, rooms } = useApp()
  const [range, setRange] = useState(7)

  const data = useMemo(() => {
    const from = iso(addDays(startOfToday(), -range))
    const to = iso(addDays(startOfToday(), 1))
    const live = bookings.filter((b) => b.status !== 'cancelled' && b.status !== 'noshow' && b.checkIn < to && b.checkOut > from)

    let roomNights = 0, revenue = 0
    const bySource = {}
    live.forEach((b) => {
      const rn = b.nights * b.rooms.length
      roomNights += rn
      revenue += b.total
      const s = bySource[b.source] || (bySource[b.source] = { revenue: 0, bookings: 0, nights: 0 })
      s.revenue += b.total; s.bookings += 1; s.nights += rn
    })

    const capacity = rooms.length * range
    const occupancy = capacity ? Math.round((roomNights / capacity) * 100) : 0
    const adr = roomNights ? Math.round(revenue / roomNights) : 0
    const rows = Object.entries(bySource)
      .map(([id, v]) => ({ id, ...v, commission: Math.round(v.revenue * (sourceById(id).commission / 100)) }))
      .sort((a, b) => b.revenue - a.revenue)
    const max = Math.max(1, ...rows.map((r) => r.revenue))

    return { occupancy, revenue, adr, roomNights, rows, max, from }
  }, [bookings, rooms, range])

  return (
    <div className="screen">
      <ModalBar back title="Reports" />
      <div className="scroll pad">
        <div className="chips" style={{ marginBottom: 12 }}>
          {RANGES.map((r) => (
            <button key={r.id} className={'chip sm' + (range === r.id ? ' on' : '')} onClick={() => setRange(r.id)}>{r.label}</button>
          ))}
        </div>
        <div className="hint" style={{ marginTop: -6, marginBottom: 10 }}>
          {dmon(data.from)} – {dmon(iso(startOfToday()))}
        </div>

        <div className="tiles">
          <div className="tile filled">
            <div className="label">Occupancy</div>
            <div className="value">{data.occupancy}%</div>
          </div>
          <div className="tile">
            <div className="label">Revenue</div>
            <div className="value" style={{ fontSize: 22 }}>{money(data.revenue)}</div>
          </div>
          <div className="tile">
            <div className="label">Avg rate / night</div>
            <div className="value" style={{ fontSize: 22 }}>{money(data.adr)}</div>
          </div>
          <div className="tile">
            <div className="label">Room nights sold</div>
            <div className="value">{data.roomNights}</div>
          </div>
        </div>

        <div className="section-title">Revenue by source</div>
        <div className="card card-pad">
          {data.rows.length === 0 && <div className="empty">No bookings in this period</div>}
          {data.rows.map((r) => {
            const s = sourceById(r.id)
            return (
              <div key={r.id} style={{ marginBottom: 14 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span className={'badge ' + s.cls}>{s.name}</span>
                  <span className="hint" style={{ margin: 0 }}>{r.bookings} booking{r.bookings > 1 ? 's' : ''} · {r.nights} nights</span>
                  <span style={{ marginLeft: 'auto', fontWeight: 700, fontSize: 14 }}>{money(r.revenue)}</span>
                </div>
                <div className="bar-track"><div className="bar-fill" style={{ width: (r.revenue / data.max) * 100 + '%' }} /></div>
                {r.commission > 0 && <div className="hint">Commission {sourceById(r.id).commission}% · {money(r.commission)} · net {money(r.revenue - r.commission)}</div>}
              </div>
            )
          })}
        </div>

        <div className="section-title">Source mix</div>
        <div className="card card-pad">
          <div style={{ display: 'flex', height: 14, borderRadius: 99, overflow: 'hidden', background: '#eef1f6' }}>
            {data.rows.map((r) => {
              const s = sourceById(r.id)
              const colour = { 'src-direct': 'var(--green)', 'src-mmt': 'var(--red)', 'src-agoda': 'var(--purple)', 'src-booking': 'var(--blue)', 'src-goibibo': 'var(--amber)', 'src-airbnb': 'var(--pink)' }[s.cls] || 'var(--muted)'
              return <div key={r.id} style={{ width: (r.revenue / Math.max(1, data.revenue)) * 100 + '%', background: colour }} title={s.name} />
            })}
          </div>
          <div className="legend" style={{ paddingBottom: 0 }}>
            {data.rows.map((r) => <span key={r.id} className={'badge ' + sourceById(r.id).cls}>{sourceById(r.id).name} {Math.round((r.revenue / Math.max(1, data.revenue)) * 100)}%</span>)}
          </div>
        </div>
      </div>
    </div>
  )
}
