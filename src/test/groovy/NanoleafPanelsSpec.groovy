import groovyx.net.http.HttpResponseException
import hubitat.HubitatDriverHarness
import spock.lang.Specification

class NanoleafPanelsSpec extends Specification {
    def driver = HubitatDriverHarness.load(new File("drivers/NanoleafPanels.groovy"))
    def requests = []
    def info = [
        name: "Shapes 1A2B", serialNo: "S19000000", model: "NL42", firmwareVersion: "12.0.4",
        state: [on: [value: true], brightness: [value: 62, min: 0, max: 100],
                hue: [value: 324, min: 0, max: 360], sat: [value: 70, min: 0, max: 100],
                ct: [value: 2700, min: 1200, max: 6500], colorMode: "effect"],
        effects: [select: "Soho", effectsList: ["Northern Lights", "Soho", "Forest"]]
    ]
    def failure
    def pairStatus = 200

    def setup() {
        driver.settings = [ipAddress: "192.0.2.10", authToken: "fixture-token"]
        driver.httpResponse = { method, params ->
            requests << [method: method, uri: params.uri, body: params.body, requestContentType: params.requestContentType]
            if (failure) throw failure
            if (params.uri.endsWith("/api/v1/new")) {
                if (pairStatus != 200) throw new HttpResponseException([status: pairStatus])
                return [status: 200, data: [auth_token: "paired-token"]]
            }
            if (method == "GET") return [status: 200, data: info]
            [status: 204, data: null]
        }
    }

    def "publishes switch, level, color, mode, effects and model data from the controller"() {
        when:
        driver.refresh()

        then:
        requests*.uri == ["http://192.0.2.10:16021/api/v1/fixture-token/"]
        driver.device.attributes.subMap(["connection", "switch", "level", "hue", "saturation",
                                         "colorTemperature", "colorMode", "effectName", "lightEffects"]) ==
            [connection: "online", switch: "on", level: 62, hue: 90, saturation: 70, colorTemperature: 2700,
             colorMode: "EFFECTS", effectName: "Soho",
             lightEffects: '{"1":"Northern Lights","2":"Soho","3":"Forest"}']
        driver.device.data == [model: "NL42", firmwareVersion: "12.0.4", serialNo: "S19000000"]
    }

    def "maps Hubitat scales onto the controller's and turns on with the change"() {
        given:
        driver.refresh()
        requests.clear()

        when:
        driver.setColor([hue: 50, saturation: 80, level: 40])
        driver.setLevel(30, 2)
        driver.setColorTemperature(9000)

        then:
        def puts = requests.findAll { it.method == "PUT" }
        puts*.uri.every { it == "http://192.0.2.10:16021/api/v1/fixture-token/state" }
        puts*.requestContentType.every { it == "application/json" }
        puts*.body == [[hue: [value: 180], sat: [value: 80], brightness: [value: 40], on: [value: true]],
                       [brightness: [value: 30, duration: 2], on: [value: true]],
                       [ct: [value: 6500], on: [value: true]]]
    }

    def "level zero turns the panels off instead of setting zero brightness"() {
        when:
        driver.setLevel(0)

        then:
        requests.find { it.method == "PUT" }.body == [on: [value: false]]
    }

    def "selects effects by list position, by name, and cycles from the active one"() {
        given:
        driver.refresh()
        requests.clear()

        when:
        driver.setEffect(3)
        driver.setEffectByName("Northern Lights")
        driver.setNextEffect()
        driver.setEffectByName("Missing")

        then:
        requests.findAll { it.method == "PUT" }*.body == [[select: "Forest"], [select: "Northern Lights"], [select: "Forest"]]
        requests.findAll { it.method == "PUT" }*.uri.every { it.endsWith("/fixture-token/effects") }
        driver.log.messages.any { it.contains("no effect named 'Missing'") }
    }

    def "pairing stores the token and starts polling; outside pairing mode it explains the button"() {
        given:
        driver.settings.remove("authToken")

        when:
        pairStatus = 403
        driver.pair()

        then:
        driver.settings.authToken == null
        driver.log.messages.any { it.contains("Hold its power button") }

        when:
        pairStatus = 200
        driver.pair()

        then:
        requests.find { it.method == "POST" }.uri == "http://192.0.2.10:16021/api/v1/new"
        driver.settings.authToken == "paired-token"
        driver.scheduled*.handler == ["refresh"]
        driver.device.currentValue("connection") == "online"
        !driver.log.messages.any { it.contains("paired-token") }
    }

    def "a rejected token reports unauthorized and an unreachable controller reports offline"() {
        when:
        failure = new HttpResponseException([status: 401])
        driver.refresh()

        then:
        driver.device.currentValue("connection") == "unauthorized"

        when:
        failure = new java.net.SocketTimeoutException("timeout")
        driver.on()

        then:
        driver.device.currentValue("connection") == "offline"
        !driver.log.messages.any { it.contains("fixture-token") }
    }

    def "commands without a token do not reach the network"() {
        given:
        driver.settings.remove("authToken")

        when:
        driver.on()
        driver.refresh()

        then:
        requests.isEmpty()
        driver.device.currentValue("connection") == "unpaired"
    }
}
