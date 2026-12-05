# 创建／导入项目

- 状态：已实现。Windows 和 Linux 的自动化检查、Android 自动化测试都已通过；Windows Desktop 上的手动流程并入 M3 T7 的走查。
- Linux 验证（2026-11-11）：
  - 在 Linux 开发服务器的 dev-server（真实的 `dsh web` 加本插件）上跑 `devServerTest`，20 项通过。其中 `createsAndImportsProjectThenStartsSessionInThatWorkspace` 在临时目录中创建、导入项目，再开始会话，测试结束后删除临时目录。
  - 小米 Android 17 的 `connectedDebugAndroidTest` 60 项通过。
  - 插件 CI（Linux 和 Windows）通过。
- 范围：目录选择、新建单个项目目录、登记已有目录、在选定工作区开始会话；优先于 M3 剩余任务、完整文件管理与终端。
- 决策：ADR 0013；接口以 protocol.md「创建／导入项目」为准。

## 实现

- `plugin/src/directories.js`：Node 标准库目录操作，支持 Windows／Linux 本机绝对路径，校验名称、解析链接、限制列表数量与扫描量；不执行 shell，不读写文件内容。
- `plugin/src/dsh/facade.js`：目录异常转换、通过公开 `workspace/create` 登记工作区，精简响应。
- `plugin/src/server/routes.js`：三个必须认证的白名单操作。
- Android `data/api/`：目录和登记的数据结构、接口与错误码。
- Android `ui/sessions/ProjectFlow.kt`、`ProjectPaths.kt`、`AddProjectScreen.kt`：首页「⋯」→「添加项目」页（2026-12-05 起，见下方「交互改版」）。进程存活时跨界面重建保留操作状态。

## 恢复规则

- 名称冲突时不覆盖，不自动导入。
- 创建成功、登记失败：保留目录，按钮只重试登记。
- 创建回执丢失或返回结果不可确认：停止重复创建，只读地重读父目录；出现同名目录时高亮，由用户确认后登记。
- 导入／登记按实际路径重试，由官方接口复用工作区。
- 切换页面或 App 进程退出后，仍可浏览目录并重新导入，不在后台自动补写操作。

## 验证

- 插件 `npm run check`：含名称／路径反向用例、链接、列表上限、请求认证、撤销、部分失败；已运行，后续修改后复验。
- 插件 `npm run contract`、`npm run e2e`：真实基线 DSH 中验证创建／导入、重复登记、会话归属、重启保留工作区和撤销。
- Android `test lint ktlintCheck assembleDebug`：含 ProjectFlow 的重复点击、登记重试、创建回执丢失、旧插件、证书和撤销状态。
- Android `devServerTest`：真实 HTTPS 插件接口创建目录、登记、重复登记及新建会话。
- `connectedDebugAndroidTest`：新目录选择界面及现有界面回归；手机已有不同签名的 `.debug` 包时，使用 `.projecttest` 隔离后缀，保留原应用和配对数据。
- 实际流程：Windows Desktop 与 Linux `dsh web`，在手机上分别创建和导入包含中文／空格的目录，确认 Desktop 可见，并从工作区开始会话。

## 当前执行结果（2026-11-11）

- Windows：`npm run check` 通过（238 项通过、2 项跳过），含新增目录操作与认证反向用例。
- Windows 真实 DSH `0.2.2-rc.1`：`npm run contract` 全部通过，包括创建目录、幂等登记、会话实际工作目录及不存在目录拒绝。
- Windows 真实 DSH + 插件 HTTPS：`npm run e2e` 全部通过，包括中文／空格／`#` 路径、名称冲突、重复导入、会话归属、重启保留和撤销后拒绝三项新操作。
- Android：`test lint ktlintCheck assembleDebug` 全部通过，JVM 实际运行 248 项测试，0 失败；`devServerTest` 的 20 项真实插件联调测试通过。
- Windows 测试兼容：JVM 单元测试改用同版本 DataStore 的 JVM 后端，修复 Android mockable 后端在 Windows 上不能覆盖文件的问题；APK 仍使用 Android 后端。明文 HTTP 探测测试等待并排空 TLS 客户端输入，避免 Windows 的连接重置吞掉响应；安全断言保持不变。
- 真机：小米 Android 17 的 `connectedDebugAndroidTest` 通过，60 项测试、0 失败，覆盖 TLS／Keystore 和新增界面。现有 `.debug` 来自另一台电脑、签名不同；通过 `.projecttest` 隔离包名运行，没有覆盖或卸载原 App。
- Linux：本机 WSL 启动报 `HCS_E_SERVICE_NOT_AVAILABLE`，未改动虚拟化设置；Linux 插件测试留给 GitHub Actions。Windows Desktop 图形界面与手机端创建／导入的完整手动流程尚未重新验收，当前真实后端验证使用 Windows `dsh web`。

## 与 Android 视觉改版的集成

首页工作区分组、项目选择和新建会话入口已与视觉改版合并；保留创建成功后显式点击「开始会话」以及失败恢复规则。整体验证结果见 [`android-visual-refresh.md`](android-visual-refresh.md)。

未实际执行的项目不视为通过。

## 交互改版（2026-12-05）

用户反馈原来的流程「非常不易用」：先要选创建还是导入；要导入的目录得先点进去再按「导入当前目录」，看不出加的是哪个；顶上一个路径框加四个小按钮；每次从主目录找起；成功后还停在「工作区已准备好」，要再点一次。看过可点的原型后确认改成一个「添加项目」页，规则见设计规格 7.15，样稿 `docs/design/ui-redesign/mockups/18-add-project.html`。

- 只改 App。三个接口和上面的恢复规则不变，不需要升级电脑端。protocol.md 里「成功后由用户点击『开始会话』」改为回到首页、在新任务里选上这个项目。
- `ProjectFlow` 去掉创建／导入两种模式，改为：从已有项目最常在的文件夹开始（读不出来时退回主目录）；记住走过的文件夹，系统返回手势一层层退回；新建文件夹的编辑区；主按钮的目标（当前文件夹、建好未登记的那个、回执丢失后重读时找到的同名目录）。
- 新文件夹名称在 App 里先按电脑端 `validateDirectoryName` 的规则检查（`ProjectPaths.kt` 的 `folderNameProblem`），再比对当前列表里的重名（Windows 不分大小写）。电脑端仍然会再检查一次。
- 面包屑、上一层、「常用」都由 App 按电脑返回的路径拼出来（Linux 和 Windows 盘符路径），拼出来的路径照常交给电脑检查。

验证（2026-12-05，云端开发机）：

- Android `test lint ktlintCheck assembleDebug compileDebugAndroidTestKotlin`：全部通过，JVM 单元测试 435 项、0 失败。`ProjectFlowTest` 19 项（重复点击、离开和返回时不重复写入，只重试登记，回执丢失不重发并高亮，名称不合规或重名不发送，失败的跳转不改变操作目标，旧插件、撤销、指纹错误整页拦住），`ProjectPathsTest` 8 项（面包屑、Windows 路径、名称规则的反向用例）。
- `AddProjectUiTest`（11 项）和 `HomeLayoutUiTest` 的两项改动在 `androidTest`，需要真机，**这次没有跑**。
- 真机上用 Windows 和 Linux 电脑各走一遍创建和添加，**还没做**。
