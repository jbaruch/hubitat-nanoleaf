# Manual validation: Nanoleaf Panels local control

The Spock suite proves the request paths and bodies, the Hubitat-to-Nanoleaf scale mapping, the
effect index and name selection, and how the connection status changes when pairing fails or a
token is rejected. It cannot prove that the hub's `httpPut` sends the body as JSON the controller
accepts, that the per-minute poll runs, or that a Shapes and an Elements controller report the
same state shape.

1. Deploy `drivers/NanoleafPanels.groovy` to the hub, then pull it back and compare sha256. Create
   one virtual device per controller with the **Nanoleaf Panels** driver, enter the controller IP and
   press **Save Preferences**.
   - **Pass:** `connection` reads `unpaired` and no request reaches the controller.
2. Hold the controller's power button 5–7 s until the panels flash, then press **Pair** within 30 s.
   - **Pass:** `connection` becomes `online`, the device data shows the controller's `model`
     (Shapes `NL42`/`NL47`/`NL48`, Elements `NL52`), and `lightEffects` lists the effects from the
     Nanoleaf app.
3. Run **On**, **Set Level** 30, **Set Color Temperature** 2700 and **Set Effect By Name** on each
   controller.
   - **Pass:** the panels change and `switch`, `level`, `colorTemperature`, `colorMode` and
     `effectName` follow without a manual **Refresh**.
4. Change the brightness in the Nanoleaf app and wait two minutes.
   - **Pass:** `level` follows, which shows that the poll is scheduled.

## 2026-12-11 live result (Shapes)

Validated on a Hubitat C-8 Pro (platform 2.5.3.147), with a Shapes controller (NL42, firmware 12.4.7).
The token from an earlier pairing went in through `POST /device/preference/save`, which ran
`updated()`: `connection` became `online`, device data filled in, `lightEffects` listed all 17
effects, and a `refresh` job was scheduled one minute out. `setLevel 30`,
`setColorTemperature 2700`, `setEffectByName Soho` and `setLevel 47` each reached the controller
(read back from the controller's own API) and the hub's attributes matched it within 3 s, so the
hub's `httpPut` sends a body the controller accepts. In CT mode the controller reports
`effects.select` as `*Solid*`, and the driver publishes that as reported.

## 2026-12-11 live result (Elements)

An Elements controller (NL52, firmware 12.4.7) came online the same way: data filled in,
10 effects listed, `refresh` scheduled. Elements reports the same state shape with a CT range of
1500–4000 K. Sent directly, `ct 9000` is rejected with HTTP 400. Through the hub,
`setColorTemperature 9000` reached the controller as 4000 K, because the driver clamps to the range
the controller reports, and `setEffectByName Ember` restored the effect. Elements accepts `hue`/`sat`
(HTTP 204, `colorMode: hs`), so the driver needs no per-model branch.
