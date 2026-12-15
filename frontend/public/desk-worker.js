/* global self, URL, fetch, Response */
// Staff operations must always reach the server. Never cache guests or replay a mutation.
self.addEventListener('fetch', event => {
  const request = event.request
  if (request.mode !== 'navigate' || !new URL(request.url).pathname.startsWith('/staff/')) return
  event.respondWith(fetch(request).catch(() => new Response(
    '<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Lễ tân</title><main style="font:16px system-ui;color:#193840;margin:12vw 8vw"><h1>Mất kết nối</h1><p>Cần kết nối tới khách sạn để nhận hoặc trả phòng.</p><a href="">Thử lại</a></main></html>',
    { status: 503, headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' } }
  )))
})
