# Stage 1: build the executable JAR (no JDK or prebuilt JAR needed on the host)
FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace
COPY . .
RUN chmod +x gradlew && ./gradlew :app-base-services:bootJar --no-daemon -x test

# Stage 2: minimal runtime (distroless Java 21, no shell)
FROM gcr.io/distroless/java21-debian12

EXPOSE 8081

WORKDIR /app

COPY --from=build /workspace/app-base-services/build/libs/*.jar /app/app.jar

ENV SPRING_PROFILES_ACTIVE=docker

ENTRYPOINT ["java", "-jar", "app.jar"]
