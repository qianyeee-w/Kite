# 字体来源与许可证

字体全部使用 SIL Open Font License 1.1，许可证随 APK 放在 `assets/font-licenses`。字体作为本地资源使用，不发起字体下载请求。两个字体的许可证都没有保留字体名（Reserved Font Name），所以从可变字体切出来的固定字重可以沿用原名。

界面规格见 `docs/design/kite-concept/README.md` 第 5 节。

- **界面和正文**：Atkinson Hyperlegible Next。只有拉丁字母、数字和常用符号，**中文用系统字体回退**，不再打包中文字体。
- **命令、路径、代码**：Atkinson Hyperlegible Mono。

## 怎么来的

原文件是 Google Fonts 分发的可变字体（`wght` 轴 200–800），从 `google/fonts` 仓库的 `main` 分支取：

| 原文件 | 大小 | SHA-256 | 上游提交 |
|---|---:|---|---|
| [`ofl/atkinsonhyperlegiblenext/AtkinsonHyperlegibleNext[wght].ttf`](https://raw.githubusercontent.com/google/fonts/main/ofl/atkinsonhyperlegiblenext/AtkinsonHyperlegibleNext%5Bwght%5D.ttf) | 114552 | `5a455d1cfa099b601ab70751bb9673e8fe1854dc4500c80e1a220d0d75e31745` | googlefonts/atkinson-hyperlegible-next `7925f50` |
| [`ofl/atkinsonhyperlegiblemono/AtkinsonHyperlegibleMono[wght].ttf`](https://raw.githubusercontent.com/google/fonts/main/ofl/atkinsonhyperlegiblemono/AtkinsonHyperlegibleMono%5Bwght%5D.ttf) | 53960 | `5ce8b1698d1ded7dff2178c1a3ad159470085a58ea239e8b2cb88f4fb4a6f646` | googlefonts/atkinson-hyperlegible-next-mono `154d503` |

App 里用的是用 fontTools 4.69.1 切出来的固定字重，没有裁剪字形：

```bash
python3 -m fontTools.varLib.instancer 'AtkinsonHyperlegibleNext[wght].ttf' wght=600 --update-name-table --static -o atkinson_next_semibold.ttf
```

**为什么不直接用可变字体**：中文字形来自系统字体，系统按 Typeface 自己记录的字重挑中文字体的字重。Compose 给可变字体设 `wght` 时不改这个记录（仍是默认实例的 400），中文标题就会比英文细一档。固定字重的文件在 `OS/2` 表里写着真实字重，中文跟着变粗。

| 文件 | 字重 | 大小 | SHA-256 |
|---|---:|---:|---|
| atkinson_next_regular.ttf | 400 | 48216 | `ea0db38fa973cf0bbde3dd5b2351a3f8500faa7b275e37d3314ab616efc55d09` |
| atkinson_next_medium.ttf | 500 | 48192 | `340690067e70c06191463b0e106819695fab4b20f73bea04bce003d676bb51c3` |
| atkinson_next_semibold.ttf | 600 | 48120 | `9177bf94cbe7e5e4baca60fa267ea30f507a035a83882b94ab92453accc89def` |
| atkinson_next_bold.ttf | 700 | 48104 | `c3f0e0906d425e1021c2f49ac8b09097e15b561905d6f3fdd939e6d5353b4502` |
| atkinson_mono_regular.ttf | 400 | 34516 | `1fd6d85fc2da1ee5cb8b6d47619c136e424069c85c55da6223c30bf4f65444d1` |
| atkinson_mono_semibold.ttf | 600 | 34564 | `0c85b7f5b1f74e248943ffff0c02b172fe8240e22d51d9d59756bdb7f6d8a6ab` |

以前用的 IBM Plex Sans SC（三个字重约 25 MB）和 JetBrains Mono 已经去掉。
