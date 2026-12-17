import assert from 'node:assert/strict'
import { after, afterEach, beforeEach, test } from 'node:test'
import { mkdtemp, rm } from 'node:fs/promises'
import { resolve, sep } from 'node:path'
import { pathToFileURL } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'
import { JSDOM } from 'jsdom'
import { build } from 'vite'
import QRCode from 'qrcode'
import { PNG } from 'pngjs'

const dom = new JSDOM('<!doctype html><body><main></main></body>', { url: 'http://localhost/' })
const document = dom.window.document
dom.window.HTMLDialogElement.prototype.showModal = function () { this.open = true }
dom.window.HTMLDialogElement.prototype.close = function () { this.open = false }
Object.assign(globalThis, { window: dom.window, document, IS_REACT_ACT_ENVIRONMENT: true })
const { act, createElement: h } = await import('react')
const { createRoot } = await import('react-dom/client')
const modules = resolve('node_modules')
const output = await mkdtemp(resolve(modules, '.quick-check-in-'))
await build({ configFile: false, logLevel: 'silent', build: {
  ssr: 'tests/quickCheckIn.entry.tsx', outDir: output,
  rollupOptions: { output: { entryFileNames: 'entry.mjs' } },
} })
const { checkInApi, QuickCheckInPage, StaySchedulePage, ArrivalPass, decodePixels, ApiError } =
  await import(pathToFileURL(resolve(output, 'entry.mjs')).href)
const original = { ...checkInApi }
const main = document.querySelector('main')
let root
beforeEach(() => { root = createRoot(main) })
afterEach(async () => { await act(async () => root.unmount()); Object.assign(checkInApi, original) })
after(async () => {
  dom.window.close()
  assert.ok(resolve(output).startsWith(modules + sep))
  await rm(output, { recursive: true, force: true })
})

const token = 'SH1.123.' + 'a'.repeat(43)
const booking = { bookingCode: 'BK-ABC', startAt: '2031-02-01T05:00:00Z', endAt: '2031-02-03T03:00:00Z' }
const ready = { ...booking, state: 'READY', bookingStatus: 'CONFIRMED', paymentStatus: 'SUCCEEDED',
  customerName: 'Khách thử', roomTypeName: 'Deluxe', roomNumber: '321', guestCount: 2 }
const checked = { ...ready, state: 'CHECKED_IN', checkedInAt: '2031-02-01T06:00:00Z' }
const button = text => [...main.querySelectorAll('button')].find(el => el.textContent.includes(text))

test('owner downloads a scannable PNG from the pass, then no QR remains after check-in', async () => {
  const data = { booking, checkIn: { state: 'TOO_EARLY', qrToken: token } }
  await act(async () => root.render(h(ArrivalPass, { data })))
  for (let i = 0; i < 40 && !main.querySelector('a'); i++) await act(() => delay(20))
  const download = main.querySelector('a[download]')
  assert.match(download.download, /BK-ABC[.]png$/)
  assert.equal(download.href, main.querySelector('img').src)
  const decoded = PNG.sync.read(Buffer.from(download.href.split(',')[1], 'base64'))
  assert.equal(decodePixels(decoded), token)
  assert.match(main.textContent, /Giờ nhận phòng dự kiến 12:00/)
  await act(async () => root.render(h(ArrivalPass, { data: { booking, checkIn: checked } })))
  assert.equal(main.querySelector('img, a'), null)
  assert.match(main.textContent, /Đã nhận phòng/)
})

test('reads real QR pixels while blank images return no result', async () => {
  const frame = PNG.sync.read(await QRCode.toBuffer(token, { width: 240 }))
  assert.equal(decodePixels(frame), token)
  frame.data.fill(255)
  assert.equal(decodePixels(frame), undefined)
})

async function manual() {
  await act(async () => root.render(h(QuickCheckInPage)))
  const input = main.querySelector('form input')
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(input, 'bk-abc')
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
  await act(async () => main.querySelector('form button').click())
}

test('a dirty room routes staff to housekeeping and cannot be handed over', async () => {
  checkInApi.lookup = async () => ({ ...ready, state: 'CLEANING' })
  await manual()
  assert.match(main.textContent, /Phòng chưa dọn xong/)
  assert.ok(main.querySelector('a[href="/staff/housekeeping"]'))
  assert.equal(button('Xác nhận nhận phòng'), undefined)
})

test('manual lookup and double click send a single confirmation, show audited success', async () => {
  const calls = []
  checkInApi.lookup = async input => { calls.push(input); return ready }
  checkInApi.confirm = async input => { calls.push(input); return checked }
  await manual()
  assert.match(main.textContent, /Phòng 321/)
  const confirm = button('Xác nhận nhận phòng')
  await act(async () => { confirm.click(); confirm.click() })
  assert.deepEqual(calls, [{ bookingCode: 'BK-ABC' }, { bookingCode: 'BK-ABC' }])
  assert.match(main.textContent, /Đã nhận phòng/)
  assert.equal(button('Xác nhận nhận phòng'), undefined)
  await act(async () => button('Quét mã khác').click())
  assert.doesNotMatch(main.textContent, /Khách thử/)
})

test('a repeat lookup shows the original desk action first and offers no second confirmation', async () => {
  for (const [stay, label, time] of [
    [checked, 'Đã check-in', '13:00'],
    [{ ...checked, state: 'CHECKED_OUT', checkedOutAt: '2031-02-03T03:00:00Z' }, 'Đã check-out', '10:00'],
  ]) {
    checkInApi.lookup = async () => stay
    await manual()
    const message = main.querySelector('.quick-detail > :first-child')
    assert.ok(message.textContent.includes(label))
    assert.ok(message.textContent.includes(time))
    assert.equal(button('Xác nhận nhận phòng'), undefined)
    assert.equal(button('Xác nhận trả phòng'), undefined)
    await act(async () => button('Quét mã khác').click())
  }
})

test('an ineligible booking cannot be confirmed and a conflict refreshes eligibility', async () => {
  let detail = { ...ready, state: 'TOO_EARLY' }
  checkInApi.lookup = async () => detail
  checkInApi.confirm = async () => { detail = checked; throw new ApiError(409, 'Đã xử lý') }
  await manual()
  assert.equal(button('Xác nhận nhận phòng'), undefined)
  detail = ready
  await act(async () => button('Cập nhật trạng thái').click())
  await act(async () => button('Xác nhận nhận phòng').click())
  assert.match(main.textContent, /Đã check-in/)
  assert.doesNotMatch(main.textContent, /Đã xử lý/)
  assert.equal(button('Xác nhận nhận phòng'), undefined)
})

async function typeReason(text) {
  const input = main.querySelector('textarea')
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set.call(input, text)
    input.dispatchEvent(new window.Event('input', { bubbles: true }))
  })
}

test('early check-in requires a category and explanation and shows server time', async () => {
  checkInApi.lookup = async () => ({ ...ready, state: 'EARLY', serverTime: '2031-02-01T03:30:00Z' })
  let sent
  checkInApi.confirm = async input => { sent = input; return checked }
  await manual()
  const confirm = button('Xác nhận nhận phòng')
  assert.equal(confirm.disabled, true)
  assert.match(main.querySelector('.desk-guidance').textContent, /Chọn lý do.*10 ký tự/)
  await typeReason('    ')
  assert.equal(confirm.disabled, true)
  await typeReason('  Xe đến sớm  ')
  assert.equal(confirm.disabled, true)
  assert.match(main.textContent, /1 giờ 30 phút/)
  const select = main.querySelector('select')
  await act(async () => {
    select.value = 'EARLY_TRANSPORT'
    select.dispatchEvent(new window.Event('change', { bubbles: true }))
  })
  await typeReason('ok')
  assert.equal(confirm.disabled, true)
  assert.match(main.querySelector('.desk-guidance').textContent, /thêm 8 ký tự/)
  await typeReason('  Xe đến sớm  ')
  await act(async () => confirm.click())
  assert.deepEqual(sent, { bookingCode: 'BK-ABC', earlyReasonCode: 'EARLY_TRANSPORT', reason: 'Xe đến sớm' })
})

test('returning to the scanner refreshes status, preserves a draft and never submits it', async () => {
  let detail = { ...ready, state: 'EARLY', serverTime: '2031-02-01T03:30:00Z' }
  let submissions = 0
  checkInApi.lookup = async () => detail
  checkInApi.confirm = async () => { submissions++; return checked }
  await manual()
  const select = main.querySelector('select')
  await act(async () => {
    select.value = 'EARLY_TRANSPORT'
    select.dispatchEvent(new window.Event('change', { bubbles: true }))
  })
  await typeReason('Khách đến từ sân bay')
  const resume = () => act(async () => {
    window.dispatchEvent(new window.PageTransitionEvent('pageshow', { persisted: true }))
  })
  await resume()
  assert.equal(main.querySelector('textarea').value, 'Khách đến từ sân bay')
  assert.equal(button('Xác nhận nhận phòng').disabled, false)
  detail = ready
  await resume()
  assert.equal(main.querySelector('textarea'), null)
  assert.equal(button('Xác nhận nhận phòng').disabled, false)
  detail = checked
  await resume()
  assert.match(main.textContent, /Đã check-in/)
  assert.equal(button('Xác nhận nhận phòng'), undefined)
  assert.equal(submissions, 0)
})

test('previous guest blocks check-in, with no override from the scanner', async () => {
  checkInApi.lookup = async () => ({ ...ready, state: 'OCCUPIED' })
  checkInApi.schedule = async () => ({ items: [
    { ...checked, bookingCode: 'OTHER-ROOM', roomNumber: '322' },
    { ...checked, bookingCode: 'ENDED', checkedOutAt: '2031-02-01T07:00:00Z' },
    { ...checked, bookingCode: 'BK-PREV' },
    ready,
  ] })
  await manual()
  assert.match(main.textContent, /Khách trước chưa trả phòng/)
  assert.match(main.textContent, /BK-PREV/)
  assert.match(main.textContent, /BK-ABC chưa check-in/)
  assert.doesNotMatch(main.textContent, /OTHER-ROOM|ENDED/)
  assert.equal(button('Xác nhận nhận phòng'), undefined)
  assert.ok(main.querySelector('a[href="/staff/stays"]'))
  checkInApi.lookup = async () => checked
  await act(async () => button('Cập nhật trạng thái').click())
  assert.match(main.textContent, /Đã check-in/)
  assert.doesNotMatch(main.textContent, /BK-PREV|Khách trước chưa trả phòng/)
  assert.equal(button('Xác nhận nhận phòng'), undefined)
})

test('daily agenda carries overdue rooms forward and records a handover without checking out', async () => {
  const { MemoryRouter } = await import('react-router-dom')
  const date = '2031-02-04'
  const now = '2031-02-04T04:00:01Z'
  const arrival = { ...ready, roomNumber: '405', bookingCode: 'BK-TODAY', startAt: '2031-02-04T05:00:00Z', endAt: '2031-02-06T03:00:00Z' }
  let previous = { ...checked, needsDelayReport: true }
  checkInApi.schedule = async () => ({ date, today: date, now, items: [arrival, previous] })
  const reports = []
  let departures = 0
  checkInApi.checkOut = async () => { departures++ }
  checkInApi.reportDelay = async (code, reason) => {
    reports.push([code, reason])
    previous = { ...previous, needsDelayReport: false, delayReport: { reason, reportedAt: now, reportedBy: 'Ca sáng' } }
  }
  await act(async () => root.render(h(MemoryRouter, null, h(StaySchedulePage))))
  const [arrivals, departuresList] = main.querySelectorAll('.desk-agenda > section')
  assert.match(arrivals.textContent, /12:00.*405.*BK-TODAY/)
  assert.match(departuresList.textContent, /321.*BK-ABC/)
  assert.match(main.querySelector('.desk-reminder').textContent, /hơn 1 tiếng/)
  await act(async () => button('Giải trình').click())
  const save = button('Lưu giải trình')
  await typeReason('   ')
  assert.equal(save.disabled, true)
  await typeReason('Khách đang chờ xe')
  await act(async () => { save.click(); save.click() })
  assert.deepEqual(reports, [['BK-ABC', 'Khách đang chờ xe']])
  assert.equal(departures, 0)
  assert.equal(main.querySelector('.desk-reminder'), null)
  assert.match(main.querySelector('.desk-note').textContent, /Ca sáng.*Khách đang chờ xe/)
  assert.ok(button('Trả phòng'))
  assert.equal(button('Giải trình'), undefined)
})

test('late checkout from the day schedule requires reason, refreshes and records departure', async () => {
  const { MemoryRouter } = await import('react-router-dom')
  let stay = { ...checked, late: true }
  const date = '2031-02-03'
  const now = '2031-02-03T05:30:00Z'
  checkInApi.schedule = async day => ({ date: day || date, today: date, now, items: day && day !== date ? [] : [stay] })
  checkInApi.lookup = async () => stay
  const calls = []
  checkInApi.checkOut = async (code, reason) => {
    calls.push([code, reason])
    stay = { ...stay, state: 'CHECKED_OUT', checkedOutAt: now, checkedOutBy: 'Lễ tân', lateReason: reason }
    return stay
  }
  await act(async () => root.render(h(MemoryRouter, null, h(StaySchedulePage))))
  assert.match(main.textContent, /Quá giờ trả 1/)
  await act(async () => button('Trả phòng').click())
  const confirm = button('Xác nhận trả phòng')
  assert.equal(confirm.disabled, true)
  await typeReason('Chờ xe đón')
  await act(async () => { confirm.click(); confirm.click() })
  assert.deepEqual(calls, [['BK-ABC', 'Chờ xe đón']])
  assert.match(main.textContent, /Đã trả phòng/)
  assert.match(main.textContent, /Trả trễ · Chờ xe đón/)
  await act(async () => main.querySelector('[aria-label="Tuần sau"]').click())
  assert.match(main.textContent, /Không có kỳ nghỉ phù hợp/)
})
