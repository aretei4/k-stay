/**
 * The admin API, as this console uses it.
 *
 * Paths are relative on purpose — see vite.config.js. The key is passed in by
 * the caller rather than read from storage here, so there is exactly one place
 * that decides where it lives (App.jsx) and this module stays testable.
 */

/**
 * Where the API lives.
 *
 * Empty by default, which makes every call relative — same origin as this
 * page, so the admin key never crosses origins and the backend needs no CORS
 * rules. Set VITE_API_BASE to an absolute URL only if the console genuinely
 * cannot be served beside the API; the backend must then allow that origin,
 * which means opening CORS on the one endpoint that should be least reachable.
 *
 * Both `https://host` and `https://host/api` are accepted, because the service
 * is documented as living at `/api` and either is a reasonable thing to paste.
 * Taking one literally produced `/api/api/v1` and a 404 that looked like a
 * server fault rather than a typo, so the suffix is normalised here instead.
 */
export function apiRoot(value = import.meta.env?.VITE_API_BASE) {
  const configured = (value || '').trim().replace(/\/+$/, '')
  if (!configured) return '/api'
  return /\/api$/.test(configured) ? configured : `${configured}/api`
}

const BASE = `${apiRoot()}/v1`

/** Thrown for any non-2xx, carrying the status so callers can tell 401 apart. */
export class ApiError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

async function call(key, path, options = {}) {
  let response
  try {
    response = await fetch(BASE + path, {
      ...options,
      headers: {
        Authorization: `Bearer ${key}`,
        ...(options.body ? { 'Content-Type': 'application/json' } : {}),
        ...options.headers,
      },
    })
  } catch (cause) {
    // A network failure is not an authorisation failure; saying so stops the
    // console telling someone their key is wrong when the server is down.
    throw new ApiError(0, 'Could not reach the server')
  }

  if (response.status === 401) {
    throw new ApiError(401, 'The server did not accept this key')
  }
  if (!response.ok) {
    throw new ApiError(response.status, await errorText(response))
  }
  if (response.status === 204) return null
  return response.json()
}

async function errorText(response) {
  try {
    const body = await response.json()
    return body.error || body.message || `Request failed (${response.status})`
  } catch {
    return `Request failed (${response.status})`
  }
}

export function listHotels(key) {
  return call(key, '/admin/hotels')
}

/** Returns the hotel including its apiKey. That key is shown only here, once. */
export function createHotel(key, hotelId, name) {
  return call(key, '/admin/hotels', {
    method: 'POST',
    body: JSON.stringify({ hotelId, name }),
  })
}

export function setAccess(key, hotelId, access, message, validUntil) {
  const body = { access }
  if (message) body.message = message
  if (validUntil) body.validUntil = validUntil
  return call(key, `/admin/hotels/${encodeURIComponent(hotelId)}/access`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

/**
 * What a phone would be told right now.
 *
 * The licence endpoint takes no key, and every call is recorded against the
 * hotel, so this is only used on demand rather than polled — otherwise the
 * console would pollute the very audit trail it exists to show.
 */
export async function peekLicence(hotelId) {
  const response = await fetch(
    `${BASE}/license?hotelId=${encodeURIComponent(hotelId)}&deviceId=admin-console`,
  )
  if (response.status === 404) return { access: 'UNKNOWN' }
  if (!response.ok) throw new ApiError(response.status, 'Licence check failed')
  return response.json()
}
