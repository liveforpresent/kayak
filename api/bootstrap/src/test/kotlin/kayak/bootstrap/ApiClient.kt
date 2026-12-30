package kayak.bootstrap

import com.jayway.jsonpath.JsonPath
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** 브라우저처럼 쿠키를 보관하고 CSRF 토큰을 헤더로 돌려보내는 클라이언트. 사용자 한 명마다 하나씩 만든다. */
class ApiClient(private val port: Int) {
    val cookies = mutableMapOf<String, String>()

    fun get(path: String): ApiResponse = send(path) { GET() }

    /** [csrfToken]이 null이면 토큰 없이 보낸다. */
    fun postForm(
        path: String,
        form: Map<String, String> = emptyMap(),
        csrfToken: String? = csrfToken(),
    ): ApiResponse = send(path) {
        csrfToken?.let { header("X-XSRF-TOKEN", it) }
        header("Content-Type", "application/x-www-form-urlencoded")
        POST(HttpRequest.BodyPublishers.ofString(form.entries.joinToString("&") { "${it.key}=${encode(it.value)}" }))
    }

    fun postJson(path: String, json: String, csrfToken: String? = csrfToken()): ApiResponse =
        sendJson("POST", path, json, csrfToken)

    fun putJson(path: String, json: String): ApiResponse = sendJson("PUT", path, json, csrfToken())

    fun delete(path: String): ApiResponse = sendJson("DELETE", path, "", csrfToken())

    private fun sendJson(method: String, path: String, json: String, csrfToken: String?): ApiResponse = send(path) {
        csrfToken?.let { header("X-XSRF-TOKEN", it) }
        header("Content-Type", "application/json")
        method(method, HttpRequest.BodyPublishers.ofString(json))
    }

    fun login(loginId: String, password: String = TestAccounts.password): ApiResponse =
        postForm("/api/auth/login", mapOf("username" to loginId, "password" to password))

    private fun csrfToken(): String {
        if (CSRF_COOKIE !in cookies) get("/api/health")
        return cookies[CSRF_COOKIE].orEmpty()
    }

    private fun send(path: String, build: HttpRequest.Builder.() -> Unit): ApiResponse {
        val request = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
        if (cookies.isNotEmpty()) request.header("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        val response = HTTP.send(request.apply(build).build(), HttpResponse.BodyHandlers.ofString())
        val setCookies = response.headers().allValues("Set-Cookie")
        setCookies.map { it.substringBefore(';') }.forEach { cookie ->
            val (name, value) = cookie.split('=', limit = 2)
            if (value.isEmpty()) cookies.remove(name) else cookies[name] = value
        }
        return ApiResponse(response.statusCode(), response.body(), setCookies)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

    companion object {
        const val CSRF_COOKIE = "XSRF-TOKEN"
        const val SESSION_COOKIE = "JSESSIONID"
        private val HTTP: HttpClient = HttpClient.newHttpClient()
    }
}

data class ApiResponse(val status: Int, val body: String, val setCookies: List<String>) {
    val json: Map<String, Any?> get() = JsonPath.read(body, "$")
    val code: Any? get() = json["code"]
}
