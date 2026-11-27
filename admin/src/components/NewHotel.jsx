import { useState } from 'react'
import { createHotel } from '../api'

/**
 * Provisions a hotel and shows its api key.
 *
 * The key comes back exactly once — the server stores it and never returns it
 * again — so this deliberately refuses to disappear on its own. The operator
 * has to acknowledge that they have copied it.
 */
export default function NewHotel({ adminKey, onCreated }) {
  const [open, setOpen] = useState(false)
  const [hotelId, setHotelId] = useState('')
  const [name, setName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [issued, setIssued] = useState(null)
  const [copied, setCopied] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const created = await createHotel(adminKey, hotelId.trim(), name.trim())
      setIssued(created)
      setHotelId('')
      setName('')
      onCreated()
    } catch (failure) {
      setError(failure.message)
    } finally {
      setBusy(false)
    }
  }

  async function copyKey() {
    try {
      await navigator.clipboard.writeText(issued.apiKey)
      setCopied(true)
    } catch {
      setCopied(false)
      setError('Could not copy — select the key and copy it by hand')
    }
  }

  if (issued) {
    return (
      <div className="card issued">
        <h2>{issued.name || issued.hotelId} is provisioned</h2>
        <p className="muted">
          Give the owner both of these. They go in different places in the app.
        </p>

        <dl className="pair">
          <dt>Licence ID</dt>
          <dd>
            <code>{issued.hotelId}</code>
            <span className="muted"> — More, then hotel profile</span>
          </dd>
          <dt>Backup key</dt>
          <dd>
            <code className="secret">{issued.apiKey}</code>
            <span className="muted"> — backup and restore, own server</span>
          </dd>
        </dl>

        <p className="warn">
          This is the only time the backup key is shown. It is not stored
          anywhere you can read it again — if it is lost, the hotel needs a new
          one.
        </p>

        <div className="row">
          <button onClick={copyKey}>{copied ? 'Copied' : 'Copy backup key'}</button>
          <button className="ghost" onClick={() => { setIssued(null); setCopied(false) }}>
            I have saved it
          </button>
        </div>
      </div>
    )
  }

  if (!open) {
    return (
      <button className="add" onClick={() => setOpen(true)}>
        Provision a hotel
      </button>
    )
  }

  return (
    <form className="card" onSubmit={submit}>
      <h2>Provision a hotel</h2>

      <label htmlFor="hotelId">Licence ID</label>
      <input
        id="hotelId"
        value={hotelId}
        autoFocus
        onChange={(event) => setHotelId(event.target.value)}
        placeholder="sea-pearl"
      />
      <p className="hint">
        The owner types this into the app, so keep it short and readable. It
        cannot be changed afterwards, and a hotel cannot be deleted.
      </p>

      <label htmlFor="name">Hotel name</label>
      <input
        id="name"
        value={name}
        onChange={(event) => setName(event.target.value)}
        placeholder="Hotel Sea Pearl"
      />

      {error && <p className="error">{error}</p>}

      <div className="row">
        <button type="submit" disabled={busy || !hotelId.trim()}>
          {busy ? 'Provisioning…' : 'Provision'}
        </button>
        <button type="button" className="ghost" onClick={() => { setOpen(false); setError('') }}>
          Cancel
        </button>
      </div>
    </form>
  )
}
