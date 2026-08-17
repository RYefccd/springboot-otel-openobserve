# Troubleshooting

本文档记录了项目搭建和测试过程中遇到的问题及解决方案。

---

## 1. PowerShell 中 curl 发送 JSON 失败（400 Bad Request）

### 现象

```powershell
curl.exe -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productName\":\"Laptop\",\"quantity\":2}"
```

返回：
```json
{"timestamp":"2026-08-17T23:18:49.264+00:00","status":400,"error":"Bad Request","path":"/api/orders"}
```

### 原因

PowerShell 中双引号内的转义字符 `\` 被当作字面量发送，导致 JSON 格式错误：
```
{\"productName\":\"Laptop\"}   ← PowerShell 发送的内容（含反斜杠）
{"productName":"Laptop"}      ← 实际需要的内容
```

### 解决方案

**方法一：写入临时 JSON 文件，使用 `--data-binary` 发送**

```powershell
'{"productName":"Laptop","quantity":2}' | Out-File -Encoding ascii test-order.json
curl.exe -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" --data-binary "@test-order.json"
```

**方法二：使用 PowerShell 原生 HTTP 客户端（推荐）**

```powershell
$body = @{productName="Laptop"; quantity=2} | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:8081/api/orders -Method Post -ContentType "application/json" -Body $body
```

---

## 2. OpenTelemetry Agent 与 logback-spring.xml 冲突

### 现象

应用启动时日志报错，找不到 `OpenTelemetryAppender` 类。

### 原因

项目同时引入了 OTel Java Agent（`-javaagent:opentelemetry-javaagent.jar`）和 OTel Logback Appender（`io.opentelemetry.instrumentation:opentelemetry-logback-mdc-1.0`）。Agent 已经自动处理日志采集，Appender 冗余且会导致类加载冲突。

### 解决方案

删除两个服务的 `src/main/resources/logback-spring.xml`，移除 `pom.xml` 中的 logback OTel 依赖。Agent 通过 Java Instrumentation 自动采集日志，无需额外配置。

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

机器上配置了代理 `127.0.0.1:7890`，系统环境变量 `HTTP_PROXY`/`HTTPS_PROXY` 会影响容器内的网络请求。OTel Collector 向 `openobserve:5080` 发送数据时，请求被路由到代理而非容器网络。

### 解决方案

在 `docker-compose.yml` 的 `otel-collector` 服务中添加环境变量：

```yaml
otel-collector:
  environment:
    - no_proxy: "*"
    - NO_PROXY: "*"
```

同时在 Dockerfile 中确保 JVM 不使用代理：

```dockerfile
ENV JAVA_OPTS="-Dotel.exporter.otlp.endpoint=http://otel-collector:4318 -Dhttp.nonProxyHosts=*"
```

---

## 5. `@SpanTag` vs `@SpanAttribute` 注解混淆

### 现象

`@SpanTag` 编译错误（见第3点）。

### 补充说明

两个注解的区别：

| 注解 | 库 | 用途 |
|------|-----|------|
| `@SpanTag` | Micrometer Observation | 配合 Micrometer 使用 |
| `@SpanAttribute` | OTel Instrumentation | 配合 OTel Java Agent 使用 |

本项目使用 OTel Java Agent（`opentelemetry-javaagent.jar`），必须使用 `@SpanAttribute`。

---

## 6. Podman 镜像拉取缓慢（中国镜像源）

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

## 7. OpenObserve Traces Stream `doc_num: 0`

### 现象

通过 API 查询 traces stream 元数据，显示 `doc_num: 0`，但 OTel Collector debug exporter 确认 spans 正在导出。

### 原因

OpenObserve 的 traces 使用独立存储路径，`/api/default/streams?type=traces` 返回的 `doc_num` 可能不反映实际数据量。数据实际已写入，可以通过以下方式确认：

1. OTel Collector debug exporter 输出：
   ```
   Traces {"kind": "exporter", "name": "debug", "resource spans": 1, "spans": 15}
   ```

2. OpenObserve 日志确认收到请求：
   ```
   POST /api/default/v1/traces HTTP/1.1" 200 0
   ```

3. OpenObserve UI 可查看 trace 详情

### 验证方法

```bash
# 通过 OTel Collector debug exporter 确认
podman logs otel-collector --tail 20 | findstr "Traces"

# 通过 OpenObserve HTTP 日志确认
podman logs openobserve 2>&1 | findstr "v1/traces"

# 通过 OpenObserve UI 查看
# 打开 http://localhost:5080 → Traces 标签页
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

$body = @{
  query = @{
    sql = "SELECT * FROM default LIMIT 5"
    start_time = $start
    end_time = $end
  }
  aggs = @{}
  type = "logs"
} | ConvertTo-Json -Depth 3

$body | Out-File -Encoding ascii test-query.json
curl.exe -s -u "admin@example.com:Complexpass#123" `
  "http://localhost:5080/api/default/_search" -X POST `
  -H "Content-Type: application/json" `
  --data-binary "@test-query.json"
```

---

## 9. MySQL 密码配置错误

### 现象

order-service 启动失败，日志显示 `Access denied for user`。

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

## 10. Redis 缓存未初始化

### 现象

创建订单时 inventory-service 返回 404 或库存为 0。

### 原因

Redis 中没有库存数据，`GET inventory:Laptop` 返回 nil。

### 解决方案

手动初始化 Redis 缓存：

```bash
podman exec redis redis-cli SET "inventory:Laptop" "100"
podman exec redis redis-cli SET "inventory:Phone" "50"
podman exec redis redis-cli SET "inventory:Tablet" "30"
```

验证数据：

```bash
podman exec redis redis-cli GET "inventory:Laptop"
# 返回 "100"
```

---

## 常用调试命令

```bash
# 查看所有容器状态
podman ps

# 查看容器日志（最近50行）
podman logs order-service --tail 50
podman logs inventory-service --tail 50
podman logs otel-collector --tail 50

# 进入容器调试
podman exec -it redis redis-cli
podman exec -it mysql mysql -u root -proot123

# 重启单个服务
podman-compose restart order-service

# 完全重建
podman-compose down -v
podman-compose up -d --build
```
