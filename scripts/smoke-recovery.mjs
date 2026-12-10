// Only run against the isolated database created for the Compose smoke test.
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFile, writeFile } from 'node:fs/promises'
import { pathToFileURL } from 'node:url'

const base = process.env.DEMO_BASE_URL ?? 'http://localhost:5173'
async function api(path, options = {}) {
  const response = await fetch(new URL(path, base), { ...options, signal: AbortSignal.timeout(15000) })
  assert.ok(response.ok, `${path}: HTTP ${response.status}`)
  return response
}
async function login(email, password) {
  const response = await api('/api/v1/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email, password }),
  })
  return { Authorization: 'Bearer ' + (await response.json()).accessToken }
}
async function imageHash(url) {
  const bytes = Buffer.from(await (await api(url)).arrayBuffer())
  assert.ok(bytes.length > 0)
  return createHash('sha256').update(bytes).digest('hex')
}

export async function recordRecoveryFixture(file, booking, email) {
  const room = await (await api(`/api/v1/rooms/${booking.roomTypeId}`)).json()
  let cover = room.images.find(image => image.cover)
  if (!cover) {
    assert.equal(room.images.length, 0, 'Preserve any existing gallery')
    const headers = await login('admin@hotel-pms.test', process.env.DEMO_SEED_PASSWORD ?? '123456')
    const body = new FormData()
    body.append('gallery', new Blob([JSON.stringify({ items: [{ uploadIndex: 0 }], coverIndex: 0, expectedRevision: '' })], { type: 'application/json' }))
    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=', 'base64')
    body.append('images', new Blob([png], { type: 'image/png' }), 'fixture.png')
    const result = await api(`/api/v1/admin/rooms/types/${room.id}/images`, { method: 'PUT', headers, body })
    cover = (await result.json()).find(image => image.cover)
  }
  assert.ok(cover)
  const receipt = { email, bookingCode: booking.bookingCode, amount: booking.payableAmount, roomTypeId: room.id,
    coverUrl: cover.url, sha256: await imageHash(cover.url) }
  await writeFile(file, JSON.stringify(receipt), { flag: 'wx', mode: 0o600 })
}

async function verifyRecovery(file) {
  const expected = JSON.parse(await readFile(file, 'utf8'))
  const headers = await login(expected.email, 'SmokeDemo123!')
  const path = `/api/v1/bookings/${expected.bookingCode}`
  const booking = await (await api(path, { headers })).json()
  assert.equal(booking.bookingCode, expected.bookingCode)
  assert.equal(booking.status, 'CONFIRMED')
  assert.equal(booking.payableAmount, expected.amount)
  assert.equal(booking.roomTypeId, expected.roomTypeId)
  const pdf = Buffer.from(await (await api(path + '/confirmation.pdf', { headers })).arrayBuffer())
  assert.equal(pdf.subarray(0, 5).toString(), '%PDF-')
  const room = await (await api(`/api/v1/rooms/${expected.roomTypeId}`)).json()
  assert.equal(room.coverImageUrl, expected.coverUrl)
  assert.equal(await imageHash(expected.coverUrl), expected.sha256)
  console.log(`PASS: confirmed ${booking.bookingCode}, amount ${expected.amount}, PDF and matching cover image`)
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await verifyRecovery(process.argv[2])
}
