# 民生建设项目管理平台

项目全过程管理平台（附件、案卷档案、操作审计），前后端分离。
后端 Spring Boot 3.2 + MyBatis-Plus + MySQL 8 + Redis + MinIO；前端 Vue3 + Vite + TypeScript + Element Plus。

## 目录结构

```
backend/    Spring Boot 后端工程（端口 8081）
frontend/   Vue3 + Vite 前端工程（开发端口 5174）
nginx-1.8.1/ 生产反向代理与 HTTPS 配置（conf/msjs.conf）
scripts/    运维脚本（数据库备份等）
sql/        本地 SQL 与备份文件（已在 .gitignore 中忽略，不提交）
```

## 本地开发

```powershell
# 后端（源码模式，增量编译）
.\mvnw.cmd -f backend\pom.xml spring-boot:run

# 前端
cd frontend
npm install
npm run dev
```

- 后端默认 8081，前端 5174，Vite 已配置 `/api` 代理到后端。
- 数据库/Redis/MinIO 连接见 `backend/src/main/resources/application.yml`（开发环境默认值）。
- 应用启动时会执行幂等数据库迁移（`SchemaMigrationRunner`），自动补列、建表与敏感字段加密，无需手工执行 SQL。

## 生产部署

1. **打包**

```powershell
.\mvnw.cmd -f backend\pom.xml -DskipTests package
cd frontend; npm run build
```

2. **必须通过环境变量注入敏感配置**（生产 profile：`--spring.profiles.active=prod`）：

| 环境变量 | 说明 |
|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | 数据库连接（生产 URL 必须 `useSSL=true`） |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis 连接（必须启用密码） |
| `MINIO_ENDPOINT` / `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY` | MinIO 连接（禁止使用默认口令） |
| `MSJS_SENSITIVE_KEY` | 敏感信息 AES-256-GCM 主密钥（必填，缺失拒绝启动；变更将导致历史密文不可解密） |
| `CORS_ALLOWED_ORIGINS` | 前端正式访问域名（必填，禁止 `*`） |
| `APP_INIT_ADMIN_PASSWORD` | 内置管理员初始密码（仅首次初始化生效，必须满足复杂度策略） |
| `AUDIT_LOG_RETENTION_DAYS` | 审计日志留存天数（默认 180） |

3. **Nginx + HTTPS**

- 将 `nginx-1.8.1/conf/msjs.conf` 放入 nginx 配置目录，并在 `nginx.conf` 的 `http {}` 中 `include msjs.conf;`；
- 证书放置于 `conf/certs/msjs.crt`、`msjs.key`（企业 CA 或自签，见配置内注释）；
- 前端构建产物 `frontend/dist` 部署到 `nginx-1.8.1/html/msjs-dist`；
- 配置已包含 HTTP→HTTPS 跳转、TLSv1.2、安全响应头（CSP/X-Frame-Options/nosniff 等）与 600MB 上传限制。

4. **数据库备份（本地 + 异地）**

在**能访问数据库、且已安装 mysqldump 的服务器**上，进入项目根目录执行：

```powershell
$env:MYSQL_PWD = "<数据库密码>"
.\scripts\backup-db.ps1 -DbHost <数据库地址> -User <账号> -Database msjs -OutputDir sql
# 配置异地备份（共享目录必须已存在且当前账号有写权限）
.\scripts\backup-db.ps1 -DbHost <数据库地址> -User <账号> -Database msjs -OutputDir sql -RemoteDir "\\<备份服务器>\db-backup\msjs" -RetentionDays 30
```

- `-DbHost` 为主参数，兼容旧写法 `-Host`；
- `-RemoteDir` 必须是**与数据库主机不同的**存储（NAS/备份服务器共享目录），未配置时脚本会告警"不满足等保异地备份要求"；
- 本地与异地均保留 30 天（`-RetentionDays` 可调），超期自动清理；
- 备份账号至少需要 `SELECT`、`LOCK TABLES`、`SHOW VIEW`、`TRIGGER`、`RELOAD` 权限；
- 每季度至少执行一次恢复演练：`mysql ... msjs < 备份文件.sql`，在测试库核对核心表数量与数据量；
- 建议将脚本纳入既有运维计划任务（每天凌晨执行），备份目录仅授权运维账号读取。

## 安全基线（等保三级整改）

| 项 | 实现 |
|---|---|
| 身份鉴别 | 口令策略（8-32 位、四类字符至少三类）、90 天有效期、最近 5 次不可复用、首次登录/重置后强制改密 |
| 双因素 | 支持 TOTP 动态口令（个人中心绑定，Google/Microsoft Authenticator） |
| 登录防护 | 图形验证码一次性校验、连续失败 5 次锁定 15 分钟 |
| 会话管理 | 30 分钟滑动过期 + 8 小时绝对超时；改密/重置/停用/删除后强制下线 |
| 访问控制 | RBAC 功能权限 + 区划数据权限；文件接口按 `file:upload`/`file:preview` 授权；签名 URL 校验文件归属 |
| 安全审计 | 全量操作审计（操作人/IP/时间/参数/结果），参数中身份证、手机号、密码等自动脱敏；审计接口只读，超期由后台任务按留存策略清理 |
| 数据保密 | 户身份证/联系电话、系统用户手机号 AES-256-GCM 加密存储，列表脱敏；生产强制 HTTPS 与数据库 SSL |
| 上传安全 | 后缀白名单校验、500MB 限制、SHA256 哈希、MinIO 分桶与时效签名 URL、分片上传归属绑定 |
| 其他 | CORS 白名单、生产关闭 Knife4j/Swagger、异常信息不外泄、生产日志 info 级别 |

## 分支协作

- 默认开发/集成分支：`pan`
- 主分支：`main`（由 `pan` 合并而来，受保护，仅负责人可推送）
- 版本标签：`vX.Y.Z` 递增，标签需写明本次改动
