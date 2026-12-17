import { useState } from 'react'
import { Button } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import type { Arrival } from './checkInApi'
import { formatDateTime } from '../booking/types'
import { earlyDuration, earlyReasons } from './arrivalState'

export function DeskAction({ detail, busy, onConfirm }: {
  detail: Arrival; busy: boolean; onConfirm: (reason?: string, earlyReasonCode?: string) => void
}) {
  const [reason, setReason] = useState('')
  const [category, setCategory] = useState('')
  const departure = detail.state === 'CHECKED_IN'
  if (!departure && detail.state !== 'READY' && detail.state !== 'EARLY') return null
  const early = detail.state === 'EARLY'
  const late = departure && detail.late
  const text = early ? reason.trim().replace(/\s+/g, ' ') : reason.trim()
  const missing = []
  if (early) {
    if (!category) missing.push('Chọn lý do nhận sớm.')
    if (!text) missing.push('Nhập giải trình ít nhất 10 ký tự.')
    else if (text.length < 10) missing.push(`Nhập thêm ${10 - text.length} ký tự giải trình.`)
    else if (!/\p{L}/u.test(text)) missing.push('Giải trình cần có chữ cái.')
  }
  if (late && !text) missing.push('Nhập lý do trả phòng trễ.')
  return <>
    {early && <div className="early-fields">
      <div className="early-summary">
        <strong>Nhận sớm {earlyDuration(detail.startAt, detail.serverTime)}</strong>
        <span>Dự kiến · {formatDateTime(detail.startAt)}</span>
        <span>Máy chủ lúc tra cứu · {formatDateTime(detail.serverTime)}</span>
        <small>Giờ thực nhận được ghi khi xác nhận. Giá phòng giữ nguyên.</small>
      </div>
      <label className="field">Lý do nhận sớm (bắt buộc)
        <select value={category} required disabled={busy} onChange={e => setCategory(e.target.value)}>
          <option value="">Chọn lý do</option>
          {Object.entries(earlyReasons).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
      </label>
    </div>}
    {(early || late) && <label className="field desk-reason">{early ? 'Giải trình cụ thể (10–500 ký tự)' : 'Lý do trả phòng trễ (bắt buộc)'}
      <textarea required maxLength={500} rows={3} disabled={busy} value={reason} onChange={e => setReason(e.target.value)} />
      {early && <small>Ví dụ: Khách đến bằng chuyến bay sớm, phòng đã dọn xong.</small>}
    </label>}
    {(early || late) && <div role="status" className="desk-guidance">
      {missing.length ? missing.join(' ') : 'Đã đủ thông tin để xác nhận.'}
    </div>}
    <Button busy={busy} disabled={!!missing.length} onClick={() => onConfirm(early || late ? text : undefined, early ? category : undefined)}>
      <Icon name="check" />{departure ? 'Xác nhận trả phòng' : 'Xác nhận nhận phòng'}
    </Button>
  </>
}
