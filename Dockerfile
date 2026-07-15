FROM eclipse-temurin:21-jre-alpine
LABEL maintainer="HCM Platform <support@hcmplatform.com>"
WORKDIR /app
COPY target/*.jar app.jar
EXPOSE 8082
ENV JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"
ENV SPRING_PROFILES_ACTIVE=prod
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
