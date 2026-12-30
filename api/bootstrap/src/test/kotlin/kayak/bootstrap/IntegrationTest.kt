package kayak.bootstrap

import kayak.bootstrap.booking.BookingScenarioConfiguration
import org.junit.jupiter.api.Tag
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.TestConstructor

/** 실제 PostgreSQL과 서버로 실행하는 통합 테스트. Docker가 필요하다. */
@Target(AnnotationTarget.CLASS)
@Tag("db")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // 실제로 배포하는 장소 데이터를 불러온다. 경로는 build.gradle.kts가 넘긴다.
    // 만료 정리는 저절로 실행되지 않도록 없는 날짜(2월 31일)로 바꾸고 테스트가 직접 실행한다.
    properties = ["places-file=\${kayak.places-file}", "expire-pending-bookings-cron=0 0 0 31 2 *"],
)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import(
    PostgresConfiguration::class,
    TestAccountsConfiguration::class,
    TestClockConfiguration::class,
    SqlRecorderConfiguration::class,
    BookingScenarioConfiguration::class,
)
annotation class IntegrationTest
