# Stage 1: empacotamento executável (Java 21 LTS, sem recursos de preview)
FROM eclipse-temurin:21-jdk-alpine AS builder

WORKDIR /workspace

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY config ./config
COPY domain/build.gradle.kts ./domain/build.gradle.kts
COPY app/build.gradle.kts ./app/build.gradle.kts
COPY domain/src ./domain/src
COPY app/src ./app/src

RUN sed -i 's/\r$//' gradlew \
    && chmod +x gradlew \
    && ./gradlew --no-daemon :app:bootJar -x test \
    && BOOT_JAR="$(find app/build/libs -maxdepth 1 -type f -name '*.jar' ! -name '*-plain.jar' | head -n 1)" \
    && test -n "${BOOT_JAR}" \
    && cp "${BOOT_JAR}" /workspace/app.jar

# Stage 2: runtime mínimo não-root com fuso horário America/Sao_Paulo
FROM eclipse-temurin:21-jre-alpine AS runtime

RUN apk add --no-cache tzdata \
    && addgroup -S tratocerto \
    && adduser -S -G tratocerto -H -D tratocerto

ENV TZ=America/Sao_Paulo \
    LANG=C.UTF-8 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -Djava.io.tmpdir=/tmp"

WORKDIR /app
COPY --from=builder --chown=root:root /workspace/app.jar /app/app.jar
RUN chmod 0444 /app/app.jar

USER tratocerto:tratocerto

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/ >/dev/null || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
