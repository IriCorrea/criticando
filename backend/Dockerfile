# Stage 1: Build (Maven + OpenAPI Scaffolding + Java 21)
FROM eclipse-temurin:21-jdk-noble AS builder
WORKDIR /workspace/backend

COPY api/openapi.yaml /workspace/api/openapi.yaml
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY backend/src/ src/
RUN ./mvnw -B clean package -DskipTests

# Stage 2: Minimal Non-Root Runtime (Java 21 JRE)
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

RUN groupadd --system criticando && useradd --system --gid criticando criticando
COPY --from=builder /workspace/backend/target/*.jar /app/app.jar

USER criticando
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
