# Multi-stage lightweight image for PranaGrid allocation-service
FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S pranagrid && adduser -S pranagrid -G pranagrid
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
RUN chown pranagrid:pranagrid app.jar
USER pranagrid
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=5s --retries=5 --start-period=25s \
  CMD wget -qO- http://127.0.0.1:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-Xmx256m", "-jar", "/app/app.jar"]
