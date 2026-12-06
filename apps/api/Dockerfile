# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 verse
WORKDIR /app
COPY --from=build /workspace/target/verse-studio-api-*.jar app.jar
USER verse
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod
# JVM flags; hosts with little memory override this (render.yaml does for Render's 512 MB instance).
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
