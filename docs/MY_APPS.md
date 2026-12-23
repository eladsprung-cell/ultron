# Your own apps and Ultron

Ultron can say "play a song in שירינוש" or "open my runner game and start" to your own apps. Each app must first be updated once. Copy the prompt of an app from below into Claude Code **in that app's own repository**.

## The link format, version 1

```
ultron-app://play?v=1&q=words
ultron-app://search?v=1&q=words
ultron-app://start?v=1
ultron-app://open?v=1
```

| Part | Rule |
|---|---|
| Verb | Only `open`, `play`, `search` and `start`. There is no verb that deletes, changes an account or returns data, and none may be added |
| `v` | Always `1`. An app ignores a version it does not know and just opens |
| `q` | Up to 200 letters of plain text. It is only searched for, never run, never put in a file path or a database command |
| Sending | Ultron always names the app that gets the link, so no other app sees it |
| Asking what is supported | An app has one filter in its manifest for each verb it supports. Android itself tells Ultron. Nothing runs |
| Kind | `app.ultron.kind` in the manifest: `music` or `runner`. With two runners installed, Ultron asks which one |
| Names | `app.ultron.names`: other names for the app, with commas |
| Fallback | An app that does not support a verb is only opened, and Ultron says so |

Any app on the phone can send such a link, not only Ultron. That is why an app must treat it like text from a stranger.

**The Vault gets no prompt.** Ultron may open it like from the home screen, and nothing more. This is enforced in Ultron, also if The Vault ever declares these links.

## Prompt for שירינוש

```
Add support for links from my voice assistant Ultron to this app. Read the code first and use the parts that already exist.

1. In AndroidManifest.xml, add an exported activity (or use the main one) with a separate intent filter for each verb: action VIEW, category DEFAULT, data scheme "ultron-app" with host "open", "play" and "search". No BROWSABLE category, so web pages cannot use it.
2. In the same activity add meta-data: app.ultron.kind = "music", and app.ultron.names = "Shirinush,שירינוש".
3. ultron-app://play?v=1&q=words : find the song that fits best with the app's existing search and play it. If nothing fits, show the search with these words and a short message. ultron-app://search?v=1&q=words : show the search with these words. ultron-app://open?v=1 : just open.
4. Handle the link both when the app starts and when it is already open (onNewIntent). Do not run the same link again after turning the phone.
5. Safety: accept only the scheme, these three hosts and v=1. Cut q to 200 characters, remove control characters, and use it only as search text. Never use it in a file path, a web address or raw SQL. A link must never delete, change settings or an account, buy, or show private data. Anything unknown just opens the app.
6. Do not start a download or use mobile data without the same question the app normally asks.
7. Tests: each verb, a missing q, a very long q, an unknown host, a wrong version, and Hebrew words.

At the end tell me how to check it with adb, for example:
adb shell am start -a android.intent.action.VIEW -d "ultron-app://play?v=1\&q=test"
Tell me honestly what you could not test.
```

## Prompt for FreeMusicPlayer

```
Add support for links from my voice assistant Ultron to this app. Read the code first and use the parts that already exist.

1. In AndroidManifest.xml, add an exported activity (or use the main one) with a separate intent filter for each verb: action VIEW, category DEFAULT, data scheme "ultron-app" with host "open", "play" and "search". No BROWSABLE category, so web pages cannot use it.
2. In the same activity add meta-data: app.ultron.kind = "music", and app.ultron.names = "FreeMusicPlayer,Free Music Player,פרי מיוזיק פלייר".
3. ultron-app://play?v=1&q=words : look for the words in song, artist, album and playlist names, and play the best match. If nothing fits, show the search with these words and a short message. ultron-app://search?v=1&q=words : show the search with these words. ultron-app://open?v=1 : just open.
4. Handle the link both when the app starts and when it is already open (onNewIntent). Do not run the same link again after turning the phone. If the permission to read music is missing, ask for it like the app normally does, and then continue.
5. Safety: accept only the scheme, these three hosts and v=1. Cut q to 200 characters, remove control characters, and use it only as search text. Never use it in a file path, a web address or raw SQL. A link must never delete, change settings or an account, buy, or show private data. Anything unknown just opens the app.
6. Tests: each verb, a missing q, a very long q, an unknown host, a wrong version, and Hebrew words.

At the end tell me how to check it with adb, and tell me honestly what you could not test.
```

If the app is not an Android app (for example a web page), Claude Code should say so and stop: these links work only between Android apps.

## Prompt for the first runner game

```
Add support for links from my voice assistant Ultron to this game. Read the code first and use the parts that already exist.

1. In AndroidManifest.xml, add an exported activity (or use the main one) with a separate intent filter for each verb: action VIEW, category DEFAULT, data scheme "ultron-app" with host "open" and "start". No BROWSABLE category, so web pages cannot use it.
2. In the same activity add meta-data: app.ultron.kind = "runner", and app.ultron.names = the name of this game in Hebrew and in English, with a comma between them.
3. ultron-app://start?v=1 : skip the menu and start a new run. If a run is already going or paused, do not throw it away: continue it. Show the normal countdown if there is one. ultron-app://open?v=1 : just open.
4. Handle the link both when the game starts and when it is already open (onNewIntent). Do not start again after turning the phone.
5. Safety: accept only the scheme, these two hosts and v=1, and ignore everything else in the link. A link must never delete a score, change settings, buy or spend coins. Anything unknown just opens the game.
6. If this is not a native Android project (Unity, Godot, a web page in an app), do the same in the way that engine receives links, and tell me what you used.
7. Tests: start from a closed game, from the menu, in the middle of a run, an unknown host and a wrong version.

At the end tell me how to check it with adb, and tell me honestly what you could not test.
```

## Prompt for the second runner game

The same prompt, in the repository of the second game. Give it a different name in `app.ultron.names`, so that you can say which one you want:

```
Add support for links from my voice assistant Ultron to this game. Read the code first and use the parts that already exist.

1. In AndroidManifest.xml, add an exported activity (or use the main one) with a separate intent filter for each verb: action VIEW, category DEFAULT, data scheme "ultron-app" with host "open" and "start". No BROWSABLE category, so web pages cannot use it.
2. In the same activity add meta-data: app.ultron.kind = "runner", and app.ultron.names = the name of this game in Hebrew and in English, with a comma between them. I have another runner game, so this name must be clearly different from it.
3. ultron-app://start?v=1 : skip the menu and start a new run. If a run is already going or paused, do not throw it away: continue it. ultron-app://open?v=1 : just open.
4. Handle the link both when the game starts and when it is already open (onNewIntent). Do not start again after turning the phone.
5. Safety: accept only the scheme, these two hosts and v=1, and ignore everything else in the link. A link must never delete a score, change settings, buy or spend coins. Anything unknown just opens the game.
6. If this is not a native Android project (Unity, Godot, a web page in an app), do the same in the way that engine receives links, and tell me what you used.
7. Tests: start from a closed game, from the menu, in the middle of a run, an unknown host and a wrong version.

At the end tell me how to check it with adb, and tell me honestly what you could not test.
```
