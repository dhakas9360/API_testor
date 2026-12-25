FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml maven-mirror.xml ./
COPY src src
# The tests run in GitHub Actions.
RUN mvn -B -ntp -s maven-mirror.xml package -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --system pulsewatch
COPY --from=build /build/target/pulsewatch-*.jar /app/pulsewatch.jar
USER pulsewatch
# Other computers can connect, so PulseWatch refuses to start without LOGIN_PASSWORD.
ENV SERVER_ADDRESS=0.0.0.0
EXPOSE 8080
# Leaves room for memory outside the heap on a 512 MB server.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-jar", "/app/pulsewatch.jar"]
