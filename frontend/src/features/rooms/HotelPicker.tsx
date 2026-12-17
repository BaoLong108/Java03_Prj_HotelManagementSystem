import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { hotelFor, hotels } from './hotels'
import 'leaflet/dist/leaflet.css'
import './hotelPicker.css'

const cities = [...new Set(hotels.map(hotel => hotel.city))]
type Props = { code?: string; choose: (code: string) => void }

export function CityField({ code, choose }: Props) {
  return <label className="field destination-city"><span>Điểm đến</span>
    <select aria-label="Điểm đến" value={hotelFor(code).city}
      onChange={event => choose(hotels.find(item => item.city === event.target.value)!.code)}>
      {cities.map(city => <option key={city}>{city}</option>)}
    </select></label>
}

export function HotelPicker({ code, choose }: Props) {
  const selected = hotelFor(code)
  const options = hotels.filter(hotel => hotel.city === selected.city)
  return <section aria-label="Chọn khách sạn" className="hotel-picker">
    <div className="hotel-options">
      <div className="hotel-heading"><strong>{selected.city}</strong>
        <span>{options.length} khách sạn · 5 sao</span></div>
      {options.map((hotel, index) => <button type="button" key={hotel.code} className="hotel-option"
        aria-pressed={hotel === selected} onClick={() => choose(hotel.code)}>
        <span className="hotel-number">{index + 1}</span>
        <span><strong>SmartHotel {hotel.name}</strong><small>{hotel.address}</small></span>
        <span className="hotel-radio" aria-hidden="true" />
      </button>)}
    </div>
    <div className="hotel-map">
      <HotelMap key={selected.code} code={selected.code} choose={choose} />
      <a target="_blank" rel="noopener noreferrer" href={`https://www.google.com/maps/search/?api=1&query=${selected.lat},${selected.lng}`}>
        Xem SmartHotel {selected.name} trên Google Maps ↗
      </a>
    </div>
  </section>
}

function HotelMap({ code, choose }: Props) {
  const onPick = useEffectEvent(choose)
  const element = useRef<HTMLDivElement>(null)
  const [failed, setFailed] = useState(false)
  const selected = hotelFor(code)
  useEffect(() => {
    const node = element.current
    if (!node || !node.clientWidth) return
    let disposed = false
    let destroy: (() => void) | undefined
    import('leaflet').then(L => {
      if (disposed) return
      const map = L.map(node, { scrollWheelZoom: false, attributionControl: false })
      destroy = () => map.remove()
      L.control.attribution({ prefix: false }).addTo(map)
      const tiles = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19, attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a>',
      })
      let loaded = false
      tiles.on('tileload', () => { loaded = true })
      tiles.on('load', () => { if (!loaded && !disposed) setFailed(true) })
      tiles.addTo(map)
      const bounds = L.latLngBounds([])
      hotels.filter(item => item.city === selected.city).forEach((hotel, index) => {
        const position = L.latLng(hotel.lat, hotel.lng)
        bounds.extend(position)
        const icon = L.divIcon({ className: 'hotel-pin' + (selected === hotel ? ' active' : ''),
          html: String(index + 1), iconSize: [32, 32] })
        L.marker(position, { icon, title: 'SmartHotel ' + hotel.name, keyboard: true })
          .on('click', () => onPick(hotel.code)).addTo(map)
      })
      map.fitBounds(bounds, { padding: [35, 32], maxZoom: 15 })
    }).catch(() => { if (!disposed) setFailed(true) })
    return () => { disposed = true; destroy?.() }
  }, [selected])
  return <div className="hotel-map-frame" aria-label={`Bản đồ khách sạn tại ${selected.city}`}>
    <div ref={element} />
    {failed && <p>Không tải được bản đồ. Bạn vẫn có thể chọn khách sạn theo địa chỉ.</p>}
  </div>
}
