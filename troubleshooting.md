# Troubleshooting

本文档记录了项目搭建和测试过程中遇到的问题及解决方案。

---

## 1. PowerShell 中 curl 发送 JSON 失败（400 Bad Request）

### 现象

```powershell
curl.exe -X POST http://localhost:8081/api/search/book -H "Content-Type: application/json" -d "{\"userId\":\"user001\",\"itemType\":\"HOTEL\",\"itemName\":\"北京国际酒店\",\"quantity\":2}"
```

返回：
```json
{"timestamp":"...","status":400,"error":"Bad Request","path":"/api/search/book"}
```

### 原因

PowerShell 中双引号内的转义字符 `\` 被当作字面量发送，导致 JSON 格式错误。

### 解决方案

**方法一：使用 PowerShell 原生 HTTP 客户端（推荐）**

```powershell
$body = @{userId="user001"; itemType="HOTEL"; itemName="北京国际酒店"; quantity=2} | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:8081/api/search/book -Method Post -ContentType "application/json" -Body $body
```

**方法二：写入临时 JSON 文件，使用 `--data-binary` 发送**

```powershell
'{"userId":"user001","itemType":"HOTEL","itemName":"北京国际酒店","quantity":2}' | Out-File -Encoding ascii test-order.json
curl.exe -X POST http://localhost:8081/api/search/book -H "Content-Type: application/json" --data-binary "@test-order.json"
```

---

## 2. OpenTelemetry Agent 与 logback-spring.xml 冲突

### 现象

应用启动时日志报错，找不到 `OpenTelemetryAppender` 类。

### 原因

项目同时引入了 OTel Java Agent（`-javaagent:opentelemetry-javaagent.jar`）和 OTel Logback Appender。Agent 已经自动处理日志采集，Appender 冗余且会导致类加载冲突。

### 解决方案

不要在项目中引入 logback OTel 依赖。Agent 通过 Java Instrumentation 自动采集日志，无需额外配置。

---

## 3. `@SpanTag` 注解不存在

### 现象

编译报错：`cannot find symbol: variable SpanTag`

### 原因

`@SpanTag` 是 **Micrometer** 的注解（`io.micrometer.observation.annotation`），不是 OpenTelemetry 的。本项目使用的是 OTel 原生 Instrumentation。

### 解决方案

使用 OTel Instrumentation 库提供的 `@SpanAttribute` 注解（来自 `io.opentelemetry.instrumentation:opentelemetry-instrumentation-annotations`）：

```java
import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;

@WithSpan
public void checkInventory(@SpanAttribute("product_name") String productName) {
    // ...
}
```

---

## 4. 代理（Proxy）导致 OTel Collector → OpenObserve 连接失败

### 现象

OTel Collector 日志中出现 TLS 超时或连接被拒错误，traces/metrics 无法写入 OpenObserve。

### 原因

机器上配置了代理，系统环境变量 `HTTP_PROXY`/`HTTPS_PROXY` 会影响容器内的网络请求。

### 解决方案

在 `docker-compose.yml` 的相关服务中添加环境变量：

```yaml
environment:
  - no_proxy: "*"
  - NO_PROXY: "*"
```

---

## 5. Podman 镜像拉取缓慢（中国镜像源）

### 现象

`podman-compose up -d --build` 时，镜像拉取耗时极长，甚至超时失败。

### 原因

默认的 Docker Hub 镜像源在国内访问缓慢。

### 解决方案

配置 Podman 使用中国镜像加速器（如 `docker.1ms.run`）：

```bash
# 编辑 ~/.config/containers/registries.conf
[registries.search]
registries = ['docker.1ms.run']
```

同时在 Dockerfile 中使用阿里云 Maven 镜像加速依赖下载：

```xml
<mirror>
  <id>aliyun</id>
  <mirrorOf>central</mirrorOf>
  <url>https://maven.aliyun.com/repository/central</url>
</mirror>
```

---

## 6. MySQL 密码配置错误

### 现象

微服务启动失败，日志显示 `Access denied for user`。

### 原因

`application.yml` 中的 MySQL 密码与 `docker-compose.yml` 中 `MYSQL_ROOT_PASSWORD` 不一致。

### 解决方案

确保两处密码一致：

```yaml
# docker-compose.yml
environment:
  MYSQL_ROOT_PASSWORD: root123

# application.yml
spring:
  datasource:
    password: root123
```

---

## 7. Python booking-service MySQL 连接失败

### 现象

booking-service 启动时日志报错：`OperationalError: (pymysql.err.OperationalError) (2003, "Can't connect to MySQL server")`

### 原因

MySQL 容器尚未完全启动，或 booking-service 使用的数据库（booking_db）尚未创建。

### 解决方案

1. 确保 MySQL 健康检查通过（docker-compose 中已配置 `condition: service_healthy`）
2. 确认 `init-db/booking_schema.sql` 已正确挂载到 `/docker-entrypoint-initdb.d/`
3. 手动验证：

```bash
podman exec mysql mysql -u root -proot123 -e "SHOW DATABASES;"
# 应看到 search_db, booking_db, payment_db
```

---

## 8. OpenObserve `_search` API 时间范围错误

### 现象

```json
{"code":500,"message":"Error# [file_list] invalid time range"}
```

### 原因

OpenObserve `_search` API 的 `start_time` 和 `end_time` 必须是**微秒级 Unix 时间戳**，不能为 0。

### 解决方案

使用 PowerShell 生成正确的时间范围：

```powershell
$now = [DateTimeOffset]::Now.ToUnixTimeSeconds()
$start = ($now - 3600) * 1000000   # 1小时前（微秒）
$end = $now * 1000000               # 当前时间（微秒）
```

---

## 9. Podman Build 不识别 `http_proxy=false`（container.conf 配置无效）

### 现象

在 `~/.config/containers/container.conf` 中设置：

```ini
[containers]
http_proxy = false
```

但 `podman build` 仍然继承 WSL 宿主机的代理环境变量（`/etc/profile.d/default-env.sh`），导致构建过程中网络请求经过代理，构建失败或拉取镜像超时。

### 原因

**`container.conf` 的 `http_proxy = false` 仅影响 `podman run`，不影响 `podman build`。**

这是 Podman 的已知行为：

| 操作 | 受 `container.conf` 影响 | 说明 |
|------|:---:|------|
| `podman run` | 是 | `http_proxy = false` 会清除容器内代理 |
| `podman build` | **否** | 构建进程直接继承宿主机 shell 的环境变量 |

构建时的环境变量继承链：

```
WSL /etc/profile.d/default-env.sh
  ↓ export http_proxy=http://127.0.0.1:7890
  ↓ export https_proxy=http://127.0.0.1:7890
podman build
  ↓ 继承上述环境变量
Dockerfile RUN 指令
  ↓ mvn/pip/curl 通过代理访问外网 → 连接 127.0.0.1:7890 → 失败
```

### 解决方案

**方案一：在 Dockerfile 中声明 `ARG` 覆盖（当前方案）**

```dockerfile
FROM maven:3.9-eclipse-temurin-17
ARG http_proxy=
ARG https_proxy=
ARG HTTP_PROXY=
ARG HTTPS_PROXY=
```

`ARG http_proxy=` 会将构建阶段的 `http_proxy` 重置为空字符串，阻断代理继承。

**方案二：通过 `docker-compose.yml` 的 `build.args` 集中管理（推荐）**

```yaml
services:
  search-service:
    build:
      context: ./search-service
      dockerfile: Dockerfile
      args:
        http_proxy: ""
        https_proxy: ""
        HTTP_PROXY: ""
        HTTPS_PROXY: ""
```

Compose 的 `build.args` 等价于 `podman build --build-arg http_proxy=""`。

> **⚠️ 关键限制**：`--build-arg` 仅在 Dockerfile 中有对应 `ARG` 声明时生效。如果 Dockerfile 中没有 `ARG http_proxy`，则 `--build-arg http_proxy=""` 会被**静默忽略**，代理值仍然泄漏。

因此，正确的配合方式是：

```yaml
# docker-compose.yml — 通过 build.args 传入空值
build:
  args:
    http_proxy: ""
```

```dockerfile
# Dockerfile — 声明 ARG 接收 compose 传入的值
ARG http_proxy
```

或直接在 Dockerfile 中设置默认空值（不依赖 compose）：

```dockerfile
ARG http_proxy=
```

### 验证方法

```bash
# 检查 WSL 代理环境变量
wsl -e bash -c "env | grep -i proxy"

# 检查容器构建阶段的环境变量
podman run --rm <image> env | grep -i proxy
```

---

## 常用调试命令

```bash
# 查看所有容器状态
podman ps

# 查看容器日志（最近50行）
podman logs search-service --tail 50
podman logs booking-service --tail 50
podman logs payment-service --tail 50
podman logs otel-collector --tail 50

# 进入容器调试
podman exec -it redis redis-cli
podman exec -it mysql mysql -u root -proot123

# 重启单个服务
podman-compose restart booking-service

# 完全重建
podman-compose down -v
podman-compose up -d --build
```
