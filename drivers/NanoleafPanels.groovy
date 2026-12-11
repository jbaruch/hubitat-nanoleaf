import groovy.json.JsonOutput
import groovyx.net.http.HttpResponseException

// Nanoleaf local OpenAPI (port 16021). Model-agnostic: Shapes, Elements, Canvas and Lines share
// the same state and effects resources. Protocol cross-checked against aionanoleaf (master).
metadata {
    definition(name: "Nanoleaf Panels", namespace: "jbaruch", author: "Baruch Sadogursky", singleThreaded: true,
               importUrl: "https://raw.githubusercontent.com/jbaruch/hubitat-nanoleaf/main/drivers/NanoleafPanels.groovy") {
        capability "Actuator"
        capability "Light"
        capability "Switch"
        capability "SwitchLevel"
        capability "ColorControl"
        capability "ColorTemperature"
        capability "ColorMode"
        capability "LightEffects"
        capability "Initialize"
        capability "Refresh"
        attribute "connection", "enum", ["unpaired", "online", "offline", "unauthorized"]
        command "pair"
        command "setEffectByName", [[name: "Effect name*", type: "STRING"]]
    }
    preferences {
        input name: "ipAddress", type: "text", title: "Controller IP address", required: true
        input name: "authToken", type: "password", title: "Auth token (filled by Pair)"
        input name: "logEnable", type: "bool", title: "Enable debug logging", defaultValue: false
    }
}

void installed() {
    sendEvent(name: "connection", value: "unpaired")
}

void updated() {
    initialize()
    refresh()
}

void initialize() {
    unschedule("refresh")
    if (paired()) {
        runEvery1Minute("refresh")
    }
}

void refresh() {
    if (!paired()) {
        updateConnection("unpaired")
        return
    }
    Map response = request("GET", "/")
    if (response.status == 200 && response.body instanceof Map) {
        publish(response.body)
        updateConnection("online")
    } else {
        failed(response)
    }
}

// Hold the controller's power button 5-7 s until the panels flash, then run Pair within 30 s.
void pair() {
    if (!settings.ipAddress?.trim()) {
        log.warn "Nanoleaf pairing needs the controller IP address in Preferences."
        return
    }
    Map response = request("POST", "/new", [:], false)
    String token = response.body?.auth_token
    if (response.status == 200 && token) {
        device.updateSetting("authToken", [type: "password", value: token])
        log.info "Nanoleaf paired."
        initialize()
        refresh()
    } else if (response.status == 403) {
        log.warn "Nanoleaf is not in pairing mode. Hold its power button 5-7 seconds until the panels flash, then press Pair within 30 seconds."
    } else {
        log.warn "Nanoleaf pairing failed (${describe(response)})."
    }
}

void on() { putState([on: [value: true]]) }

void off() { putState([on: [value: false]]) }

void setLevel(level, duration = null) {
    int value = clamp(level, 0, 100)
    if (value == 0) {
        off()
        return
    }
    Map brightness = [value: value]
    if (duration != null) brightness.duration = clamp(duration, 0, 60)
    putState([brightness: brightness, on: [value: true]])
}

void setHue(hue) { putState([hue: [value: toDegrees(hue)], on: [value: true]]) }

void setSaturation(saturation) { putState([sat: [value: clamp(saturation, 0, 100)], on: [value: true]]) }

void setColor(Map color) {
    Map body = [:]
    if (color?.hue != null) body.hue = [value: toDegrees(color.hue)]
    if (color?.saturation != null) body.sat = [value: clamp(color.saturation, 0, 100)]
    if (color?.level != null && clamp(color.level, 0, 100) > 0) body.brightness = [value: clamp(color.level, 0, 100)]
    body.on = [value: true]
    putState(body)
}

void setColorTemperature(kelvin, level = null, transition = null) {
    Map range = state.ctRange ?: [min: 1200, max: 6500]
    Map body = [ct: [value: clamp(kelvin, range.min as int, range.max as int)]]
    if (level != null && clamp(level, 0, 100) > 0) {
        body.brightness = [value: clamp(level, 0, 100)]
        if (transition != null) body.brightness.duration = clamp(transition, 0, 60)
    }
    body.on = [value: true]
    putState(body)
}

void setEffect(number) {
    List effects = state.effects ?: []
    int index = clamp(number, 1, Math.max(effects.size(), 1))
    if (effects.isEmpty()) {
        log.warn "Nanoleaf has no effects loaded yet. Refresh and try again."
        return
    }
    selectEffect(effects[index - 1] as String)
}

void setNextEffect() { stepEffect(1) }

void setPreviousEffect() { stepEffect(-1) }

void setEffectByName(String name) {
    if (!(name in (state.effects ?: []))) {
        log.warn "Nanoleaf has no effect named '${name}'. Refresh to reload the effect list."
        return
    }
    selectEffect(name)
}

private void stepEffect(int step) {
    List effects = state.effects ?: []
    if (effects.isEmpty()) {
        log.warn "Nanoleaf has no effects loaded yet. Refresh and try again."
        return
    }
    int current = effects.indexOf(device.currentValue("effectName"))
    int next = current < 0 ? (step > 0 ? 0 : effects.size() - 1) : Math.floorMod(current + step, effects.size())
    selectEffect(effects[next] as String)
}

private void selectEffect(String name) {
    send("/effects", [select: name])
}

private void putState(Map body) {
    send("/state", body)
}

private void send(String path, Map body) {
    if (!paired()) {
        log.warn "Nanoleaf is not paired. Press Pair first."
        return
    }
    Map response = request("PUT", path, body)
    if (response.status in 200..299) {
        refresh()
    } else {
        failed(response)
    }
}

private void publish(Map info) {
    Map lightState = info.state instanceof Map ? info.state : [:]
    ["model", "firmwareVersion", "serialNo"].each { key ->
        if (info[key] != null && device.getDataValue(key) != info[key].toString()) {
            device.updateDataValue(key, info[key].toString())
        }
    }
    if (lightState.ct?.min instanceof Number && lightState.ct?.max instanceof Number) {
        state.ctRange = [min: lightState.ct.min, max: lightState.ct.max]
    }

    String switchValue = lightState.on?.value == true ? "on" : "off"
    emit("switch", switchValue)
    if (lightState.brightness?.value instanceof Number) emit("level", lightState.brightness.value, "%")
    if (lightState.hue?.value instanceof Number) emit("hue", Math.round(lightState.hue.value * 100 / 360.0) as int)
    if (lightState.sat?.value instanceof Number) emit("saturation", lightState.sat.value, "%")
    if (lightState.ct?.value instanceof Number) emit("colorTemperature", lightState.ct.value, "K")
    String mode = [hs: "RGB", ct: "CT", effect: "EFFECTS"][lightState.colorMode]
    if (mode) emit("colorMode", mode)

    def effects = info.effects
    if (effects instanceof Map && effects.effectsList instanceof List) {
        List names = effects.effectsList.collect { it.toString() }
        if (names != state.effects) {
            state.effects = names
            Map indexed = [:]
            names.eachWithIndex { String name, int i -> indexed[(i + 1).toString()] = name }
            emit("lightEffects", JsonOutput.toJson(indexed))
        }
        if (effects.select != null) emit("effectName", effects.select.toString())
    }
}

private void emit(String name, value, String unit = null) {
    if (device.currentValue(name) != value) {
        Map event = [name: name, value: value, descriptionText: "${device.displayName} ${name} is ${value}${unit ?: ''}"]
        if (unit) event.unit = unit
        sendEvent(event)
    }
}

private void failed(Map response) {
    if (response.status == 401 || response.status == 403) {
        updateConnection("unauthorized")
    } else {
        updateConnection("offline")
        if (logEnable) log.debug "Nanoleaf request failed (${describe(response)})."
    }
}

private void updateConnection(String value) {
    if (device.currentValue("connection") != value) {
        sendEvent(name: "connection", value: value)
        if (value == "unauthorized") {
            log.warn "Nanoleaf rejected the auth token. Pair again."
        } else if (value == "offline") {
            log.warn "Nanoleaf at ${settings.ipAddress} is unreachable."
        }
    }
}

private boolean paired() {
    return !!(settings.ipAddress?.trim() && settings.authToken?.trim())
}

private static String describe(Map response) {
    return response.status ? "HTTP ${response.status}" : (response.failure ?: "no HTTP status")
}

private static int clamp(value, int low, int high) {
    int number = new BigDecimal(value.toString()).setScale(0, BigDecimal.ROUND_HALF_UP).intValue()
    return Math.min(high, Math.max(low, number))
}

private static int toDegrees(hue) {
    return Math.round(clamp(hue, 0, 100) * 3.6) as int
}

// Never logs the URI: the auth token is part of the path.
private Map request(String method, String path, Map body = null, boolean authenticated = true) {
    String base = "http://${settings.ipAddress.trim()}:16021/api/v1"
    Map params = [uri: authenticated ? "${base}/${settings.authToken.trim()}${path}" : "${base}${path}",
                  timeout: 5, contentType: "application/json", requestContentType: "application/json"]
    Map result = [:]
    Closure handle = { response ->
        result.status = response.status
        if (response.data instanceof Map) result.body = response.data
    }
    try {
        if (method == "GET") {
            httpGet(params, handle)
        } else if (method == "POST") {
            httpPost(params + [body: body ?: [:]], handle)
        } else {
            httpPut(params + [body: body], handle)
        }
    } catch (HttpResponseException error) {
        // Some Hubitat builds raise this with a null response; reading statusCode would throw.
        result.status = error.response?.status
    } catch (java.io.IOException error) {
        result.failure = "network error"
    } catch (groovy.json.JsonException error) {
        result.failure = "invalid JSON"
    }
    return result
}
