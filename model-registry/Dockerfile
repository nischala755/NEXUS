FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY proto ./proto
COPY model-registry ./model-registry
COPY api-gateway/pom.xml ./api-gateway/pom.xml
COPY request-router/pom.xml ./request-router/pom.xml
COPY metrics-service/pom.xml ./metrics-service/pom.xml
RUN mvn -pl model-registry -am package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=builder /workspace/model-registry/target/model-registry-*.jar app.jar
EXPOSE 8082 9092
ENTRYPOINT ["java", "-jar", "app.jar"]
