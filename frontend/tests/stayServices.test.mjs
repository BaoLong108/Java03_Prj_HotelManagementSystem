import assert from 'node:assert/strict'
import { after, afterEach, beforeEach, test } from 'node:test'
import { mkdtemp, rm } from 'node:fs/promises'
import { resolve, sep } from 'node:path'
import { pathToFileURL } from 'node:url'
import { JSDOM } from 'jsdom'
import { build } from 'vite'

const dom = new JSDOM('<!doctype html><body><main></main></body>', { url: 'http://localhost/' })
const { window } = dom
window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
window.HTMLDialogElement.prototype.close = function () { this.open = false }
Object.assign(globalThis, { window, document: window.document, IS_REACT_ACT_ENVIRONMENT: true })
const { act, createElement: h } = await import('react')
const { createRoot } = await import('react-dom/client')
const { MemoryRouter, Routes, Route } = await import('react-router-dom')
const modules = resolve('node_modules')
const output = await mkdtemp(resolve(modules, '.stay-services-'))
await build({ configFile: false, logLevel: 'silent', build: {
  ssr: 'tests/stayServices.entry.tsx', outDir: output,
  rollupOptions: { output: { entryFileNames: 'entry.mjs' } },
} })
const { GuestServicesPage, PaymentReturnPage, AuthProvider, Reviews, GuestReview, HousekeepingPage, ServiceMenu } =
  await import(pathToFileURL(resolve(output, 'entry.mjs')).href)
const originalFetch = globalThis.fetch
const main = window.document.querySelector('main')
const button = label => Array.from(main.querySelectorAll('button')).find(b => b.textContent.trim() === label)
let root
beforeEach(() => { root = createRoot(main) })
afterEach(async () => { await act(async () => root.unmount()); globalThis.fetch = originalFetch })
after(async () => {
  dom.window.close()
  assert.ok(resolve(output).startsWith(modules + sep))
  await rm(output, { recursive: true, force: true })
})

async function render(element, path = '/') {
  await act(async () => root.render(h(MemoryRouter, { initialEntries: [path] }, h(AuthProvider, null, element))))
}

test('the guest menu shows photos only for items that have them, including in the order dialog', async () => {
  const tea = { id: 1, title: 'Trà đào', category: 'DRINK', unitPrice: 45000, active: true }
  globalThis.fetch = async () => Response.json([{ ...tea, imageJpeg: '/9j/' }, { ...tea, id: 2, title: 'Cà phê' }])
  await render(h(ServiceMenu, { path: '/api/v1/bookings/BK123/folio' }))
  assert.equal(main.querySelectorAll('img').length, 1)
  assert.equal(main.querySelector('img').getAttribute('src'), 'data:image/jpeg;base64,/9j/')
  await act(async () => button('Chọn').click())
  assert.equal(main.querySelector('dialog img').alt, tea.title)
  assert.equal(main.querySelector('input[type=file]'), null)
})

test('the admin can remove an image without sending its bytes back with the price', async t => {
  const original = globalThis.FormData
  globalThis.FormData = window.FormData
  t.after(() => { globalThis.FormData = original })
  const item = { id: 1, title: 'Trà đào', category: 'DRINK', unitPrice: 45000, active: true }
  let saved
  globalThis.fetch = async (url, init) => {
    if (init.method === 'POST') {
      saved = JSON.parse(init.body)
      return new Response(null, { status: 204 })
    }
    return Response.json([{ ...item, imageJpeg: saved ? null : '/9j/' }])
  }
  await render(h(ServiceMenu))
  await act(async () => button('Thêm dịch vụ').click())
  assert.equal(main.querySelector('input[type=file]').required, false)
  await act(async () => main.querySelector('dialog .icon-button').click())
  await act(async () => button('Sửa').click())
  assert.ok(main.querySelector('dialog img'))
  await act(async () => main.querySelector('input[name=removeImage]').click())
  assert.equal(main.querySelector('dialog img'), null)
  await act(async () => button('Lưu dịch vụ').click())
  assert.deepEqual(saved, { ...item, removeImage: true })
  assert.equal(main.querySelector('img'), null)
})

test('service return ignores URL success parameters and displays server status only', async () => {
  const reference = 'SVC' + 'a'.repeat(32)
  const requests = []
  globalThis.fetch = async url => {
    requests.push(url)
    return Response.json(url.endsWith('/menu') ? [] : {
      open: true, roomPaid: 1200000, serviceTotal: 90000, balance: 90000, lines: [], paymentPending: true,
      receipts: [{ id: 1, reference, amount: 90000, status: 'PENDING', method: 'VNPAY', expiresAt: '2032-01-01T01:00:00Z' }],
    })
  }
  await render(h(Routes, null,
    h(Route, { path: '/payment-return', element: h(PaymentReturnPage) }),
    h(Route, { path: '/my-bookings/:bookingCode/services', element: h(GuestServicesPage) })),
    '/payment-return?bookingCode=BK123&vnp_TxnRef=' + reference + '&vnp_ResponseCode=00')
  assert.match(main.textContent, /VNPay dịch vụ · Chờ xác nhận/)
  assert.match(main.textContent, /90\.000/)
  assert.ok(requests.includes('/api/v1/bookings/BK123/folio'))
  assert.ok(!requests.some(url => url.includes('/ipn') || url.includes('vnpay/status')))
})

test('a guest cannot post a second review or see the hidden photo', async () => {
  globalThis.fetch = async () => Response.json([{ id: 2, rating: 4, hidden: true, roomType: 'Suite',
    body: 'Nội dung đã ẩn', photos: 1, submittedAt: '2031-04-05T12:00:00Z' }])
  await render(h(GuestReview, { code: 'BK321' }))
  assert.match(main.textContent, /Đang ẩn/)
  assert.equal(main.querySelector('img,form'), null)
})

test('room reviews render guest text safely and never show the account or booking', async () => {
  globalThis.fetch = async () => Response.json({ average: 5, count: 1, items: [{ id: 3, rating: 5, roomType: 'Suite',
    customerName: 'Private Name', bookingCode: 'Private booking', body: '<script>fake</script>', photos: 1,
    reply: 'Cảm ơn', submittedAt: '2031-04-05T12:00:00Z' }] })
  await render(h(Reviews, { typeId: 2 }))
  assert.match(main.textContent, /Khách đã lưu trú/)
  assert.match(main.textContent, /Cảm ơn/)
  assert.doesNotMatch(main.textContent, /Private/)
  assert.equal(main.querySelector('script'), null)
  assert.match(main.querySelector('img').src, /reviews\/3\/photos\/0/)
})

test('housekeeping cannot mark another staff member’s assigned room clean', async () => {
  globalThis.fetch = async () => Response.json([{ bookingId: 20, roomNumber: '102', mine: false, roomType: 'Suite',
    cleaner: 'QA Staff', queuedAt: '2031-04-05T12:00:00Z', startedAt: '2031-04-05T12:10:00Z' }])
  await render(h(HousekeepingPage))
  assert.match(main.textContent, /QA Staff/)
  assert.equal(button('Xác nhận dọn xong'), undefined)
})
