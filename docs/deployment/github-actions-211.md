# GitHub Actions 部署方案已停用

GitHub Actions 工作流已删除，仓库改用 Woodpecker CI。当前部署方案见：

- `docs/deployment/woodpecker.md`
- `.woodpecker/deploy.yml`
- `ops/woodpecker/`

下方内容仅保留为旧部署链路的历史说明；生产发布仍复用
`ops/github-deploy/server-build-deploy.sh` 的增量构建、迁移、原子切换和
健康检查实现。

本部署方案把 GitHub `main` 作为发布源。Actions 仅通过 SSH 下发小型部署脚本，
由 `154.9.235.80` 构建指定 Git SHA，并复用服务器上的 Maven、pnpm、Bun
依赖和上一版构建产物完成增量发布。公网域名使用 `rental.motion-cover.com`，
生产密钥和数据库配置不进入 Git。

文件名保留 `github-actions-211.md` 仅为兼容既有链接；GitHub 生产部署目标已经
迁移到 `154.9.235.80`。Gitee 发布路径不属于本方案。

## 发布范围

- `camera-rental-server`：后端 JAR。
- `camera-rental-admin`：管理后台。
- `camera-rental-schedule-center`：设备排期中心。
- `camera-rental-staff`：员工端 H5，挂在 `/staff/` 下。`VITE_*` 构建参数写在
  `server-build-deploy.sh` 的 staff 段（`env/.env*` 不进 Git）；构建后
  `validate_staff_artifact` 逐个检查 `index.html` 引用的文件都在 `/staff/` 下且
  存在，少一个发布就停止。
- `camera-rental-web`：Nuxt PC Web。

`camera-rental-uniapp` 当前没有可靠的 H5/小程序构建脚本纳入流水线；微信小程序
和 App 发布还需要单独接入平台上传、审核和证书流程。

服务器会对比当前生产 SHA 与目标 SHA，只重建源代码发生变化的组件。依赖清单
未变化时复用现有 `node_modules`，Maven 复用 `/root/.m2/repository`。未变化
组件直接复制当前生产产物，不重新构建。

## 国内 GitHub 加速

Actions 会把经过 Git 校验的 source bundle 直接上传到生产服务器。服务器构建
不依赖访问 GitHub、GitHub 代理或 Gitee。

## GitHub Secrets

在 GitHub 仓库 `Settings -> Secrets and variables -> Actions` 添加：

| Secret | 必填 | 说明 |
| --- | --- | --- |
| `DEPLOY_SSH_PRIVATE_KEY` | 是 | 可登录服务器的私钥 |
| `DEPLOY_HOST` | 否 | 默认 `154.9.235.80` |
| `DEPLOY_PORT` | 否 | 默认 `2222` |
| `DEPLOY_USER` | 否 | 默认 `root` |
| `DEPLOY_ROOT` | 否 | 默认 `/opt/camera-rental` |
| `DEPLOY_SSH_KNOWN_HOSTS` | 建议 | 服务器 known_hosts，未配置时 Actions 会 ssh-keyscan |

为 `154.9.235.80` 创建独立部署 key，不复用个人 SSH 私钥。私钥只写入 GitHub
Actions Secret，公钥加入服务器 `root` 用户：

```text
~/.ssh/camera_rental_actions_80
```

## 服务器一次性准备

以下命令只做示例，实际生产前先确认域名、数据库、Redis 和 TLS：

```bash
mkdir -p /opt/camera-rental/shared /opt/camera-rental/releases
cp ops/github-deploy/backend.env.example /opt/camera-rental/shared/backend.env
cp ops/github-deploy/web.env.example /opt/camera-rental/shared/web.env
```

将真实后端配置写入：

```text
/opt/camera-rental/shared/application-prod.yaml
```

该文件应包含生产 MySQL、Redis、租户、文件存储、闲管家、OCR/NewAPI 等配置。
不要提交到 Git。

当前 80 主机上的 PC Web 使用 `127.0.0.1:3102`，避免与已有 Nginx
`127.0.0.1:3001` 监听冲突。微信能力未配置真实凭据时，`backend.env` 中保留
`disabled` 占位值以满足 WxJava 启动校验；配置真实凭据后，部署脚本不会覆盖。

安装 systemd 服务：

```bash
cp ops/github-deploy/camera-rental-server.service.example /etc/systemd/system/camera-rental-server.service
cp ops/github-deploy/camera-rental-web.service.example /etc/systemd/system/camera-rental-web.service
systemctl daemon-reload
systemctl enable camera-rental-server.service camera-rental-web.service
```

安装 Nginx 示例：

```bash
cp ops/github-deploy/nginx.camera-rental.conf.example /etc/nginx/conf.d/camera-rental.conf
nginx -t && systemctl reload nginx
```

每次发布先跑 `prepare-production-80.sh`，它对服务器 Nginx 配置只做一处改动：把 PC Web
上游 `127.0.0.1:3001` 改成 `127.0.0.1:3102`（`WEB_PORT`），`nginx -t` 不过就还原。示例里别的
改动不会带到服务器；示例改过以后，要在服务器上手工照新的示例更新一次。

RustFS 也必须在服务器上单独预安装，流水线只检查其健康状态，不负责安装 Docker、
拉取镜像或生成凭据：

```bash
cd /opt/camera-rental/source
bash ops/rustfs/provision.sh /opt/camera-rental/rustfs /opt/camera-rental
```

## 发布方式

- 手动：GitHub Actions 页面运行 `Deploy camera rental to production-80`。
- 自动：向 GitHub `main` 推送后端、管理后台、排期中心、员工端、PC Web 或
  部署脚本变更时，自动运行 `Deploy camera rental to production-80`。
- `ops/rustfs/**` 变更不会触发应用发布；RustFS 由服务器运维独立安装和升级。
- Actions 会根据服务器现有源码 HEAD 生成并上传经过 Git 校验的增量 bundle；
  生产机构建不依赖访问 GitHub、GitHub 代理或 Gitee。
- 纯文档、SpecNav 状态等非发布文件变化不会重启生产服务。
- 启用 GitHub 自动发布后，应在 Gitee 页面关闭自动触发，避免两套流水线并发
  操作同一生产环境。

旧版 Actions 在 GitHub Runner 构建后上传完整发布包。历史运行中，约 166 MB
产物从 GitHub 美国 Runner 上传到 211 曾耗时约 10 分钟，最慢超过 1 小时 46
分钟，而服务器解包、切换和重启约 3 秒。当前方案不再上传完整构建产物。

## 生产注意事项

- `ops/github-deploy/migrations.txt` 中登记的数据库迁移会在版本激活前自动执行；
  迁移失败或历史迁移校验和变化时发布会停止，线上仍保留上一版本。
- 后端和 PC Web 重启后必须通过 systemd 与 HTTP 稳定性检查，失败时 Actions
  直接失败，不再把反复重启的服务误报为部署成功。
- 闲管家写操作、AppSecret、NewAPI Key、数据库密码必须只放在 GitHub Secrets 或服务器配置。
- 首次部署前先在服务器上确认 Java 21、Node、Nginx、MySQL、Redis 和端口策略。
- 如果需要 HTTPS，建议先配置域名和证书，再把 Nginx 示例改成 443。
