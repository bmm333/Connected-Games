#img per spring service: docker build --build-arg SERVICE=match -t connected-games/match services
#All built same way. so one file serves them

#stg1 full jdk compile jar.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /services
COPY . .
ARG SERVICE

#gradle cach stay on build machin, libs downloaded once.
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon :${SERVICE}:bootJar \
    && java -Djarmode=tools -jar ${SERVICE}/build/libs/${SERVICE}-0.0.1-SNAPSHOT.jar extract --layers --launcher --destination /app

#stg2 java only
FROM eclipse-temurin:25-jre
RUN useradd --system app
WORKDIR /app
COPY --from=build /app/dependencies/ ./
COPY --from=build /app/spring-boot-loader/ ./
COPY --from=build /app/snapshot-dependencies/ ./
COPY --from=build /app/application/ ./
USER app
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","org.springframework.boot.loader.launch.JarLauncher"]
