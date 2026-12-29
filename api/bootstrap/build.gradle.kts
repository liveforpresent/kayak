plugins {
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(project(":common"))
    implementation(project(":member"))
    implementation(project(":place"))
    implementation(project(":booking"))
    implementation(libs.kotlin.reflect)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.springdoc.openapi.starter.webmvc.api)
    runtimeOnly(libs.flyway.database.postgresql)
    // 요청 본문을 Kotlin 클래스로 읽고, 빠진 필수값을 오류로 처리한다.
    runtimeOnly(libs.jackson.module.kotlin)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.archunit.junit6)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)
}

tasks.bootJar {
    archiveFileName = "kayak.jar"
}

tasks.jar {
    enabled = false
}

// Testcontainers가 compose와 같은 PostgreSQL 이미지를 쓰도록 태그를 compose.yaml에서 읽는다(INF-01).
val composeFile = rootDir.resolve("../compose.yaml")

// 통합 테스트는 실제로 배포하는 장소 데이터를 불러온다.
val placesFile = rootDir.resolve("../data/places.json")

tasks.test {
    inputs.file(composeFile).withPropertyName("composeFile").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("kayak.compose-file", composeFile.absolutePath)
    inputs.file(placesFile).withPropertyName("placesFile").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("kayak.places-file", placesFile.absolutePath)
}
