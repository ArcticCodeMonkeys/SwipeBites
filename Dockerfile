# Runtime image for the Server module. Must match the JDK Amper compiles with (25).
# Build the jar first on a machine with .env present:
#   ./kotlin package -m Server -f executable-jar
FROM eclipse-temurin:25-jre

WORKDIR /app
COPY build/tasks/_Server_executableJarJvm/Server-jvm-executable.jar app.jar

# Keep the heap inside the free tier's 512 MB container limit.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
