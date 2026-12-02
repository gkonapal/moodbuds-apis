FROM eclipse-temurin:21-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 moodbuds \
    && useradd --uid 10001 --gid 10001 --home-dir /app --shell /usr/sbin/nologin moodbuds

WORKDIR /app

COPY --chown=10001:10001 moodbuds-api.jar /app/moodbuds-api.jar

RUN mkdir -p /app/storage/media /app/logs \
    && chown -R 10001:10001 /app

USER 10001:10001

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/moodbuds-api.jar"]
