# syntax=docker/dockerfile:1
# cherry-admin 多阶段镜像（§12.1：构建层 + 运行层，JDK 25 runtime，非 root）
# 构建上下文 = cherry-server/（reactor 根）。

# ---- build stage ----
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /build
COPY . .
# Buildkit cache mount 持久化 ~/.m2（wrapper 下载的 Maven + 全部依赖跨构建复用，源码变更不重下依赖）
RUN --mount=type=cache,target=/root/.m2 \
    chmod +x mvnw && ./mvnw -B -ntp -q package -DskipTests

# ---- runtime stage ----
FROM eclipse-temurin:25-jre
# curl 供 docker-compose healthcheck 探 /actuator/health（§10.1 readiness）
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r cherry && useradd -r -g cherry cherry
WORKDIR /app
COPY --from=builder --chown=cherry:cherry /build/cherry-admin/target/cherry-admin.jar app.jar
EXPOSE 8080
USER cherry
# Spring 经 env（SPRING_PROFILES_ACTIVE/DB_URL/... 由 docker-compose env_file 注入）读配置，零硬编码（§10.2）
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
