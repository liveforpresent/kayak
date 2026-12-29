package kayak.bootstrap

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** 테스트가 시각을 정하는 시계. 정하지 않으면 실제 시각이다. 서버의 기본 시간대처럼 UTC를 쓴다. */
class TestClock : Clock() {
    @Volatile
    private var fixed: Instant? = null

    /** 한국 시각으로 멈춘다. 예: `2027-01-05T10:00:01` */
    fun stopAt(korean: String) {
        fixed = Instant.parse("$korean+09:00")
    }

    fun reset() {
        fixed = null
    }

    override fun instant(): Instant = fixed ?: Instant.now()

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = throw UnsupportedOperationException()
}

@TestConfiguration(proxyBeanMethods = false)
class TestClockConfiguration {
    @Bean
    @Primary
    fun testClock() = TestClock()
}
