import { useState } from 'react'
import { apiAssetUrl } from '../../shared/api/client'
import { Alert, Badge, Button, Card, Dialog, PageHeader, Skeleton } from '../../shared/ui'
import { formatDate } from '../booking/types'
import { create, useStayResource } from './useStayResource'
import './stay.css'

type Review = { id: number; rating: number; body: string; submittedAt: string; roomType: string; photos: number; hidden: boolean; reply: string | null }
type Page = { items: Review[]; count: number; average: number }
const admin = '/api/v1/admin/reviews'
const stars = ['Rất tệ', 'Chưa hài lòng', 'Bình thường', 'Hài lòng', 'Tuyệt vời']

export function GuestReview({ code }: { code: string }) {
  const path = '/api/v1/bookings/' + encodeURIComponent(code) + '/review'
  const { data, busy, error, run, refresh } = useStayResource<Review[]>(path)
  const [rating, setRating] = useState(0)
  const [sent, setSent] = useState(false)
  const [fileError, setFileError] = useState('')
  return <Card className="stay-stack">
    <h2>{sent || data?.length ? 'Cảm ơn bạn đã đánh giá' : 'Kỳ nghỉ của bạn thế nào?'}</h2>
    {error && <Alert>{error} <Button variant="ghost" onClick={refresh}>Tải lại</Button></Alert>}
    {!data && !error && <Skeleton lines={2} />}
    {data?.[0] ? <ReviewBody item={data[0]} /> : data && !sent && <form className="stay-stack" onSubmit={async e => {
      e.preventDefault()
      const form = new FormData(e.currentTarget)
      if (!(form.get('photos') as File)?.size) form.delete('photos')
      if (await run(() => create(path, form))) setSent(true)
    }}>
      <div className="stay-rating" role="group" aria-label="Số sao">
        {stars.map((text, i) => <button type="button" key={text} aria-label={i + 1 + ' sao'} aria-pressed={rating === i + 1}
          className={i < rating ? 'star-on' : ''} onClick={() => setRating(i + 1)}>★</button>)}
        <span>{stars[rating - 1]}</span>
      </div>
      <input type="hidden" name="rating" value={rating} />
      <label>Nhận xét<textarea name="body" required rows={3} maxLength={1000} placeholder="Điều bạn yêu thích hoặc mong khách sạn cải thiện…" /></label>
      <label>Ảnh kỳ nghỉ (tùy chọn)<input type="file" name="photos" multiple accept="image/png,image/jpeg" onChange={e => {
        const files = Array.from(e.target.files ?? [])
        setFileError(files.length > 3 || files.some(f => f.size > 5242880) ? 'Chọn tối đa 3 ảnh, mỗi ảnh tối đa 5 MB.' : '')
      }} /></label>
      {fileError && <Alert>{fileError}</Alert>}
      <p className="small muted">Tối đa 3 ảnh JPEG hoặc PNG, mỗi ảnh 5 MB. Bài viết được đăng ngay dưới tên “Khách đã lưu trú”. Tránh đưa thông tin cá nhân vào nhận xét và ảnh.</p>
      <Button type="submit" disabled={!rating || !!fileError} busy={busy}>Đăng đánh giá</Button>
    </form>}
  </Card>
}

function ReviewBody({ item }: { item: Review }) {
  const [photo, setPhoto] = useState('')
  return <div className="stay-stack">
    <div className="stay-row"><strong>Khách đã lưu trú · {item.roomType}</strong><span className="muted">{formatDate(item.submittedAt)}</span></div>
    <div className="stay-tools"><span className="guest-stars" aria-label={item.rating + ' sao'}>{'★'.repeat(item.rating)}{'☆'.repeat(5 - item.rating)}</span>
      {item.hidden && <Badge tone="warning">Đang ẩn</Badge>}</div>
    <p className="stay-comment">{item.body}</p>
    {!item.hidden && item.photos > 0 && <div className="stay-tools">{Array.from({ length: item.photos }, (_, i) => {
      const src = apiAssetUrl('/api/v1/reviews/' + item.id + '/photos/' + i)
      return <button key={src} type="button" className="stay-photo" onClick={() => setPhoto(src)}>
        <img src={src} loading="lazy" alt={'Ảnh đánh giá ' + (i + 1)} /></button>
    })}</div>}
    {item.reply && <div className="stay-reply"><strong>Phản hồi từ khách sạn</strong><p className="stay-comment">{item.reply}</p></div>}
    {photo && !item.hidden && <Dialog open title="Ảnh kỳ nghỉ" className="stay-viewer" onClose={() => setPhoto('')}><img src={photo} alt="Ảnh do khách chia sẻ" /></Dialog>}
  </div>
}

export function Reviews({ typeId }: { typeId?: number }) {
  const [page, setPage] = useState(0)
  const path = typeId ? '/api/v1/rooms/' + typeId + '/reviews' : admin
  const { data, error, run, busy, refresh, clearError } = useStayResource<Page>(path + '?page=' + page)
  const [selected, setSelected] = useState<Review>()
  return <section className="stay-stack stay-reviews">
    {typeId ? <div className="stay-row"><h2>Đánh giá từ khách đã lưu trú</h2>
      {!!data?.count && <strong>{data.average.toFixed(1)} / 5 · {data.count} đánh giá</strong>}</div> :
      <PageHeader title="Đánh giá của khách" eyebrow="Chăm sóc khách hàng" description="Phản hồi công khai hoặc ẩn đánh giá vi phạm cùng ảnh đính kèm."
        action={<Button variant="secondary" onClick={refresh}>Tải lại</Button>} />}
    {error && !selected && <Alert>{error} <Button variant="ghost" onClick={refresh}>Thử lại</Button></Alert>}
    {!data && !error && <Skeleton lines={3} />}
    {data && !data.items.length && <p className="muted">Chưa có đánh giá.</p>}
    {data?.items.map(item => <Card key={item.id} className="stay-stack">
      <ReviewBody item={item} />
      {!typeId && <div className="stay-tools">
        <Button variant="secondary" disabled={busy} onClick={() => { clearError(); setSelected(item) }}>{item.reply ? 'Sửa phản hồi' : 'Phản hồi'}</Button>
        <Button variant="ghost" disabled={busy} onClick={() => void run(() => create(admin + '/' + item.id + '/visibility', { hidden: !item.hidden }))}>
          {item.hidden ? 'Hiển thị lại' : 'Ẩn đánh giá'}</Button>
      </div>}
    </Card>)}
    {data && (page > 0 || data.count > 6) && <div className="stay-tools">
      <Button variant="secondary" disabled={!page} onClick={() => setPage(page - 1)}>Trước</Button>
      <span>Trang {page + 1}</span>
      <Button variant="secondary" disabled={(page + 1) * 6 >= data.count} onClick={() => setPage(page + 1)}>Sau</Button>
    </div>}
    {selected && <Dialog open title="Phản hồi của khách sạn" onClose={() => { if (!busy) setSelected(undefined) }}>
      <form className="stay-stack" onSubmit={async e => {
        e.preventDefault()
        const text = new FormData(e.currentTarget).get('text')
        if (await run(() => create(admin + '/' + selected.id + '/reply', { text }))) setSelected(undefined)
      }}>
        {error && <Alert>{error}</Alert>}
        <label>Phản hồi<textarea name="text" required maxLength={1000} defaultValue={selected.reply || ''} rows={5} /></label>
        <Button type="submit" busy={busy}>Lưu phản hồi</Button>
      </form>
    </Dialog>}
  </section>
}
