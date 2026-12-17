FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src src
COPY lombok.config .
RUN mvn -B package -DskipTests
RUN apt-get update && apt-get install -y --no-install-recommends zip && rm -rf /var/lib/apt/lists/* \
    && cp target/psoft-g1-0.0.1-SNAPSHOT.jar target/domain.jar \
    && zip -d target/domain.jar BOOT-INF/classes/rsa.private.key

FROM eclipse-temurin:17-jre-jammy AS runtime
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 lms && mkdir /data && chown lms /data
WORKDIR /app
USER lms
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS users
COPY --from=build /workspace/target/psoft-g1-0.0.1-SNAPSHOT.jar app.jar

FROM runtime AS domain
COPY --from=build /workspace/target/domain.jar app.jar