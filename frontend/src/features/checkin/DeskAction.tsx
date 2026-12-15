import { useState } from 'react'
import { Button } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import type { Arrival } from './checkInApi'

export function DeskAction({ detail, busy, onConfirm }: {
  detail: Arrival; busy: boolean; onConfirm: (reason?: string) => void
}) {
  const [reason, setReason] = useState('')
  const departure = detail.state === 'CHECKED_IN'
  if (!departure && detail.state !== 'READY' && detail.state !== 'EARLY') return null
  const why = detail.state === 'EARLY' ? 'nhận phòng sớm' : departure && detail.late ? 'trả phòng trễ' : ''
  return <>
    {why && <label className="field desk-reason">Lý do {why} (bắt buộc)
      <textarea required maxLength={500} rows={3} disabled={busy} value={reason} onChange={e => setReason(e.target.value)} />
    </label>}
    <Button busy={busy} disabled={!!why && !reason.trim()} onClick={() => onConfirm(why ? reason.trim() : undefined)}>
      <Icon name="check" />{departure ? 'Xác nhận trả phòng' : 'Xác nhận nhận phòng'}
    </Button>
  </>
}
