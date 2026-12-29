package kayak.bootstrap.error

import kayak.common.DomainException
import kayak.common.ErrorCode
import kayak.common.ErrorKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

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
    fun `지원하지 않는 메서드는 Spring의 상태를 유지한다`() {
        mvc.get("/body").andExpect {
            status { isMethodNotAllowed() }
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

        @PostMapping("/body")
        fun body(@RequestBody body: Map<String, String>): Map<String, String> = body
    }
}
