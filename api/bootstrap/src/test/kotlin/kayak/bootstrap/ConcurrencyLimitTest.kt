package kayak.bootstrap

import kayak.common.LimitedConcurrency
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.resilience.InvocationRejectedException
import org.springframework.test.context.TestConstructor
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.annotation.EnableTransactionManagement
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.SimpleTransactionStatus
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 한도의 동작만 DB 없이 확인한다. 어느 유스케이스에 붙는지는 ARCH-29가, 실제 요청은 PlaceLockConcurrencyTest가 확인한다. */
@SpringBootTest(
    classes = [ConcurrencyLimitConfiguration::class, ConcurrencyLimitTest.Services::class],
    webEnvironment = WebEnvironment.NONE,
    properties = ["limited-concurrency.limit=2", "limited-concurrency.max-wait=1s"],
)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class ConcurrencyLimitTest(
    private val first: FirstService,
    private val second: SecondService,
    private val unlimited: UnlimitedService,
    private val transactions: CountingTransactions,
) {
    @BeforeEach
    fun reset() = transactions.started.set(0)

    @Test
    fun `INF-08 한도를 함께 쓰고 넘친 요청은 트랜잭션을 시작하지 않고 거절된다`() {
        occupyAll {
            assertThrows(InvocationRejectedException::class.java) { first.execute {} }
            assertThrows(InvocationRejectedException::class.java) { second.execute {} }

            assertEquals(2, transactions.started.get())
        }
    }

    @Test
    fun `INF-08 한도가 찼어도 제한하지 않는 기능은 바로 실행된다`() {
        occupyAll {
            unlimited.execute {}

            assertEquals(3, transactions.started.get())
        }
    }

    @Test
    fun `INF-08 기다리는 동안 자리가 나면 실행된다`() {
        lateinit var waiting: CompletableFuture<Void>
        occupyAll {
            waiting = runInNewThread { first.execute {} }
        }

        waiting.get(5, TimeUnit.SECONDS)
        assertEquals(3, transactions.started.get())
    }

    @Test
    fun `INF-08 실패한 요청도 자리를 돌려준다`() {
        repeat(3) {
            assertThrows(IllegalStateException::class.java) { first.execute { error("실패") } }
        }

        first.execute {}
        assertEquals(4, transactions.started.get())
    }

    /** 서로 다른 서비스가 자리를 하나씩, 모두 차지한 동안 [action]을 실행한다. */
    private fun occupyAll(action: () -> Unit) {
        val entered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val hold = {
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "자리를 돌려주라는 신호가 오지 않았다" }
        }
        val running = listOf(
            runInNewThread { first.execute(hold) },
            runInNewThread { second.execute(hold) },
        )
        try {
            check(entered.await(5, TimeUnit.SECONDS)) { "두 서비스가 자리를 차지하지 못했다" }
            action()
        } finally {
            release.countDown()
        }
        running.forEach { it.get(5, TimeUnit.SECONDS) }
    }

    /** 공용 스레드 풀은 CPU가 적으면 스레드가 하나뿐이라, 앞선 작업이 기다리는 동안 다음 작업을 시작하지 못한다. */
    private fun runInNewThread(action: () -> Unit): CompletableFuture<Void> =
        CompletableFuture.runAsync(action) { Thread.ofVirtual().start(it) }

    open class FirstService {
        @LimitedConcurrency
        @Transactional
        open fun execute(action: () -> Unit) = action()
    }

    open class SecondService {
        @LimitedConcurrency
        @Transactional
        open fun execute(action: () -> Unit) = action()
    }

    open class UnlimitedService {
        @Transactional
        open fun execute(action: () -> Unit) = action()
    }

    /** DB 연결 대신 트랜잭션을 시작한 횟수를 센다. */
    class CountingTransactions : PlatformTransactionManager {
        val started = AtomicInteger()

        override fun getTransaction(definition: TransactionDefinition?): TransactionStatus {
            started.incrementAndGet()
            return SimpleTransactionStatus()
        }

        override fun commit(status: TransactionStatus) = Unit

        override fun rollback(status: TransactionStatus) = Unit
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    class Services {
        @Bean
        fun firstService() = FirstService()

        @Bean
        fun secondService() = SecondService()

        @Bean
        fun unlimitedService() = UnlimitedService()

        @Bean
        fun transactionManager() = CountingTransactions()
    }
}
