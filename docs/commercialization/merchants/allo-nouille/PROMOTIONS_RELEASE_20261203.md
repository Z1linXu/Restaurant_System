# Allô Nouilles 七项功能发布

2026-12-03 01:50:43 America/Toronto 在 Allô Production 完成切换。线上核对通过。此次授权目标是独立 Allô 主机 `43.166.242.250`、Compose 项目 `allo-nouilles`、Store 1 / Organization 1。

| 项目 | 值 |
| --- | --- |
| 发布 SHA（后端、Web、APK 资产） | `5aaaf981ef331aaa6ba6a4c29c393877f6a936dc` |
| 发布前 SHA | `64421d9fdfc5b26257edc0e83e1fade1cd6f38c5` |
| 开发分支 | `codex/allo-promotions-20261203` |
| 独立商户 PR | [#319](https://github.com/Z1linXu/Restaurant_System/pull/319) |
| 运行后端镜像 | `sha256:bcae3f7b884ebbcec4867de6ec6dd00e81c1018529c1fe3a8b40637a6096dfa2` |
| 运行 Web 镜像 | `sha256:9e200ae308415adc19f1baee5923e4a85dfef2d5772490c610940594997b6882` |
| 数据库 | Flyway V48，48 条成功；PostgreSQL 容器与数据挂载沿用 |
| 菜单 | revision 146，`fnv1a32:326a331c` |
| APK | 1.3.0 / code 7，Release，`com.allonouilles.pos` |
| APK SHA-256 | `25076adb32f9a5808fa78cf565d7fae9e3886e8f823eedeb7327052c4ed8afd1` |
| 签名证书 SHA-256 | `eefc3470dfeb1d118a69c2d0ba011c2f8a158e79bc23395caf0ea3ef8d35e106` |

[正式 POS](https://pos.allonouilles.com/) · [下载页](https://pos.allonouilles.com/download/) · [1.3.0 APK](https://pos.allonouilles.com/download/allo-nouilles-pos-v1.3.0.apk)

## 七项功能与隔离验收

| 功能 | 完成情况 |
| --- | --- |
| 单品 50% OFF | 两份鸡排饭加虾原价 $51.96，其中一份五折减少 $12.99。原价、份数、单品减免、折后金额均可查。移除、版本冲突及重复请求已验收。 |
| BOGO | B1 只收主菜 $16.99，牛肉加料两份 $15.98，税前 $32.97，厨房任务共做两份。 |
| 整单 $10 OFF | 复用 Discount。与单品五折叠加后，$51.96 − $12.99 − $10 = 税前 $28.97，税 $4.34，合计 $33.31。分别取消时金额恢复。 |
| Combo Solo | 固定 $17.99。前菜 1、主食 1、饮品 1。 |
| Combo Duo | 固定 $34.99。前菜 1、主食 2、饮品 1。隔离验收两份 C6 独立选择，含一份虾加料 $42.98。 |
| Combo Famille | 固定 $69.99。前菜 2、主食 4、甜品 1、饮品 4。隔离验收四份独立 C6、重复商品及全部饮品资格，含加料 $77.98。 |
| 五个 D2 独立商品 | D2-1 Coke、D2-2 Diet Coke、D2-3 Sprite、D2-4 Canada Dry、D2-5 Iced Tea。每款 $2.99，延续饮品分类、Station 1 和税费。旧 D2 停售，保留历史。旧 D2 的 Uber 映射数为 0。 |

后台「菜单管理 → 固定价格套餐」支持名称、固定价、分类与单品范围、各组数量、启用和排序。C6 继续由原商品配置校验四选二。已提交套餐以实际选菜入账，固定价格按整分分摊至子项，因此可用原调整流程单独作废或打折。后台操作受门店、角色及 revision 校验。已选商品各自保存配置和加料。

## 测试与运行验收

- 后端 Maven 1,455 项通过，117 项跳过。前端 TypeScript 构建及 527 项测试通过。Android Release 构建和 18 项原生单测通过。
- 精确制品在隔离数据库从 V45 升到 V48。MOCK 验证金额、C6、菜单管理、初单和追加订单、历史和原票重印、幂等、Analytics 商品销量与收入。报表按五个 D2 商品分别识别。
- 浏览器完成 C6 Duo 配置、草稿保存及重载、中英法切换、BOGO 组合订单。旧 APK Web 资产连接 V48，沿用会话、加载五款新饮品、保存/恢复草稿并提交普通订单。
- Agent 6 查出两处金额显示问题。服务端套餐草稿重编辑重复计入套餐价，以及 BOGO 的单独加料作废未在订单侧栏反映。修复并补回归后，源代码和发布/回滚脚本复审通过。
- 隔离 `PAD_DIRECT` 完成 claim、start、payload、异常回报。GRAB 和 HOT KITCHEN 的 GBK 票面同字节，传输哨兵收到零连接。现场实体出纸待验收。
- 正式 HTTPS、API 健康、门店权限、三款套餐、旧 D2 停售、五个饮品、30 天历史、销售汇总及两版 APK 公网字节核对通过。GRAB 指派 4、前台指派 5 启用。HOT KITCHEN 指派 6 停用，是发布前已存在的线上设置。291 笔历史订单仍可读。
- 正式验证只查询业务数据。Allô 为唯一发布目标，共享 Staging 和其他门店环境未发布。

### 前台 MOCK 小票节选（BOGO）

```text
TEST-1
SYNTHETIC Allo QA
1 x B1 Classic beef $16.99
BOGO 1 x free $0.00
thin noodles x2
Beef x2 $15.98
$32.97
Subtotal: $32.97
Discount: $0.00
Net Sales: $32.97
Tax (14.975%): $4.94
Total: $37.91
Submitted: 2026-12-03 01:44
```

### GRAB / HOT KITCHEN MOCK 小票节选（BOGO）

```text
TEST-1
B1 经典牛肉面 x2 (BOGO)
细面 x2
牛肉 x2
01:44
```

### Combo Duo 前台 MOCK 小票节选

```text
Pickup: SYN-PROMO-6cc3d4dc4be4
SYNTHETIC Allo QA
Order Type: Takeout
05 Combo Duo $34.99
1 x A2 Vegetable spring rolls (2 rolls)
1 x C6 Mixed grill · Choose two
chicken x1
Beef x1
shrimp x1 $7.99
1 x C6 Mixed grill · Choose two
pork x1
shrimp x1
1 x D2-4 Canada Dry
Subtotal: $42.98
Discount: $0.00
Net Sales: $42.98
Tax (14.975%): $6.44
Total: $49.42
Submitted: 2026-12-03 01:44
```

## Pad 更新

现有 APK 内嵌 Web 资源。新版 APK 提供点单 BOGO、套餐和单品五折操作。已验证 1.2.0 的普通点单兼容性和原 `PAD_DIRECT` 协议。五款饮品通过现有菜单缓存载入。覆盖安装沿用原签名和包名。在 Android API 35 模拟器对照安装前后应用 UID、首次安装时间、应用文件和 WebView Local Storage / IndexedDB 摘要，全部一致。

在店内 Pad 打开下载页，下载 1.3.0 后点击「更新」，再打开 Allô POS。上一版下载仍保留。已安装 1.3.0 的设备如需保留本机数据并回退旧界面，要另用相同签名及更高 versionCode 的兼容构建。普通旧版 APK 覆盖降级受 Android 版本限制。

## 备份和回滚

正式库备份位于 `/srv/allo-nouilles/backups/promotions-20261203/PRODUCTION_RECOVERY_ONLY_20261203T064549Z.dump`。SHA-256 为 `7505009b1b0c15d8f2513cae3e372c38ae3dfdc093e859092b98f3dac51456f3`。本机仅套接字恢复实例中，与源快照逐表比对了 90 张表。约束与索引均有效。

隔离验收已证明上一版后端在保留 V48 的库上启动和读取订单，Flyway、订单、打印任务和 Outbox 摘要一致。正式服上的回滚检查已执行，确认旧镜像和原配置快照均可用。回滚实际生效前应先处理客户端仍待提交的促销草稿。

```bash
ssh allo-nouilles sudo python3 /srv/allo-nouilles/releases/5aaaf981ef331aaa6ba6a4c29c393877f6a936dc/promote-promotions.py 5aaaf981ef331aaa6ba6a4c29c393877f6a936dc rollback-check
ssh allo-nouilles sudo python3 /srv/allo-nouilles/releases/5aaaf981ef331aaa6ba6a4c29c393877f6a936dc/promote-promotions.py 5aaaf981ef331aaa6ba6a4c29c393877f6a936dc rollback
```

非营业窗口停旧后端前后校验空闲状态。产生促销记录后仅允许 Web 回退，继续使用支持新数据的后端。回滚保留 V48、订单、作废及折扣记录、打印配置和原队列，不用旧备份覆盖营业数据。正式回滚运行由 Owner 决定。

## 现场验收

1. Pad 安装 1.3.0，打开店铺或保持已有登录，确认五款饮品和套餐入口。
2. 选一份 BOGO 并加收费 Add-on，核对两份制作和两份加料。
3. 任选套餐，选择两份不同配置的 C6，并核对订单和前台小票。
4. 按营业流程在订单里选一份做五折，再叠加整单 $10，核对价格。核对 GRAB 与当前启用的打印机出纸。
