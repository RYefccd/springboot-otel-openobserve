# OpenObserve S3 目录结构与外部系统集成

本文档说明 OpenObserve 在 S3 中的数据存储格式，以及与外部大数据系统（Spark、Trino、Hive 等）集成的方案。

---

## 目录结构

OpenObserve 使用自定义的 S3 目录结构，**不是** Hive 风格的 `key=value/` 分区格式。

### 默认结构

```
s3://your-bucket/
└── openobserve-data/
    ├── files/
    │   └── {org}/
    │       ├── logs/
    │       │   └── {stream-name}/
    │       │       └── {YYYY}/
    │       │           └── {MM}/
    │       │               └── {DD}/
    │       │                   └── {hh}/
    │       │                       ├── 0_v1.parquet
    │       │                       └── 1_v1.parquet
    │       ├── traces/
    │       │   └── {stream-name}/
    │       │       └── ...
    │       └── metrics/
    │           └── {stream-name}/
    │               └── ...
    └── stream.json
```

### 实际示例

假设组织名为 `default`，数据流名为 `search-service`，trace 数据存储路径为：

```
s3://your-bucket/openobserve-data/files/default/traces/search-service/2026/08/19/06/0_v1.parquet
```

### 与 Hive 格式对比

| 特性 | OpenObserve | Hive 风格 |
|------|-------------|-----------|
| 目录格式 | `{org}/{type}/{name}/{YYYY}/{MM}/{DD}/{hh}/` | `{key}={value}/` |
| 分区剪枝 | ❌ 不支持 | ✅ Spark/Trino 自动识别 |
| 外部系统可读 | ⚠️ 可读 Parquet，但无分区剪枝 | ✅ 原生支持 |
| 查询优化 | 需手动按日期路径过滤 | 自动跳过无关分区 |

---

## Parquet 文件结构

OpenObserve 的 Parquet 文件包含以下字段：

| 字段 | 类型 | 说明 |
|------|------|------|
| `_timestamp` | Int64 | 微秒级时间戳 |
| `duration` | Float64 | Span 持续时间（微秒） |
| `service_name` | Utf8 | 服务名称 |
| `start_time` | Int64 | Span 开始时间 |
| `trace_id` | Utf8 | Trace ID |

> 注意：OpenObserve 内部存储的 trace 数据经过精简，仅保留核心字段。自定义 Span 属性（如 HTTP method、status code 等）可能未存储在 S3 Parquet 文件中。

---

## 与外部系统集成方案

### 方案一：直接读取 Parquet（无分区剪枝）

适用于数据量较小或按日期查询频率低的场景。

**Spark**

```python
from pyspark.sql import SparkSession

spark = SparkSession.builder \
    .appName("OpenObserve S3 Reader") \
    .config("spark.jars.packages", "org.apache.hadoop:hadoop-aws:3.3.4") \
    .getOrCreate()

# 读取指定日期的 trace 数据
df = spark.read.parquet(
    "s3a://your-bucket/openobserve-data/files/default/traces/search-service/2026/08/19/"
)

df.show()
```

**DuckDB（本地分析）**

```sql
-- 安装 DuckDB S3 扩展
INSTALL httpfs;
LOAD httpfs;

-- 设置 S3 凭证
SET s3_region='us-east-1';
SET s3_access_key_id='AKIA...';
SET s3_secret_access_key='wJal...';

-- 读取 Parquet
SELECT * FROM read_parquet(
    's3://your-bucket/openobserve-data/files/default/traces/search-service/2026/08/19/**/*.parquet'
);
```

### 方案二：导出管道（推荐）

使用 OpenObserve 的查询 API 导出数据到 Hive 分区格式。

**架构**

```
OpenObserve API ──▶ Export Script ──▶ S3 (Hive 分区)
                                        key=value/
```

**示例：Python 导出脚本**

```python
import boto3
import pyarrow as pa
import pyarrow.parquet as pq
from datetime import datetime

# 1. 从 OpenObserve 查询数据
import requests
response = requests.post(
    "http://localhost:5080/api/default/traces/_search",
    json={
        "query": "service_name = 'search-service'",
        "start_time": datetime(2026, 8, 19, 0, 0).timestamp() * 1_000_000,
        "end_time": datetime(2026, 8, 20, 0, 0).timestamp() * 1_000_000,
        "sql": "SELECT * FROM traces ORDER BY _timestamp"
    },
    headers={
        "Authorization": "Basic YWRtaW5AZXhhbXBsZS5jb206UGFzc18xMjM0NQ==",
        "Content-Type": "application/json"
    }
)

# 2. 转换为 Arrow 格式
data = response.json()["hits"]
table = pa.Table.from_pylist(data)

# 3. 写入 Hive 分区格式
pq.write_to_dataset(
    table,
    root_path="s3a://your-bucket/hive-partitioned/",
    partition_cols=["service_name", "year", "month", "day"],
    existing_data_behavior="overwrite_or_ignore"
)
```

**输出目录结构（Hive 兼容）**

```
s3://your-bucket/hive-partitioned/
├── service_name=search-service/
│   └── year=2026/
│       └── month=08/
│           └── day=19/
│               └── 0_v1.parquet
├── service_name=booking-service/
│   └── year=2026/
│       └── month=08/
│           └── day=19/
│               └── 0_v1.parquet
└── ...
```

### 方案三：双写架构

在应用层同时写入 OpenObserve（用于 UI 可视化）和 Hive 分区数据湖（用于大数据分析）。

**优势**
- OpenObserve 保持实时监控能力
- Hive 分区支持高效查询和数据湖生态集成

**劣势**
- 需要维护两套存储
- 数据一致性需要额外处理

---

## 参考资源

- [OpenObserve GitHub Discussion #2326 - S3 目录结构](https://github.com/openobserve/openobserve/discussions/2326)
- [OpenObserve S3 配置文档](https://openobserve.ai/docs/configuration/storage/s3/)
- [Apache Parquet 官方文档](https://parquet.apache.org/documentation/latest/)
- [Hive Partitioning with Parquet](https://spark.apache.org/docs/latest/api/sql/index.html#write_to_dataset)
