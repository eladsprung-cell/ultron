# Controlling a TV: what works, and how

Checked in December 2026. Everything is free and works inside the home network only. Nobody has tried it with a real TV yet: the tests use pretend TVs that speak the same protocols.

| TV | Way in | Connecting | Turning on | Limited |
|---|---|---|---|---|
| Samsung, Tizen, from 2016 | The TV's own remote control channel (port 8002) and its open information page (port 8001), as in [samsungtvws](https://pypi.org/project/samsungtvws/) 3.0.7 | One "Allow" on the TV | Wake-on-LAN | The TV does not tell its volume, so "volume to 30" is not possible, only louder and quieter. Some new models answer without giving a key |
| LG, webOS | The TV's own channel (port 3001, on old models 3000), as in [aiowebostv](https://pypi.org/project/aiowebostv/) 2.0.3 | One "Allow" on the TV | Wake-on-LAN | We ask under our own name, without LG's old test signature that other projects copy. Old models may refuse some of the orders |
| Google TV, Android TV (Sony, Philips, TCL, Xiaomi, Chromecast and others) | The remote control of Google's own phone app (ports 6466 and 6467), as in [androidtvremote2](https://pypi.org/project/androidtvremote2/) 0.3.3 | The 6-character code on the TV | The power key, while the TV is in light sleep | There is no "set the volume to", so the volume keys are pressed as often as needed |
| Any other TV | [Home Assistant](https://www.home-assistant.io/integrations/#media-player) | In Home Assistant | Depends on the TV | The app must be in the TV's list of sources |

None of the three makers publishes a full description of these channels for other apps. A software update of the TV can change them.

## Rules in the code

- `TvRoute` is one more `HubRoute`, so voice, chat, scenes and routines use it like any other device.
- Only a numeric address inside the home is accepted (`TvWire`).
- A TV makes its own certificate. The one seen while pairing is remembered, and no other one is accepted later. The key is sent only after that check.
- Keys are encrypted with Android Keystore, are not in backups, and are deleted with "Disconnect".
- The power key of Samsung and Google TV only switches between on and off. It is pressed only when the TV said that its state is the other one.
- A TV that does not answer is never called "off". It may also be unplugged.
- Nothing stays connected. A line is opened for one order and closed.

## Turning the TV on

A sleeping TV can only be reached with a wake-up packet (Wake-on-LAN). It works only if the TV supports it and it is on in its settings, and often only with a cable or when the TV was turned off a short time ago. HDMI-CEC cannot be used from a phone. A TV that did not tell its network number cannot be woken, and Ultron says so.

## App names

The Samsung numbers for YouTube, Netflix, Disney+, Prime Video and Spotify come from lists made by users, not from Samsung. If a number is unknown to the TV, Ultron says that the app is not there. On LG the app is found by its name in the TV's own list.
