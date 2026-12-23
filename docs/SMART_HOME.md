# Smart home: what connects, and how

Checked in December 2026. "Free" means without payment and without a credit card.

| System | Official way in | Free | Registration | Works without internet | In Ultron |
|---|---|---|---|---|---|
| Home Assistant | [Sign-in](https://developers.home-assistant.io/docs/auth_api), [REST](https://developers.home-assistant.io/docs/api/rest/) and WebSocket | Yes | None. Everyone uses their own server | Yes, at home | **Built**. The widest choice, not required |
| Switcher | No public one found. The open library [aioswitcher](https://github.com/TomerFi/aioswitcher) (Apache 2.0) describes the local messages | Yes | None. The newest models need a personal token | Yes | **Built** for boilers, plugs and Runner blinds. Breeze and token models: status only |
| Shelly | Open local web address on each device | Yes | None | Yes | **Built**, for devices without a password |
| WLED | [Open local JSON](https://github.com/wled/WLED-Docs) | Yes | None | Yes | **Built** |
| Google Home | [Home APIs](https://developers.home.google.com/apis/android/oauth) | Up to 100 test users | A Google Cloud project with every friend added as a tester | No | Limited: opens its app |
| SmartThings | Personal tokens [last 24 hours](https://community.smartthings.com/t/update-on-long-lived-personal-access-tokens-pats-expiration-delayed-new-features-coming/314618) | Longer ones are planned as paid | Yes | No | Limited: Home Assistant, or opens its app |
| Tuya / Smart Life | [Trial edition](https://developer.tuya.com/en/docs/iot/membership-service?id=K9m8k45jwvg9j), 10 devices to control, must be renewed | Trial | Yes, for each person | No | Limited: Home Assistant, or opens its app |
| Matter | Needs a home controller, or [Google's setup](https://developers.home.google.com/apis/android/commissioning) | Yes | Through Google Home | Yes, through a controller | Limited: Home Assistant or Google Home |
| Alexa | [Only for makers of devices](https://developer.amazon.com/en-US/docs/alexa/device-apis/smart-home-general-apis.html) | - | - | - | Limited: opens its app |

Philips Hue, Xiaomi, Sensibo and other brands also work through Home Assistant or their own app.

## Rules in the code

- `SmartHub` is the only way in. Every brand is a `HubRoute`.
- A device that did not report is "unknown" or "unavailable", never "off".
- "Done" means that the device itself reported the new state. Otherwise Ultron says that it was only sent.
- Unlocking, opening a gate or a door, and turning off an alarm need an unlocked phone and a yes. Relays and scripts with such a name count too (`HubDevice.isSensitive`). A scene never does these things.
- Addresses without encryption are allowed only inside the home (`allowedAddress`).
- Unknown types from Home Assistant are shown with their state, and with on/off if the server offers it.

Not tested with real devices. The Switcher messages match the test data of aioswitcher.

## TVs

Samsung, LG and Google TV are connected directly, and every other TV through Home Assistant. Details and limits: `docs/TV.md`.
