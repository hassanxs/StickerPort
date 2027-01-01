// StickerPort Web's service worker: it only shows occasion reminders (Web Push) and opens the
// site when one is tapped. It caches nothing.
self.addEventListener("push", (event) => {
  let note = {};
  try {
    note = event.data ? event.data.json() : {};
  } catch {
    note = {};
  }
  const title = note.title || "StickerPort";
  event.waitUntil(
    self.registration.showNotification(title, {
      body: note.body || "",
      icon: "/icon-192.png",
      badge: "/badge-96.png",
      tag: note.tag || "occasion",
      data: { url: note.url || "/#make" },
    }),
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const url = new URL(event.notification.data?.url || "/#make", self.location.origin);
  if (url.origin !== self.location.origin) return; // only ever opens this site
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((windows) => {
      for (const w of windows) {
        if ("focus" in w) {
          w.navigate(url.href);
          return w.focus();
        }
      }
      return self.clients.openWindow(url.href);
    }),
  );
});
