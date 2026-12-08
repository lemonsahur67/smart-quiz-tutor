# Java 17 + a virtual screen shown in the browser (noVNC), so the Swing app runs the same on every OS.
FROM eclipse-temurin:17-jdk

RUN apt-get update \
 && apt-get install -y --no-install-recommends xvfb x11vnc fluxbox novnc websockify fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*

COPY docker/start.sh /usr/local/bin/start.sh
# The repo may be checked out on Windows with CRLF line endings.
RUN sed -i 's/\r$//' /usr/local/bin/start.sh && chmod +x /usr/local/bin/start.sh

# The project folder is mounted here (see docker-compose.yml); the app reads config.txt and data/ from it.
WORKDIR /app
EXPOSE 6080
ENTRYPOINT ["start.sh"]
