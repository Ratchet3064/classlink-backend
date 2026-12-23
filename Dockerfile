# ---- Stage 1: build the jar ----
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

# Copy only the build files first, so dependency downloads are cached
# as a Docker layer until pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src src
# Tests already ran in CI before this image is built.
RUN ./mvnw -B -q package -DskipTests

# ---- Stage 2: small runtime image ----
FROM eclipse-temurin:17-jre
WORKDIR /app

# Run as a non-root user
RUN groupadd --system app && useradd --system --gid app app
# Uploaded class materials (a volume in docker-compose.yml); the app user must own it
RUN mkdir -p /data/uploads && chown app:app /data/uploads
COPY --from=build /app/target/classlink-backend-*.jar app.jar
USER app

# Git commit of this build, passed in by CI (--build-arg APP_VERSION=<sha>); /api/health shows it
ARG APP_VERSION=dev
ENV APP_VERSION=${APP_VERSION}

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=Asia/Colombo", "-jar", "/app/app.jar"]
