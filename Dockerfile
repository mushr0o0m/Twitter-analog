FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
ARG SERVICE
COPY pom.xml .
COPY user-service/pom.xml user-service/pom.xml
COPY message-service/pom.xml message-service/pom.xml
COPY integration-tests/pom.xml integration-tests/pom.xml
COPY user-service/src user-service/src
COPY message-service/src message-service/src
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -pl "${SERVICE}" package && cp "${SERVICE}/target/${SERVICE}.jar" /app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app.jar .
USER 10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
