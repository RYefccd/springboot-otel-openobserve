# Spring Boot OpenTelemetry Demo

Microservices architecture with distributed tracing, metrics, and logging collected by OpenTelemetry and exported to OpenObserve.

## Architecture

```
┌─────────────────┐     ┌──────────────────┐
│  order-service   │────▶│ inventory-service │
│  :8081           │     │  :8082            │
└────┬───┬─────────┘     └────┬───┬──────────┘
     │   │                    │   │
     │   └──────┬─────────────┘   │
     │          │                 │
     ▼          ▼                 ▼
  ┌─────┐   ┌─────┐          ┌─────┐
  │MySQL│   │Redis│          │Redis│
  └─────┘   └─────┘          └─────┘
              │
              ▼
     ┌────────────────┐
     │ otel-collector  │
     │  :4317/:4318   │
     └───────┬────────┘
             │
             ▼
     ┌────────────────┐
     │  OpenObserve    │
     │    :5080        │
     └────────────────┘
```

## Prerequisites

- Podman 6.0+
- podman-compose 1.5+

## Quick Start

```bash
cd springboot-otel-openobserve
podman-compose up -d --build
```

等待所有容器启动完成（约30秒）：

```bash
podman ps
```

确认6个容器状态均为 `Up`：

| 容器 | 端口 | 说明 |
|------|------|------|
| openobserve | 5080 | 可观测性平台 UI |
| otel-collector | 4317/4318 | OTel 数据采集器 |
| mysql | 3306 | 订单数据存储 |
| redis | 6379 | 库存缓存 |
| order-service | 8081 | 订单服务 |
| inventory-service | 8082 | 库存服务 |

---

## Step 1: 初始化 Redis 库存数据

Redis 中需要预设库存信息，inventory-service 通过 `GET inventory:{productName}` 查询库存：

```bash
podman exec redis redis-cli SET "inventory:Laptop" "100"
podman exec redis redis-cli SET "inventory:Phone" "50"
podman exec redis redis-cli SET "inventory:Tablet" "30"
```

验证数据已写入：

```bash
podman exec redis redis-cli GET "inventory:Laptop"
# 预期输出: "100"
```

---

## Step 2: 创建订单（触发全链路追踪）

```bash
curl -X POST http://localhost:8081/api/orders \
  -H "Content-Type: application/json" \
  -d '{"productName":"Laptop","quantity":2}'
```

预期响应：

```json
{"id":3,"productName":"Laptop","quantity":2,"status":"CONFIRMED"}
```

> **Windows PowerShell 注意**：直接使用 `-d "{\"productName\":\"Laptop\",\"quantity\":2}"` 会因转义问题导致 400 错误。推荐以下方式：

```powershell
# 方法一：写入临时文件
'{"productName":"Laptop","quantity":2}' | Out-File -Encoding ascii test-order.json
curl.exe -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" --data-binary "@test-order.json"

# 方法二：使用 PowerShell 原生 HTTP 客户端
$body = @{productName="Laptop"; quantity=2} | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:8081/api/orders -Method Post -ContentType "application/json" -Body $body
```

此操作触发的调用链：

```
order-service (POST /api/orders)
  ├── Redis GET inventory:Laptop    → 检查库存
  ├── HTTP GET inventory-service    → inventory-service:8082/api/inventory/Laptop
  │     └── Redis GET inventory:Laptop
  └── MySQL INSERT INTO orders      → 写入订单
```

---

## Step 3: 查询订单

```bash
# 查询单个订单
curl http://localhost:8081/api/orders/3

# 查询所有订单
curl http://localhost:8081/api/orders
```

预期响应（单个订单）：

```json
{"id":3,"productName":"Laptop","quantity":2,"status":"CONFIRMED"}
```

---

## Step 4: 验证 MySQL 数据

```bash
podman exec mysql mysql -u root -proot123 -e "SELECT * FROM orders.orders;"
```

预期输出：

```
+----+--------------+----------+-----------+
| id | product_name | quantity | status    |
+----+--------------+----------+-----------+
|  1 | Laptop       |        2 | CONFIRMED |
|  2 | Laptop       |        2 | CONFIRMED |
|  3 | Laptop       |        2 | CONFIRMED |
+----+--------------+----------+-----------+
```

---

## Step 5: 查看 OpenObserve 中的遥测数据

打开浏览器访问 http://localhost:5080，登录信息：

- 用户名：`admin@example.com`
- 密码：`Complexpass#123`

### 5.1 查看日志（Logs）

1. 点击左侧 **Logs** 标签页
2. 在搜索栏输入：`service_name = 'order-service'`
3. 可以看到 order-service 的所有日志，包含 `trace_id` 字段（可关联到 traces）

### 5.2 查看链路追踪（Traces）

1. 点击左侧 **Traces** 标签页
2. 在 Service 下拉框选择 `order-service`
3. 点击任意一条 trace，可以看到完整的调用链：
   - `POST /api/orders` (order-service)
   - `GET /api/inventory/{product}` (inventory-service)
   - `GET inventory:Laptop` (Redis)
   - `INSERT INTO orders` (MySQL)

### 5.3 查看指标（Metrics）

1. 点击左侧 **Metrics** 标签页
2. 可用的指标包括：
   - `http_server_request_duration` — HTTP 请求耗时
   - `jvm_memory_used` — JVM 内存使用
   - `jvm_thread_count` — 线程数
   - `db_client_connections_usage` — 数据库连接池使用率

---

## Step 6: 验证 OTel Collector 数据流

```bash
# 查看 OTel Collector 日志，确认数据正在导出
podman logs otel-collector --tail 20
```

预期看到类似输出：

```
Traces  {"kind": "exporter", "name": "debug", "resource spans": 1, "spans": 15}
Metrics {"kind": "exporter", "name": "debug", "resource metrics": 1, "metrics": 28, "data points": 58}
Logs    {"kind": "exporter", "name": "debug", "resource logs": 1, "log records": 10}
```

---

## Step 7: 通过 OpenObserve API 查询数据

### 查询日志

```powershell
$now = [DateTimeOffset]::Now.ToUnixTimeSeconds()
$start = ($now - 3600) * 1000000
$end = $now * 1000000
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
curl.exe -s -u "admin@example.com:Complexpass#123" "http://localhost:5080/api/default/_search" -X POST -H "Content-Type: application/json" --data-binary "@test-query.json"
```

### 查询指标

```powershell
$body = @{
  query = @{
    sql = "SELECT * FROM http_server_request_duration_count LIMIT 3"
    start_time = $start
    end_time = $end
  }
  aggs = @{}
  type = "metrics"
} | ConvertTo-Json -Depth 3
$body | Out-File -Encoding ascii test-query-metrics.json
curl.exe -s -u "admin@example.com:Complexpass#123" "http://localhost:5080/api/default/_search" -X POST -H "Content-Type: application/json" --data-binary "@test-query-metrics.json"
```

---

## Telemetry Data

| Signal | Stream | What |
|--------|--------|------|
| Traces | `default` | Distributed spans across order→inventory chain |
| Metrics | `default` | JVM, HTTP, DB pool, Redis connection metrics (62 streams) |
| Logs | `default` | Application and framework logs with trace correlation |

---

## Project Structure

```
springboot-otel-openobserve/
├── docker-compose.yml
├── otel-collector-config.yaml
├── README.md
├── troubleshooting.md
├── order-service/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/main/java/com/example/order/
│       ├── OrderServiceApplication.java
│       ├── controller/OrderController.java
│       ├── model/Order.java
│       ├── repository/OrderRepository.java
│       ├── service/OrderService.java
│       └── config/RestTemplateConfig.java
└── inventory-service/
    ├── pom.xml
    ├── Dockerfile
    └── src/main/java/com/example/inventory/
        ├── InventoryServiceApplication.java
        ├── controller/InventoryController.java
        ├── service/InventoryService.java
        └── config/RedisConfig.java
```

---

## Stop

```bash
podman-compose down -v
```

## Troubleshooting

遇到问题请参考 [troubleshooting.md](troubleshooting.md)。
