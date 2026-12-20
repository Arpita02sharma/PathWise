FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk-noble AS build
WORKDIR /build
COPY --chmod=0755 mvnw ./
COPY .mvn/wrapper/maven-wrapper.properties .mvn/wrapper/
COPY pom.xml ./
COPY src/main/ src/main/
RUN --mount=type=cache,id=pathwise-maven,target=/root/.m2 \
    ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
COPY --from=build /build/target/*.jar ./pathwise.jar
USER 10001:10001

# application.properties reads Render's PORT and the runtime database and JWT secrets.
ENV SERVER_ADDRESS=0.0.0.0 \
    SERVER_TOMCAT_THREADS_MAX=24

# Leave room within 512 MB for metaspace, thread stacks and other native memory.
ENTRYPOINT ["java", "-Xms64m", "-Xmx192m", "-XX:+UseSerialGC", \
            "-XX:MaxDirectMemorySize=32m", "-XX:ReservedCodeCacheSize=48m", \
            "-XX:+ExitOnOutOfMemoryError"]
CMD ["-jar", "pathwise.jar"]
