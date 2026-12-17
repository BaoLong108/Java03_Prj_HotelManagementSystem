// Illustrative SmartHotel locations. Prices, photos and availability belong to the room type in the API.
export const hotels = [
  { code: 'SH', city: 'Đà Nẵng', name: 'Sông Hàn', address: 'Đường Bạch Đằng, gần Cầu Rồng, Hải Châu, Đà Nẵng', lat: 16.06296, lng: 108.22355 },
  { code: 'MK', city: 'Đà Nẵng', name: 'Mỹ Khê', address: 'Đường Võ Nguyên Giáp, biển Mỹ Khê, Ngũ Hành Sơn, Đà Nẵng', lat: 16.0539, lng: 108.2475 },
  { code: 'HN', city: 'Hà Nội', name: 'Hồ Gươm', address: 'Phố Hàng Khay, Hoàn Kiếm, Hà Nội', lat: 21.02472, lng: 105.8524 },
  { code: 'NT', city: 'Nha Trang', name: 'Vịnh Nha Trang', address: 'Đường Trần Phú, Lộc Thọ, Nha Trang', lat: 12.2367, lng: 109.1963 },
  { code: 'VT', city: 'Vũng Tàu', name: 'Bãi Sau', address: 'Đường Thùy Vân, Bãi Sau, Vũng Tàu', lat: 10.3403, lng: 107.0947 },
  { code: 'SG', city: 'TP. Hồ Chí Minh', name: 'Đồng Khởi', address: 'Đường Đồng Khởi, Quận 1, TP. Hồ Chí Minh', lat: 10.7747, lng: 106.7033 },
]

export function hotelFor(code?: string | null) {
  return hotels.find(hotel => hotel.code === code) ?? hotels[0]
}
