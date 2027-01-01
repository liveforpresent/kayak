package kayak.bootstrap.error

import kayak.common.DomainException
import kayak.common.ErrorCode
import kayak.common.ErrorKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.jdbc.CannotGetJdbcConnectionException
import org.springframework.resilience.InvocationRejectedException
import org.springframework.security.authentication.InternalAuthenticationServiceException
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.sql.SQLException
import java.sql.SQLTransientConnectionException

class ApiExceptionHandlerTest {
    private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(FailingController())
        .setControllerAdvice(ApiExceptionHandler())
        .build()

    @ParameterizedTest
    @CsvSource("INVALID, 400", "FORBIDDEN, 403", "NOT_FOUND, 404", "CONFLICT, 409", "RULE_VIOLATION, 422")
    fun `규칙 위반은 분류에 맞는 상태와 코드로 응답한다`(kind: ErrorKind, expected: Int) {
        mvc.get("/domain/$kind").andExpect {
            status { isEqualTo(expected) }
            content { contentType(MediaType.APPLICATION_PROBLEM_JSON) }
            jsonPath("$.code") { value("TEST_$kind") }
            jsonPath("$.detail") { value("규칙을 어겼습니다.") }
        }
    }

    @Test
    fun `읽을 수 없는 본문은 INVALID_REQUEST로 응답한다`() {
        mvc.post("/body") {
            contentType = MediaType.APPLICATION_JSON
            content = "{"
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }

    @Test
    fun `예상하지 못한 오류는 내부 내용을 응답에 넣지 않는다`() {
        val body = mvc.get("/unexpected").andExpect {
            status { isInternalServerError() }
            jsonPath("$.code") { value("INTERNAL_ERROR") }
        }.andReturn().response.contentAsString
        check("내부 내용" !in body) { body }
    }

    @Test
    fun `동시 처리 한도를 넘어 거절되면 TEMPORARILY_UNAVAILABLE로 응답한다`() {
        val body = mvc.get("/rejected").andExpect {
            status { isServiceUnavailable() }
            jsonPath("$.code") { value("TEMPORARILY_UNAVAILABLE") }
        }.andReturn().response.contentAsString
        check("내부 내용" !in body) { body }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/no-connection", "/no-connection-at-login", "/query-canceled"])
    fun `BR-41 DB 연결을 얻지 못하거나 쿼리가 시간을 넘기면 TEMPORARILY_UNAVAILABLE로 응답한다`(path: String) {
        val body = mvc.get(path).andExpect {
            status { isServiceUnavailable() }
            jsonPath("$.code") { value("TEMPORARILY_UNAVAILABLE") }
        }.andReturn().response.contentAsString
        check("내부 내용" !in body) { body }
    }

    @Test
    fun `BR-41 그 밖의 DB 오류는 INTERNAL_ERROR로 응답한다`() {
        mvc.get("/connection-lost").andExpect {
            status { isInternalServerError() }
            jsonPath("$.code") { value("INTERNAL_ERROR") }
        }
    }

    @Test
    fun `Spring이 던지는 500도 INTERNAL_ERROR로 응답한다`() {
        val body = mvc.get("/missing-variable").andExpect {
            status { isInternalServerError() }
            jsonPath("$.code") { value("INTERNAL_ERROR") }
        }.andReturn().response.contentAsString
        check("bookingId" !in body) { body }
    }

    @Test
    fun `지원하지 않는 메서드는 Spring의 상태를 유지한다`() {
        mvc.get("/body").andExpect {
            status { isMethodNotAllowed() }
            jsonPath("$.code") { doesNotExist() }
        }
    }

    @Test
    fun `지원하지 않는 본문 형식은 Spring의 상태를 유지한다`() {
        mvc.post("/body") {
            contentType = MediaType.TEXT_PLAIN
            content = "text"
        }.andExpect {
            status { isUnsupportedMediaType() }
            jsonPath("$.code") { doesNotExist() }
        }
    }

    private class TestErrorCode(override val name: String, override val kind: ErrorKind) : ErrorCode

    @RestController
    class FailingController {
        @GetMapping("/domain/{kind}")
        fun domain(@PathVariable("kind") kind: ErrorKind): Unit =
            throw DomainException(TestErrorCode("TEST_$kind", kind), "규칙을 어겼습니다.")

        @GetMapping("/unexpected")
        fun unexpected(): Unit = error("내부 내용")

        @GetMapping("/rejected")
        fun rejected(): Unit = throw InvocationRejectedException("내부 내용", this)

        @GetMapping("/no-connection")
        fun noConnection(): Unit =
            throw CannotGetJdbcConnectionException("내부 내용", SQLTransientConnectionException("내부 내용"))

        // Spring Security는 계정을 조회하다 난 오류를 인증 오류로 감싼다.
        @GetMapping("/no-connection-at-login")
        fun noConnectionAtLogin(): Unit = throw InternalAuthenticationServiceException(
            "내부 내용",
            CannotGetJdbcConnectionException("내부 내용", SQLTransientConnectionException("내부 내용")),
        )

        @GetMapping("/query-canceled")
        fun queryCanceled(): Unit = throw IllegalStateException("내부 내용", SQLException("내부 내용", "57014"))

        // 커밋하다 끊겼다면 저장됐을 수도 있어 다시 시도하라고 하지 않는다.
        @GetMapping("/connection-lost")
        fun connectionLost(): Unit = throw IllegalStateException("내부 내용", SQLException("내부 내용", "08006"))

        // 경로에 없는 변수를 요구해 Spring이 MissingPathVariableException(500)을 던지게 한다.
        @GetMapping("/missing-variable")
        fun missingVariable(@PathVariable("bookingId") bookingId: String): String = bookingId

        @PostMapping("/body")
        fun body(@RequestBody body: Map<String, String>): Map<String, String> = body
    }
}
