# 0019 host 和 App、插件共用版本号，一起发布

- 状态：已接受
- 日期：2026-12-07
- 补充：[0012](0012-v1-release.md) 的「版本号」「发布渠道」两项；[0017](0017-standalone-host-multi-agent.md) 的 host

## 背景

ADR 0012 定的是 App 和 DSH 插件共用一个版本号，推送标签后一起发布。之后加了独立程序 host（ADR 0017）：
- host 也有版本号（`host/package.json`，现在是 0.1.0），也打成安装包 `kite-host-<版本>.tgz`；
- 但发布工作流只打包 App 和插件，host 只能自己在仓库里打包安装。

准备发 v0.2.0 时，要决定 host 怎么发布。

## 决策

- host 和 App、插件共用一个版本号。
- `node plugin/scripts/release.mjs bump` 一起改这几处：
  - `android/gradle.properties`
  - `plugin/package.json`
  - `host/package.json`
  - 根目录 `package-lock.json` 里插件和 host 的版本
- `check-version` 检查这几处和标签一致。
- 发布工作流多打一个 `kite-host-X.Y.Z.tgz`，连同校验和一起放进同一个 GitHub Release。
- `packages/core` 不发布，版本号不变（`0.0.0`），它打包在插件和 host 的安装包里。

## 理由

- 和 0012 的理由一样：只有一个使用者，分开发布没有好处。
- 三端之间的兼容性由 `protocol.md` 的协议版本和可选字段保证，不依赖版本号。
- 同一个版本号也便于判断：手机配对页、电脑配对页上看到的版本，都对应同一个 Release。

## 代价／后果

- 只改了 host 时，也要发一个新版本，App 和插件的版本号跟着变，内容不变。
- host 的安装包装的时候要联网下载 Claude Code 的 ACP 适配器（0017），所以 Release 里的 host 安装包不能离线装。
