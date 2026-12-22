# Similar projects

Read on 2026-12-22: READMEs, release notes, issue lists and privacy texts. Their code was not read or copied. Ideas only, because several licenses do not allow reuse.

| Project | What it is | License |
|---|---|---|
| [OpenClaw Assistant](https://github.com/yuga-hashimoto/OpenClawAssistant) | Android, wake word, own server | MIT |
| [OpenDroid](https://github.com/yashab-cyber/opendroid) | Android, controls apps | Apache-2.0 |
| [Dicio](https://github.com/Stypox/dicio-android) | Android, offline | GPL-3.0 |
| [Panda / Blurr](https://github.com/Ayush0Chaudhary/blurr) | Android, controls apps | Personal use only |
| [OpenUltron](https://github.com/codeWithNitish01/OpenUltron) | Windows, with a test version for Android | Apache-2.0 |
| [isair/jarvis](https://github.com/isair/jarvis) | Computer | Non-commercial |

## Added to Ultron in 1.0.2

| Seen in | Added |
|---|---|
| OpenClaw "Continuous Conversation Mode", isair follow-ups | Follow-up questions without the wake word. Off until turned on: Settings > Voice |
| OpenUltron and isair hide secrets before the cloud | `core/brain/Secrets.kt`: passwords, codes, card numbers and keys become ••• |
| OpenUltron fixed "Speech recognizer error 11" by trying again | One automatic retry when the speech service disconnects or is busy |
| isair "Pause Voice Listening" for meetings | "Stop listening for 30 minutes" |
| Dicio and Panda have a public privacy page | A privacy section on the download page |

## Their bugs, checked in Ultron

| Their bug | Ultron |
|---|---|
| OpenDroid #127: "don't approve" was taken as yes | Only an exact, short yes counts |
| OpenDroid #101: saying no did not stop later steps | Every step that needs a yes asks for its own |
| OpenDroid #151: auto-reply sent one-time codes to the AI | Messages with codes are filtered out |
| OpenClaw: closed when Android refused the background start | Already handled. It shows a notification |
| OpenClaw #111: turning the phone deleted the typed text | The text is kept |
| Panda #60: closed when a permission was missing | A test runs every command without permissions |

## Not added

- Reading and sending the whole screen to a cloud without asking (Panda): against our privacy rules.
- Several paid AI services: everything must be free.
- Payments (OpenDroid): against our safety rules.
- Controlling a computer, watch app: possible later, large, and nobody asked yet.
