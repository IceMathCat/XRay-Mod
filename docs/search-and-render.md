# 1.20.1 Forge 本地分支：搜索、渲染与刷新改造

分支：`feature/1.20.1-search-render`（基于 `origin/mc/1.20`，Minecraft 1.20.1，Forge 47.1.79，Architectury Loom）。

## 1. 多维度搜索

搜索框现在同时匹配：注册名（`namespace:path`）、命名空间、方块标签、当前语言显示名、拼音全拼、拼音首字母。
所有字段在 `SearchEntry` 中一次性归一化（小写），按语言缓存于 `BlockSearchIndex`，切换语言时自动失效重建。

| 语法 | 含义 | 示例 |
| --- | --- | --- |
| 裸词 | 任意字段 | `diamond`、`钻石`、`zuanshi`、`zs` |
| `@ns` / `mod:ns` | 命名空间 | `@minecraft`、`@gregtech` |
| `#tag` / `tag:tag` | 标签（可省略命名空间） | `#forge:ores`、`#ores` |
| `$id` / `id:id` | 完整注册名 | `id:diamond_ore` |
| `name:` / `lang:` | 仅当前语言显示名 | `lang:mo_shi` |
| `py:` | 仅拼音与首字母 | `py:zuanshi` |
| `-词` | 排除 | `#forge:ores -stone` |

多个词之间是 AND；匹配结果按匹配强度排序（全等 > 前缀 > 子串），同分保持原有顺序。`Grid` 中原有的 `:on` / `:off` 过滤保持可用。

拼音数据来源为 `mozillazg/pinyin-data`（MIT），由 `tools/gen-pinyin.mjs` 生成 `assets/xray/pinyin.txt`（CJK 基本区 20924 字，无声调，`ü` 归一为 `u`，输入 `lv`/`lu` 均可命中）。多音字会生成有限的读音组合（上限 32），因此 `重庆` 可被 `chongqing` 与 `zhongqing` 同时命中。

与 REI 的对应关系：REI 用可插拔的 `SearchArgument` 工厂处理 `@mod`、`#tag` 等前缀；这里的 `SearchQuery.Token` 是同一思路的轻量实现，前缀在解析期绑定到固定字段，避免每次输入都做字符串前缀判断。

## 2. 渲染性能

原实现把全部方块写在**一个** 世界坐标 `VertexBuffer` 里，玩家每跨 chunk 触发一次全量扫描，扫描结束就整体重建缓冲；扫描发生在后台线程并直接读取 `ClientLevel`。

改造后：

- 顶点按 16³ section 分组，坐标是 section 局部坐标，因此**相机移动不再触发任何重建**，只有 section 内容变化才重建该 section（最多 32 个/帧）。
- 描边顶点数量与方块数线性相关，单个 section 一次上传通常 < 10 KB，破坏方块后的重建开销从「全场」降到「一格 section」。
- 扫描改为客户端主线程切片执行：每 tick 最多 24 个 section 且 2 ms 时间预算，切区块不再有整帧卡顿，也不再跨线程访问世界状态。
- 扫描用 `PalettedContainer` 直接读取 section，跳过 `hasOnlyAir()` 的空 section。
- 方块匹配从「每个方块拼一次注册名字符串查 HashMap」改成 `Object2IntMap<Block>`（identity 语义）查找，热路径零字符串分配。
- 关闭 `GL_LINE_SMOOTH`，线宽取配置项 `outlineThickness`；剔除半径外的 section 不再提交绘制。

## 3. 渲染刷新及时性

三个来源覆盖方块状态变化：

1. `ClientLevel#setBlock` 返回值注入（`ClientDestroyBlockEvent`），覆盖玩家破坏/放置。
2. `ClientLevel#setServerVerifiedBlockState` 与 `#setBlocksDirty` 注入（`require = 0`），覆盖服务器方块同步与渲染脏标记路径；缺失时静默跳过。三个钩子都重新读取 `level.getBlockState(pos)`，不依赖回调参数是新状态还是旧状态，因此重复触发也不会写错。
3. Forge `ChunkEvent.Load / Unload` 与 `LevelEvent.Unload`：区块重载整列重扫、区块卸载整列丢弃、切维度清空 GL 资源。

另有每 tick 轮询一个 section 的一致性校验作兜底（只校验已有命中格，成本极低），任何漏网变更在数秒内自愈。
变化同时会标记对应 section 脏，渲染阶段只重建该 section，因此方块被打掉当帧即消失。

## 验证

```powershell
# 搜索核心自检（纯 JVM，不启动游戏）
$src = @(
  'src/main/java/pro/mikey/xray/search/PinyinTable.java',
  'src/main/java/pro/mikey/xray/search/SearchEntry.java',
  'src/main/java/pro/mikey/xray/search/SearchQuery.java',
  'src/test/java/pro/mikey/xray/search/SearchSelfTest.java'
)
javac -encoding UTF-8 -d out $src
java -cp out pro.mikey.xray.search.SearchSelfTest src/main/resources/assets/xray/pinyin.txt

# 构建（Forge 1.20.1 的依赖在 maven.neoforged.net，网络受限时先给 Gradle 配代理）
./gradlew.bat build
```

游戏内自测点：中文/英文客户端各刷新一次，`#forge:ores`、`@minecraft`、`py:zuanshi`、`-stone` 组合；开启 XRay 后跨区块移动观察描边是否渐次补齐；挖掉已高亮方块确认当帧消失；切换语言后重新打开界面确认名称与拼音仍匹配。

## 已知限制

- 拼音表覆盖 CJK 基本区（U+4E00–U+9FFF）；扩展区生僻字退化为字面匹配。
- 多音字读音组合超过上限时后续字只保留首个读音，极端情况下可能漏匹配某个冷门读音。
- 圆形半径外不绘制，与原有「按块半径扫描」语义保持一致，未引入视锥剔除以避免误裁剪风险。
