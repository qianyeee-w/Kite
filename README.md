# Kite

用 Android 手机安全地操控电脑上的 [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness)（DSH）、Claude Code 和 Antigravity。

- **能做什么**：在手机上查看会话进度、发消息、处理审批和提问；Agent 需要你时，手机收到通知，审批可以直接在通知里点。
- **不依赖第三方**：不需要账号，数据只在手机和电脑之间传输。手机和电脑在同一个 Wi-Fi 下就能用；要在外面使用，可以部署自己的中继（只转发加密后的数据），也可以用 Tailscale、VPN 等。
- **安全**：全程 TLS 加密；扫码配对，手机只认你电脑的证书指纹；每部手机都可以单独撤销。

## 快速开始

需要：电脑上的 DeepSeek Harness `0.2.2-rc.1` 或更新的 0.2.x（官方 Desktop 或 `dsh web`），Windows 或 Linux；Android 8.0 以上的手机。只用 Claude Code、Antigravity 的话不需要 DSH，见下面的「Claude Code 和 Antigravity」。

1. 从 [Releases](https://github.com/qianyeee-w/Kite/releases) 下载 `kite-plugin-<版本>.tgz` 和 `kite-<版本>.apk`，可以用同名的 `.sha256` 文件核对。
2. **安装插件**：在 DSH 的「插件 → 添加插件」里填安装包的完整路径。装好后不要删除或移动这个文件。
3. **安装 App**：把 APK 装到手机上。
4. **配对**：插件第一次启动时会自动用浏览器打开本机配对页（`http://127.0.0.1:3191/`，只能在这台电脑上打开）。在 App 里扫页面上的二维码；扫不了时手动输入地址，并核对页面上显示的证书指纹。
5. 手机和电脑在同一个 Wi-Fi 下即可使用。插件在局域网端口 `3190` 上提供服务；Windows 防火墙询问时，建议只对「专用网络」放行。

**Claude Code 和 Antigravity**（可选）：装 Node.js 20 以上，确认 `claude`、`agy` 已经登录，然后 `npm install -g <kite-host-版本.tgz 的完整路径>`，运行 `kite-host`，在打开的配对页（`http://127.0.0.1:3193/`）上扫码配对。开机自启用 `kite-host service install`。详见 [host 的说明](host/README.md)。和 DSH 插件装在同一台电脑上时，手机上合成一台显示。

**在外面使用**（可选）：在自己的服务器上部署中继（[部署说明](relay/README.md)），再在电脑的本机配对页上填中继的地址、指纹和登记 token。手机在局域网里连上过一次以后，离开局域网会自动经中继连接。

升级：App 直接覆盖安装，插件在 DSH 里用新安装包重新安装，host 用 `npm install -g` 覆盖安装，配对都会保留。从 `v0.1.0`（DSHRemote）升级要卸载重装、重新配对，见 [更新记录](CHANGELOG.md)。维护者的发版步骤见 [发版手册](docs/release.md)。

## 组成

| 目录 | 内容 |
|---|---|
| `packages/core/` | 电脑端的公共部分：TLS、配对、对手机提供的接口、配对页（和具体 agent 无关） |
| `plugin/` | 电脑端插件，装在官方 DSH Desktop 或 `dsh web` 上 |
| `host/` | 独立常驻程序，通过 ACP 接 Claude Code、Antigravity |
| `relay/` | 自己部署的中继（Go，Docker），只转发加密后的数据 |
| `android/` | Android App（Android 8.0 及以上） |
| `docs/` | 功能范围、接口约定、安全模型、架构决策 |

## 文档

- [第一版功能范围](docs/spec-v1.md)
- [App ↔ 电脑端 接口约定](docs/protocol.md)
- [中继 ↔ 电脑端 接口约定](docs/relay-protocol.md)
- [安全模型](docs/security.md)
- [架构决策](docs/decisions/README.md)
- [后续优化方向](docs/roadmap.md)
- [更新记录](CHANGELOG.md)
- [发版手册](docs/release.md)
- [开发指南（给人和 agent）](AGENTS.md)

## 适配版本

DeepSeek Harness `0.2.2-rc.1`。

本项目是社区作品，与 DeepSeek 官方无关。
