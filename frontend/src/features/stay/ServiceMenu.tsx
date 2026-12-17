import { useEffect, useState } from 'react'
import { Alert, Badge, Button, Card, Dialog, Field, PageHeader, Skeleton } from '../../shared/ui'
import { formatVnd } from '../booking/types'
import { create, useStayResource } from './useStayResource'
import './stay.css'

const categories = { FOOD: 'Món ăn', DRINK: 'Đồ uống', LAUNDRY: 'Giặt ủi', TRANSFER: 'Đưa đón' }
type MenuItem = { id: number | null; title: string; category: keyof typeof categories; unitPrice: number; active: boolean; imageJpeg?: string | null }
const initial: MenuItem = { id: null, title: '', category: 'FOOD', unitPrice: 50000, active: true }
const admin = '/api/v1/admin/service-menu'

function menuPayload(id: number | null, values: FormData) {
  const item = { id, category: values.get('category'), title: values.get('title'),
    unitPrice: Number(values.get('price')), active: values.has('active'), removeImage: values.has('removeImage') }
  const image = values.get('image') as File | null
  if (!image?.size) return item
  const upload = new FormData()
  upload.append('item', new Blob([JSON.stringify(item)], { type: 'application/json' }))
  upload.append('image', image)
  return upload
}

function ServicePhoto({ item }: { item: MenuItem }) {
  return item.imageJpeg
    ? <img className="service-photo" src={'data:image/jpeg;base64,' + item.imageJpeg} alt={item.title} loading="lazy" />
    : null
}

function ServicePhotoInput({ item }: { item: MenuItem }) {
  const [preview, setPreview] = useState('')
  const [removed, setRemoved] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview) }, [preview])

  return <div className="service-photo-input">
    <label>Ảnh dịch vụ (tùy chọn)
      <input type="file" name="image" accept="image/jpeg,image/png" onChange={e => {
        const file = e.target.files?.[0]
        const invalid = file && (!['image/jpeg', 'image/png'].includes(file.type) || !file.size || file.size > 5242880)
        const message = invalid ? 'Chọn một ảnh JPG hoặc PNG hợp lệ, tối đa 5 MB.' : ''
        e.target.setCustomValidity(message)
        setError(message)
        setPreview(file && !invalid ? URL.createObjectURL(file) : '')
        if (file) setRemoved(false)
      }} />
    </label>
    {error ? <Alert>{error}</Alert> : <small className="muted">JPG hoặc PNG, tối đa 5 MB.</small>}
    {preview ? <img className="service-photo" src={preview} alt="Xem trước ảnh dịch vụ" />
      : item.imageJpeg && <>
        {!removed && <ServicePhoto item={item} />}
        <label><input type="checkbox" name="removeImage" checked={removed} onChange={e => setRemoved(e.target.checked)} /> Gỡ ảnh hiện tại</label>
      </>}
  </div>
}

export function ServiceMenu({ path, disabled, onOrder }: { path?: string; disabled?: boolean; onOrder?: () => void }) {
  const { data, error, busy, run, refresh, clearError } = useStayResource<MenuItem[]>(path ? path + '/menu' : admin)
  const [selected, select] = useState<MenuItem>()
  const [quantity, setQuantity] = useState(1)
  const [key, setKey] = useState('')
  const [filter, setFilter] = useState('')
  const [success, setSuccess] = useState('')
  const items = data?.filter(item => !filter || item.category === filter)
  function open(item: MenuItem) {
    clearError()
    setKey(crypto.randomUUID())
    setQuantity(1)
    setSuccess('')
    select(item)
  }
  async function submit(form: HTMLFormElement) {
    if (!selected) return
    const values = new FormData(form)
    const ok = await run(() => path ? create(path + '/orders', {
      key, menuId: selected.id, unitPrice: selected.unitPrice, quantity, note: values.get('note'),
    }) : create(admin, menuPayload(selected.id, values)))
    if (ok) {
      if (!path && filter && filter !== values.get('category')) setFilter('')
      select(undefined)
      setSuccess(path ? 'Đã gửi yêu cầu. Bạn có thể theo dõi trong sổ chi phí.' : 'Đã lưu dịch vụ.')
      onOrder?.()
    }
  }
  return <section className="stay-stack">
    {path ? <div className="stay-row"><h2>Gọi dịch vụ</h2><Button variant="ghost" onClick={refresh}>Tải lại</Button></div>
      : <PageHeader title="Danh mục dịch vụ" eyebrow="Quản trị" description="Giá mới chỉ áp dụng cho yêu cầu gửi sau khi lưu."
        action={<Button onClick={() => open(initial)}>Thêm dịch vụ</Button>} />}
    {error && !selected && <Alert>{error} <Button variant="ghost" onClick={refresh}>Tải lại</Button></Alert>}
    {success && <Alert tone="success">{success}</Alert>}
    <div className="stay-tools">{Object.entries({ '': 'Tất cả', ...categories }).map(([value, title]) =>
      <button type="button" className="stay-chip" key={value} aria-pressed={filter === value} onClick={() => setFilter(value)}>{title}</button>)}</div>
    {!data && !error && <Skeleton lines={5} />}
    {items && !items.length && <p className="muted">Chưa có dịch vụ trong nhóm này.</p>}
    <div className="stay-menu">{items?.map(item => <Card className="stay-stack" key={item.id}>
      <ServicePhoto item={item} />
      <div className="stay-row"><span className="eyebrow">{categories[item.category]}</span>{!item.active && <Badge>Tạm ngưng</Badge>}</div>
      <h3>{item.title}</h3>
      <div className="stay-row"><strong>{formatVnd(item.unitPrice)}</strong>
        <Button variant="secondary" disabled={disabled} aria-label={(path ? 'Chọn ' : 'Sửa ') + item.title} onClick={() => open(item)}>{path ? 'Chọn' : 'Sửa'}</Button></div>
    </Card>)}</div>
    {selected && <Dialog open title={path ? selected.title : selected.id ? 'Sửa dịch vụ' : 'Thêm dịch vụ'} onClose={() => { if (!busy) select(undefined) }}>
      <form className="stay-stack" onSubmit={e => { e.preventDefault(); void submit(e.currentTarget) }}>
        {error && <Alert>{error}</Alert>}
        {path ? <>
          <ServicePhoto item={selected} />
          <Field label="Số lượng" type="number" required min={1} max={30} value={quantity || ''} onChange={e => setQuantity(Number(e.target.value))} />
          <label>Ghi chú cho nhân viên<textarea name="note" maxLength={300} rows={3}
            placeholder={selected.category === 'TRANSFER' ? 'Giờ, điểm đón và số hiệu chuyến bay' : 'Thời gian, yêu cầu riêng…'} /></label>
          <div className="stay-row"><span>Tạm tính</span><strong>{formatVnd(quantity * selected.unitPrice)}</strong></div>
          <p className="small muted">Chỉ tính phí khi khách sạn hoàn thành dịch vụ.</p>
        </> : <>
          <label>Nhóm dịch vụ<select name="category" defaultValue={selected.category}>{Object.entries(categories).map(([k,v]) => <option key={k} value={k}>{v}</option>)}</select></label>
          <Field label="Tên dịch vụ và đơn vị" name="title" maxLength={100} required defaultValue={selected.title} />
          <Field label="Đơn giá (₫)" name="price" required type="number" min={5000} max={100000000} defaultValue={selected.unitPrice} />
          <ServicePhotoInput item={selected} />
          <label><input type="checkbox" name="active" defaultChecked={selected.active} /> Đang phục vụ</label>
        </>}
        <Button type="submit" busy={busy} disabled={disabled}>{path ? 'Gửi yêu cầu' : 'Lưu dịch vụ'}</Button>
      </form>
    </Dialog>}
  </section>
}
