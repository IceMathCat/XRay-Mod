# Advanced XRay: Search Edition

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
![Minecraft 1.20.1](https://img.shields.io/badge/minecraft-1.20.1-green.svg)
![Forge 47.x](https://img.shields.io/badge/forge-47.x-orange.svg)
[![Latest release](https://img.shields.io/github/v/release/IceMathCat/XRay-Mod)](https://github.com/IceMathCat/XRay-Mod/releases/latest)

Minecraft **1.20.1 / Forge** 的 XRay 透视模组。本仓库是 [AdvancedXRay/XRay-Mod](https://github.com/AdvancedXRay/XRay-Mod) 的社区分支（fork），基于上游 `mc/1.20` 分支，重做了搜索与描边渲染，界面和操作习惯保持原样。

> [!IMPORTANT]
> **AI 开发声明**：本分支新增的源码、自检与文档由 AI 编程助手在项目所有者的需求、反馈与发布授权下开发、修订和整理。AI 生成的内容可能仍有错误，细节与验证方式见 [搜索与渲染说明](docs/search-and-render.md)。

## 相比上游新增了什么

### 智能搜索

搜索框同时匹配注册名、命名空间、方块标签、当前语言显示名、拼音全拼和拼音首字母，并支持排除词：

| 写法 | 含义 | 示例 |
| --- | --- | --- |
| 裸词 | 任意字段 | `diamond`、`钻石`、`zuanshi`、`zs` |
| `@ns` / `mod:ns` | 命名空间 | `@minecraft`、`@create` |
| `#tag` / `tag:tag` | 方块标签，可省略命名空间 | `#forge:ores`、`#ores` |
| `id:id` / `$id` | 完整注册名 | `id:diamond_ore` |
| `name:` / `lang:` | 仅当前语言显示名 | `lang:钻石` |
| `py:` | 仅拼音与首字母 | `py:zuanshi` |
| `-词` | 排除 | `#forge:ores -stone` |
| `:on` / `:off` | 只看已开启 / 已关闭描边的方块 | `:on` |

多个词之间是 AND，结果按匹配强度排序（全等 > 前缀 > 子串）。拼音表内嵌在模组里（`assets/xray/pinyin.txt`，来自 MIT 许可的 `mozillazg/pinyin-data`），不需要额外依赖。

### 候选面板（猜你想搜）

点一下搜索框就会弹出候选面板：没输入时是「建议」混合页，输入后是匹配页，最合适的一条会以灰字补全，按 `Tab` 接受。候选按来源分层——收藏、最近、常搜、上次点开的方块、模组、标签、方块名、语法提示，以及匹配很少时的「你是不是想搜」。

- 显示名不等于搜索词：中文模组名会翻译成 `@modid`（从创造模式标签页名与模组显示名推导），标签名会翻译成 `#tag`（从真实标签注册表反查）
- 排序：`(0.35 + ln(1+次数)) × (0.25 + 0.5^(天数/14)) × 匹配质量 − 空结果惩罚`
- 数据只存在本机 `config/axray_suggest.json`，不联网

| 操作 | 效果 |
| --- | --- |
| 左键 | 应用候选 |
| 中键 | 收藏 / 取消收藏 |
| 右键 | 复制候选对应的搜索词 |
| `Shift` + 右键 | 从历史中删除该词 |
| `↑` / `↓` | 选择候选 |
| `Tab` | 接受灰色内联补全 |
| `PageUp` / `PageDown`、面板上滚轮 | 翻页 |
| `Esc` | 只关闭面板，不清空搜索词 |

### 渲染与刷新

- 描边按 16×16×16 小节缓存并批量上传，移动镜头不再重建整份顶点缓冲；区块或方块变化只更新对应小节
- 扫描在客户端线程上按时间片推进，不再用后台线程一次走遍数百万个坐标
- 方块被挖掉、区块重载、视距变化后不会残留旧描边；绕过 `setBlock` 的更新由慢速一致性检查兜底
- 描边在 translucent 世界阶段用 `RenderSystem` 状态绘制，对 Embeddium 系渲染优化更友好；线宽与描边粗细选项生效
- 注册表里的所有方块都可被搜索到，包括没有物品形态的方块

## 安装

1. 准备 Minecraft **1.20.1** + **Forge 47.1.79**（或任意 47.x）客户端。
2. 从 [Releases](https://github.com/IceMathCat/XRay-Mod/releases/latest) 下载 `advanced-xray-forge-1.20.1-2.19.0.jar`，放进实例的 `mods` 文件夹。
3. 启动游戏。

仅客户端安装即可；不需要在服务器上安装。

## 怎么用

- `\`：开 / 关透视（可在 按键设置 → XRay 里改键）
- `G`：打开方块选择与设置界面
- 搜索框：点一下打开候选面板；直接输入中文、拼音、`@模组`、`#标签` 或 `id:` 都能搜
- 添加方块后，在界面里**点击条目**即可开启 / 关闭它的描边；新添加的条目默认不描边
- 界面里可调整扫描半径、描边粗细、岩浆显示，以及候选面板的开关与配额

## 配置

| 文件 | 内容 |
| --- | --- |
| `config/xray-client.toml` | `[general]` 描边粗细与覆盖层，`[store]` 扫描半径与岩浆，`[suggest]` 候选面板开关、每页行数与各来源配额 |
| `config/xray/block_store.json` | 方块列表、颜色与描边开关 |
| `config/axray_suggest.json` | 搜索词频、最近使用、收藏与点击记录 |

## 兼容性与已知限制

- 只支持 **Minecraft 1.20.1 / Forge**，不支持 Fabric、NeoForge 或其它版本。
- 在一个装有 Embeddium 0.3.31、Oculus 1.8.1（未启用光影）、ModernFix、Starlight 的大型整合包中实测通过；开启 Oculus 光影时的表现尚未测试。
- 沿用上游说明：不支持 OptiFine。
- 候选面板的标签索引要进入世界后才能建立；创造模式标签页重名时只保留第一个模组映射，此时请手动输入 `@modid`。
- 灰字补全只按候选前缀补全，不会把拼音补成中文名。
- 在多人服务器上请遵守服务器规则；因使用本模组受到的任何处罚与作者无关。

## 从源码构建

需要 JDK 17。

```powershell
.\gradlew.bat build --no-daemon
```

产物在 `build/libs/`：`advanced-xray-forge-1.20.1-2.19.0.jar` 与 `-sources.jar`。

## 文档

- [搜索、候选面板与渲染改造说明](docs/search-and-render.md)：匹配规则、候选来源与打分、按键表、配置项、验证方式与限制
- [CHANGELOG](CHANGELOG.md)

## 许可与致谢

本项目沿用上游的 **GNU General Public License v3.0**，见 [LICENSE](LICENSE)。

- 原版 Advanced XRay：Michael Hillcox（ErrorMikey）与 AdvancedXRay Team，上游仓库 <https://github.com/AdvancedXRay/XRay-Mod>
- 本分支的搜索、候选面板与渲染改动：IceMathCat
- 拼音数据：`mozillazg/pinyin-data`（MIT）
- 候选面板的交互思路参考了 JEI 猜你想搜（[Maixr/JEIGuess](https://github.com/Maixr/JEIGuess)，MIT），实现为本项目自写

本仓库是社区分支，不是 AdvancedXRay 团队的官方版本。
