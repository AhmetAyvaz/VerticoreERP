# ── Backend (Spring Boot / Java 21) ──────────────────────────────────────
# Çok aşamalı derleme: 1) Maven ile fat-jar üret, 2) sadece JRE + jar içeren
# küçük bir çalışma zamanı imajına kopyala (build araçları son imajda YOK).

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# bkz. Docker katman önbellekleme - pom.xml önce kopyalanır, bağımlılıklar
# yalnızca pom.xml değiştiğinde yeniden indirilir (src/ değişse bile bu
# katman önbellekten gelir).
COPY pom.xml .
RUN mvn -B dependency:resolve dependency:resolve-plugins

COPY src ./src
# testler üretim imajında derlenmez ve çalıştırılmaz (maven.test.skip: test kaynakları derlenmeden atlanır)
RUN mvn -B clean package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre-alpine
# bkz. sağlık kontrolü (docker-compose healthcheck) için curl gerekiyor,
# alpine JRE imajında varsayılan olarak yok.
RUN apk add --no-cache curl \
    && addgroup -S serp && adduser -S serp -G serp

WORKDIR /app
COPY --from=build /build/target/serp-*.jar /app/app.jar

# bkz. serp.uploads.base-path / edefter.storage.root varsayılanları - kalıcı
# olması için docker-compose'da bir named volume bu dizine bağlanır.
RUN mkdir -p /app/uploads && chown -R serp:serp /app
USER serp

EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=45s --retries=6 \
    CMD curl -s -o /dev/null http://localhost:8080/api/auth/login || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
