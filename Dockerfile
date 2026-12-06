FROM eclipse-temurin:25-jdk AS builder

WORKDIR /home/gradle/src

# Copy the project, including its Gradle wrapper and build logic
COPY . .

# Build the application jar. The Gradle home (wrapper distribution and dependencies) is a BuildKit cache mount, so
# rebuilds (e.g. `docker compose up --watch`) don't download everything from Maven Central again and get rate limited
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon :app:jar

# Runtime stage
FROM eclipse-temurin:25-jre
ENV APP_HOME=/app
WORKDIR ${APP_HOME}

# Copy the built jar
COPY --from=builder /home/gradle/src/app/build/libs/tavern.jar tavern.jar

# Expose ports
# None for now
# EXPOSE 8080

# Run as non-root for better security
RUN groupadd --system app && useradd --system --gid app app \
    && mkdir -p /app/logs && chown app:app /app/logs
USER app

# Start the application
ENTRYPOINT ["java","-jar","/app/tavern.jar"]
