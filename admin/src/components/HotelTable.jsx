import { useState } from 'react'
import { setAccess } from '../api'

const STATES = [
  { value: 'ACTIVE', label: 'Active', hint: 'Normal use' },
  { value: 'READ_ONLY', label: 'Read-only', hint: 'Can read, cannot add or edit' },
  { value: 'DISABLED', label: 'Disabled', hint: 'Locked out, can still take a backup' },
]

function when(millis) {
  if (!millis) return '—'
  return new Date(millis).toLocaleString()
}

const HOUR = 3600_000

/**
 * How long ago, and whether that is a problem.
 *
 * The app re-checks every 12 hours, so silence much beyond that means the
 * phone is not reaching this server — and because a failed check keeps the
 * cached answer, such a hotel carries on working whatever is set here. That is
 * the case worth colouring.
 */
function lastSeen(millis) {
  if (!millis) return { label: 'never', tone: 'bad' }

  const ago = Date.now() - millis
  const tone = ago > 48 * HOUR ? 'bad' : ago > 24 * HOUR ? 'warn' : 'ok'

  if (ago < HOUR) return { label: 'within the hour', tone }
  if (ago < 48 * HOUR) return { label: `${Math.round(ago / HOUR)} h ago`, tone }
  return { label: `${Math.round(ago / (24 * HOUR))} days ago`, tone }
}

export default function HotelTable({ hotels, adminKey, onChanged }) {
  const [editing, setEditing] = useState(null)

  if (hotels.length === 0) {
    return (
      <div className="card empty">
        <p>No hotels yet. Provision one above and give the owner its licence ID.</p>
      </div>
    )
  }

  return (
    <div className="card">
      <table>
        <thead>
          <tr>
            <th>Hotel</th>
            <th>Licence</th>
            <th>Last checked in</th>
            <th>Message</th>
            <th>Changed</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {hotels.map((hotel) => (
            <tr key={hotel.hotelId}>
              <td>
                <strong>{hotel.name || hotel.hotelId}</strong>
                <br />
                <code className="muted">{hotel.hotelId}</code>
              </td>
              <td>
                <span className={`pill ${hotel.access.toLowerCase()}`}>
                  {hotel.access.replace('_', ' ').toLowerCase()}
                </span>
              </td>
              <td>
                <span className={`seen ${lastSeen(hotel.lastSeenAt).tone}`}>
                  {lastSeen(hotel.lastSeenAt).label}
                </span>
                {hotel.deviceCount > 0 && (
                  <>
                    <br />
                    <span className="muted small">
                      {hotel.deviceCount} device{hotel.deviceCount === 1 ? '' : 's'}
                    </span>
                  </>
                )}
              </td>
              <td className="muted">{hotel.message || '—'}</td>
              <td className="muted">{when(hotel.updatedAt)}</td>
              <td className="right">
                <button className="ghost" onClick={() => setEditing(hotel)}>
                  Change
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      <p className="hint">
        The app re-checks every 12 hours, so anything older than that means the
        phone is not reaching this server. Such a hotel keeps working on its
        cached answer whatever you set here — “never” means the licence has
        never taken effect at all.
      </p>

      {editing && (
        <AccessDialog
          hotel={editing}
          adminKey={adminKey}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null)
            onChanged()
          }}
        />
      )}
    </div>
  )
}

function AccessDialog({ hotel, adminKey, onClose, onSaved }) {
  const [access, setValue] = useState(hotel.access)
  const [message, setMessage] = useState(hotel.message || '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const locking = access === 'DISABLED' && hotel.access !== 'DISABLED'

  async function save() {
    setBusy(true)
    setError('')
    try {
      await setAccess(adminKey, hotel.hotelId, access, message)
      onSaved()
    } catch (failure) {
      setError(failure.message)
      setBusy(false)
    }
  }

  return (
    <div className="overlay" role="dialog" aria-label={`Licence for ${hotel.hotelId}`}>
      <div className="card dialog">
        <h2>{hotel.name || hotel.hotelId}</h2>

        {STATES.map((state) => (
          <label key={state.value} className="choice">
            <input
              type="radio"
              name="access"
              value={state.value}
              checked={access === state.value}
              onChange={() => setValue(state.value)}
            />
            <span>
              <strong>{state.label}</strong>
              <br />
              <span className="muted">{state.hint}</span>
            </span>
          </label>
        ))}

        <label htmlFor="message">Message shown to the hotel</label>
        <input
          id="message"
          value={message}
          onChange={(event) => setMessage(event.target.value)}
          placeholder="Renew by 30 Nov"
        />

        {locking && (
          <p className="warn">
            The front desk will be locked out at its next check. They can still
            take a backup of their data — that is never cut off.
          </p>
        )}

        {error && <p className="error">{error}</p>}

        <div className="row">
          <button onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save'}
          </button>
          <button className="ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
        </div>
      </div>
    </div>
  )
}
