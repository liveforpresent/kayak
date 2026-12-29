package kayak.bootstrap

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@IntegrationTest
class HealthEndpointTest @Autowired constructor(private val mvc: MockMvc) {
    @Test
    fun `상태 확인은 상태값만 응답한다`() {
        mvc.get("/api/health").andExpect {
            status { isOk() }
            content { json("""{"status":"UP"}""", JsonCompareMode.STRICT) }
        }
    }

    @Test
    fun `다른 Actuator 기능은 열지 않는다`() {
        for (path in listOf("/api", "/api/env", "/api/info", "/actuator", "/actuator/health")) {
            mvc.get(path).andExpect {
                status { isNotFound() }
                content { contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON) }
            }
        }
    }
}
