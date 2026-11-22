import { createContext, useContext, useEffect, useMemo, useState, useCallback } from 'react'
import {
  seedRooms, seedBookings, seedHotel, seedOwner, seedBackups,
  iso, startOfToday, nightsBetween, nextId,
} from './data/seed'

const KEY = 'hbm-demo-v1'
const Ctx = createContext(null)

const freshState = () => ({
  setupDone: true,          // demo opens on a configured hotel
  license: 'active',        // active | blocked | readonly
  unlocked: false,
  owner: seedOwner,
  hotel: seedHotel,
  rooms: seedRooms(),
  bookings: seedBookings(),
  backups: seedBackups,
  autoBackup: true,
})

const load = () => {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return freshState()
    const s = JSON.parse(raw)
    // Re-seed if the stored demo day is not today, so dates always look current.
    if (s.__day !== iso(startOfToday())) return freshState()
    return { ...s, unlocked: false }
  } catch {
    return freshState()
  }
}

export function StoreProvider({ children }) {
  const [state, setState] = useState(load)
  const [toast, setToast] = useState(null)

  useEffect(() => {
    try {
      localStorage.setItem(KEY, JSON.stringify({ ...state, __day: iso(startOfToday()) }))
    } catch { /* demo only */ }
  }, [state])

  useEffect(() => {
    if (!toast) return
    const t = setTimeout(() => setToast(null), 2200)
    return () => clearTimeout(t)
  }, [toast])

  const patch = useCallback((p) => setState((s) => ({ ...s, ...p })), [])

  const api = useMemo(() => {
    const upsert = (b) => setState((s) => {
      const i = s.bookings.findIndex((x) => x.id === b.id)
      const bookings = i === -1 ? [...s.bookings, b] : s.bookings.map((x) => (x.id === b.id ? b : x))
      return { ...s, bookings }
    })

    return {
      patch,
      toast,
      say: setToast,
      reset: () => { setState(freshState()); setToast('Demo data reset') },

      /* --- bookings --- */
      get: (id) => state.bookings.find((b) => b.id === id),
      addBooking: (data) => {
        const b = {
          id: nextId(), status: 'upcoming', charges: [], payments: [],
          idProof: null, children: 0, otaRef: '', notes: '', prepaid: false,
          ...data,
          nights: nightsBetween(data.checkIn, data.checkOut),
        }
        if (data.advance > 0) {
          b.payments = [{ date: iso(startOfToday()), mode: data.prepaid ? 'OTA prepaid' : 'Advance', amount: data.advance }]
        }
        setState((s) => ({ ...s, bookings: [...s.bookings, b] }))
        return b
      },
      updateBooking: (id, p) => setState((s) => ({
        ...s,
        bookings: s.bookings.map((b) => (b.id === id ? { ...b, ...p } : b)),
      })),
      upsert,

      /* --- rooms --- */
      addRooms: (list) => setState((s) => {
        const have = new Set(s.rooms.map((r) => r.no))
        const add = list.filter((r) => !have.has(r.no)).slice(0, 20 - s.rooms.length)
        return { ...s, rooms: [...s.rooms, ...add].sort((a, b) => a.no.localeCompare(b.no, undefined, { numeric: true })) }
      }),
      removeRoom: (no) => setState((s) => ({ ...s, rooms: s.rooms.filter((r) => r.no !== no) })),
    }
  }, [state, toast, patch])

  /* ---------- derived ---------- */
  const derived = useMemo(() => {
    const today = iso(startOfToday())
    const live = state.bookings.filter((b) => b.status !== 'cancelled' && b.status !== 'noshow')

    const arrivals = live.filter((b) => b.checkIn === today && b.status === 'upcoming')
    const departures = live.filter((b) => b.checkOut === today && b.status === 'inhouse')
    const inhouse = live.filter((b) => b.status === 'inhouse')

    const occupiedTonight = new Set()
    live.forEach((b) => {
      if (b.status === 'past') return
      if (b.checkIn <= today && b.checkOut > today) b.rooms.forEach((r) => occupiedTonight.add(r))
    })

    const freeTonight = state.rooms.filter((r) => !occupiedTonight.has(r.no))

    const roomsFreeFor = (ci, co, ignoreId) => state.rooms.filter((room) => {
      const clash = live.some((b) => {
        if (b.id === ignoreId || b.status === 'past') return false
        if (!b.rooms.includes(room.no)) return false
        return b.checkIn < co && b.checkOut > ci
      })
      return !clash
    })

    const balance = (b) => {
      const extra = (b.charges || []).reduce((n, c) => n + c.amount, 0)
      const paid = (b.payments || []).reduce((n, p) => n + p.amount, 0)
      return { gross: b.total + extra, paid, due: b.total + extra - paid }
    }

    return { today, arrivals, departures, inhouse, freeTonight, occupiedTonight, roomsFreeFor, balance }
  }, [state])

  return <Ctx.Provider value={{ ...state, ...api, ...derived }}>{children}</Ctx.Provider>
}

export const useApp = () => {
  const v = useContext(Ctx)
  if (!v) throw new Error('useApp outside StoreProvider')
  return v
}

