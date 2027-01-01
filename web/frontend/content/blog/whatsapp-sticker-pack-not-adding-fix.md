---
title: WhatsApp sticker pack not adding? 8 fixes that work
h1: WhatsApp sticker pack won't add? Here's why, and how to fix it
description: A sticker pack that won't go into WhatsApp almost always breaks one of a few rules. Check these eight causes and fix each one in a minute.
date: 2027-01-01
guide: make-whatsapp-stickers
tags: WhatsApp, fix, troubleshooting
---

You tap **Add to WhatsApp** and nothing happens, or WhatsApp says the pack can't be added. It's frustrating, but the cause is almost always one of a short list. WhatsApp checks every pack against fixed rules, and one sticker that breaks a rule can stop the whole pack.

Go through these in order.

## 1. WhatsApp needs updating

Old versions of WhatsApp don't understand animated stickers or newer pack details. Update WhatsApp from your app store, then try again. If you use **WhatsApp Business**, make sure the sticker app offers to add the pack to WhatsApp Business, not only to WhatsApp.

## 2. The pack has fewer than 3 or more than 30 stickers

A WhatsApp pack must have **at least 3** and **at most 30** stickers. A pack of 2 is refused, and so is a pack of 31. StickerPort splits bigger packs into several WhatsApp packs automatically, and asks for at least 3 stickers before it makes a pack.

## 3. A sticker isn't 512 by 512 pixels

Every sticker must be exactly **512 × 512 pixels**. A photo straight from your camera is much bigger. Sticker makers resize it for you; if you made the file yourself, it probably needs resizing.

## 4. A sticker file is too big

This is the most common cause:

| Kind | Size limit |
|---|---|
| Still sticker | 100 KB |
| Animated sticker | 500 KB |
| Tray icon (the pack's small picture) | 50 KB, 96 × 96 pixels |

Animated stickers made from long or busy videos often go over 500 KB. StickerPort checks each sticker against these limits and makes it smaller when needed. If you make stickers elsewhere, lower the quality or shorten the clip.

## 5. An animated sticker is longer than 10 seconds

Animated stickers can last **up to 10 seconds**. Longer clips are refused. In StickerPort, tap **Trim** on a video to choose up to 10 seconds.

## 6. The pack mixes still and animated stickers

A WhatsApp pack is either **all still** or **all animated**. Mixing them breaks the pack. StickerPort handles this for you: when a pack has both, still pictures are kept as pictures held over two frames, so they fit in the animated pack.

## 7. The file was opened with the wrong app

A `.wastickers` file is just a container. On Android, it needs an app that reads it and hands it to WhatsApp, such as the [StickerPort Android app](/api/app/download). If your phone opens it with a file manager or a ZIP app, nothing gets added. Long-press the file, choose **Open with**, and pick the sticker app.

## 8. The pack is already added

If a pack with the same identity is already in WhatsApp, adding it again may do nothing. Open WhatsApp's sticker panel, remove the old version under **My stickers**, then add it again.

## Still stuck?

- Restart your phone. It sounds too simple, but it fixes a surprising number of cases where WhatsApp doesn't notice a new pack.
- Make sure your phone has free storage.
- Try converting the pack again at **Small** quality, which makes the smallest files.

If a pack from StickerPort still won't add, [tell us on GitHub](https://github.com/hassanxs/StickerPort/issues) which pack it was, so we can fix it for everyone.
