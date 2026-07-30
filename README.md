# Lemmy Data Analysis

[![Scala](https://img.shields.io/badge/Scala-2.13.13-DC322F?logo=scala&logoColor=white)](https://www.scala-lang.org/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

一个用于采集、存储和分析 [Lemmy](https://join-lemmy.org/) 公共社区数据的全栈示例项目。后端通过 Lemmy v3 API 拉取社区与帖子数据，写入 MySQL，并提供统计接口；前端使用 ECharts 展示分析结果。

> 本项目仅面向公开数据的学习、研究和可视化实践。使用前请遵守目标 Lemmy 实例的服务条款、API 使用规范及适用法律，不要采集、存储或传播不应处理的个人数据。

## 功能

- 分页采集 Lemmy 社区及其帖子数据
- MySQL 持久化与基于 Lemmy ID 的更新/插入（upsert）
- 健康检查、采集触发和数据清理接口
- 社区排行、发帖趋势、热度分布、作者排行、时间热力图等统计接口
- 基于 Vite、TypeScript 和 ECharts 的可视化页面

## 技术栈

| 部分 | 技术 |
| --- | --- |
| 后端 | Scala 2.13、Akka HTTP、Slick、HikariCP、MySQL Connector/J |
| 前端 | TypeScript、Vite、ECharts、ECharts GL |
| 数据源 | Lemmy HTTP API v3 |
| 数据库 | MySQL 8+ |

## 项目结构

```text
.
├── src/main/scala/          # Scala 服务、路由、采集和统计逻辑
├── src/main/resources/      # 应用与日志配置
├── lemmy-frontend/          # Vite 前端
├── .env.example             # 环境变量模板（不含真实凭据）
├── build.sbt                # SBT 构建定义
└── LICENSE                  # MIT License
```

## 前置条件

- JDK 8 或更高版本
- [sbt](https://www.scala-sbt.org/) 1.10+
- Node.js 20+ 与 npm
- MySQL 8+

创建数据库（数据库名称可按需调整）：

```sql
CREATE DATABASE lemmy_data_analysis
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

## 配置

应用不会在仓库中保存数据库凭据。复制模板并填写本地环境变量：

```bash
cp .env.example .env
```

在启动后端前，按当前 shell 的方式导入 `.env` 中的变量。必须提供以下变量：

| 变量 | 说明 |
| --- | --- |
| `MYSQL_URL` | MySQL JDBC 连接串 |
| `MYSQL_USER` | 数据库用户名 |
| `MYSQL_PASSWORD` | 数据库密码 |

`src/main/resources/application.conf` 中还可调整服务端口、Lemmy 实例地址、请求超时和连接池大小。生产环境应通过部署平台的密钥管理功能注入变量；不要提交 `.env`、数据库导出、访问令牌或密钥文件。

## 运行

### 1. 启动后端

设置环境变量后，在项目根目录执行：

```bash
sbt run
```

默认监听 `http://127.0.0.1:9000`。健康检查：

```bash
curl http://127.0.0.1:9000/api/health
```

### 2. 启动前端

另开一个终端：

```bash
cd lemmy-frontend
npm ci
npm run dev
```

默认访问地址为 `http://localhost:5173`。构建生产静态文件：

```bash
npm run build
```

## API 概览

基础地址：`http://127.0.0.1:9000`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/health` | 服务健康检查 |
| `POST` | `/api/collect/run-once` | 启动一次采集；支持 `communityPages`、`postPages` 参数 |
| `GET` | `/api/admin/db-stats` | 获取数据库记录统计 |
| `POST` | `/api/admin/clear-data` | 清空采集数据，谨慎使用 |
| `GET` | `/api/stats/posts-per-day` | 每日发帖量，支持 `days` 参数 |
| `GET` | `/api/stats/community-ranking` | 社区排行，支持 `limit` 参数 |
| `GET` | `/api/stats/post-score-distribution` | 帖子热度分布 |
| `GET` | `/api/stats/community-activity` | 社区活跃度 |
| `GET` | `/api/stats/posting-time-heatmap` | 发帖时间热力图 |
| `GET` | `/api/stats/top-authors` | 作者排行，支持 `limit` 参数 |
| `GET` | `/api/stats/content-type-analysis` | 内容类型分析 |
| `GET` | `/api/stats/post-quality-analysis` | 帖子质量分析 |
| `GET` | `/api/stats/community-size-distribution` | 社区规模分布 |

采集示例：

```bash
curl -X POST 'http://127.0.0.1:9000/api/collect/run-once?communityPages=2&postPages=2'
```

管理接口没有内置认证，仅适合本地开发环境。部署到公网前，请在反向代理或网关处添加认证、访问控制、速率限制与审计。

## 安全说明

- `.env` 已被 Git 忽略；请只提交 `.env.example` 中的占位符。
- 请定期轮换已暴露或疑似暴露的凭据，并在 Git 托管平台启用 secret scanning。
- 服务默认只绑定本机地址，避免开发环境意外暴露到局域网或公网。
- 后端 CORS 仅允许本地 Vite 开发服务器；生产部署时请按实际域名收紧策略。

## 许可证

本项目采用 [MIT License](LICENSE)。

## 联系方式

如有问题或建议，请通过 GitHub Issues 交流，或联系：13902577761@163.com。
