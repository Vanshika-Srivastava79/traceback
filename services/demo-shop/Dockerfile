FROM eclipse-temurin:23-jdk AS build

WORKDIR /app

COPY mvnw mvnw.cmd pom.xml ./
COPY .mvn ./.mvn
RUN chmod +x mvnw

COPY src ./src
RUN ./mvnw -B package -DskipTests

FROM eclipse-temurin:23-jre

WORKDIR /app

RUN addgroup --system appgroup && adduser --system --ingroup appgroup appuser

COPY --from=build /app/target/*.jar app.jar

USER appuser

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
