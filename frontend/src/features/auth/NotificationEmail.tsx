import { useEffect, useState, type FormEvent } from 'react'
import { apiRequest, errorMessage } from '../../shared/api/client'
import { Alert, Button, Field, LoadingState } from '../../shared/ui'

const path = '/api/v1/customers/me/notification-email'
type Contact = { maskedEmail: string; useLoginEmail: boolean; mailEnabled: boolean }

export function NotificationEmail({ login }: { login: string }) {
  const [contact, setContact] = useState<Contact>()
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  useEffect(() => {
    const controller = new AbortController()
    apiRequest<Contact>(path, { signal: controller.signal }).then(setContact)
      .catch(e => { if (!controller.signal.aborted) setError(errorMessage(e)) })
    return () => controller.abort()
  }, [])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const data = new FormData(event.currentTarget)
    const email = String(data.get('notificationEmail')).trim()
    if (email !== String(data.get('repeatEmail')).trim()) {
      setError('Hai địa chỉ email chưa khớp.')
      return
    }
    setError('')
    setBusy(true)
    try {
      setContact(await apiRequest<Contact>(path, { method: 'PUT', body: { email, password: data.get('currentPassword') } }))
      setEditing(false)
      setSaved(true)
    } catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
  }

  return <section className="form-fields" aria-label="Email nhận xác nhận đặt phòng">
    <strong>Email nhận xác nhận đặt phòng</strong>
    {error && <Alert>{error}</Alert>}
    {saved && <Alert tone="success">Đã lưu email nhận thông tin cho lần thanh toán tiếp theo.</Alert>}
    {!contact ? !error && <LoadingState /> : <>
      <span style={{ overflowWrap: 'anywhere' }}>{contact.useLoginEmail ? login : contact.maskedEmail}</span>
      <p className="small muted">Thư gồm mã QR nhận phòng, chi tiết thanh toán và bản xác nhận PDF. Đổi địa chỉ này vẫn giữ nguyên email đăng nhập.</p>
      {!contact.mailEnabled && <Alert tone="warning">Khách sạn chưa bật gửi email. Bạn vẫn có thể mở mã QR trong Kỳ nghỉ của tôi.</Alert>}
      {editing ? <form className="form-fields" onSubmit={save}>
        <Field label="Email nhận thông tin" name="notificationEmail" type="email" autoComplete="email" required maxLength={255} />
        <Field label="Nhập lại email" name="repeatEmail" type="email" autoComplete="off" required maxLength={255} />
        <Field label="Mật khẩu tài khoản SmartHotel" name="currentPassword" type="password" autoComplete="current-password"
          hint="Dùng mật khẩu đăng nhập SmartHotel. Không nhập mật khẩu hộp thư." maxLength={72} required />
        <div className="button-row">
          <Button type="submit" busy={busy}>Lưu email</Button>
          <Button variant="ghost" disabled={busy} onClick={() => { setEditing(false); setError('') }}>Hủy</Button>
        </div>
      </form> : <Button variant="secondary" onClick={() => { setEditing(true); setSaved(false) }}>Đổi email nhận thông tin</Button>}
    </>}
  </section>
}
