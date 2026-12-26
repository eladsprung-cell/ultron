# Galaxy Watch

Built on 2026-12-26 in the module `wear`, version 2.5.0. Not released, and **never tried on a real watch**. The user has a Galaxy Watch 7 (Wear OS).

## What it does

- A tap on the core, the tile or the complication opens the watch's own speech screen. Typing works too.
- The words go to the phone, run through the same `ChatEngine`, registry and questions, and the answer appears on the watch. It is read aloud on the watch, on the phone, or not at all (Settings > Smart extras > Ultron on the watch).
- Off by default. Off in Kids Mode.

## How it is built

- `watchlink/`: the messages, one file that both apps are built from.
- Phone: `core/watch/WatchService` (started by Google Play services, no permanent service) and `WatchLink`. `ChatEngine.fromWatch` starts the turn, and `turns` shows whether the state is still about it.
- Watch: `wear/`. `Session` holds one talk in memory, `Wrist` gives the proof, `Surfaces` has the tile and the complication. It asks for no permission.
- Google only delivers messages between apps with the same application ID and the same signature. So a debug watch app does not talk to a released phone app.
- The version comes from `app/build.gradle.kts`. The version code is 1,000,000 higher.

## Safety

- A yes counts only with proof: the watch has a screen lock, is unlocked, and its sensor says it is on the wrist. This is checked again at the moment of the yes. No sensor or no lock means no proof.
- Without proof, the question opens on the phone only, a spoken "yes" from the watch does not count, private answers stay on the phone, and even a clear command that normally needs no question ("harmless" in the registry) asks.
- A yes counts only for the question that this watch was shown. An old question or another watch does not count.
- The watch gets only what belongs to its own request, never the rest of the chat.
- Nothing is saved on the watch except its language. The answer is forgotten when the screen goes off or the app is left. An open question is then closed as "stop".
- Nothing listens all the time on the watch. "Hey Ultron" stays on the phone.

## Limits

- Speech: the watch's own speech screen decides. It hears one language at a time, chosen with the button on the first screen. It is not known how well a Galaxy Watch hears Hebrew.
- Voice: when the watch has no Hebrew voice, it says so and only shows the text. Then choose "On the phone".
- When the phone is locked, commands that need an open phone wait until it is unlocked.
- Installing needs a computer (`release/WATCH.md`), also for every update, because Ultron is not on Google Play. The updater inside the phone app does not update the watch.
- The names of Samsung's menus in `release/WATCH.md` were not checked on a watch.
- Battery was not measured. By design it costs nothing while closed: the tile and the complication never refresh by themselves.

## Releasing

`android.yml` builds and signs it together with the phone app, from 2.5.0, and publishes it as its own prerelease `watch-<version>`. **Never add it to the phone's release: the updater of every phone app expects exactly one APK there.**

## Official pages

- https://developer.android.com/training/wearables/data/overview (free, encrypted, same name and signature)
- https://developer.android.com/training/wearables/data/messages
- https://developer.android.com/training/wearables/packaging
- https://developer.android.com/training/wearables/user-input/voice
- https://developer.android.com/training/wearables/tiles/get_started
- https://developer.android.com/training/wearables/complications/exposing-data
- https://developer.android.com/reference/android/hardware/SensorEvent (the wrist sensor)
