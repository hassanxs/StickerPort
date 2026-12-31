# shared/

Data both the StickerPort app and StickerPort Web need: word lists and tables as JSON
(Roman Urdu words, emoji words, occasions, frames, colours).

The Android app still uses its own Kotlin copies. Until it reads these files, a change to one of
these lists must be made in both places. See `web/PLAN.md`, "Shared data".
