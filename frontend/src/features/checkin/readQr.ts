import jsQR from 'jsqr'

export function decodePixels(pixels: ImageData) {
  return jsQR(pixels.data, pixels.width, pixels.height, { inversionAttempts: 'attemptBoth' })?.data
}

export function readFrame(canvas: HTMLCanvasElement, source: CanvasImageSource, width: number, height: number, max: number) {
  if (!width || !height) return
  const scale = Math.min(1, max / Math.max(width, height))
  canvas.width = Math.max(1, Math.round(width * scale))
  canvas.height = Math.max(1, Math.round(height * scale))
  const ctx = canvas.getContext('2d', { willReadFrequently: true })
  if (!ctx) throw new Error('Thiết bị không hỗ trợ đọc ảnh.')
  ctx.drawImage(source, 0, 0, canvas.width, canvas.height)
  return decodePixels(ctx.getImageData(0, 0, canvas.width, canvas.height))
}

export async function readQrFile(file: File) {
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type) || file.size > 10 * 1024 * 1024) {
    throw new Error('Chọn ảnh PNG, JPG hoặc WebP tối đa 10 MB.')
  }
  const url = URL.createObjectURL(file)
  try {
    const image = new Image()
    image.src = url
    await image.decode().catch(() => { throw new Error('Không đọc được ảnh. Vui lòng chọn ảnh khác.') })
    const text = readFrame(document.createElement('canvas'), image, image.naturalWidth, image.naturalHeight, 1800)
    if (!text) throw new Error('Không tìm thấy mã QR. Hãy chọn ảnh rõ nét, có đủ bốn góc mã.')
    return text
  } finally { URL.revokeObjectURL(url) }
}
