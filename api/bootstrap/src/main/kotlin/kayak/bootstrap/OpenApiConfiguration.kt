package kayak.bootstrap

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import kayak.member.domain.Actor
import org.springdoc.core.utils.SpringDocUtils
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** `GET /api/docs`의 API 명세. 로그인과 로그아웃은 Spring Security가 처리해 나오지 않는다(api/docs/USE_CASES.md). */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {
    init {
        // Actor는 로그인 정보에서 만들므로 요청하는 쪽이 보내는 값이 아니다.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(Actor::class.java)
    }

    @Bean
    fun openApi(): OpenAPI = OpenAPI().info(Info().title("kayak API").version("1"))
}
