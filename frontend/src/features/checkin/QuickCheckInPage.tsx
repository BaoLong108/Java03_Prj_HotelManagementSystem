import { useEffect, useRef, useState } from 'react'
import { ApiError, errorMessage } from '../../shared/api/client'
import { Alert, Badge, Button, Card, Field, PageHeader, Skeleton } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import { BookingStatusBadge } from '../booking/BookingComponents'
import { formatDateTime } from '../booking/types'
import { arrivalLabels } from './arrivalState'
import { checkInApi } from './checkInApi'
import type { Arrival, ScanInput } from './checkInApi'
import { DeskAction } from './DeskAction'
import { readFrame, readQrFile } from './readQr'
import './quickCheckIn.css'

type Match = { input: ScanInput; detail: Arrival }

export default function QuickCheckInPage() {
  const [match, setMatch] = useState<Match | null>(null)
  const [camera, setCamera] = useState(false)
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState<'lookup' | 'confirm' | null>(null)
  const pending = useRef(false)
  const fileInput = useRef<HTMLInputElement>(null)
  const panel = useRef<HTMLDivElement>(null)

  function reset() {
    setError('')
    setMatch(null)
    setCode('')
    setCamera(false)
  }

  async function lookup(source: File | ScanInput) {
    if (pending.current) return
    pending.current = true
    reset()
    setBusy('lookup')
    try {
      const input = source instanceof File ? { qrToken: await readQrFile(source) } : source
      if ('qrToken' in input && !/^SH1[.][1-9][0-9]{0,18}[.][A-Za-z0-9_-]{43}$/.test(input.qrToken)) {
        throw new Error('Mã QR không phải mã nhận phòng. Hãy mở mã trong chi tiết kỳ nghỉ.')
      }
      const detail = await checkInApi.lookup(input)
      setMatch({ input, detail })
      if (window.innerWidth < 800) panel.current?.scrollIntoView?.({ block: 'start', behavior: 'smooth' })
    } catch (reason) {
      setError(errorMessage(reason))
    } finally { pending.current = false; setBusy(null) }
  }

  async function confirm(reason?: string) {
    if (!match || !['READY', 'EARLY'].includes(match.detail.state) || pending.current) return
    pending.current = true
    setBusy('confirm')
    setError('')
    try {
      const detail = await checkInApi.confirm(reason ? { ...match.input, reason } : match.input)
      setMatch({ input: match.input, detail })
    } catch (reason) {
      setError(errorMessage(reason))
      if (reason instanceof ApiError && (reason.status === 409 || reason.code === 'REASON_REQUIRED')) {
        const detail = await checkInApi.lookup(match.input).catch(() => null)
        setMatch(detail && { input: match.input, detail })
      } else setMatch(null)
    } finally { pending.current = false; setBusy(null) }
  }

  return <div className="quick-page">
    <PageHeader eyebrow="LỄ TÂN" title="Nhận phòng nhanh"
      action={<a href="/staff/stays" className="button button--secondary"><Icon name="calendar" />Lịch nhận &amp; trả phòng</a>}
      description="Quét mã QR hoặc nhập mã đặt phòng để đối chiếu thông tin trước khi giao phòng." />
    <div className="quick-grid">
      <section className="quick-phone" aria-label="Máy quét nhận phòng">
        <div className="quick-screen">
          <div className="quick-phone-title"><Icon name="qr" size={20} /> Quét mã nhận phòng</div>
          <div className="quick-view" onDragOver={event => event.preventDefault()} onDrop={event => {
            event.preventDefault()
            const file = event.dataTransfer.files[0]
            if (file) void lookup(file)
          }}>
            {camera ? <Camera onRead={qrToken => void lookup({ qrToken })} onError={text => { setCamera(false); setError(text) }} /> :
              <div className="quick-view-copy"><Icon name={match ? 'check' : 'qr'} size={50} />
                <span>{busy === 'lookup' ? 'Đang kiểm tra…' : match ? 'Đã tìm thấy đặt phòng' : <><span className="scan-desktop">Kéo thả ảnh QR vào đây</span><span className="scan-mobile">Bật camera để quét mã QR</span></>}</span></div>}
            <div aria-hidden="true" className="quick-corners" />
          </div>
          <div className="quick-tools">
            <Button variant={camera ? 'secondary' : 'primary'} disabled={!!busy} onClick={() => { reset(); setCamera(!camera) }}>
              <Icon name="camera" size={17} />{camera ? 'Tắt camera' : 'Bật camera'}</Button>
            <Button variant="secondary" disabled={!!busy} onClick={() => fileInput.current?.click()}>
              <Icon name="plus" size={17} />Chọn ảnh</Button>
            <input ref={fileInput} type="file" accept="image/png,image/jpeg,image/webp" hidden aria-label="Chọn ảnh QR" disabled={!!busy}
              onChange={event => { const file = event.target.files?.[0]; event.target.value = ''; if (file) void lookup(file) }} />
          </div>
          <p className="small muted">{camera ? 'Đưa mã vào khung hình để quét.' : 'PNG, JPG hoặc WebP · Tối đa 10 MB'}</p>
          <form onSubmit={event => { event.preventDefault(); if (code.trim()) void lookup({ bookingCode: code.trim().toUpperCase() }) }}>
            <Field label="Mã đặt phòng" value={code} placeholder="BK…" maxLength={30} autoComplete="off" disabled={!!busy}
              onChange={event => { setCode(event.target.value); setCamera(false); setMatch(null); setError('') }} />
            <Button type="submit" disabled={!code.trim() || !!busy} aria-label="Tra cứu mã đặt phòng"><Icon name="search" /></Button>
          </form>
        </div>
      </section>
      <div className="quick-panel" ref={panel} aria-live="polite">
        {error && <Alert>{error}</Alert>}
        {busy === 'lookup' ? <Card><Skeleton lines={7} /></Card> : match ?
          <CheckInResult detail={match.detail} busy={!!busy} onConfirm={confirm} onReset={reset} onRefresh={() => void lookup(match.input)} /> :
          <Card className="quick-guide">
            <span className="quick-icon"><Icon name="key" size={26} /></span>
            <h2>{camera ? 'Đang chờ quét mã QR' : 'Sẵn sàng đón khách'}</h2>
            <ol>
              <li><strong>Tìm đặt phòng</strong><p>Khách mở Kỳ nghỉ của tôi, chọn chi tiết kỳ nghỉ và xuất trình mã QR.</p></li>
              <li><strong>Đối chiếu tại quầy</strong><p>Kiểm tra giấy tờ, tên khách, phòng được phân và tình trạng thanh toán.</p></li>
              <li><strong>Xác nhận nhận phòng</strong><p>Chỉ nhận từ ngày đến. Nếu đến sớm trong ngày, hãy ghi rõ lý do.</p></li>
            </ol>
          </Card>}
      </div>
    </div>
  </div>
}

function Camera({ onRead, onError }: { onRead: (token: string) => void; onError: (message: string) => void }) {
  const video = useRef<HTMLVideoElement>(null)
  useEffect(() => {
    const element = video.current!
    let stream: MediaStream | undefined
    let timer: number | undefined
    let stopped = false
    function stop() {
      stopped = true
      window.clearTimeout(timer)
      stream?.getTracks().forEach(track => track.stop())
      element.srcObject = null
    }
    function unavailable() {
      if (!stopped) {
        stop()
        onError('Không thể dùng camera. Hãy cho phép truy cập camera trên HTTPS hoặc localhost, chọn ảnh QR hoặc nhập mã đặt phòng.')
      }
    }
    async function start() {
      if (!navigator.mediaDevices?.getUserMedia) return unavailable()
      stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false })
      if (stopped) { stream.getTracks().forEach(track => track.stop()); return }
      stream.getVideoTracks()[0]?.addEventListener('ended', unavailable, { once: true })
      element.srcObject = stream
      await element.play()
      const canvas = document.createElement('canvas')
      function scan() {
        if (stopped) return
        try {
          const value = readFrame(canvas, element, element.videoWidth, element.videoHeight, 900)
          if (value) { stop(); onRead(value); return }
          timer = window.setTimeout(scan, 220)
        } catch { unavailable() }
      }
      scan()
    }
    void start().catch(unavailable)
    return stop
  }, [onRead, onError])
  return <video ref={video} playsInline muted aria-label="Camera đọc mã QR" />
}

function CheckInResult({ detail, busy, onConfirm, onReset, onRefresh }: {
  detail: Arrival; busy: boolean; onConfirm: (reason?: string) => void; onReset: () => void; onRefresh: () => void
}) {
  const { state, paymentStatus } = detail
  const paid = paymentStatus === 'SUCCEEDED'
  return <Card className="quick-detail">
    <div className="card-heading"><div><p className="eyebrow">MÃ ĐẶT PHÒNG</p><h2>{detail.bookingCode}</h2></div>
      <BookingStatusBadge status={detail.bookingStatus} /></div>
    <div className="quick-room">
      <div><p>Khách đặt phòng</p><strong>{detail.customerName}</strong><p>{detail.guestCount} khách</p></div>
      <div><p>{detail.roomTypeName}</p><strong>Phòng {detail.roomNumber}</strong></div>
    </div>
    <dl className="details-list">
      <div><dt>Nhận phòng</dt><dd>{formatDateTime(detail.startAt)}</dd></div>
      <div><dt>Trả phòng</dt><dd>{formatDateTime(detail.endAt)}</dd></div>
      <div><dt>Thanh toán</dt><dd><Badge tone={paid ? 'success' : 'warning'}>
        {paid ? 'Đã thanh toán' : paymentStatus === 'FAILED' ? 'Thất bại' : 'Chưa thanh toán'}</Badge></dd></div>
    </dl>
    <Alert tone={state === 'READY' ? 'neutral' : state === 'CHECKED_IN' || state === 'CHECKED_OUT' ? 'success' : 'warning'}>
      <strong>{arrivalLabels[state]}</strong>{detail.checkedInAt ? ' · ' + formatDateTime(detail.checkedOutAt ?? detail.checkedInAt) :
        state === 'READY' ? '. Vui lòng đối chiếu giấy tờ của khách trước khi xác nhận.' : ''}
    </Alert>
    <div className="quick-actions">
      {(state === 'READY' || state === 'EARLY') && <DeskAction detail={detail} busy={busy} onConfirm={onConfirm} />}
      {(state === 'OCCUPIED' || state === 'CHECKED_IN') &&
        <a className="button button--primary" href="/staff/stays">Mở lịch trả phòng</a>}
      {['TOO_EARLY', 'UNPAID', 'OCCUPIED', 'BLOCKED'].includes(state) && <Button disabled={busy} onClick={onRefresh}>Cập nhật trạng thái</Button>}
      <Button variant="secondary" disabled={busy} onClick={onReset}><Icon name="qr" />Quét mã khác</Button>
    </div>
  </Card>
}
