FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY proto ./proto
COPY request-router ./request-router
COPY api-gateway/pom.xml ./api-gateway/pom.xml
COPY model-registry/pom.xml ./model-registry/pom.xml
COPY metrics-service/pom.xml ./metrics-service/pom.xml
RUN mvn -pl request-router -am package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=builder /workspace/request-router/target/request-router-*.jar app.jar
EXPOSE 8083 9093
ENTRYPOINT ["java", "-jar", "app.jar"]
