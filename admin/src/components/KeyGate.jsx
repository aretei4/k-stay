import { useState } from 'react'

/**
 * Asks for the admin key.
 *
 * There is no account and no session on the server — the key *is* the
 * credential — so this is a single field rather than a login form. It is typed
 * each time the tab is reopened on purpose.
 */
export default function KeyGate({ onSubmit, error }) {
  const [value, setValue] = useState('')

  function submit(event) {
    event.preventDefault()
    const key = value.trim()
    if (key) onSubmit(key)
  }

  return (
    <div className="gate">
      <form className="card gate-card" onSubmit={submit}>
        <h1>K-Stay licences</h1>
        <p className="muted">
          Paste the admin key for this server. It is kept for this tab only and
          is never written to disk.
        </p>

        <label htmlFor="key">Admin key</label>
        <input
          id="key"
          type="password"
          autoComplete="off"
          autoFocus
          value={value}
          onChange={(event) => setValue(event.target.value)}
          placeholder="ADMIN_API_KEY"
        />

        {error && <p className="error">{error}</p>}

        <button type="submit" disabled={!value.trim()}>
          Continue
        </button>

        <p className="hint">
          Rejected keys and an unconfigured server both answer 401, so if this
          keeps failing, check the service log says <code>ADMIN_API_KEY: set</code>.
        </p>
      </form>
    </div>
  )
}
