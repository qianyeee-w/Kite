# 通知里直接审批：落地方案

状态：用户已确认（2026-12-07），通知里也放「以后都允许」。**已实现，2026-12-07 用户真机验收通过**，进度见第 6 节。

依据：
- 画板 `Notify`（[`design/kite-concept/`](../design/kite-concept/README.md) 第 16 条）。
- [`roadmap.md`](../roadmap.md) 第 3 节「通知操作按钮：锁屏限制是硬性要求」（2026-11-10 用户的决定）。
- [`security.md`](../security.md)「App 端的通知」。

`spec-v1.md` 把它列在「第二版」。2026-12-07 用户选定接着做它，先写 ADR 0018 记下范围变化和锁屏的做法，再动代码。

## 1. 范围

**做**：
- 审批通知加「拒绝」「允许」两个按钮。审批的 `choices` 里有 `allow-always` 时（host 接的 Claude Code），再加「以后都允许」，三个按钮是安卓通知的上限。它会改 agent 在电脑上的允许规则，所以解锁后先弹出和会话里一样的「以后都允许？」确认框，确认了才提交，取消就什么都不发（用户 2026-12-07 决定通知里也放它）。
- 提问通知加「解锁后回答」：打开这个提问，和点通知本身一样。提问要选、要写，不在通知里回答。
- 通知的措辞按画板改：
  - 标题用 agent 当主语：「Claude Code 想运行命令」「DSH 需要你决定」。
  - 电脑名放在小字（`subText`）里，不再拼进标题。
  - 正文写命令或问题，下面一行是命令的说明。
  - 命中危险写法规则（K3 的 `DangerRules`）时，正文最后加上那句后果说明。通知里画不了划线，只写说明。

**不做**：
- 不在通知里回答提问。
- 不排队：连不上电脑时不把审批存起来、等联网后自动提交。
- 云推送。
- 一轮结束的通知只是静默提醒，没有按钮，不改。

不改协议：提交用现有的 `POST /v1/attention/{id}/answer`。电脑那边，事项已经处理过时返回 `409 ATTENTION_RESOLVED`；设备被撤销时返回 `401`。这两条保证本来就有。

## 2. 锁屏和入口

roadmap 写的硬性要求：
- 锁屏时不能提交，也不能只靠隐藏按钮来做到这一点。
- 取消解锁时不提交。
- 解锁后再核对一次事项还在不在。
- 伪造的入口无效。

### 入口

两个按钮的 PendingIntent 打开一个新的 `NotificationActionActivity`：
- 不对外开放（`exported="false"`）。
- 透明，不进最近任务。只有「以后都允许」的确认框会显示出来，其余情况马上结束。
- 显式 Intent，不可修改（`FLAG_IMMUTABLE`）。

Intent 里只有一个随机令牌，令牌对应「哪台电脑、哪个事项、允许还是拒绝」，只记在进程内存里。这是 `NotificationTargets` 的做法，不同的是令牌**只能用一次**：
- 第二次点、或者伪造的令牌，都不提交。
- 进程重启后令牌失效。这时不提交，打开 Kite 的首页。

### 解锁，两道

1. **安卓 12 及以上**：按钮设 `setAuthenticationRequired(true)`，系统要求先解锁才把点击交给 App。
2. **入口自己再查一遍，所有版本都查**：
   - `NotificationActionActivity` 开头查 `KeyguardManager.isDeviceLocked`。
   - 还锁着就调 `requestDismissKeyguard` 请用户解锁；这个 Activity 设了 `showWhenLocked`，所以安卓 8–11 也能在锁屏上弹出解锁。
   - 只有收到 `onDismissSucceeded` 才往下走；取消或出错就直接结束，不发请求。
   - 安卓 8–11 没有第一道，靠的就是这一道。

这部分逻辑抽成纯逻辑的 `NotificationActionGate`：「锁着吗」「请求解锁」都是传进去的函数，方便写反向测试。

**锁屏上的公开版本不带按钮**：
- 锁屏设置成「隐藏敏感内容」时，锁屏上只显示「需要你处理」。
- 不带按钮，免得用户没看到命令就批准：一解锁就会直接提交。
- 锁屏设置成显示全部内容时，看得到命令，按钮也在，点了仍然要先解锁。

### 解锁后核对再提交

「以后都允许」先确认，确认之后才走下面这一步。核对放在确认之后，所以确认框停着的时候事项被处理掉，也不会提交。

由 `NotificationActionSubmitter` 处理，放在 App 的作用域里跑，不跟着 Activity 结束：

| 情况 | 做法 | 通知变成 |
|---|---|---|
| 这台电脑不在线（断开、重连中、token 被撤销） | 不提交 | 「连不上 书房台式机，没有提交」。点它进事项页 |
| 在线，但实时状态里已经没有这个事项 | 不提交 | 撤回通知，提示「已经在别处处理了」 |
| 提交时 `200` | — | 撤回（`attention.resolved` 也会撤回） |
| `409 ATTENTION_RESOLVED` 或 `404` | — | 撤回，提示「已经在别处处理了，这次没有提交」 |
| 请求发出去后网络断了（可能已经送到） | **不重试** | 「没收到电脑的回应，打开 Kite 看看」。之后收到 `attention.resolved` 就撤回 |
| 其他错误 | 不重试 | 「没有提交：<原因>」。点它进事项页 |

- 提交时通知先换成「正在提交……」，并去掉按钮。
- 「提示」用 Toast：按钮打开的 Activity 会收起通知栏，Toast 是唯一能马上看到的反馈。
- 提交成功不另外提示，通知消失就是结果。

## 3. 改哪些文件

| 文件 | 改动 |
|---|---|
| `docs/decisions/0018-notification-actions.md` | 新 ADR：范围从第二版提前；两道解锁；令牌一次有效；「以后都允许」先确认；不排队；公开版本不带按钮 |
| `docs/spec-v1.md`、`docs/roadmap.md`、`docs/security.md`、`docs/design/kite-concept/README.md` 第 8 节 | 同步范围和做法；`security.md`「App 端的通知」加一条 |
| `android/.../service/Notifier.kt` | 新的措辞；审批加「拒绝」「允许」（有 `allow-always` 时加「以后都允许」）、提问加「解锁后回答」；公开版本不带按钮；「正在提交」「没有提交」几种样子 |
| `android/.../service/NotificationActions.kt`（新） | 一次有效的令牌表、`NotificationActionGate`、`NotificationActionSubmitter` |
| `android/.../NotificationActionActivity.kt`（新）、`AndroidManifest.xml`、`res/values/themes.xml` | 透明、不对外开放、`showWhenLocked` 的 Activity；「以后都允许」的确认框用会话里的 `DesignDialog` 和同样的文字 |
| `android/.../service/LinkService.kt` 或 `KiteApp.kt` | 把提交器接到连接和通知上 |
| `res/values/strings.xml` | 新文字 |

## 4. 测试

单元测试（JVM），包括 roadmap 要求的反向用例：
- 【反向】锁着、用户取消解锁：不发请求。
- 【反向】锁着、解锁出错：不发请求。
- 锁着、解锁成功：提交一次。没锁：直接提交。
- 【反向】同一个令牌第二次：不发请求；不认识的令牌：不发请求，打开首页。
- 【反向】解锁期间事项在电脑上被处理掉（状态里没有了）：不发请求。
- 【反向】电脑不在线：不发请求，也不在之后自动提交（重新上线后也没有请求）。
- 【反向】`409`：不重试，提示在别处处理了。网络断在发出之后：不重试。
- 【反向】「以后都允许」取消确认：不发请求；确认后才提交，提交的是 `allow-always`；审批的 `choices` 里没有它时通知里没有这个按钮。
- 【反向】`NotificationActionActivity` 不对外开放：读 `AndroidManifest.xml` 检查，同 `CleartextPolicyTest`。
- 通知的措辞：标题、`subText`、危险写法的说明；公开版本里没有命令、没有按钮。

再加三项检查：`test`、`lint ktlintCheck`、`assembleDebug`。设备测试只编译。这里没有真机，也没有模拟器。

## 5. 真机验收（用户）

roadmap 要求真机验收，覆盖最低支持版本的处理路径。小米手机上：

1. 锁屏状态下点「允许」：先要求解锁；取消解锁，电脑上的审批还在等。
2. 解锁后点「允许」：命令执行，通知消失。点「拒绝」：被拒绝。
3. 锁屏点「允许」，解锁界面停着时在电脑上先处理掉这个审批，再解锁：提示已经在别处处理了，不会提交第二次。
4. 电脑断网时点「允许」：写「连不上 …，没有提交」；电脑恢复后也不会自己提交。
5. 锁屏设置成「隐藏敏感内容」：锁屏上只有「需要你处理」，没有按钮。
6. 接 host 的 Claude Code 发起审批时点「以后都允许」：先弹确认框，取消就什么都不发；确认后提交，之后同类命令不再问。
7. 如果有安卓 8–11 的手机：重复第 1 步（这条路径靠 App 自己请求解锁）。

## 6. 进度

- **实现（2026-12-07，完成，用户真机验收通过）**
  - 纯逻辑在 `service/NotificationActions.kt`：
    - `ActionTokens`：一次有效的令牌；一个事项的几个按钮一起作废；通知重发或撤回时旧按钮作废。
    - `NotificationActionGate`：没锁着才往下走；锁着就请求解锁，回调说成功还要再查一次确实不锁了；回调重复只算一次。
    - `NotificationActionSubmitter`：在线、事项还在、决定是这个审批给的选项之一，才提交；错误归成五种结果，见第 2 节的表。
    - 通知上的按钮（`notificationDecisions`）、标题的主语和工作目录（`attentionPlace`）、正文（`approvalNotice`）。
  - `NotificationActionRunner`：先把通知换成「正在提交……」，在 App 的作用域里提交，结果写回通知，没生效时再用 Toast 说一句。取消了解锁或确认时，通知原样重发、换上新按钮。
  - `NotificationActionActivity`：根包，不对外开放、透明。`configChanges` 让确认框停着时转屏不重建。被关掉而没有提交时（按了 Home、取消）把按钮还给通知。
  - `Notifier`：
    - 改成进程里一份（`AppContainer.notifier`），前台服务和按钮共用。
    - 标题「Claude Code 想运行命令」，电脑名放在 `subText`。
    - 正文是命令、说明、「在 ~/code/kite」和「⚠ --force 会覆盖远端已有的提交」这样的后果说明。
    - 公开版本不带按钮。
    - `setOnlyAlertOnce`：换样子时不再响。
    - 提交结果回来时，通知已经撤回了就不再发出来。
  - 危险写法的说明从 `AttentionCard` 抽出 `dangerTemplate`、`shortDangerToken`，会话里和通知里用同一套文字。
  - 和方案的出入：没有。一轮结束的通知没改（标题仍是「运行结束 · 电脑名」）。
  - 测试：
    - `NotificationActionsTest`，17 项：令牌一次有效、伪造和过期的令牌、通知重发作废旧按钮、令牌表有上限；解锁的四种情况；在线提交一次、解锁期间被处理、不在线不提交也不存起来、409 和 404、网络断在发出之后不重试、「以后都允许」只在给了这一项时提交；按钮、agent 和目录、正文。
    - `ExportedComponentsTest`，2 项：只有 MainActivity 对外开放；按钮入口和前台服务不对外开放、没有 intent-filter；每个组件都明写 exported。
  - `test`（523 个）、`lint ktlintCheck`、`assembleDebug` 通过，设备测试编译通过。这里没有真机和模拟器，按钮、解锁和确认框都要按第 5 节在真机上看。
