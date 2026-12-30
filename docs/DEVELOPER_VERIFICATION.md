# Android developer verification

Read on 2026-12-22 from Google's [guide](https://developer.android.com/developer-verification/guides), [questions and answers](https://developer.android.com/developer-verification/guides/faq), [overview](https://developer.android.com/developer-verification) and [limited distribution](https://developer.android.com/developer-verification/guides/limited-distribution) pages.

## What changes

- **Since 30 September 2026:** checks for apps from participating stores in Brazil, Indonesia, Singapore and Thailand. Google says apps installed from an APK are not affected in this step.
- **In 2027:** all apps on certified phones, everywhere. Google gives no exact date. Israel is part of this step.
- After that, an app that is not registered can be installed **or updated** only with the "advanced flow" or with a computer (ADB).
- Google does not say what happens to an unregistered app that is already installed, only that its updates fail.

## The options

| | Limited distribution | Full distribution | No registration |
|---|---|---|---|
| For | Hobbyists and students | Wide distribution | |
| Price | Free | $25 | Free |
| Government ID | No | Yes | No |
| Phones | Up to 50 | No limit given | No limit |
| What a friend does | Accepts an invitation by link or QR code | Nothing special | The advanced flow, once: developer mode, a short check, a restart, a wait of 24 hours, then a fingerprint or PIN |

## Recommendation

**Limited distribution**, if there are up to 50 phones. It is free, needs no ID and keeps updates working. Full distribution costs money, so it does not fit the rule that everything is free.

There is no need to hurry, but it should be done before the 2027 step.

## The name is refused (2026-12-30)

The user opened the free limited account. It refuses `app.ultron.assistant`: "You can only register new package names that have never been seen before on Android using a limited distribution account." The app is already on phones, so the recommendation above does not work with today's name. What is left:

- **A new application ID** for 2.x, registered before any phone has seen it. To Android it is another app: everybody installs it once and moves their data with a backup. The backup has no alarms, reminders, chats, API key or smart home connections. The watch app needs the same new ID.
- **Keep the name.** From some day in 2027 each phone needs the "advanced flow" once.
- **Full distribution:** $25 and an ID. Not free, so not used.

The user decides. Until then the ID stays, and no build with another ID may be installed or published anywhere.

## Your steps (Claude does not do these)

Read again on 2026-12-30. The free account needs: a Google account with 2-step verification, a Google payments profile (legal name and address), and a contact email. No government ID. Google's page does not mention a card. If it asks for one, stop.

The SHA-256 fingerprint of the signing key, which the console asks for (it is public, it is in every APK):
`BD:AD:E1:E4:2A:61:AD:DB:76:C6:B6:72:D8:6E:29:6B:EC:62:4D:D1:21:63:E5:3D:E3:AB:D2:88:7C:B6:A7:46`


1. Open the Android Developer Console from Google's guide above and choose the limited distribution account.
2. Register the package name `app.ultron.assistant`.
3. Google asks for an APK signed with the permanent key, as proof of ownership. Claude can help to prepare it. Never paste the key or its password in a chat.
4. Invite each friend. Google's pages do not say how a phone is removed or replaced, so invite only phones that will really be used.
