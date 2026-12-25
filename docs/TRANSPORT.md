# Public transport in Israel: sources and limits

Checked on 2026-12-22. "Measured" means that it was tried from the build computer, not from a phone.

## Sources

| Source | Free | Registration or key | Live | Limits and permission | Used |
|---|---|---|---|---|---|
| Ministry of Transport timetable (GTFS), `gtfs.mot.gov.il` | Yes | No | No, planned times only | 157 MB packed, about 1 GB unpacked, new every evening. The developer guide (V4, September 2026) states no licence terms. The ministry publishes it for developers | Yes, made small by GitHub |
| Ministry of Transport real time (SIRI-SM) | Yes, as far as we know | A key from the ministry | Yes, arrival forecasts per stop | The request form, the fixed address rule and the terms were not confirmed: the gov.il pages did not open from here | No |
| Israel Railways | - | No official service for developers was found | - | According to reports, it asked an independent app to stop using its internal service and to use the ministry's data | No |
| Open Bus Stride of Hasadna, `open-bus-stride-api.hasadna.org.il` | Yes | No | Yes, positions of buses and trains, not forecasts | The code is MIT. No terms of use or rate limit are stated, and it asks to limit the load. Run by volunteers and can stop | Yes, one small question per line |
| Moovit, Google Maps | The apps are free | - | Yes, in the app | Opened with a link | Google Maps as a fallback |

## Why no ministry key in the app

A key inside an APK can be taken out by anyone who has the APK. A key for each user would work only if every friend asks the ministry for one. If you want one for yourself, ask the ministry's public transport data team through its page for developers on gov.il. It was not possible to confirm the current form from here. Nothing in Ultron needs it.

## The timetable on the phone

- `.github/workflows/timetable.yml` runs every night, downloads the ministry's file, and `tools/timetable/build.py` turns it into one file of about 1.2 MB (measured: 24 days, 30,874 stops, 194,450 rides).
- It is published as the prerelease `timetable` in `ultron-releases`. A prerelease never becomes "latest", so the app does not take it for an update.
- The phone downloads it when the user first asks about transport, and again when it is older than 20 hours. The search is on the phone.
- A file that looks incomplete is not published, and a damaged file is not used. If nothing covers today, Ultron says so.
- Some of GitHub's computers cannot connect to the ministry's server (seen on 2026-12-24 and 25), so the job starts four times a day and stops when a file from the last 15 hours is there.
- GitHub can start a scheduled job late. The file covers 24 days, so a few missed nights only miss late changes.

## Live times

A live time is **our estimate**, not a forecast of the ministry: the last position of that ride, how far it is along its stops, and the planned minutes that are left. Measured positions were 68 to 324 seconds old. Ultron ignores one that is more than 6 minutes old, far from the way, of another ride, or after the stop. Every time says "live estimate" with its age, or "from the timetable".

## Trips: limited

Own search on the phone, up to four rides, two or three options. Walks are a straight line plus 30%, at 75 meters a minute, so a river or a highway in the way is not known. Traffic is not known. Google Maps opens with one button.

## Alerts

- **When to leave**: exact alarms, with a look at the live time about 20 and 10 minutes before and at the time itself.
- **Wake me at the stop**: a foreground service with a notification follows the location until the user gets off. When there was no good location for 75 seconds it says so, and uses the planned time if the ride is known. It can miss a stop: it is a help, not a promise.

## Taxis, scooters and parking

| App | In Israel | Link |
|---|---|---|
| Gett | Active | `gett://order` with pickup and destination coordinates, from [its official page](https://developer.gett.com/docs/ride-request). It opens the order and does not send it |
| Yango | Active | No documented link was found, so the app is only opened |
| Pango, Cello (was Cellopark) | Active | No documented link was found, so the app is only opened |
| Lime, Bird | Not confirmed | No documented link was checked, so the app is only opened, if it is installed |

Ultron never presses the button that orders, pays or unlocks.
