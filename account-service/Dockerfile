FROM maven:3.9.11-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY pom.xml ./
COPY proto-contract/pom.xml proto-contract/pom.xml
COPY account-service/pom.xml account-service/pom.xml
COPY transfer-service/pom.xml transfer-service/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY proto-contract/src proto-contract/src
COPY account-service/src account-service/src
RUN mvn -pl account-service -am clean package -DskipTests

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN apt-get update \
    && apt-get install --no-install-recommends -y curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system bankflow \
    && useradd --system --gid bankflow --home-dir /app bankflow
WORKDIR /app
COPY --from=build --chown=bankflow:bankflow /workspace/account-service/target/account-service-*.jar app.jar
USER bankflow
EXPOSE 8081 9091
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
