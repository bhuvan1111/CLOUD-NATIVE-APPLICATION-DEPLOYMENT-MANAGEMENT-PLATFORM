# Stage 1: Build JAR with Maven & JDK 21
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn package -DskipTests -B

# Stage 2: Minimal non-root JRE 21 runtime
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -g 10001 -S cloudops && adduser -u 10001 -S cloudops -G cloudops
WORKDIR /app
RUN mkdir -p /app/artifacts && chown -R 10001:10001 /app
COPY --from=build /workspace/target/cloudops-backend-api-1.0.0.jar /app/app.jar
USER 10001
EXPOSE 8080
HEALTHCHECK --interval=20s --timeout=5s --start-period=30s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
