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

## Your steps (Claude does not do these)

1. Open the Android Developer Console from Google's guide above and choose the limited distribution account.
2. Register the package name `app.ultron.assistant`.
3. Google asks for an APK signed with the permanent key, as proof of ownership. Claude can help to prepare it. Never paste the key or its password in a chat.
4. Invite each friend. Google's pages do not say how a phone is removed or replaced, so invite only phones that will really be used.
