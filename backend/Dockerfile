# =============================================================================
# 齿语 AI 后端镜像（生产）—— 同一份 Dockerfile 构建两个独立应用
# =============================================================================
# 构建上下文：backend/ 目录
#   管理端：docker build --build-arg MODULE=chiyu-admin   -t chiyu-admin:latest   .
#   患者端：docker build --build-arg MODULE=chiyu-patient -t chiyu-patient:latest .
#
# 两阶段构建：构建阶段带 JDK+Maven，运行阶段只留 JRE。
# 构建阶段写入阿里云 Maven 镜像，否则国内机器从 Maven Central 拉依赖会非常慢。
# =============================================================================

# ---------- 构建阶段 ----------
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE=chiyu-admin
WORKDIR /build

# 换成国内镜像源
RUN mkdir -p /root/.m2 && cat > /root/.m2/settings.xml <<'XML'
<settings>
  <mirrors>
    <mirror>
      <id>aliyun</id>
      <mirrorOf>central</mirrorOf>
      <url>https://maven.aliyun.com/repository/public</url>
    </mirror>
  </mirrors>
</settings>
XML

# 先只拷 pom 预热依赖：源码改动时这一层命中缓存，不用重新下载
COPY pom.xml .
COPY chiyu-core/pom.xml chiyu-core/
COPY chiyu-admin/pom.xml chiyu-admin/
COPY chiyu-patient/pom.xml chiyu-patient/
RUN mvn -B -q -pl ${MODULE} -am -DskipTests dependency:go-offline

COPY chiyu-core/src chiyu-core/src
COPY chiyu-admin/src chiyu-admin/src
COPY chiyu-patient/src chiyu-patient/src
RUN mvn -B -q -pl ${MODULE} -am clean package -DskipTests

# ---------- 运行阶段 ----------
FROM eclipse-temurin:21-jre-jammy
ARG MODULE=chiyu-admin
WORKDIR /app

# 时区必须固定：日志时间对不上会让排障变成猜谜
ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    SPRING_PROFILES_ACTIVE=prod \
    PORT=8080 \
    MODULE=${MODULE} \
    JAVA_OPTS="-Xms256m -Xmx512m -Xss512k -XX:+UseSerialGC -XX:MaxMetaspaceSize=192m -Dfile.encoding=UTF-8"

RUN apt-get update && apt-get install -y --no-install-recommends curl tzdata \
    && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r chiyu && useradd -r -g chiyu -d /app -s /sbin/nologin chiyu

COPY --from=build /build/${MODULE}/target/*.jar /app/app.jar
RUN mkdir -p /app/logs && chown -R chiyu:chiyu /app
USER chiyu

EXPOSE 8080

# 探针走无认证接口：编排与监控拿不到令牌
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/api/v1/public/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
