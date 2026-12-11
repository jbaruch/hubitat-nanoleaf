package hubitat

import org.codehaus.groovy.control.CompilerConfiguration

/** Loads a Hubitat driver without executing its metadata block. */
class HubitatDriverHarness {
    static HubitatDriverScript load(File driverFile) {
        def config = new CompilerConfiguration(scriptBaseClass: HubitatDriverScript.name)
        def shell = new GroovyShell(HubitatDriverHarness.classLoader, new Binding(), config)
        return (HubitatDriverScript) shell.parse(driverFile)
    }
}

/**
 * The slice of the Hubitat driver API that NanoleafPanels uses. It records platform work and
 * hands each HTTP call to the spec's `httpResponse` closure. It does not model the hub sandbox,
 * and it does not prove that the hub runs a schedule or serializes a request body the same way.
 * docs/manual-validation.md covers that on a real hub.
 */
abstract class HubitatDriverScript extends Script {
    Map state = [:]
    Map settings = [:]
    DriverDeviceStub device = new DriverDeviceStub(script: this)
    LogRecorder log = new LogRecorder()
    Closure httpResponse

    List<Map> events = []
    List<Map> scheduled = []
    List<String> unscheduled = []

    Object run() { null }

    def propertyMissing(String name) { settings[name] }

    def propertyMissing(String name, Object value) { settings[name] = value }

    // Groovy 2.4's Script.setProperty writes every property to the binding, even when the class
    // declares a field of that name, so `driver.httpResponse = {...}` would leave the field null.
    void setProperty(String name, Object value) {
        if (metaClass.hasProperty(this, name)) {
            metaClass.setProperty(this, name, value)
        } else {
            super.setProperty(name, value)
        }
    }

    void sendEvent(Map event) {
        events << event
        if (event.name != null) device.attributes[event.name as String] = event.value
    }

    void runIn(Number seconds, String handler, Map options = [:]) {
        scheduled.removeAll { it.handler == handler }
        scheduled << [seconds: seconds, handler: handler, options: options]
    }

    void runEvery1Minute(String handler) {
        runIn(60, handler)
    }

    void unschedule(String handler) {
        unscheduled << handler
        scheduled.removeAll { it.handler == handler }
    }

    void httpGet(Map params, Closure callback) { callback.call(httpResponse.call('GET', params)) }

    void httpPost(Map params, Closure callback) { callback.call(httpResponse.call('POST', params)) }

    void httpPut(Map params, Closure callback) { callback.call(httpResponse.call('PUT', params)) }
}

class DriverDeviceStub {
    HubitatDriverScript script
    String displayName = "Nanoleaf"
    Map attributes = [:]
    Map<String, String> data = [:]

    def currentValue(String name) { attributes[name] }

    String getDataValue(String name) { data[name] }

    void updateDataValue(String name, String value) { data[name] = value }

    void updateSetting(String name, Map specification) {
        def value = specification.value
        if (specification.type == "bool") value = value.toString() == "true"
        script.settings[name] = value
    }
}

class LogRecorder {
    List<String> messages = []

    void debug(Object m) { messages << "debug: ${m}" }

    void info(Object m) { messages << "info: ${m}" }

    void warn(Object m) { messages << "warn: ${m}" }

    void error(Object m) { messages << "error: ${m}" }
}
