FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S attendiq && adduser -S attendiq -G attendiq \
    && mkdir -p /app/storage && chown -R attendiq:attendiq /app
COPY --from=build /app/target/attendiq-backend-2.0.0.jar app.jar
USER attendiq
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --retries=5 CMD wget -qO- "http://localhost:${PORT:-8080}/actuator/health" | grep -q UP || exit 1
ENTRYPOINT ["sh", "-c", "java ${JAVA_OPTS:--XX:MaxRAMPercentage=75.0} -jar /app/app.jar"]
