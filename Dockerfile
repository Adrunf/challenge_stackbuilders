# Distroless Java 21
FROM gcr.io/distroless/java21-debian12

EXPOSE 8081

WORKDIR /app

# Copia el JAR ejecutable generado por ./gradlew :app-base-services:bootJar
COPY app-base-services/build/libs/*.jar /app/app.jar

ENV SPRING_PROFILES_ACTIVE=docker

ENTRYPOINT ["java", "-jar", "app.jar"]
