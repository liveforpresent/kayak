package kayak.bootstrap

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.cfg.CoercionAction
import tools.jackson.databind.cfg.CoercionInputShape
import tools.jackson.databind.type.LogicalType

@Configuration(proxyBeanMethods = false)
class JsonConfiguration {
    /** 숫자와 참거짓을 글자로 고쳐 받지 않는다. `application.yaml`의 `spring.jackson` 설정으로는 막을 수 없다. */
    @Bean
    fun strictTextCustomizer() = JsonMapperBuilderCustomizer { builder ->
        builder.withCoercionConfig(LogicalType.Textual) { config ->
            for (shape in listOf(CoercionInputShape.Integer, CoercionInputShape.Float, CoercionInputShape.Boolean)) {
                config.setCoercion(shape, CoercionAction.Fail)
            }
        }
    }
}
