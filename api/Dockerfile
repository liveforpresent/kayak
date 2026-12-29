FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle sh gradlew --no-daemon --console=plain :bootstrap:bootJar
RUN java -Djarmode=tools -jar bootstrap/build/libs/kayak.jar extract --layers --destination /extracted

FROM eclipse-temurin:25.0.5.1_2-jre-alpine-3.24
# secrets-init이 만든 파일의 소유자와 같은 UID를 쓴다(docs/adr/0006_SECRETS_AND_ACCOUNTS.md).
RUN addgroup -g 10001 kayak && adduser -D -H -u 10001 -G kayak kayak
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "kayak.jar"]
