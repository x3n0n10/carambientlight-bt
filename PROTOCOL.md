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
selector used by pre-"new UI" firmware, an `2A` custom-8-colour-palette command, the music-
reactive "symphony" mode (`5A`), and a large set of factory/setup-activity commands
(car-type selection, DIP-switch config, firmware update, alert popups).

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

If you capture a Bluetooth HCI snoop log (Android Developer Options → "Enable Bluetooth HCI
snoop log") while operating the official app against real hardware, or otherwise find one of
these wrong, please share it - see the main README's "Contributing back" section.
