# 测试向量

两端（`packages/core` 和 `android/`）共用的固定数据，任何一边的算法变了，都会有一边的测试失败。

| 文件 | 内容 | 两边的测试 |
|---|---|---|
| `fingerprint-pattern.json` | 指纹图案（protocol.md 2.3「指纹图案」）：每组一个指纹和 5 行结果，每行 5 个十六进制数字，每个数字是镜像之后的 `形状 × 4 + 颜色` | core 的 `test/unit/pattern.test.js`；App 的 `FingerprintPatternTest`（这个目录是 App 单元测试的资源目录，见 `android/app/build.gradle.kts`） |

要加一组向量时，用 core 的 `fingerprintPattern`（`packages/core/src/pairing/pattern.js`）算出结果，追加到文件里，再跑两边的测试。
