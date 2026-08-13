FROM eclipse-temurin:17-jre-jammy

LABEL org.opencontainers.image.title="OneBot Studio" \
      org.opencontainers.image.description="JetBrains-style OneBot 11 management console"

ENV ONEBOT_DATA_DIR=/app/data \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -Dfile.encoding=UTF-8"

WORKDIR /app

RUN groupadd --system --gid 10001 onebot \
    && useradd --system --uid 10001 --gid onebot --home-dir /app --shell /usr/sbin/nologin onebot \
    && mkdir -p /app/data \
    && chown -R onebot:onebot /app

COPY --chown=onebot:onebot onebot-studio.jar /app/onebot-studio.jar

USER onebot
VOLUME ["/app/data"]
EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/onebot-studio.jar"]
