package groovyx.net.http

/**
 * Test double for the platform's HttpResponseException, which ships inside Hubitat and is not on
 * the test classpath.
 *
 * On Hubitat 2.5.1.x a failed call can raise this with a null `response`, and `getStatusCode()`
 * dereferences it, so reading `e.statusCode` throws NPE from inside the getter. Constructing the
 * double with a null response reproduces that; a Map models a platform that populated it.
 */
class HttpResponseException extends RuntimeException {
    Object response

    HttpResponseException(Object response = null, String message = 'http failure') {
        super(message)
        this.response = response
    }

    int getStatusCode() {
        return response.status
    }
}
