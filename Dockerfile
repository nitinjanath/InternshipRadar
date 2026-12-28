# Builds one image that contains the Spring Boot API and the built React app.
# Stage 1 builds the frontend, stage 2 builds the backend jar with the frontend inside it,
# stage 3 is the small image that actually runs.

FROM node:22-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21-jdk AS backend
WORKDIR /backend
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/gradle ./gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY backend/src ./src
# Spring Boot serves anything under static/ at the site root, so the React build goes there.
COPY --from=frontend /frontend/dist ./src/main/resources/static
RUN ./gradlew --no-daemon bootJar -x test

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system radar
USER radar
COPY --from=backend /backend/build/libs/internship-radar-*.jar app.jar
COPY config ./config
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
