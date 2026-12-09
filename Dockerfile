# Build with Maven and Java 25; copy the POM first to maximize dependency-layer caching.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src ./src
RUN mvn -B -ntp package -DskipTests \
    && cp target/biohealthy-login-1.0.0.jar /workspace/app.jar

# Run with a smaller JRE image and an unprivileged account.
FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S spring && adduser -S spring -G spring \
    && mkdir -p /app/data \
    && chown -R spring:spring /app
COPY --from=build --chown=spring:spring /workspace/app.jar /app/app.jar
ENV JAVA_OPTS=""
EXPOSE 8080
USER spring
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
