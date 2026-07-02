FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /workspace
COPY pom.xml .
COPY proto ./proto
COPY api-gateway ./api-gateway
COPY model-registry/pom.xml ./model-registry/pom.xml
COPY request-router/pom.xml ./request-router/pom.xml
COPY metrics-service/pom.xml ./metrics-service/pom.xml
RUN mvn -pl api-gateway -am package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=builder /workspace/api-gateway/target/api-gateway-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
