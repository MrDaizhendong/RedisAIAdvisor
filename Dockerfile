# ============================================================
# Redis AI Advisor 多阶段 Docker 构建
# ============================================================
# 构建命令：docker build -t redis-ai-advisor:1.0.0 .
# ============================================================

# ==================== 阶段 1：Maven 构建 ====================
FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /build

# 先复制 POM 文件，利用 Docker 缓存层加速依赖下载
COPY pom.xml ./
COPY redis-ai-advisor-core/pom.xml ./redis-ai-advisor-core/
COPY redis-ai-advisor-server/pom.xml ./redis-ai-advisor-server/
COPY redis-ai-advisor-starter/pom.xml ./redis-ai-advisor-starter/
COPY redis-ai-advisor-frontend/package.json ./redis-ai-advisor-frontend/
COPY redis-ai-advisor-frontend/package-lock.json ./redis-ai-advisor-frontend/

# 下载 Maven 依赖（缓存层）
RUN mvn dependency:go-offline -B -q || true

# 复制完整项目源码
COPY . .

# 构建项目（内嵌前端，跳过测试）
RUN mvn clean package -Pembedded-frontend -DskipTests -B -q

# ==================== 阶段 2：运行镜像 ====================
FROM eclipse-temurin:21-jre

# 创建非 root 用户
RUN useradd -m -u 1000 appuser && \
    mkdir -p /app && \
    chown -R appuser:appuser /app

WORKDIR /app
USER appuser

# 复制构建产物
COPY --from=builder /build/redis-ai-advisor-server/target/redis-ai-advisor-server-*.jar /app/app.jar

# 暴露应用端口
EXPOSE 8080

# JVM 参数（可通过环境变量覆盖）
ENV JAVA_OPTS="-Xms256m -Xmx512m"

# 健康检查（通过 Actuator 端点）
HEALTHCHECK --interval=30s --timeout=3s --retries=3 --start-period=60s \
    CMD wget -q --spider http://localhost:8080/actuator/health || exit 1

# 启动命令
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]