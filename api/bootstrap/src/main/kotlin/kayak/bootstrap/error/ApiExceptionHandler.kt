package kayak.bootstrap.error

import kayak.common.DomainException
import kayak.common.ErrorKind
import org.slf4j.LoggerFactory
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.resilience.InvocationRejectedException
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.InsufficientAuthenticationException
import org.springframework.security.web.csrf.CsrfException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import java.sql.SQLException
import java.sql.SQLTransientConnectionException

/** 오류를 ProblemDetail로 바꾸고 `code`를 넣는다. 코드 목록과 예외는 api/docs/USE_CASES.md 3장에 있다. */
@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(DomainException::class)
    fun handleDomain(exception: DomainException): ProblemDetail =
        problem(exception.code.kind.toStatus(), exception.code.name, exception.message)

    @ExceptionHandler(BadCredentialsException::class)
    fun handleLoginFailed(exception: BadCredentialsException): ProblemDetail =
        problem(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "로그인 ID나 비밀번호가 맞지 않습니다.")

    @ExceptionHandler(InsufficientAuthenticationException::class)
    fun handleUnauthenticated(exception: InsufficientAuthenticationException): ProblemDetail =
        problem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "로그인이 필요합니다.")

    @ExceptionHandler(CsrfException::class)
    fun handleCsrf(exception: CsrfException): ProblemDetail =
        problem(HttpStatus.FORBIDDEN, "CSRF_TOKEN_INVALID", "CSRF 토큰이 없거나 맞지 않습니다.")

    /** 교착과 잠금 대기 초과. 잠금 순서가 틀렸다는 신호일 수 있어 다시 시도하지 않고 로그를 남긴다(docs/adr/0003_BOOKING_CONCURRENCY.md). */
    @ExceptionHandler(PessimisticLockingFailureException::class)
    fun handleLockFailure(exception: PessimisticLockingFailureException): ProblemDetail {
        log.error("잠금을 얻지 못함", exception)
        return temporarilyUnavailable()
    }

    /** 동시 처리 한도 초과. 몰릴 때 한꺼번에 생기고 원인이 분명하므로 스택 없이 남긴다(docs/adr/0013_LIMITED_CONCURRENCY.md). */
    @ExceptionHandler(InvocationRejectedException::class)
    fun handleConcurrencyLimit(exception: InvocationRejectedException): ProblemDetail {
        log.warn("동시 처리 한도를 넘어 거절함: {}", exception.message)
        return temporarilyUnavailable()
    }

    /** DB 오류는 JDBC, JPA, 로그인마다 다른 예외로 감싸여 오므로 원인까지 보고 503과 500을 나눈다. */
    @ExceptionHandler(Exception::class)
    fun handleOther(exception: Exception): ProblemDetail {
        if (generateSequence<Throwable>(exception) { it.cause }.none(::isDatabaseUnavailable)) return unexpected(exception)
        log.error("DB 연결을 얻지 못했거나 쿼리가 시간을 넘김", exception)
        return temporarilyUnavailable()
    }

    // Spring MVC가 던지는 오류는 이 함수로 온다. 400과 500에만 코드를 붙이고 404, 405, 406, 415 등은 Spring의 응답을 그대로 쓴다.
    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        if (statusCode.isSameCodeAs(HttpStatus.INTERNAL_SERVER_ERROR)) {
            return super.handleExceptionInternal(ex, unexpected(ex), headers, statusCode, request)
        }
        val response = super.handleExceptionInternal(ex, body, headers, statusCode, request)
        if (statusCode.isSameCodeAs(HttpStatus.BAD_REQUEST)) {
            (response?.body as? ProblemDetail)?.setProperty("code", "INVALID_REQUEST")
        }
        return response
    }

    /** 연결 풀에서 연결을 얻지 못했거나 쿼리가 취소된 경우. 둘 다 저장된 것이 없어 다시 시도해도 된다. */
    private fun isDatabaseUnavailable(cause: Throwable): Boolean =
        cause is SQLTransientConnectionException || (cause is SQLException && cause.sqlState == QUERY_CANCELED)

    private fun unexpected(exception: Exception): ProblemDetail {
        log.error("예상하지 못한 오류", exception)
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "요청을 처리하지 못했습니다.")
    }

    private fun temporarilyUnavailable(): ProblemDetail =
        problem(HttpStatus.SERVICE_UNAVAILABLE, "TEMPORARILY_UNAVAILABLE", "일시적으로 요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요.")

    private fun problem(status: HttpStatus, code: String, detail: String): ProblemDetail =
        ProblemDetail.forStatusAndDetail(status, detail).apply { setProperty("code", code) }

    private fun ErrorKind.toStatus(): HttpStatus = when (this) {
        ErrorKind.INVALID -> HttpStatus.BAD_REQUEST
        ErrorKind.FORBIDDEN -> HttpStatus.FORBIDDEN
        ErrorKind.NOT_FOUND -> HttpStatus.NOT_FOUND
        ErrorKind.CONFLICT -> HttpStatus.CONFLICT
        ErrorKind.RULE_VIOLATION -> HttpStatus.UNPROCESSABLE_CONTENT
    }

    private companion object {
        /** PostgreSQL이 `statement_timeout`을 넘긴 쿼리를 취소할 때의 SQLSTATE. */
        const val QUERY_CANCELED = "57014"
    }
}
