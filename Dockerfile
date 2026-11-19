# 디데이펜 배포 이미지(Render 등): 프론트와 백엔드를 한 서버로 묶는다. 사용법은 docs/deploy.md
# 1) 프론트 빌드
FROM node:22-alpine AS web
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2) 백엔드 jar 빌드: 프론트 결과(dist)를 jar 안 static/에 넣는다(-PwithFrontend). 테스트는 배포 전에 따로 돌린다
FROM eclipse-temurin:17-jdk AS api
WORKDIR /app/backend
COPY backend/gradlew backend/build.gradle backend/settings.gradle ./
COPY backend/gradle ./gradle
# Windows에서 커밋하면 실행 권한이 빠질 수 있어 sh로 실행한다
RUN sh ./gradlew --no-daemon -q dependencies > /dev/null
COPY backend/src ./src
COPY --from=web /app/frontend/dist /app/frontend/dist
RUN sh ./gradlew --no-daemon bootJar -PwithFrontend \
    && find build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} /app/app.jar \;

# 3) 실행: JRE만, root가 아닌 사용자로
FROM eclipse-temurin:17-jre
RUN useradd --system --uid 10001 ddaypen
WORKDIR /app
COPY --from=api /app/app.jar /app/app.jar
USER ddaypen
# 무료 인스턴스는 메모리가 작다: 컨테이너 메모리의 75%까지만, 작은 GC
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k"
# Render는 10000번 포트로 요청을 보낸다(application-prod.properties의 server.port)
EXPOSE 10000
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
