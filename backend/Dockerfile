# 배포용 이미지(Render). 로컬 개발에는 쓰지 않는다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
RUN sh ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
RUN useradd --system app
USER app
ENV SPRING_PROFILES_ACTIVE=prod
# 무료 서버(메모리 512MB, 느린 CPU)에 맞춰 메모리를 아끼고 빨리 켜지게 한다. 시간은 한국 시간으로 맞춘다.
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=50", "-XX:TieredStopAtLevel=1", "-Xss512k", "-Duser.timezone=Asia/Seoul", "-jar", "app.jar"]
