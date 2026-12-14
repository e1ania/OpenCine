# 简体中文资源（tools/i18n）

三个共享 UI 模块各自拥有 `strings.xml`，所以汉化是**三个** `values-zh-rCN` 目录，不是一个：

| 模块 | 条目 | 资源 |
|---|---|---|
| `Android/monitor-ui` | 211 | `monitor-ui/src/main/res/values-zh-rCN/strings.xml` |
| `Android/camera-controls` | 198 | `camera-controls/src/main/res/values-zh-rCN/strings.xml` |
| `Android/appkit` | 122 | `appkit/src/main/res/values-zh-rCN/strings.xml` |

`values-zh-rCN` 与英文 `values` 的 key 一一对应，系统语言是简体中文时自动生效；App 自带的语言选择器
（`AppLanguageCatalog` 里已有 `zh-Hans`）只要宿主传 `localeConfigTags` 就能列出中文。

## 为什么译文放在 Python 表里

`*.tsv` 的 `en` 列是 `strings.xml` 的原文，`check` 会逐字节比对，用来发现"英文改了、译文没跟上"。
手改 TSV 容易把 `you\'ll` 里的转义撇号敲成 `you'll`，于是整行被误判成 STALE。
所以译文写在 `zh_*.py` 的字典里，由 `fill_zh.py` 只填 `zh` 列。

## 用法

```sh
# 英文新增或改动后：重新抽取（会清空 zh 列）
python3 tools/i18n/i18n_zh.py extract --repo . --out tools/i18n

# 补上 zh_*.py 里对应的键，再把译文填回 TSV
python3 tools/i18n/fill_zh.py --out tools/i18n --strict

# 生成 values-zh-rCN
python3 tools/i18n/i18n_zh.py apply --repo . --out tools/i18n

# 校验：占位符一个不少、英文没漂
python3 tools/i18n/i18n_zh.py check --repo . --out tools/i18n
```

`apply` 遇到占位符不一致会直接失败：漏掉一个 `%1$s` 会让 `getString` 在运行时抛
`IllegalFormatException`，这是汉化最常见的崩溃来源，所以不用人工检查。
