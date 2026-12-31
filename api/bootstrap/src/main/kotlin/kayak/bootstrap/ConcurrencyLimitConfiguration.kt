package kayak.bootstrap

import kayak.common.LimitedConcurrency
import org.springframework.aop.interceptor.ConcurrencyThrottleInterceptor
import org.springframework.aop.support.DefaultPointcutAdvisor
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut
import org.springframework.beans.factory.annotation.Value
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Role
import org.springframework.core.Ordered
import org.springframework.resilience.InvocationRejectedException
import java.time.Duration

/** [LimitedConcurrency]를 붙인 함수 전체에 한도 하나를 적용한다. 이유는 docs/adr/0013_LIMITED_CONCURRENCY.md에 있다. */
@Configuration(proxyBeanMethods = false)
class ConcurrencyLimitConfiguration {
    // Spring이 트랜잭션을 위해 만드는 프록시는 ROLE_INFRASTRUCTURE인 advisor만 적용한다.
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    fun concurrencyLimitAdvisor(
        @Value("\${limited-concurrency.limit}") limit: Int,
        @Value("\${limited-concurrency.max-wait}") maxWait: Duration,
    ) = DefaultPointcutAdvisor(
        AnnotationMatchingPointcut(null, LimitedConcurrency::class.java, true),
        SharedConcurrencyLimit(limit, maxWait),
    ).apply {
        // 트랜잭션(LOWEST_PRECEDENCE)보다 먼저 실행해, 기다리는 동안 DB 연결을 차지하지 않는다.
        order = Ordered.LOWEST_PRECEDENCE - 1
    }
}

private class SharedConcurrencyLimit(limit: Int, maxWait: Duration) : ConcurrencyThrottleInterceptor(limit) {
    init {
        setConcurrencyAccessTimeout(maxWait.toMillis())
    }

    override fun onAccessRejected(msg: String): Unit = throw InvocationRejectedException(msg, this)
}
