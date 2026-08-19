# Spring Boot OpenTelemetry Demo — 多语言微服务跨链路追踪

旅游预订平台：Java → Python → Java 三微服务串联调用，演示 OpenTelemetry 跨服务、跨语言的全链路追踪（Distributed Tracing）。

## 架构

```
┌────────────────┐     ┌──────────────────┐     ┌────────────────┐
│ Search Service │────▶│ Booking Service  │────▶│ Payment Service│
│  (Java) :8081  │     │ (Python) :8082   │     │  (Java) :8083  │
└───┬───┬────────┘     └───┬───┬──────────┘     └───┬───┬────────┘
    │   │                   │   │                    │   │
    ▼   ▼                   ▼   ▼                    ▼   ▼
┌─────┐ ┌─────┐       ┌─────┐ ┌─────┐          ┌─────┐ ┌─────┐
│MySQL│ │Redis│       │MySQL│ │Redis│          │MySQL│ │Redis│
└─────┘ └─────┘       └─────┘ └─────┘          └─────┘ └─────┘
    │                       │                       │
    └───────────┬───────────┘───────────────────────┘
                ▼
        ┌────────────────┐        ┌────────────────┐
        │ otel-collector │───────▶│  OpenObserve   │
        │   :4317/:4318  │        │    :5080       │
        └────────────────┘        └────────────────┘
```

### 调用链

```
Client → Search Service (Java)
  ├── Redis: 缓存搜索结果
  ├── MySQL: 查询酒店/航班
  └── HTTP → Booking Service (Python)
        ├── Redis: 分布式锁
        ├── MySQL: 创建预订记录
        └── HTTP → Payment Service (Java)
              ├── Redis: 幂等检查
              ├── MySQL: 记录交易
              └── return → Booking → Search → Client
```

### OTel Trace 传播

```
trace-id: abc123
├─ search-service.searchAndBook [Java]
│  ├─ MySQL: SELECT hotels
│  ├─ Redis: GET search:hotels:Beijing
│  └─ HTTP POST → booking-service
│
│  booking-service.createBooking [Python]
│  ├─ Redis: SETNX booking:lock:BK001
│  ├─ MySQL: INSERT INTO bookings
│  └─ HTTP POST → payment-service
│
│     payment-service.processPayment [Java]
│     ├─ Redis: GET payment:idempotent:BK001
│     ├─ MySQL: INSERT INTO transactions
│     └─ MySQL: UPDATE transactions SET status='COMPLETED'
```

三个服务通过 W3C TraceContext header 自动传播 trace context，实现跨语言全链路追踪。

## 技术栈

| 服务 | 语言/框架 | OTel 插桩方式 | 端口 |
|------|-----------|--------------|------|
| Search Service | Java / Spring Boot 3.4.1 | Java Agent (自动) + @WithSpan (手动) | 8081 |
| Booking Service | Python / FastAPI | OTel Instrumentation (自动) + tracer (手动) | 8082 |
| Payment Service | Java / Spring Boot 3.4.1 | Java Agent (自动) + @WithSpan (手动) | 8083 |
| MySQL | MySQL 8 | — | 3306 |
| Redis | Redis 7 | — | 6379 |
| OTel Collector | otel/opentelemetry-collector-contrib:0.115.1 | — | 4317/4318 |
| OpenObserve | openobserve/openobserve:latest | — | 5080 |

## 前置条件

- Podman 6.0+ / Docker
- podman-compose / docker-compose

## 快速启动

```bash
cd springboot-otel-openobserve
podman-compose up -d --build
```

等待所有容器启动完成（约60秒）：

```bash
podman ps
```

确认7个容器状态均为 `Up`：

| 容器 | 端口 | 说明 |
|------|------|------|
| openobserve | 5080 | 可观测性平台 UI（用户名: `admin@example.com`，密码: `Pass_12345`） |
| otel-collector | 4317/4318 | OTel 数据采集器 |
| mysql | 3306 | 三个服务的数据库 |
| redis | 6379 | 三个服务的缓存 |
| search-service | 8081 | 搜索服务 (Java) |
| booking-service | 8082 | 预订服务 (Python) |
| payment-service | 8083 | 支付服务 (Java) |

---

## API 文档（Scalar UI）

三个服务均已集成 Scalar，提供交互式 API 文档：

| 服务 | Scalar 文档地址 | OpenAPI JSON |
|------|-----------------|--------------|
| Search Service (Java) | http://localhost:8081/scalar | http://localhost:8081/v3/api-docs |
| Booking Service (Python) | http://localhost:8082/scalar | http://localhost:8082/openapi.json |
| Payment Service (Java) | http://localhost:8083/scalar | http://localhost:8083/v3/api-docs |

使用步骤：
1. 打开浏览器访问上述 Scalar 文档地址
2. 点击接口展开后，点击 **Test Request** 按钮
3. 参数已预填默认值，点击 **Send Request** 即可测试

---

## 完整测试流程

### Step 1: 启动服务

```bash
# Linux / Mac / WSL
cd springboot-otel-openobserve
podman-compose up -d --build
podman ps  # 确认 7 个容器全部 Up
```

```powershell
# Windows PowerShell
cd springboot-otel-openobserve
podman-compose up -d --build
podman ps  # 确认 7 个容器全部 Up
```

### Step 2: 执行预订（触发全链路追踪）

**推荐方式：Scalar UI（交互式 API 文档）**

打开浏览器访问 http://localhost:8081/scalar ，点击 `POST /api/search/book` 接口，点击 **Test Request**，参数已预填默认值，点击 **Send Request** 即可触发完整调用链并查看响应。

**命令行方式：**

```bash
# Bash (Linux / Mac / WSL)
curl -s -X POST http://localhost:8081/api/search/book \
  -H "Content-Type: application/json" \
  -d '{"userId":"user001","itemType":"HOTEL","itemName":"北京国际酒店","quantity":2}' | jq .
```

```powershell
# Windows PowerShell
$body = @{userId="user001"; itemType="HOTEL"; itemName="北京国际酒店"; quantity=2} | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:8081/api/search/book -Method Post -ContentType "application/json" -Body $body
```

预期响应：

```json
{
  "id": 1,
  "bookingRef": "BK1787122399874E96804",
  "userId": "user001",
  "itemType": "HOTEL",
  "itemName": "北京国际酒店",
  "quantity": 2,
  "unitPrice": 599.00,
  "totalAmount": 1198.00,
  "status": "CONFIRMED"
}
```

### Step 3: 在 Scalar UI 中触发服务并在 OpenObserve 中查看 Trace

1. 打开 http://localhost:8081/scalar
2. 点击 `POST /api/search/book` → **Test Request** → **Send Request**
3. 请求完成后，打开 http://localhost:5080 → 登录（用户名: `admin@example.com`，密码: `Pass_12345`）→ 左侧 **Traces**
4. 选择 `search-service`，点击最新一条 trace，即可看到完整跨语言调用链：
   - `searchAndBook` (Java, search-service)
   - `createBooking` (Python, booking-service)
   - `processPayment` (Java, payment-service)

### Step 4: 其他 API 测试

```bash
# Bash
# 搜索酒店
curl -s "http://localhost:8081/api/search/hotels?city=Beijing" | jq .

# 搜索航班
curl -s "http://localhost:8081/api/search/flights?from=Beijing&to=Shanghai" | jq .

# 查询预订
curl -s "http://localhost:8082/api/bookings/BK1787122399874E96804" | jq .

# 查询支付
curl -s "http://localhost:8083/api/payments/TX1787122399874E96804" | jq .
```

```powershell
# PowerShell
# 搜索酒店
Invoke-RestMethod -Uri "http://localhost:8081/api/search/hotels?city=Beijing"

# 搜索航班
Invoke-RestMethod -Uri "http://localhost:8081/api/search/flights?from=Beijing&to=Shanghai"

# 查询预订
Invoke-RestMethod -Uri "http://localhost:8082/api/bookings/BK1787122399874E96804"

# 查询支付
Invoke-RestMethod -Uri "http://localhost:8083/api/payments/TX1787122399874E96804"
```

### Step 5: 完整自动化测试脚本

**Bash (Linux / Mac / WSL)**

```bash
#!/bin/bash
set -e

echo "=== 1. 搜索酒店 ==="
curl -s "http://localhost:8081/api/search/hotels?city=Beijing" | jq .

echo -e "\n=== 2. 搜索航班 ==="
curl -s "http://localhost:8081/api/search/flights?from=Beijing&to=Shanghai" | jq .

echo -e "\n=== 3. 预订酒店（触发完整支付流程）==="
RESULT=$(curl -s -X POST http://localhost:8081/api/search/book \
  -H "Content-Type: application/json" \
  -d '{"userId":"user001","itemType":"HOTEL","itemName":"北京国际酒店","quantity":2}')
echo "$RESULT" | jq .

BOOKING_REF=$(echo "$RESULT" | jq -r '.bookingRef')
echo -e "\n预订成功: $BOOKING_REF"

echo -e "\n=== 4. 验证 MySQL 数据 ==="
podman exec mysql mysql -u root -proot123 -e "SELECT * FROM booking_db.bookings ORDER BY id DESC LIMIT 3;"
podman exec mysql mysql -u root -proot123 -e "SELECT * FROM payment_db.transactions ORDER BY id DESC LIMIT 3;"

echo -e "\n=== 5. 验证 OTel Collector 数据流 ==="
podman logs otel-collector --tail 5 | grep -E "Traces|Metrics|Logs"
```

**Windows PowerShell**

```powershell
# 1. 搜索酒店
Write-Host "=== 搜索酒店 ===" -ForegroundColor Cyan
Invoke-RestMethod -Uri "http://localhost:8081/api/search/hotels?city=Beijing" | ConvertTo-Json -Depth 5

# 2. 搜索航班
Write-Host "`n=== 搜索航班 ===" -ForegroundColor Cyan
Invoke-RestMethod -Uri "http://localhost:8081/api/search/flights?from=Beijing&to=Shanghai" | ConvertTo-Json -Depth 5

# 3. 预订酒店
Write-Host "`n=== 预订酒店 ===" -ForegroundColor Cyan
$body = @{userId="user001"; itemType="HOTEL"; itemName="北京国际酒店"; quantity=2} | ConvertTo-Json
$result = Invoke-RestMethod -Uri http://localhost:8081/api/search/book -Method Post -ContentType "application/json" -Body $body
Write-Host "预订成功: $($result.bookingRef)" -ForegroundColor Green
Write-Host "状态: $($result.status)"
Write-Host "金额: $($result.totalAmount)"

# 4. 验证 MySQL
Write-Host "`n=== 验证 MySQL ===" -ForegroundColor Cyan
podman exec mysql mysql -u root -proot123 -e "SELECT * FROM booking_db.bookings ORDER BY id DESC LIMIT 3;"

# 5. 验证 OTel Collector
Write-Host "`n=== OTel Collector ===" -ForegroundColor Cyan
podman logs otel-collector --tail 5
```

### Step 6: 压力测试（可选）

```bash
# Apache Bench: 100 请求，10 并发
ab -n 100 -c 10 -p request.json -T application/json http://localhost:8081/api/search/book
# request.json: {"userId":"user001","itemType":"HOTEL","itemName":"北京国际酒店","quantity":2}
```

---

## OTel Collector 生产配置最佳实践

本项目提供两份 Collector 配置：

| 文件 | 用途 |
|------|------|
| `otel-collector-config.yaml` | 开发环境（全量采集，便于调试） |
| `otel-collector-config.prod.yaml` | 生产环境（采样 + 熔断 + 脱敏） |

切换方式：修改 `docker-compose.yml` 中 `otel-collector` 的 volume 挂载路径：

```yaml
# 开发环境（默认）
- ./otel-collector-config.yaml:/etc/otelcol/config.yaml:ro

# 生产环境
- ./otel-collector-config.prod.yaml:/etc/otelcol/config.yaml:ro
```

### 核心配置详解

#### 1. 数据采样（Traces Sampling）

高流量场景下全量采集 traces 会导致存储和网络压力。Collector 提供两种采样策略：

| 策略 | 适用场景 | 特点 |
|------|----------|------|
| `probabilistic_sampler` | 简单场景 | 按 trace_id 哈希采样，同一 trace 完整保留 |
| `tail_sampling` | 复杂场景 | 基于延迟、错误码、属性等条件采样，需多 Collector 协同 |

```yaml
# probabilistic_sampler：采样 10% 的 traces
probabilistic_sampler:
  sampling_percentage: 10

# 可按服务差异化采样
  sampling_priority:
    - key: "service.name"
      value: "payment-service"
      sampling_percentage: 100   # 核心支付全量采集
    - key: "service.name"
      value: "search-service"
      sampling_percentage: 10    # 搜索服务采样 10%
```

**推荐采样率：**
- 支付/订单：100%（不可丢失）
- 搜索/推荐：5-10%
- 健康检查：0%（完全过滤）

#### 2. 内存保护（memory_limiter）

防止 Collector OOM，是最重要的防线：

```yaml
memory_limiter:
  check_interval: 1s        # 每秒检查
  limit_mib: 512            # 硬上限：512MB
  spike_limit_mib: 128      # 缓冲区：128MB
```

当内存超过 `limit_mib - spike_limit_mib` 时，Collector 会拒绝新数据并返回错误，确保不崩溃。

#### 3. 熔断与重试（Exporter Resilience）

```yaml
exporters:
  otlphttp/openobserve:
    # 发送队列：缓冲突发流量
    sending_queue:
      enabled: true
      num_consumers: 10     # 并行发送数
      queue_size: 10000     # 队列容量

    # 重试：可恢复错误自动重试
    retry_on_failure:
      enabled: true
      initial_interval: 5s  # 首次重试等待 5s
      max_interval: 30s     # 最大退避 30s
      max_elapsed_time: 300s # 5 分钟后放弃

    # 超时：单次请求 10s
    timeout: 10s
```

#### 4. Processor 执行顺序

Processor 按数组顺序执行，正确顺序至关重要：

```
memory_limiter → sampler → resource → attributes → span → batch
     ↓              ↓          ↓           ↓          ↓       ↓
   防 OOM      过滤流量   注入环境    脱敏 PII   归一化   打包发送
```

错误顺序会导致：
- `batch` 在 `memory_limiter` 前：数据可能在 batch 中等待时 OOM
- `sampler` 在 `resource` 后：采样决策缺少环境属性

#### 5. 敏感数据脱敏

```yaml
attributes:
  actions:
    - key: user.email
      action: delete                # 删除字段
    - key: http.request.header.authorization
      action: hash                  # 哈希化（保留可关联性）
```

#### 6. Span 名称归一化

防止高基数参数（如 `/users/{id}`）产生海量唯一 span 名称：

```yaml
span:
  name:
    to_attributes:
      rules:
        - "HTTP GET /users/[a-zA-Z0-9]+": "HTTP GET /users/{id}"
```

### 生产部署检查清单

| 检查项 | 说明 |
|--------|------|
| ✅ memory_limiter | 设置为容器内存限制的 60-80% |
| ✅ 采样率 | 核心服务 100%，非核心 5-20% |
| ✅ sending_queue | 启用持久化队列防止数据丢失 |
| ✅ retry_on_failure | 启用重试，设置合理的退避策略 |
| ✅ 资源属性 | 统一注入 `deployment.environment` |
| ✅ 敏感数据 | 删除/哈希化 PII 字段 |
| ✅ health_check | 暴露端口供 K8s liveness/readiness 探针使用 |
| ✅ Span 归一化 | 规则覆盖所有高基数路径 |

---

## S3 存储配置

OpenObserve 默认将数据存储在本地容器卷中。启用 S3 后，数据会自动从内存持久化到 S3，实现高可用和长期存储。

### 启用步骤

**1. 取消 `docker-compose.yml` 中 openobserve 服务的 S3 环境变量注释**

```yaml
environment:
  ZO_S3_PROVIDER: "s3"
  ZO_S3_BUCKET_NAME: "your-bucket-name"
  ZO_S3_PREFIX: "openobserve-data/"
  ZO_S3_ENDPOINT: "s3.amazonaws.com"
  ZO_S3_ACCESS_KEY: "${AWS_ACCESS_KEY_ID}"
  ZO_S3_SECRET_KEY: "${AWS_SECRET_ACCESS_KEY}"
  ZO_S3_REGION: "us-east-1"
  ZO_S3_BUCKET_URL: "https://s3.amazonaws.com/your-bucket-name"
```

**2. 创建 `.env` 文件存放 AWS 凭证（不要提交到 Git）**

```bash
AWS_ACCESS_KEY_ID=AKIAIOSFODNN7EXAMPLE
AWS_SECRET_ACCESS_KEY=wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY
```

**3. 重启服务**

```bash
podman-compose up -d openobserve
```

### S3 环境变量说明

| 变量 | 必填 | 说明 |
|------|------|------|
| `ZO_S3_PROVIDER` | ✅ | 存储提供商，`s3` / `gcs` / `azure` / `minio` |
| `ZO_S3_BUCKET_NAME` | ✅ | 存储桶名称 |
| `ZO_S3_ENDPOINT` | ⚠️ | S3 端点地址（MinIO 等自建服务必填） |
| `ZO_S3_ACCESS_KEY` | ✅ | 访问密钥 ID |
| `ZO_S3_SECRET_KEY` | ✅ | 访问密钥 Secret |
| `ZO_S3_REGION` | ✅ | S3 区域 |
| `ZO_S3_PREFIX` | ❌ | S3 键名前缀，用于隔离数据 |
| `ZO_S3_BUCKET_URL` | ❌ | 完整的 S3 桶 URL |
| `ZO_S3_SESSION_TOKEN` | ❌ | 临时凭证的会话令牌 |

### 数据流转时间线

```
写入流程（内存 → S3）：
  请求到达 → Memtable（内存）
      ↓ 每 5s（ZO_MEM_PERSIST_INTERVAL）
  本地磁盘 Parquet 文件
      ↓ 每 10s（ZO_FILE_PUSH_INTERVAL）触发条件：分区 >128MB 或文件 >10min
  上传至 S3

读取流程（S3 → 内存）：
  查询请求 → 检查本地缓存
      ↓ 缓存未命中
  从 S3 拉取 Parquet 文件
      ↓ 每 600s（ZO_S3_SYNC_TO_CACHE_INTERVAL）
  本地缓存同步

后台任务：
  - 每 60s 执行 Compaction，合并小文件（最大 2GB）
  - 每 10s 检查是否有文件需要推送至 S3
```

### 与外部系统集成

> ⚠️ **重要提示**: OpenObserve 的 S3 目录结构（`files/{org}/{stream_type}/{stream_name}/{year}/{month}/{day}/{hour}/`）**不兼容** Hive 风格的 `key=value/` 分区格式。外部大数据系统（Spark、Trino、Hive）可读取 Parquet 文件，但无法利用分区剪枝优化。

如需与外部系统集成，详见 [docs/openobserve-s3-directory.md](docs/openobserve-s3-directory.md)。

---

## Project Structure

```
springboot-otel-openobserve/
├── docker-compose.yml
├── otel-collector-config.yaml
├── otel-collector-config.prod.yaml
├── README.md
├── troubleshooting.md
├── docs/
│   └── openobserve-s3-directory.md        # S3 目录结构与外部系统集成
├── init-db/
│   ├── search_schema.sql
│   ├── booking_schema.sql
│   └── payment_schema.sql
├── search-service/                    (Java / Spring Boot)
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/main/java/com/example/search/
│       ├── SearchServiceApplication.java
│       ├── controller/SearchController.java
│       ├── service/SearchService.java
│       ├── model/Hotel.java
│       ├── model/Flight.java
│       ├── model/BookingRequest.java
│       ├── model/SearchResult.java
│       └── model/FlightSearchResult.java
├── booking-service/                   (Python / FastAPI)
│   ├── requirements.txt
│   ├── Dockerfile
│   └── app/
│       ├── main.py
│       ├── models.py
│       ├── database.py
│       ├── redis_client.py
│       └── routes/
│           └── booking.py
└── payment-service/                   (Java / Spring Boot)
    ├── pom.xml
    ├── Dockerfile
    └── src/main/java/com/example/payment/
        ├── PaymentServiceApplication.java
        ├── controller/PaymentController.java
        ├── service/PaymentService.java
        └── model/Transaction.java
```

---

## 停止

```bash
podman-compose down -v
```

## 故障排查

遇到问题请参考 [troubleshooting.md](troubleshooting.md)。
