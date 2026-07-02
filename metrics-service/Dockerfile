FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY proto ./proto
COPY metrics-service ./metrics-service
COPY api-gateway/pom.xml ./api-gateway/pom.xml
COPY model-registry/pom.xml ./model-registry/pom.xml
COPY request-router/pom.xml ./request-router/pom.xml
RUN mvn -pl metrics-service -am package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=builder /workspace/metrics-service/target/metrics-service-*.jar app.jar
EXPOSE 8085
ENTRYPOINT ["java", "-jar", "app.jar"]
