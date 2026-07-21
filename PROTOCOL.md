# Protocol notes

This documents the Bluetooth LE protocol this app speaks to the "ATW"-family ambient-light
controllers sold under names like **AmbientLight+** (iOS) and **AmbientLight** by LIZHAO
(Android, package `com.lomo.ambientlight`). It was reverse engineered by decompiling the
official Android app's bytecode (`androguard`), not by capturing live traffic against real
hardware - see [Confidence & open questions](#confidence--open-questions) for what that
does and doesn't tell you.

The Android app bundles a shared, white-label BLE SDK (`com.lm.sdk`) whose broadcast-action
namespace (`com.nokelock.y`) reveals it was originally built for a different product line -
smart locks - and reused as-is for ambient lighting. That matters for two things below:
the AES/HMAC handshake it still contains, and the odd terminology ("disk", "root", "guests")
scattered through the decompiled class/method names.

## Transport

GATT service and characteristics (classic HM-10/JDY-08-style UART passthrough):

| Purpose | UUID |
|---|---|
| Service | `0000ffe0-0000-1000-8000-00805f9b34fb` |
| Write (app → light) | `0000ffe2-0000-1000-8000-00805f9b34fb`, `WRITE_TYPE_NO_RESPONSE` |
| Notify (light → app) | `0000ffe1-0000-1000-8000-00805f9b34fb` |

Connect flow: `connectGatt` → on `STATE_CONNECTED`, `discoverServices()` → get the service
above → enable notifications on the notify characteristic (write `ENABLE_NOTIFICATION_VALUE`
to its `00002902-...` CCCD) → `requestMtu(255)`. The decompiled `BLEService` also scans for
three *other* service UUIDs (`0000AF30-...`, `0000FFF0-...`, `0000FEE7-...`) before falling
back to hardcoding `ffe0/ffe1/ffe2` once connected - almost certainly leftover scan filters
from sibling product lines sharing the same SDK, not alternative GATT profiles this specific
product also speaks. This app scans broadly (no service-UUID filter) rather than trying to
guess which of those apply, and just shows every discovered named device.

## Framing

Commands are plain ASCII text, not binary: a hex-string command like `"2B01"` is sent as its
literal characters wrapped in angle brackets - `<2B01>` (bytes `3C 32 42 30 31 3E`) - not the
2-byte value `0x2B 0x01`. Responses use the same framing and can pack multiple commands back
to back (`<12...><27...>`), split on `"><"`.

**No encryption, no auth.** The shared SDK also contains a full AES-ECB + HMAC-MD5 token
handshake (`GlobalParameterUtils`, `Hmacmd5`, `BaseTxOrder.generateString()`) - but
`GlobalParameterUtils.setKey()` has **zero call sites** anywhere in the decompiled app. The
key is never set, so that whole path is dead code for this product (presumably load-bearing
for the lock product line the SDK was written for). Every command this app sends goes out as
the plain, unauthenticated text described above.

## Commands (app → light)

All values are hex pairs unless noted. `zone` is one of `06`/`09`/`10` (see
[Zones](#zones)).

| Command | Format | Notes |
|---|---|---|
| Power | `2B` + `00`/`01` | off / on |
| Set colour | `zone` + `RRGGBB` | |
| Brightness (all zones) | `0200` + level (`00`-`64`) | |
| Brightness (one zone) | `01` + zone number (`01`/`02`) + level | only zones 1/2 confirmed |
| Speed / effect rate | `3E` + level (`00`-`64`) | |
| Built-in effect | `04` + index (`00`-`14`) | see [Effects](#effects) |

Not implemented (out of scope for this app, see the main README): the older `08` + mode-id
selector used by pre-"new UI" firmware, an `2A` custom-8-colour-palette command, and the
music-reactive "symphony" mode (`5A`). Installer/setup-time commands (strip config, DIP
switches, key learning, factory reset, self-test) are covered separately below.

## Zones

The decompiled UI calls these "disks" and lets you pick between three (`06` default, `09`,
`10`) via a radio group - but no English/localized string resources survived decompilation
to say what they're actually labelled as (front/rear? interior/footwell?). This app just
numbers them Zone 1/2/3 and leaves it to the user to find out by trying each one.

## Effects

The built-in animated-effect command (`04` + index) covers 21 effects across six categories,
inferred from the decompiled UI's per-category index ranges (Chinese category names
translated loosely):

| Category | Indices |
|---|---|
| Single Colour (单色) | `00`-`02` |
| Breathing (呼吸) | `03`-`05` |
| Gradient (渐变) | `06`-`0B` |
| Sparkle (宝石, lit. "gem") | `0C`-`0E` |
| Pulse (律动) | `0F`-`11` |
| Chase (运动) | `12`-`14` |

## Installer/setup commands

The decompiled app gates a second activity (`FactoryActivity`) behind a PIN dialog in
`AboutActivity` - checked entirely client-side against the hardcoded literal `"1688"`,
never sent to the device or validated by firmware. It's not security, just a speed bump
against casual users wandering in; this app replaces it with an honest warning dialog
instead (see [FactorySetupScreen](app/src/main/kotlin/dev/x3n0n10/carambientlight/ui/screens/FactorySetupScreen.kt)).

These commands configure how the light's *hardware* is wired up, not day-to-day use.
Nothing here can damage the device - worst case a wrong value makes an effect look wrong
(backwards, wrong length) until corrected - except `factoryReset`, which is worth
confirming first.

**Session bracket.** `2101`/`2100` are sent once on opening/closing the installer screen;
the MCU appears to expect a session around the commands below.

**Strip configuration.** The controller has up to 4 independent strip outputs, each with a
pixel count and a wiring-direction bit. `Strip` is one of `MAIN` (`1C`, "Zhu"/主),
`SECONDARY` (`0F`, "Fu"/副), `FRONT` (`13`, "Qian"/前), `REAR` (`1D`, "Hou"/后):

| Command | Format | Notes |
|---|---|---|
| Strip pixel count | strip prefix + 4-digit decimal (`0000`-`0200`) | |
| Main / secondary direction | `2C`/`2F` + `00`/`01` | single toggle, all hardware |
| Front / rear direction (old-style) | `23`/`2D` + `00`/`01` | single toggle |
| Front-left / front-right direction (new-style) | `48`/`49` + `00`/`01` | independent halves |
| Rear-left / rear-right direction (new-style) | `4A`/`4B` + `00`/`01` | independent halves |

Which hardware "style" a unit is - a single front/rear toggle each, or independent
left/right halves - isn't chosen by this app; it's read from which status response the
device itself sends (`LIGHT_WATER` = old, `LIGHT_WATER_2` = new, see below).

**Other installer commands:**

| Command | Format | Notes |
|---|---|---|
| MIC sensitivity | `1B` + `00`/`01` | audio-reactive effects' mic gain; which value is "more sensitive" is an assumption |
| Key learning | `22` + `01`/`02`/`04`/`05` (slot 0-3) | puts the controller in "learn a trigger" mode; result via `LIGHT_LEARN` |
| Show-style self-test | `4C` + `01`/`00` | `01`=whole-car streamer sweep, `00`=per-door red/green/blue/pink flash |
| Door swap preset | `4D0055` + `01`/`03`/`00`/`02` (option 0-3) | remaps which physical door each zone drives, for fixing a miswired self-test |
| Factory reset | `4200` | resets the light's own config to firmware defaults |

**Virtual DIP switches.** Older non-Bluetooth hardware in this product line had a physical
DIP-switch bank for car-model/feature configuration; this app emulates it as one long
command: `20` (8-bit mode) or `56` (9-bit mode), followed by one ASCII `0`/`1` character
per car-type position (8 or 9 of them), an extra `0` reserved bit in 9-bit mode only, then
8 more characters for feature positions. What any individual position actually configures
is documented only in a paper manual specific to each car model - there's no string
resource or other recoverable label for it, so this app just numbers the positions.

## Status (light → app)

Status notifications share a common prefix across a few different command IDs (`0x12`,
`0x1F`, `0x4E`, ...) depending on firmware/"device mode". This app only parses the common
subset needed to reflect live state in the UI:

| Byte offset | Field |
|---|---|
| 0 | command ID |
| 1 | effect/mode index |
| 4-6 | zone 1 colour (R, G, B) |
| 7-9 | zone 2 colour (R, G, B) |
| 10 | overall brightness |

The decompiled `MainActivity` parses several more fields past this (per-zone brightness
position, a "voice"/mic-reactive byte, symphony-mode fields, a firmware version string in a
separate `0x13` response) that this app doesn't use. Nothing here is polled - the device
notifies proactively (or in response to another controller, e.g. a physical remote), so a
freshly-connected app may show nothing until the light itself sends something. That's a
straightforward one-line addition (send `<XX>` and parse the resulting frame) if a future
change wants an explicit request-on-connect instead of waiting passively.

### Installer/setup responses

| Command ID | Carries |
|---|---|
| `0x17` (`LIGHT_LEARN`) | key-learning result: byte 1 is `0`=success, `1`=failure, `2`=unsupported |
| `0x23` (`LIGHT_NUMBER`) / `0x57` (`LIGHT_DIP_9BIT`) | virtual DIP switch state, 8-bit / 9-bit |
| `0x24` (`LIGHT_WATER`) / `0x4F` (`LIGHT_WATER_2`) | strip counts/directions, old-style / new-style |
| `0x25` (`LIGHT_RESULT`) | byte 6 = current MIC sensitivity |

Strip counts in `LIGHT_WATER`/`LIGHT_WATER_2` are **not** plain 16-bit binary - they're 2
bytes whose *hex representation*, read as decimal digits, is the count (bytes `0x01 0x44`
mean 144, not 0x0144 = 324). This mirrors the decompiled app's own round-trip: it
re-hex-encodes the two bytes into a 4-character string and `Integer.parseInt`s that as
decimal.

DIP-switch responses (`LIGHT_NUMBER`/`LIGHT_DIP_9BIT`) pack two switch positions per byte
as hex **nibbles**, not one bool per byte - again mirroring the decompile, which
re-hex-encodes the payload and reads it one character at a time. Byte `0x10` after the
command-id byte means positions "1" then "0", not two `true`s.

## Confidence & open questions

Static analysis of a decompiled app tells you what bytes get built and sent, not how the
real device behaves - this has **not** been tested against a physical "ATW" controller yet.
Specifically unverified:

- Whether the device proactively pushes status notifications on connect, only after a
  change, or not at all without some request this app doesn't currently send.
- Zone 3 (`10`)'s colour readback - the status parsing above only covers zones 1 and 2;
  the decompiled response format may or may not carry a third zone's colour at all.
- Exact real-world labels for zones 1-3 (which physical strip each corresponds to).
- Whether `WRITE_TYPE_NO_RESPONSE` is accepted by every firmware revision, or whether some
  units silently ignore writes without a response and need `WRITE_TYPE_DEFAULT` instead.
- Which raw value (`00`/`01`) of MIC sensitivity is actually "high" vs "low" - the
  decompile only reveals it as an unlabeled toggle.
- The exact meaning of any individual virtual DIP-switch position - genuinely
  unrecoverable without the paper manual for a specific car model.
- Whether new-style hardware's front/rear-right direction bytes appear at the exact byte
  offsets this app assumes (16/17) on every firmware revision, or only on some.

If you capture a Bluetooth HCI snoop log (Android Developer Options → "Enable Bluetooth HCI
snoop log") while operating the official app against real hardware, or otherwise find one of
these wrong, please share it - see the main README's "Contributing back" section.
