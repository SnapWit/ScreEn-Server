# 빌드 단계
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew --no-daemon -q dependencies > /dev/null 2>&1 || true
COPY src src
RUN ./gradlew --no-daemon -q bootJar -x test

# 실행 단계: JRE만, 일반 사용자로 실행
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 snapwit \
  && mkdir -p /data/images && chown snapwit /data/images
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
USER snapwit
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q UP || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
