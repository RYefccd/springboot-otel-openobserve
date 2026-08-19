FROM maven:3.9-eclipse-temurin-17 AS build
ARG http_proxy
ARG https_proxy
ARG HTTP_PROXY
ARG HTTPS_PROXY
WORKDIR /app
RUN mkdir -p /root/.m2 && \
    echo '<settings><mirrors><mirror><id>aliyun</id><mirrorOf>central</mirrorOf><url>https://maven.aliyun.com/repository/public</url></mirror></mirrors></settings>' > /root/.m2/settings.xml
COPY pom.xml .
RUN mvn dependency:resolve -q
COPY src ./src
RUN mvn clean package -DskipTests -q

FROM maven:3.9-eclipse-temurin-17
ARG http_proxy
ARG https_proxy
ARG HTTP_PROXY
ARG HTTPS_PROXY
WORKDIR /app

ARG OTEL_VERSION=2.30.0
RUN curl -fsSL -o /tmp/otel-javaagent.jar \
      "https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v${OTEL_VERSION}/opentelemetry-javaagent.jar" && \
    mkdir -p /otel-agent && \
    mv /tmp/otel-javaagent.jar /otel-agent/opentelemetry-javaagent.jar && \
    rm -f /tmp/otel-javaagent.jar

COPY --from=build /app/target/*.jar app.jar

ENV JAVA_TOOL_OPTIONS="-javaagent:/otel-agent/opentelemetry-javaagent.jar"
ENV OTEL_SERVICE_NAME="search-service"
ENV OTEL_EXPORTER_OTLP_ENDPOINT="http://otel-collector:4317"
ENV OTEL_EXPORTER_OTLP_PROTOCOL="grpc"
ENV OTEL_INSTRUMENTATION_JAVA_HTTP_CLIENT_ENABLED="false"
ENV OTEL_INSTRUMENTATION_JDBC_ENABLED="true"
ENV OTEL_INSTRUMENTATION_LETTUCE_ENABLED="true"
ENV OTEL_INSTRUMENTATION_SPRING_WEB_ENABLED="true"
ENV OTEL_INSTRUMENTATION_SPRING_WEBMVC_ENABLED="true"
ENV OTEL_LOGS_EXPORTER="otlp"
ENV OTEL_METRICS_EXPORTER="otlp"
ENV OTEL_TRACES_EXPORTER="otlp"
ENV OTEL_RESOURCE_ATTRIBUTES="deployment.environment=development,service.version=1.0.0"

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "app.jar"]
