# 1. aşama: derleme
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

# 2. aşama: çalıştırma
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/backend-*.jar app.jar
# Ek dosyaları ve profil resimleri /app/uploads altına yazılır (compose'da volume).
RUN mkdir -p /app/uploads
EXPOSE 8085
ENTRYPOINT ["java", "-jar", "app.jar"]
