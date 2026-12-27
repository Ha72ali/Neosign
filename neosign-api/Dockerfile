FROM maven:3.9.16-eclipse-temurin-25 AS build

WORKDIR /build

COPY pom.xml .
COPY src/ ./src/

RUN mvn -B -ntp -DskipTests package \
    && set -- target/*.jar \
    && test "$#" -eq 1 \
    && cp "$1" /app.jar

FROM eclipse-temurin:25-jre-noble

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       fontconfig fonts-dejavu-core ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 neosign \
    && useradd --system --uid 10001 --gid neosign \
       --create-home neosign

WORKDIR /app

COPY --from=build --chown=neosign:neosign \
    /app.jar /app/app.jar

RUN mkdir -p /app/data \
    && chown -R neosign:neosign /app

USER neosign

ENV PORT=8081

EXPOSE 8081

ENTRYPOINT ["sh","-c","exec java -Djava.awt.headless=true -jar /app/app.jar --server.address=0.0.0.0 --server.port=${PORT:-8081}"]
