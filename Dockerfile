# 多阶段构建：容器内编译 + 分层镜像。默认在构建阶段跑全量测试
# （Testcontainers 类在无 Docker 的构建环境自动跳过），保证 fork 者一条
# docker build 就完成「编译 + 测试 + 打包」；CI 已另行验证，追求构建速度
# 时可用 --build-arg SKIP_TESTS=true 跳过，但不应成为习惯。
# 1. 构建：在容器内编译，产物不受本地环境影响
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
ARG SKIP_TESTS=false
# 先只拷 pom 下依赖，源码变动时这一层能命中缓存
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN if [ "$SKIP_TESTS" = "true" ]; then \
        mvn -B -q clean package -DskipTests; \
    else \
        mvn -B -q clean package; \
    fi

# 2. 分层：拆成 dependencies / loader / snapshot / application 四层
#    日常改代码只影响 application 层，镜像推送和拉取都只剩一小层
FROM eclipse-temurin:25-jre AS layers
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
# 少了 --launcher 会得到一个空的 spring-boot-loader 目录，容器起不来
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# 3. 运行：非 root 用户 + 内置健康检查
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=layers /app/extracted/dependencies/ ./
COPY --from=layers /app/extracted/spring-boot-loader/ ./
COPY --from=layers /app/extracted/snapshot-dependencies/ ./
COPY --from=layers /app/extracted/application/ ./

# curl 供 HEALTHCHECK 使用；应用目录归非 root 用户（上传目录 ./data/uploads 可写）
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd -r -u 10001 -m appuser \
    && chown -R appuser:appuser /app

# 容器默认是 UTC，会把 LocalDateTime 按 UTC 落库，与应用的 Asia/Shanghai 差 8 小时
ENV TZ=Asia/Shanghai
EXPOSE 8000
USER appuser
# start-period 给足 Spring Boot 启动时间；探活端点在 prod profile 下仍暴露
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -fsS http://localhost:8000/actuator/health | grep -q '"status":"UP"' || exit 1
ENTRYPOINT ["java", "-Duser.timezone=Asia/Shanghai", "org.springframework.boot.loader.launch.JarLauncher"]
