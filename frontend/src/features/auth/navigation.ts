import type { Role } from './types'

export function safeReturnPath(value: unknown): string | undefined {
  if (typeof value !== 'string' || !value.startsWith('/') || value.startsWith('//')) return undefined
  // Reject encoded separators, backslashes and control characters; never redirect off-site.
  if (/\\|%2f|%5c|%0[ad]/i.test(value)) return undefined
  for (const character of value) {
    if (character.charCodeAt(0) <= 0x20) return undefined
  }
  const url = new URL(value, 'https://hotel-pms.invalid')
  if (url.origin !== 'https://hotel-pms.invalid' || /^\/(login|register|403)(\/|$)/i.test(url.pathname)) return undefined
  return url.pathname + url.search + url.hash
}

export function workspaceHome(roles: readonly Role[]) {
  return roles.includes('STAFF') || roles.includes('ADMIN') ? '/staff' : roles.includes('CSKH') ? '/staff/support' : undefined
}

export function loginDestination(roles: readonly Role[], from: unknown): string {
  const requested = safeReturnPath(from)
  const home = workspaceHome(roles)
  if (requested) {
    const pathname = requested.split(/[?#]/)[0]
    if (/^\/(staff\/support|admin\/reviews)\/?$/i.test(pathname)) {
      return roles.includes('ADMIN') || roles.includes('CSKH') ? requested : '/403'
    }
    if (/^\/admin(\/|$)/i.test(pathname) && !roles.includes('ADMIN')) return '/403'
    if (/^\/staff(\/|$)/i.test(pathname) && home !== '/staff') return home ?? '/403'
    // Operational accounts land in their workspace, or resume an allowed staff/admin page.
    if (!home || /^\/(staff|admin)(\/|$)/i.test(pathname)) return requested
  }
  return home === '/staff' ? '/staff/calendar' : home ?? '/'
}
