# 1. aşama: derleme
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# Maven indirmeleri kesilirse (ör. "Premature end of Content-Length delimited message body") yeniden denenir:
# wagon seviyesinde 5 deneme + komutun kendisi 3 kez. BuildKit cache mount kullanılmaz (Jenkins'te classic builder var).
ENV MAVEN_OPTS="-Dmaven.wagon.http.retryHandler.count=5 -Dmaven.wagon.http.retryHandler.requestSentEnabled=true -Dhttp.keepAlive=false -Dmaven.wagon.httpconnectionManager.ttlSeconds=30"
# Önce yalnızca pom.xml: bağımlılık katmanı, pom.xml değişmedikçe önbellekten gelir.
COPY pom.xml .
RUN for i in 1 2 3; do mvn -B dependency:go-offline dependency:copy-dependencies -DoutputDirectory=/tmp/bagimliliklar && rm -rf /tmp/bagimliliklar && exit 0; echo "Bağımlılık indirme başarısız (deneme $i), tekrar deneniyor"; sleep 5; done; exit 1
# Sonra kaynak kodu: src değişince yalnızca derleme yeniden çalışır.
COPY src ./src
RUN for i in 1 2 3; do mvn -B -DskipTests package && exit 0; echo "Derleme başarısız (deneme $i)"; sleep 5; done; exit 1

# 2. aşama: çalıştırma
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/backend-*.jar app.jar
# Ek dosyaları ve profil resimleri /app/uploads altına yazılır (compose'da volume).
RUN mkdir -p /app/uploads
# Deploy edilen commit (imaj etiketi ve ortam degiskeni). Sonda: onceki katmanlar onbellekten gelsin.
ARG APP_VERSION=bilinmiyor
LABEL org.opencontainers.image.revision=$APP_VERSION
ENV APP_VERSION=$APP_VERSION
EXPOSE 8085
ENTRYPOINT ["java", "-jar", "app.jar"]
