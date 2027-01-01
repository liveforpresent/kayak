package kayak.bootstrap.auth

import kayak.bootstrap.ApiClient
import kayak.bootstrap.ApiClient.Companion.CSRF_COOKIE
import kayak.bootstrap.ApiClient.Companion.SESSION_COOKIE
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestAccounts
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient

@IntegrationTest
class AuthenticationTest(@LocalServerPort port: Int, private val jdbc: JdbcClient) {
    private val client = ApiClient(port)

    @ParameterizedTest
    @CsvSource("admin1, 관리자1, ADMIN", "admin2, 관리자2, ADMIN", "member1, 구성원1, MEMBER", "member2, 구성원2, MEMBER")
    fun `BR-01 구성원과 관리자가 각자의 계정으로 로그인한다`(loginId: String, name: String, role: String) {
        assertEquals(204, client.login(loginId).status)

        val me = client.get("/api/auth/me")
        assertEquals(200, me.status)
        assertEquals(setOf("id", "name", "role"), me.json.keys)
        val id = jdbc.sql("SELECT id::text FROM member WHERE login_id = '$loginId'").query(String::class.java).single()
        assertEquals(id, me.json["id"])
        assertEquals(name, me.json["name"])
        assertEquals(role, me.json["role"])
    }

    @ParameterizedTest
    @ValueSource(strings = ["/api/auth/me", "/api/places", "/api/bookings/me", "/api/auth/login", "/api", "/login", "/"])
    fun `BR-01 로그인하지 않으면 401이고 세션을 만들지 않는다`(path: String) {
        val response = client.get(path)

        assertEquals(401, response.status)
        assertEquals("UNAUTHENTICATED", response.code)
        assertFalse(SESSION_COOKIE in client.cookies)
    }

    @Test
    fun `BR-01 로그인하지 않은 변경 요청은 CSRF를 먼저 확인하고 401로 거절한다`() {
        for (path in listOf("/api/bookings", "/api/admin/bookings/1/approve")) {
            val withoutToken = client.postForm(path, csrfToken = null)
            assertEquals(403, withoutToken.status)
            assertEquals("CSRF_TOKEN_INVALID", withoutToken.code)

            val withToken = client.postForm(path)
            assertEquals(401, withToken.status)
            assertEquals("UNAUTHENTICATED", withToken.code)
        }
    }

    @Test
    fun `로그인하는 중에 예상하지 못한 DB 오류가 나면 로그인 실패가 아니라 500이다`() {
        jdbc.sql("ALTER TABLE member RENAME TO member_unavailable").update()
        try {
            val response = client.login("member1")
            assertEquals(500, response.status)
            assertEquals("INTERNAL_ERROR", response.code)
            assertFalse("member" in response.body) { response.body }
        } finally {
            jdbc.sql("ALTER TABLE member_unavailable RENAME TO member").update()
        }
    }

    @Test
    fun `BR-01 로그인에 실패한 이유를 구분하지 않는다`() {
        val attempts = listOf(
            "member1" to "wrong",
            "nobody" to TestAccounts.password,
            "member1" to "",
            "" to TestAccounts.password,
        )
        val responses = attempts.map { (loginId, password) -> client.login(loginId, password) }

        assertEquals(401, responses.first().status)
        assertEquals("LOGIN_FAILED", responses.first().code)
        assertEquals(1, responses.map { it.status to it.body }.toSet().size)
        assertEquals(401, client.get("/api/auth/me").status)
    }

    @Test
    fun `BR-01 로그아웃하면 이전 세션으로 아무것도 할 수 없다`() {
        client.login("member1")
        val oldSession = client.cookies.getValue(SESSION_COOKIE)

        assertEquals(204, client.postForm("/api/auth/logout").status)
        client.cookies[SESSION_COOKIE] = oldSession
        assertEquals(401, client.get("/api/auth/me").status)
    }

    @Test
    fun `BR-01 로그인하지 않고 로그아웃하면 401이다`() {
        val response = client.postForm("/api/auth/logout")

        assertEquals(401, response.status)
        assertEquals("UNAUTHENTICATED", response.code)
    }

    @Test
    fun `INF-05 CSRF 토큰이 없거나 틀리면 로그인과 로그아웃을 거절한다`() {
        val account = mapOf("username" to "member1", "password" to TestAccounts.password)
        for (token in listOf(null, "wrong")) {
            val login = client.postForm("/api/auth/login", account, csrfToken = token)
            assertEquals(403, login.status)
            assertEquals("CSRF_TOKEN_INVALID", login.code)
        }
        client.login("member1")
        for (token in listOf(null, "wrong")) {
            val logout = client.postForm("/api/auth/logout", csrfToken = token)
            assertEquals(403, logout.status)
            assertEquals("CSRF_TOKEN_INVALID", logout.code)
        }
        assertEquals(200, client.get("/api/auth/me").status)
    }

    @Test
    fun `INF-05 로그인하면 이전 토큰은 못 쓰고 새 토큰으로 요청한다`() {
        client.get("/api/health")
        val oldToken = client.cookies.getValue(CSRF_COOKIE)
        client.login("member1")
        client.get("/api/auth/me")

        assertNotEquals(oldToken, client.cookies[CSRF_COOKIE])
        assertEquals(403, client.postForm("/api/auth/logout", csrfToken = oldToken).status)
        assertEquals(204, client.postForm("/api/auth/logout").status)
    }

    @Test
    fun `INF-05 세션 쿠키는 HttpOnly와 SameSite=Lax다`() {
        val session = client.login("member1").setCookies.singleOrNull { it.startsWith("$SESSION_COOKIE=") }

        assertNotNull(session)
        val attributes = session!!.split(';').map { it.trim().lowercase() }
        assertTrue(attributes.containsAll(listOf("httponly", "samesite=lax"))) { attributes.drop(1).toString() }
    }

    @Test
    fun `INF-05 로그인할 때마다 세션 ID를 바꾼다`() {
        client.login("member1")
        val oldSession = client.cookies.getValue(SESSION_COOKIE)
        client.login("admin1")

        assertNotEquals(oldSession, client.cookies[SESSION_COOKIE])
        assertEquals("ADMIN", client.get("/api/auth/me").json["role"])
    }
}
