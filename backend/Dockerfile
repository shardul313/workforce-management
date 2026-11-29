FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src/main src/main
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:17-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system workforce \
    && useradd --system --gid workforce workforce
WORKDIR /app
COPY --from=build /app/target/backend-*.jar app.jar
USER workforce
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
