# =====================================================================================
# Dockerfile de notification-service (module commun de notifications MediVault)
#   Construire seul :  docker build -t notification-service .
#   Tout lancer      :  à la racine du projet, docker compose --profile app up -d --build
# =====================================================================================

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --system --create-home --home-dir /app app && mkdir -p /app/notification-data && chown -R app:app /app
WORKDIR /app
COPY --from=build --chown=app:app /build/target/*.jar app.jar
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
VOLUME /app/notification-data
EXPOSE 8088
USER app
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
