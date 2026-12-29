package kayak.bootstrap

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.test.context.DynamicPropertyRegistrar
import java.util.UUID

/** 초기 계정의 비밀번호. 저장소에 값을 남기지 않도록 실행할 때마다 새로 만든다. */
object TestAccounts {
    val password: String = UUID.randomUUID().toString()
}

@TestConfiguration(proxyBeanMethods = false)
class TestAccountsConfiguration {
    @Bean
    fun accountPassword() = DynamicPropertyRegistrar { it.add("account-password") { TestAccounts.password } }
}
