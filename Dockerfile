# syntax=docker/dockerfile:1

# @AI-Begin B7dFk 20260917 Claude Code
# =============================================================================
# database-web 一体化部署镜像
#   构建阶段：Maven + JDK 21 整包构建。frontend-maven-plugin 自动下载 Node 18
#             并构建 React 前端，产物打入 JAR 的 static 目录，单 JAR 同时提供 UI 与 API
#   运行阶段：JRE 21，非 root 用户运行；H2 内嵌库与传输加密密钥持久化在 /app/data
#
# 前置要求：Docker ≥ 23（默认启用 BuildKit）；老版本需 DOCKER_BUILDKIT=1（依赖缓存挂载特性）
# 构建：docker build -t database-web:1.0.5 .
#       国内网络可通过构建参数走 npmmirror 镜像加速 Node/npm 下载：
#       docker build --build-arg NODE_DOWNLOAD_ROOT=https://npmmirror.com/mirrors/node/ \
#                    --build-arg NPM_DOWNLOAD_ROOT=https://npmmirror.com/mirrors/npm/ \
#                    --build-arg NPM_REGISTRY=https://registry.npmmirror.com \
#                    -t database-web:1.0.5 .
# @AI-Begin d3Xp7 20260929 Claude Code
# 运行：docker run -d -p 8084:8084 -v database-web-data:/app/data --name database-web database-web:1.0.5
# @AI-End d3Xp7 20260929 Claude Code
#   - 安全提示：生产部署必须 -e JWT_SECRET=<随机长串> 覆盖 application.yml 内置默认密钥，
#     并在首次登录后立即修改默认账号 query/query 的口令
#   - 推荐命名卷持久化 /app/data；若 bind mount 宿主机目录，需先将其属主改为容器内 app 用户 uid
#   - 外部化配置：挂载 application-xxx.yml 到 /app/config/ 并 -e SPRING_PROFILES_ACTIVE=xxx
#   - 支持 docker run 末尾追加 Spring 参数（如 --server.port=9090）与 -e JAVA_OPTS 调优
# 说明：单元测试由 `mvn test` 在开发/CI 环节单独执行，镜像构建阶段跳过（-DskipTests）
# =============================================================================

# ============================ 构建阶段 ============================
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 可选构建参数：Node/npm 下载源与 npm registry，默认官方源，国内可传 npmmirror 加速（见头部注释）
# 属性名 nodeDownloadRoot/npmDownloadRoot 已对照 frontend-maven-plugin 1.15.0 plugin.xml 确认
ARG NODE_DOWNLOAD_ROOT=https://nodejs.org/dist/
ARG NPM_DOWNLOAD_ROOT=https://registry.npmjs.org/npm/-
ARG NPM_REGISTRY=https://registry.npmjs.org
ENV npm_config_registry=${NPM_REGISTRY}

# react-scripts 构建较吃内存，放宽 Node 堆上限；生产构建开关与 client/.env 保持一致
#（client/.env 已被 .dockerignore 排除，故在此显式声明，保证镜像构建行为与本地一致）
ENV NODE_OPTIONS=--max-old-space-size=4096 \
    GENERATE_SOURCEMAP=false \
    DISABLE_ESLINT_PLUGIN=true

# 拷贝全部构建上下文（.dockerignore 已剔除 node_modules、data/、本地配置等）
COPY . .

# BuildKit 缓存挂载：跨构建复用 Maven 本地仓库与 npm 缓存，避免重复下载依赖
RUN --mount=type=cache,target=/root/.m2 \
    --mount=type=cache,target=/root/.npm \
    mvn -B clean package -DskipTests \
        -DnodeDownloadRoot=${NODE_DOWNLOAD_ROOT} \
        -DnpmDownloadRoot=${NPM_DOWNLOAD_ROOT}
# @AI-End B7dFk 20260917 Claude Code

# @AI-Begin R2mQp 20260917 Claude Code
# ============================ 运行阶段 ============================
FROM eclipse-temurin:21-jre-jammy

# 时区默认东八区（可用 -e TZ=xxx 覆盖）；JAVA_OPTS 供追加 JVM 参数；curl 供健康检查
ENV TZ=Asia/Shanghai \
    JAVA_OPTS=""
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r app && useradd -r -g app -M -d /app app

WORKDIR /app
COPY --from=build /build/target/database-web-*.jar app.jar

# /app/data：H2 内嵌库（连接配置/用户/查询历史/Kafka 审计）与传输加密 RSA 密钥持久化目录
# /app/config：可选目录，挂载 application-local.yml 等外部化配置（Spring Boot 默认读取 ./config/）
RUN mkdir -p /app/data /app/config && chown -R app:app /app
USER app
VOLUME ["/app/data"]

# @AI-Begin f8Kq2 20260929 Claude Code
# 容器内默认走基础配置（application-local.yml 被 .dockerignore 排除），监听 8084
EXPOSE 8084
# @AI-End f8Kq2 20260929 Claude Code

# 根路径 "/" 在 SecurityConfig 中为 permitAll，无需鉴权即可探活；
# 端口经 shell 展开，-e SERVER_PORT 改端口后健康检查仍指向正确端口
# @AI-Begin e9Gk3 20260918 Claude Code
# 应用统一部署在 /database-web 子路径（server.servlet.context-path），
# 探活必须带前缀，根路径返回 404；-e SERVER_SERVLET_CONTEXT_PATH 覆盖前缀时自动跟随
# @AI-Begin h5Nw9 20260929 Claude Code
# 健康检查默认端口随基础端口改为 8084（-e SERVER_PORT 仍可覆盖）
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS "http://localhost:${SERVER_PORT:-8084}${SERVER_SERVLET_CONTEXT_PATH:-/database-web}/" || exit 1
# @AI-End h5Nw9 20260929 Claude Code
# @AI-End e9Gk3 20260918 Claude Code

# sh -c + exec：展开 JAVA_OPTS 的同时保证 java 进程为 PID 1，可正常接收停止信号；
# "$@" 透传 docker run 末尾追加的 Spring 参数（如 --server.port=9090）
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar \"$@\"", "entrypoint"]
# @AI-End R2mQp 20260917 Claude Code
