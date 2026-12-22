PROMPT - U.L.T.R.O.N 1 - Bilingual Hebrew + English Voice Assistant App for Android

Build a complete Android app, called U.L.T.R.O.N 1. This is Version 1, not 8. Full UI in Hebrew AND English, with instant language switch. RTL for Hebrew, LTR for English. Voice-first, like Iron Man's Ultron but as a helpful assistant. Dark red / silver Ultron theme.

1. WAKE WORD & ACTIVATION
- Always-on wake word detection ON-DEVICE: "Hey Ultron" / "היי אולטרון" - works even when app is closed, inside WhatsApp or any other app, and with screen off. Show a glowing Ultron circle overlay in center of screen with beep + vibration when listening.
- Support one-shot commands: "Hey Ultron, timer for 1 minute" / "היי אולטרון, טיימר לדקה"
- User can change wake phrase in settings, e.g. "Hey Claude" / "היי קלוד"
- Auto-stop listening after few seconds of silence or on "Stop" / "עצור"
- When TTS is speaking, do not record itself / ignore echo
- Bilingual: Understands Hebrew and English mixed in same sentence. User can set primary language, or Auto-Detect. TTS speaks in the language the user spoke.

2. BRAIN & CHAT
- Clean simple chat UI, streaming word-by-word answers, Hebrew + English TTS voice.
- Cloud Brain: User pastes their own API key INSIDE the app only (e.g. Gemini free). If no key, phone commands still work.
- Local on-device small model as offline fallback, weaker than cloud.
- Memory: Remember user facts. "Remember my keys are in the drawer" / "תזכרי שהמפתח במגירה" / "What do you remember?" / "מה אתה זוכר"
- Command: "What can you do?" / "מה את יודעת לעשות" reads full capability list.

3. DICTATION + VOICE NOTES + MESSAGING
- Say "Dictation" / "הכתבה" or press Dictation button. Tap any text field in any app, speak, text is typed automatically.
- "Ultron send" / "אולטרון תשלח" sends message immediately.
- Delete button: tap deletes word, long-press deletes all dictated text.
- Voice editing: period, comma, new line, delete word / sentence / all, undo, done / נקודה, פסיק, שורה חדשה, מחק מילה/משפט/הכל, בטל, סיימתי.
- SEND VOICE NOTES: User says "Send a voice note to Dani on WhatsApp saying I'm on my way" - Ultron records the voice note, plays it back for approval, then sends it via WhatsApp / Telegram / SMS. Also works from inside Ultron chat: Hold to record voice note, send as voice message.
- IN-APP MESSAGING: Inside Ultron app, add a Messages tab. User can pick a contact, type or dictate, and send via WhatsApp / SMS / Telegram without leaving Ultron. Show chat history, unread badges, and reply by voice.

4. PHONE COMMANDS - 250+ actions, 1500+ Hebrew + English phrasings
- Navigation: Go home, back, switch app, open notifications, scroll down/up, lock phone / חזרי למסך הבית, אחורה, החליפי אפליקציה, פתחי התראות, גללי למטה, נעלי את הטלפון
- Open apps: camera, gallery, settings, clock, calculator, calendar, contacts, etc.
- Calls, WhatsApp & SMS in one sentence: "Text Dani hi on WhatsApp" / "תכתבי לדני היי בוואטסאפ"
- Flashlight, volume & brightness in %, silent/vibrate mode, screenshot, voice recording
- "Where is my phone" / "איפה הטלפון" - rings, vibrates, flashes flashlight
- Clipboard: Copy, paste, select all, what's on clipboard / העתיקי, הדביקי, בחרי הכל, מה בלוח

5. TIME & ORGANIZATION
- Timer, alarm with snooze, stopwatch, reminders, tasks, shopping lists, custom lists, calendar, "Morning Briefing" / "תקציר בוקר" - weather + calendar + news + reminders in one voice summary.

6. LIVE INFO - needs internet
- Weather, news, sports, USD/EUR/ILS rate, translation, Google/YouTube/Maps search, navigation, travel time, in Hebrew or English.

7. FULL APP CONTROL - ENTER ANY APP AND DO ANYTHING
- Ultron can open ANY installed app and operate INSIDE it, not just open it.
- See what's on screen, click buttons by name, scroll, search, type, multi-step tasks in any app. Examples: "Open Instagram and go to Reels and like the first video", "Open YouTube and search for...", "Open Waze and navigate home", "Open Spotify and play my workout playlist".
- Read notifications: "What did I miss?" / "מה פספסתי"
- Confirm BEFORE sensitive actions like send/delete. NEVER type passwords. NEVER bypass login screens.

8. SMART HUB CONTROL
- Control Smart Hub / Smart Home: Lights, TV, AC, plugs, locks, cameras, routines via Google Home, SmartThings, Alexa, Tuya, Switcher.
- Voice: "Turn off living room lights" / "תכבי את האור בסלון", "Set AC to 22", "Lock the front door", "Show front camera".
- Scenes: "Movie mode" dims lights + turns on TV. "Good night" turns off all lights + locks doors + sets alarm.
- User connects their hub account inside Ultron settings.

9. LOCKED PHONE / LOCK SCREEN - DO EVERYTHING FROM HOME SCREEN
- Ultron works from the lock screen via a secure overlay + widget, WITHOUT bypassing security.
- User can say wake word with screen off, see Ultron circle, give commands, get voice answers, set timers, control music, flashlight, smart home, read notifications aloud, dictate and send messages.
- For sensitive actions (open app, send message, unlock), Ultron will show the normal system lock screen and ask for PIN / fingerprint / face. It NEVER bypasses PIN, fingerprint, or password.
- Add Lock Screen Widget + Always-on Home Screen Widget with mic button, quick actions, and mini chat.

10. OFFLINE MODE
- Must work offline: wake word, timer, alarm, reminders, flashlight, volume, open apps, lists, local model, smart home on local WiFi. Cloud brain, weather, news, WhatsApp need internet (cellular is enough).

11. PRIVACY & PERMISSIONS
- All permissions optional, explained in Hebrew + English in settings.
- Wake word detection is 100% on-device, no recordings saved or sent.
- Only chat text is sent to the cloud model user chose.
- "Send Feedback" button copies diagnostics WITHOUT the API key.
- No passwords ever stored or typed by Ultron.

12. EXTRA FEATURES FOR V1
- Routines / Automations: "Every morning at 7 turn on flashlight and read news" / "כל בוקר ב-7..."
- Music control: Play/pause/next on Spotify/YouTube Music by voice
- Proactive assistant: Reminds before meetings, low battery alert, "You have a flight tomorrow"
- Find my phone, find my earbuds
- Translate live conversation: Speak Hebrew, Ultron speaks English aloud
- Screen summary: "Summarize what's on my screen"
- Custom voice: Male / Female / Ultron robotic voice, speed control
- Multi-user voice profiles, Kids Mode
- Full chat history & search
- Widgets + Lock Screen Widget
- Backup & restore memory/lists to Google Drive

Build with Kotlin + Jetpack Compose, MVVM, Room for memory/lists, WorkManager for timers/alarms/reminders, Accessibility Service for screen control, Foreground Service for wake word, MediaProjection for screen reading.

Start with project structure, MainActivity, WakeWordService, ChatScreen, MessagesScreen, SmartHubScreen, SettingsScreen, LockScreenWidget, and all command handlers.