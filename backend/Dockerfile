# syntax=docker/dockerfile:1.7

# Stage 1: Build (Maven + OpenAPI Scaffolding + Java 21)
FROM eclipse-temurin:21-jdk-noble AS builder
WORKDIR /workspace/backend

COPY api/openapi.yaml /workspace/api/openapi.yaml
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY backend/src/ src/
RUN ./mvnw -B clean package -DskipTests \
    && find target -maxdepth 1 -type f -name '*.jar' ! -name '*-plain.jar' -exec cp {} /workspace/app.jar \;

# Stage 2: Minimal Non-Root Runtime (Java 21 JRE)
FROM eclipse-temurin:21-jre-noble AS runtime
LABEL org.opencontainers.image.title="criticando-backend" \
      org.opencontainers.image.description="Criticando Backend API (Java 21 + Spring Boot 3)"

WORKDIR /app

ENV PORT=8080 \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

RUN groupadd --system criticando \
    && useradd --system --gid criticando --no-create-home criticando

COPY --from=builder --chown=criticando:criticando /workspace/app.jar /app/app.jar

USER criticando
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
