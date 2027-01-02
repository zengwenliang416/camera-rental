# API 约定

## 路径分层

```text
/admin-api/rental/**
```

管理后台、独立排期中心和员工端接口。

```text
/app-api/rental/**
```

PC 客户官网和 uni-app 客户端接口。

## 实现约束

- Controller、Service、DAL 分层，Controller 不直接访问 Mapper。
- 使用 Request VO、Response VO 和转换层，不能直接暴露数据库实体。
- 使用项目统一返回结构、分页对象、参数校验和权限注解。
- 管理接口权限不能只依赖前端菜单。
- 业务日期和金额按照 `docs/domain/` 规则处理。
- 破坏性变更必须先记录迁移范围、兼容窗口和回滚限制。
- 新增或修改 API 时同步检查管理后台、排期中心、客户 Web、uni-app 和员工端的受影响调用方。
- 对照方法/路径、权限/租户、字段类型、金额单位、日期区间、状态/错误码、分页和幂等语义；前端 DTO 不得只按字段名猜测。
- 认证、权限、文件等公共能力继续使用各自已有模块 API，不复制到租赁 Controller。

## 统一错误场景

涉及租赁业务的接口至少要能区分：

```text
参数校验失败
未登录 / 无权限
库存或设备不可用
排期冲突
订单状态不允许当前操作
支付状态异常
第三方授权失效
第三方限流或暂时不可用
需要人工复核
```

具体错误码必须复用项目现有错误码管理方式，不在前端硬编码后端内部异常信息。

访问日志 `infra_api_access_log` 的 `result_code`、`result_msg` 记的是返回给前端的错误码和提示。没进 Controller 就被拦下的
请求也一样：没登录、登录过期记 401，没有权限、用户类型不对、跨租户访问记 403。例外是没传租户编号、租户停用或过期、
演示模式拒绝写操作，这几种在过滤器里直接返回，仍记 0。

返回 500 时，错误日志 `infra_api_error_log` 每次写一行。同一处代码反复抛同一种异常时，JVM 会省掉堆栈；这时堆栈、类名、
文件名、方法名几列写“没有堆栈”，行号写 -1，其余各列照常。


## 员工订单日期与每日作业查询

- `GET /admin-api/rental/order/staff-page` 和 `staff-channel-page` 可选参数
  `orderDateStart`、`orderDateEnd`，格式 `YYYY-MM-DD`；同时不传表示全部日期。
  传入时必须成对、起止有序且在 2000–2100 年内。用户日期闭区间在查询中转换为
  上海业务时间的 `[开始日00:00, 结束日次日00:00)`。渠道 `order_time` / `source_created_at`
  优先；缺失时使用现有 UTC 审计 `create_time` 转上海时间，内部补建时间不覆盖已知渠道下单时间。
- `GET /admin-api/rental/staff/tasks` 的 `queue` 支持 SHIP_TODAY（今日）、SHIP_OVERDUE（逾期未发）、
  SHIP_ALL（全部到期未发）、RETURN（今日回仓计划）、OVERDUE（超期未回）、INSPECT、REPAIR。
  旧版 SHIP 保留全部到期的内部订单，不返回缺少 orderId 的渠道记录，兼容尚未升级的 APK。
  日期由服务端按 `Asia/Shanghai` 生成，分页与计数共享条件。
  发货队列纳入有发货日期的未转换渠道记录，返回 `channelOrderId`，此时 `orderId` 和
  `requiredQuantity` 可为空，客户端不能把渠道 ID 传入内部订单接口或将计价数量作为设备台数。
- 新增的型号、商品、准备状态/原因与设备台数均来自服务端；查询不会补建订单、修改日期、分配设备或发货。

## 员工线下交付与带货清单

- `GET /admin-api/rental/staff/offline/device?deviceId=` 返回该设备的唯一动作、阻断原因、
  订单号与占用时间段、预计归还日期上下限，以及未入库交付记录（客户手机号脱敏）。
- `POST /admin-api/rental/staff/offline/checkout`、`/checkin`、`/restore`（线下转维修的设备恢复可租）
  使用 8–64 位 `requestKey` 幂等，返回 `outcome`：APPLIED / REPLAYED / DONE_BY_OTHER。
  客户电话只在服务层校验，错误提示不回显号码；`/admin-api/rental/staff/*` 的请求体不进
  访问日志和错误日志（`infra_api_access_log`、`infra_api_error_log`），包括 token 过期、未登录、
  无权限被拦下的请求和 500；接口不记录响应体；带货清单接口不返回电话。
- `/admin-api/rental/staff/carry-trips/**` 管理当前员工进行中的带货清单；列表按
  `date`（出发日期，上海业务日）和可选 `ownerUserId` 查询。读接口需 `rental:device:query`，
  写接口需 `rental:device:assign`，全部关闭请求与响应体访问日志。
- `POST /admin-api/rental/staff/carry-trips/{tripId}/concert`（`concertDate`、`concertName`）设置或清除这一趟的
  演唱会：两个都有值是设置，两个都空是清除，只有一个就拒绝；只有清单主人能改，进行中和已结束都可以。
  清单的返回里多了 `concertDate`、`concertName`，原有接口入参不变。
- `GET /admin-api/rental/staff/carry-concerts?date=&pageNo=&pageSize=` 按场次分页列出演唱会（`date` 选填，不填就从近到远
  列全部），每场有机器台数、支架件数、带货人数；`GET /admin-api/rental/staff/carry-concerts/detail?date=&name=`
  再加按机型分的台数、每个员工的台数和全部设备（编号、机型、是谁带的），设备不分页。
