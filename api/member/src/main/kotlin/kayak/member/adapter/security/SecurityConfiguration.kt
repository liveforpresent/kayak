package kayak.member.adapter.security

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.InsufficientAuthenticationException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.crypto.factory.PasswordEncoderFactories
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.savedrequest.NullRequestCache
import org.springframework.web.servlet.HandlerExceptionResolver

/** 서버 세션 인증. 이유는 docs/adr/0005_AUTHENTICATION.md에 있다. */
@Configuration(proxyBeanMethods = false)
internal class SecurityConfiguration {
    @Bean
    fun passwordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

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
}
