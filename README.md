# Nanoleaf Panels for Hubitat

A Hubitat driver for Nanoleaf panels that talks to the controller over its local API (port 16021).
It needs no cloud account and works with every panel family that serves that API: Shapes
(hexagons, triangles, mini triangles), Elements, Canvas and Lines. Hubitat's built-in Nanoleaf
integration predates Shapes and Elements.

One device per controller. Tested on Shapes (NL42) and Elements (NL52), firmware 12.4.7, on a
Hubitat C-8 Pro running 2.5.3.

## What it does

| Capability | Behavior |
|---|---|
| Switch / Light | `on()` / `off()`. On resumes whatever the panels last showed, including an effect. |
| SwitchLevel | `setLevel(level, duration)`. Duration is in seconds. Level 0 turns the panels off. |
| ColorControl | `setColor`, `setHue`, `setSaturation`. Hubitat's 0–100 hue maps to the controller's 0–360°. |
| ColorTemperature | `setColorTemperature(kelvin, level, transition)`, clamped to the range the controller reports (Shapes 1200–6500 K, Elements 1500–4000 K). |
| LightEffects | `setEffect(n)`, `setNextEffect()`, `setPreviousEffect()`, and `lightEffects` / `effectName` attributes. |
| `setEffectByName(name)` | Selects an effect by its name in the Nanoleaf app. Use this in rules: list positions shift when you add an effect. |
| ColorMode | `RGB`, `CT` or `EFFECTS`, as the controller reports it. |
| `connection` | `unpaired`, `online`, `offline` or `unauthorized`. |

The driver polls the controller once a minute and after every command, so changes made in the
Nanoleaf app or by touch show up on the hub. Model, firmware and serial number appear under the
device's data.

## Install

**Hubitat Package Manager:** Install → From a URL →
`https://raw.githubusercontent.com/jbaruch/hubitat-nanoleaf/main/packageManifest.json`

**Manually:** Drivers code → New driver → Import →
`https://raw.githubusercontent.com/jbaruch/hubitat-nanoleaf/main/drivers/NanoleafPanels.groovy`
→ Save.

## Set up a controller

1. Give the controller a fixed IP address with a DHCP reservation on your router.
2. Devices → Add device → Virtual → switch the filter from **Virtual** to **All** → choose
   **Nanoleaf Panels**. Name the device and save.
3. On the device page, enter the controller IP in Preferences and press **Save Preferences**.
   `connection` reads `unpaired`.
4. Hold the controller's power button for 5–7 seconds, until the panels flash, and release it.
   Holding it longer can reset the controller. Then press **Pair** on the device page within
   30 seconds. `connection` becomes `online` and `lightEffects` fills in.

If Pair logs that the controller is not in pairing mode, repeat step 4. If `connection` turns
`unauthorized` later, the controller forgot the token (for example after a reset). Pair again.

## Use with Room Lighting

Add the device to the room and set its capture mode to **Switch**. Room Lighting then only
turns the panels on and off, and the panels resume the effect they last played. With Dimmer, CT or
Color capture, Room Lighting sends a level, color temperature or color on activation. A color or
color temperature replaces the running effect with a solid color.

## Tests

```
./gradlew test
```

The Spock specs run on Groovy 2.4, the version the hub compiles drivers with, so they need a
Java 8 toolchain next to the JDK that runs Gradle
(`-Porg.gradle.java.installations.paths=<jdk8 home>` if Gradle cannot find it). They load the
driver against a small stub of the Hubitat driver API and check request paths and bodies, the scale mapping, effect selection, pairing, and the connection status. They
cannot show how the hub schedules polls or serializes requests.
[docs/manual-validation.md](docs/manual-validation.md) is the live-hub procedure and its results.

## Protocol

Nanoleaf's OpenAPI, cross-checked against
[aionanoleaf](https://github.com/milanmeu/aionanoleaf), the library behind Home Assistant's
Nanoleaf integration, and against live controllers.

## License

MIT
