# Ultron to Ultron

"Tell Dani's Ultron that I'm outside" / "תגיד לאולטרון של דני שאני בחוץ". Code: `core/friends/`.

## How the message travels

Compared in December 2026, from the official pages:

| Option | Free, no card | Wakes a sleeping phone | Problem |
|---|---|---|---|
| **ntfy.sh** (chosen) | Yes. No account, no key. 250 messages a day, 4 KB each, kept for 12 hours | With an open connection in a foreground service. Without it, only when Android lets the app look | The connection needs a small permanent notification |
| Firebase Cloud Messaging | Receiving is free | Yes, best of all | [Sending](https://firebase.google.com/docs/cloud-messaging/server) needs a secret server key on a trusted server. It must never be in an app, so we would have to run a server |
| SMS | No, costs money for each message | Yes | Not encrypted |
| Directly between the phones | Yes | No | Works only near each other or on the same Wi-Fi |

A dead ntfy.sh would stop this feature and nothing else. The address is in one place (`AppModule.kt`), and ntfy is open source, so another server can replace it.

## Encryption

Google's [Tink](https://developers.google.com/tink) library, nothing of our own: HPKE (RFC 9180, X25519, AES-256-GCM) locks each message for one phone, and Ed25519 signs it. The keys are made on the phone and saved with Android Keystore.

- The server sees: random box names, locked bytes, their size, the time and the internet addresses of both phones.
- The server does not see: names, texts, who is a friend of whom by name.
- Connecting: a code of 12 letters, also as a QR code, for ten minutes and one person. The public keys are locked with the code (PBKDF2, 600,000 rounds). Both people then see the same 20 digits. If they differ, someone is in the middle.
- Limited: if someone takes the key out of a phone and also recorded old locked messages for that phone, they can open them. A protocol like Signal's prevents that, but it has no simple, free library for this use.

## Rules in the code

- A message is only shown and read aloud. It never reaches the commands, the chat or the AI (`FriendLink` has no link to them).
- Both people must agree. Each friend has a private box, a message with a wrong signature is dropped, and so is a copy or anything older than 13 hours.
- 300 letters, 6 messages a minute, not the same text twice in a minute.
- Read aloud only if: the friend is set to "read aloud", the phone is not silent, on vibrate, in Do Not Disturb, in quiet hours or in a call, Ultron is not in a conversation, the message is under two minutes old, and the phone is unlocked (or the user allowed it). Codes are never read aloud.
- "Arrived" is sent by the other phone after it showed the message. "Read aloud" only after the voice finished. Nobody can know if a person really listened.
- Off in Kids Mode. Not in the backup, because it holds keys: a new phone connects again.

## Not tested

Two real phones, the real ntfy.sh server, a phone that slept for hours, and the battery. The tests use two pretend phones and a pretend server that answers like ntfy's documentation.
