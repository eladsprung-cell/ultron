# Stickers for WhatsApp

Ultron draws two packs on the phone, without internet: 12 moods and forms of its core, each in Hebrew and in English. The drawings come from `portrait` in `UltronCore.kt`, so they are original.

## WhatsApp's rules

| Rule | Ultron |
|---|---|
| WebP, exactly 512 x 512 | the same |
| 3 to 30 stickers in a pack | 24 |
| A pack is all still or all moving | two packs |
| Still: at most 100 KB. Moving: at most 500 KB | the quality goes down until it fits |
| Moving: each picture at least 8 ms, all together at most 10 seconds | 14 pictures of 90 ms |
| Small picture of the pack: 24 to 512 pixels, at most 50 KB | 96 x 96 PNG |
| 1 to 3 emoji for each sticker | 1 |
| The content provider is guarded by `com.whatsapp.sticker.READ` | the same |

Read on 2026-12-23 in WhatsApp's own sample code, in the copies inside two npm packages (`react-native-whatsapp-stickers-android` 1.0.4 and `react-native-wa-stickers-animated` 2.0.18, the newest from December 2023). A web search confirmed the sizes, the 10 seconds and the 3 to 30. WhatsApp's own help page (faq.whatsapp.com) could not be opened from the build computer, so newer rules may exist. WhatsApp checks a pack when it is added, and the screen says when it refuses.

## How it is made

Android can write only still WebP files. `MovingWebp` joins them into one that moves, by the public format of the file. The packs are drawn once, when the user asks, into Ultron's own files. Raise `StickerFiles.VERSION` when the drawings change.
