FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:25-jre
COPY --from=build /app/target/*.jar /app.jar
ENV SERVER_ADDRESS=0.0.0.0
USER 1000
ENTRYPOINT ["java", "-jar", "/app.jar"]
