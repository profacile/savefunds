FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package && cp target/savefunds-*.jar /application.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN groupadd --system savefunds && useradd --system --gid savefunds savefunds
COPY --from=build /application.jar /app/application.jar
USER savefunds
ENTRYPOINT ["java", "-Xmx230m", "-XX:ReservedCodeCacheSize=64m", "-jar", "/app/application.jar"]
