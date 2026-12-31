package kayak.bootstrap

import jakarta.servlet.http.HttpServlet
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration
import org.springframework.boot.web.servlet.ServletRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.test.context.TestConstructor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** application.yaml의 가상 스레드 설정이 서버에 적용되는지 DB 없이 확인한다. 이유는 docs/adr/0013_LIMITED_CONCURRENCY.md에 있다. */
@SpringBootTest(
    classes = [VirtualThreadsTest.Server::class],
    webEnvironment = WebEnvironment.RANDOM_PORT,
    // 가상 스레드를 쓰면 이 제한이 적용되지 않는다. 쓰지 않으면 요청을 두 개까지만 함께 처리한다.
    properties = ["server.tomcat.threads.max=2", "server.tomcat.threads.min-spare=1"],
)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class VirtualThreadsTest(@LocalServerPort private val port: Int, private val waiting: WaitingServlet) {
    @Test
    fun `INF-09 기다리는 요청이 요청 스레드 수보다 많아도 다른 요청에 응답한다`() {
        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val get = { path: String -> CompletableFuture.supplyAsync({ ApiClient(port).get(path).status }, executor) }
            val waitingRequests = List(WAITING) { get("/waiting") }
            try {
                check(waiting.entered.await(5, TimeUnit.SECONDS)) { "요청 ${WAITING}개가 함께 실행되지 못했다" }

                assertEquals(200, get("/other").get(5, TimeUnit.SECONDS))
            } finally {
                waiting.release.countDown()
            }
            assertEquals(List(WAITING) { 200 }, waitingRequests.map { it.get(5, TimeUnit.SECONDS) })
        }
    }

    /** 동시 처리 한도에서 차례를 기다리는 요청을 대신한다. */
    class WaitingServlet : HttpServlet() {
        val entered = CountDownLatch(WAITING)
        val release = CountDownLatch(1)

        override fun doGet(request: HttpServletRequest, response: HttpServletResponse) {
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "응답하라는 신호가 오지 않았다" }
        }
    }

    class OtherServlet : HttpServlet() {
        override fun doGet(request: HttpServletRequest, response: HttpServletResponse) = Unit
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(TomcatServletWebServerAutoConfiguration::class)
    class Server {
        @Bean
        fun waitingServlet() = WaitingServlet()

        @Bean
        fun waiting(servlet: WaitingServlet) = ServletRegistrationBean(servlet, "/waiting")

        @Bean
        fun other() = ServletRegistrationBean(OtherServlet(), "/other")
    }

    private companion object {
        const val WAITING = 5
    }
}
