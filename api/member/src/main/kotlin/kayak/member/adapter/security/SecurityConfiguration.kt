package kayak.member.adapter.security

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.InsufficientAuthenticationException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.DelegatingPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.savedrequest.NullRequestCache
import org.springframework.web.servlet.HandlerExceptionResolver

/** 서버 세션 인증. 이유는 docs/adr/0005_AUTHENTICATION.md에 있다. */
@Configuration(proxyBeanMethods = false)
internal class SecurityConfiguration {
    /**
     * 비밀번호가 추측할 수 없는 무작위 값이라 해시의 비용을 최소로 한다. 로그인이 몰려도 다른 요청이 쓸 CPU를 남긴다.
     * 사용자가 비밀번호를 정하게 되면 비용을 올려야 한다(docs/adr/0005_AUTHENTICATION.md).
     */
    @Bean
    fun passwordEncoder(): PasswordEncoder =
        DelegatingPasswordEncoder("bcrypt", mapOf("bcrypt" to BCryptPasswordEncoder(MIN_BCRYPT_STRENGTH)))

    /** 필터에서 난 오류도 [errors]로 넘겨 ApiExceptionHandler가 컨트롤러의 오류와 같은 형식으로 응답하게 한다. */
    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        @Qualifier("handlerExceptionResolver") errors: HandlerExceptionResolver,
    ): SecurityFilterChain {
        // Kotlin DSL에는 spa()가 없어 Java API로 설정한다.
        http.csrf { it.spa() }
        http {
            authorizeHttpRequests {
                authorize("/api/health", permitAll)
                authorize(anyRequest, authenticated)
            }
            formLogin {
                loginProcessingUrl = "/api/auth/login"
                authenticationSuccessHandler =
                    { _, response, _ -> response.status = HttpStatus.NO_CONTENT.value() }
                authenticationFailureHandler =
                    { request, response, exception -> errors.resolveException(request, response, null, exception) }
            }
            logout {
                logoutUrl = "/api/auth/logout"
                logoutSuccessHandler = { request, response, authentication ->
                    if (authentication == null) {
                        errors.resolveException(request, response, null, InsufficientAuthenticationException("로그인하지 않음"))
                    } else {
                        response.status = HttpStatus.NO_CONTENT.value()
                    }
                }
            }
            exceptionHandling {
                authenticationEntryPoint =
                    { request, response, exception -> errors.resolveException(request, response, null, exception) }
                accessDeniedHandler =
                    { request, response, exception -> errors.resolveException(request, response, null, exception) }
            }
            // 로그인 뒤 원래 화면으로 돌려보내지 않으므로, 거절한 요청을 저장하려고 세션을 만들지 않게 한다.
            requestCache { requestCache = NullRequestCache() }
        }
        return http.build()
    }

    private companion object {
        const val MIN_BCRYPT_STRENGTH = 4
    }
}
