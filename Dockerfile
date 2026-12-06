FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY vendor/ vendor/
COPY install-vendor.sh .
RUN ./install-vendor.sh
COPY . .
ARG SERVER_PROFILE=
RUN mvn -B -ntp -pl server,client-web -am install ${SERVER_PROFILE:+-P${SERVER_PROFILE}}
RUN mvn -B -ntp -pl client-web compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
    -Dexec.mainClass=com.tenio.myworld.web.WebBuildTool

FROM nginx:alpine AS web
COPY --from=build /workspace/client-web/target/webapp/webapp/ /usr/share/nginx/html/

FROM eclipse-temurin:21-jre AS server
WORKDIR /app
COPY --from=build /workspace/server/target/my-open-world-server.jar /app/world.jar
EXPOSE 8032 8033
ENTRYPOINT ["java", "-XX:ActiveProcessorCount=2", "-XX:MaxRAMPercentage=70", "-jar", "/app/world.jar"]
