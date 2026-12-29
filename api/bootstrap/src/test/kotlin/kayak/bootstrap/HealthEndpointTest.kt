package kayak.bootstrap

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort

@IntegrationTest
class HealthEndpointTest(@LocalServerPort port: Int) {
    private val client = ApiClient(port)

    @Test
    fun `상태 확인은 로그인 없이 상태값만 응답한다`() {
        val response = client.get("/api/health")

        assertEquals(200, response.status)
        assertEquals(mapOf("status" to "UP"), response.json)
    }

    @Test
    fun `다른 Actuator 기능은 로그인해도 열지 않는다`() {
        client.login("admin1")
        for (path in listOf("/api", "/api/env", "/api/info", "/actuator", "/actuator/health")) {
            assertEquals(404, client.get(path).status, path)
        }
    }
}
