import { useCallback, useEffect, useState } from 'react'
import { ApiError, listHotels } from './api'
import KeyGate from './components/KeyGate'
import HotelTable from './components/HotelTable'
import NewHotel from './components/NewHotel'

/**
 * The admin key lives in sessionStorage, not localStorage.
 *
 * It can suspend every hotel, so it should not outlive the tab it was typed
 * into. sessionStorage is cleared when the tab closes; localStorage would keep
 * it on the machine indefinitely.
 */
const KEY_STORE = 'hotelbook.adminKey'

export default function App() {
  const [adminKey, setAdminKey] = useState(() => sessionStorage.getItem(KEY_STORE) || '')
  const [hotels, setHotels] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const refresh = useCallback(
    async (key) => {
      setBusy(true)
      setError('')
      try {
        setHotels(await listHotels(key))
      } catch (failure) {
        setHotels(null)
        if (failure instanceof ApiError && failure.status === 401) {
          // Wrong key, or none configured on the server: both answer 401 and
          // the server deliberately does not say which.
          sessionStorage.removeItem(KEY_STORE)
          setAdminKey('')
        }
        setError(failure.message)
      } finally {
        setBusy(false)
      }
    },
    [],
  )

  useEffect(() => {
    if (adminKey) refresh(adminKey)
  }, [adminKey, refresh])

  function signIn(key) {
    sessionStorage.setItem(KEY_STORE, key)
    setAdminKey(key)
  }

  function signOut() {
    sessionStorage.removeItem(KEY_STORE)
    setAdminKey('')
    setHotels(null)
    setError('')
  }

  if (!adminKey) {
    return <KeyGate onSubmit={signIn} error={error} />
  }

  return (
    <div className="page">
      <header className="bar">
        <div>
          <h1>K-Stay licences</h1>
          <p className="muted">
            {hotels ? `${hotels.length} hotel${hotels.length === 1 ? '' : 's'}` : 'Loading…'}
          </p>
        </div>
        <div className="bar-actions">
          <button className="ghost" onClick={() => refresh(adminKey)} disabled={busy}>
            Refresh
          </button>
          <button className="ghost" onClick={signOut}>
            Forget key
          </button>
        </div>
      </header>

      {error && <p className="error">{error}</p>}

      <NewHotel adminKey={adminKey} onCreated={() => refresh(adminKey)} />

      {hotels && (
        <HotelTable hotels={hotels} adminKey={adminKey} onChanged={() => refresh(adminKey)} />
      )}
    </div>
  )
}
