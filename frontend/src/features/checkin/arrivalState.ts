export const arrivalLabels = {
  OCCUPIED: 'Khách trước chưa trả phòng',
  CLEANING: 'Phòng chưa dọn xong. Vui lòng kiểm tra với bộ phận buồng phòng.',
  BLOCKED: 'Phòng chưa sẵn sàng, đang được giữ hoặc bảo trì',
  CHECKED_OUT: 'Đã trả phòng',
  EARLY: 'Nhận phòng sớm',
  READY: 'Sẵn sàng nhận phòng',
  TOO_EARLY: 'Chưa đến ngày nhận phòng',
  CHECKED_IN: 'Đã nhận phòng',
  CANCELLED: 'Đặt phòng đã hủy',
  UNPAID: 'Chờ thanh toán và xác nhận',
  CLOSED: 'Đã hết thời gian nhận phòng',
  EXPIRED: 'Đã hết hạn giữ phòng',
}

export const earlyReasons = {
  EARLY_TRANSPORT: 'Chuyến bay hoặc xe đến sớm',
  GUEST_REQUEST: 'Khách đề nghị nhận sớm',
  HOTEL_ARRANGEMENT: 'Khách sạn chủ động bố trí',
  OTHER: 'Lý do khác',
}

export function earlyDuration(scheduled: string, actual: string) {
  const minutes = Math.floor((Date.parse(scheduled) - Date.parse(actual)) / 60000)
  if (minutes < 1) return 'dưới 1 phút'
  const hours = Math.floor(minutes / 60)
  return [hours && hours + ' giờ', minutes % 60 && minutes % 60 + ' phút'].filter(Boolean).join(' ')
}
