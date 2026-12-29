package kayak.bootstrap

import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

// 다른 모듈의 컴포넌트, 엔티티, 저장소도 찾도록 공통 상위 패키지를 지정한다.
@SpringBootApplication(scanBasePackages = ["kayak"])
@AutoConfigurationPackage(basePackages = ["kayak"])
class KayakApplication

fun main(args: Array<String>) {
    runApplication<KayakApplication>(*args)
}
