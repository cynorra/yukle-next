// Keep the registration used by NotificationBell without third-party scripts.
self.addEventListener('install', event => event.waitUntil(self.skipWaiting()))
self.addEventListener('push', event => {
  if (!event.data) return
  let message
  try { message = event.data.json() } catch { return }
  if (typeof message?.title !== 'string') return
  event.waitUntil(self.registration.showNotification(message.title, {
    body: typeof message.body === 'string' ? message.body : '',
  }))
})
