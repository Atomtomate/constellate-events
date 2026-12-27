# The events service in one image, built on the server by update.sh from service/. Its tests run
# in CI (service.yml), not here: they need Docker of their own.
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /src
COPY . ./
# One JVM with a fixed heap, so the build stays near 1 GB beside what else runs on the server.
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon -q installDist -x test \
    -Dorg.gradle.jvmargs=-Xmx640m -Pkotlin.compiler.execution.strategy=in-process

FROM eclipse-temurin:21-jre-noble
COPY --from=build /src/build/install/constellate-events /app
USER nobody
# Without a cap the JVM takes a quarter of the machine's memory for its heap; 128 MB was measured
# to carry thousands of events and a calendar of 1 MB.
ENV JAVA_OPTS="-Xmx128m -XX:+UseSerialGC"
HEALTHCHECK --start-period=60s CMD ["curl", "-fs", "http://127.0.0.1:8080/events/health"]
CMD ["/app/bin/constellate-events"]
