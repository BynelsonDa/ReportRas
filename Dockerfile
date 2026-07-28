# ---- build ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Copiar primero el pom aprovecha la caché de capas: las dependencias solo se
# vuelven a bajar si cambia el pom, no en cada cambio de código.
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# ---- runtime ----
FROM eclipse-temurin:17-jre
WORKDIR /app

COPY --from=build /app/target/qa-reports-*.jar app.jar

# El plan gratuito de Render da 512 MB. Sin este tope la JVM dimensiona el heap
# contra la memoria del host y el contenedor muere por OOM.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70"

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
