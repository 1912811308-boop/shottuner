# CHANGELOG

> **版本号口径（clover 2026-10-29 定）**
>
> **对外发布版本从 `1.0.0` 起。** 1.x / 2.x / 3.x 都是**内部迭代号，从未对外发布过** ——
> iOS 版是新产品，不该沿用 Android 的内部编号，所以两端统一从 1.0.0 重新对外计数。
>
> ★ 但内部 `versionCode` **仍然单调递增**（Android 的 33、iOS 的 1，两端独立）：
> 系统靠 versionCode 判断能不能覆盖安装，**回退会导致装不上**。它与用户看到的版本号是两回事。

## 1.4.0 (versionCode 48 / iOS build 16) - 2026-12-27 - 「大版本：拍摄工具箱 + RGB 直方图 + 四种参考线」

> 选题依据：调研了 2025–2026 年 ProCamera 27 / Halide Mark III / Moment Pro Camera II / Open Camera
> 以及小米、iPhone 原生相机的功能，结论是「手动滑块」早已是标配，原生相机普遍缺**取景期读数
> （直方图/斑马纹/峰值）**与**可算的工具**；这轮把离线可做、零权限、可单测的高价值项一次补上。
> 范围仍按「共享逻辑 + Android 先行」：commonMain 全部随 iOS 框架编译，iOS 界面下次再接。

### 一、拍摄工具箱（新第 6 个页签「工具」，四个计算器）

新增 `shared/src/commonMain/.../tools/PhotoCalc.kt`（纯数学 + 格式化，零 Android 依赖，`commonTest` 可跑）：

1. **ND 减光镜换算**：基准快门（1/1000–1s 十个档位） × 2^ND 档数 → 结果；结果先经
   `ParamRecommender.quantizeShutter` 吸附到真实拨盘档位（1/125 + ND8 → 1/15 秒，而不是
   1/16 这种拨不出来的数）；结果 ≥ 1/25 秒提醒必须上三脚架，> 30 秒明确提示「多数手机专业
   模式拨不到，需要堆栈」。ND 档位：无 / ND8(3) / ND16(4) / ND32(5) / ND64(6) / ND128(7) /
   ND256(8) / ND512(9) / ND1024(10)。默认 1/125 + ND64 = 0.5 秒。
2. **延时摄影计划**：间隔（1/2/3/5/10/15/30 秒）× 成片时长（10/15/30/60 秒）× 成片帧率
   （24/30/60fps）→ 需拍张数、拍摄总耗时；附典型间隔参考（云/车流 2–5s、日落 5–10s 等）。
3. **星空快门 · 星轨时长**：500 法则与 300 法则（`最长快门 = 法则 ÷ 本机主摄等效焦距`，值来自
   `DeviceProfile` 真值，不是写死 23mm）；星轨累计时长 → 天区转过角度（15°/小时），
   并说明「正东/正西拖线最长、对北极星附近是同心圆弧」。
4. **景深 / 超焦距**：用探测到的物理焦距、物理光圈、传感器宽高按几何光学算：
   `CoC = 0.03mm × 对角线 / 43.27mm`、`H = f²/(N·CoC)+f`、近/远界标准公式；6 档对焦距离
   （0.3/0.5/1/2/5/10m）实时出「超焦距」「清晰范围」。**探测不到镜头参数就直说算不了**，不猜数。
   文案如实说明：手机主摄底小景深很深，算法虚化（人像模式）不在计算范围。

### 二、取景器 RGB 三通道直方图

- `FrameStats` 新增 `rHistogram / gHistogram / bHistogram`（各 256 桶，默认空数组保持兼容）；
  `FrameStatsCore` 在**已有**的色度采样循环里顺手累计并按色度采样点数归一（与 meanR/G/B 同源），
  采样成本几乎为零。
- `HistogramView`：亮度渐变填充保留为底，叠加红/绿/蓝三条曲线（`st_hist_r/g/b` 配色，三通道共用
  一个最大值以保留相对高低）。没有 RGB 数据（录屏浮窗的 `ScreenStats`、旧数据）自动退回纯亮度。
- `MainActivity.render` 改调 `setHistograms(luma, r, g, b)`。

### 三、参考线样式（功能页新增「参考线样式」）

- 新增 `GuideStyle` 枚举：三分 / 黄金分割（0.382·0.618）/ 对角线 / 中心十字；`GuideOverlayView`
  按样式绘制（沿用「黑底 + 白面」双描边，亮暗背景都可见；三分/黄金分割保留交点标记与任务目标高亮），
  持久化键 `guide_style`（存枚举名）。整组开关仍是照片页的「网格」按钮（`guidesOn`）。
- 新增 `ui/GuideStyle.kt` 与 `setupGuideStyle()` / `buildGuideStyleChips()`。

### 测试与验证

- 新增 `PhotoCalcTest`（17 例）：ND 换算与拨盘吸附、三脚架/30 秒边界、非法输入返回 null、
  延时张数/总耗时/舍入、500/300 法则、星轨角度、全画幅 50mm f/8 对 5m 景深对照教科书值
  （近界≈3.39m / 远界≈9.53m / 超焦距≈10.47m）、对在超焦距远界为无穷远且近界≈H/2、
  手机主摄量级、时长/距离/小数格式化。
- 新增 `FrameStatsCoreColorHistTest`（4 例）：合成纯红/灰 YUV 帧验证三通道落点（红帧 R≈254、
  G/B=0；灰帧三通道均在 128）、各自归一化总和≈1、亮度直方图与 RGB 直方图互不串、旧数据空数组兼容。
- 修测试暴露的两处取整问题：`formatDuration` 用 `floor(x+0.5+1e-4)` 抵抗 `45×1.3f` 的浮点误差
  （否则 58.5 秒被截成 58 秒）；`trimNum` 改显式半值远离零（1.25→1.3，`kotlin.math.round` 是银行家舍入）。
- 全量 `tools/run-tests.ps1`：**448 个测试，447 执行，0 失败**（上版 426 执行，新增 21）。
- 本地门禁：7 道静态门禁 + `test-gates.sh`（63 项）+ `scan-apk.sh`（违规 0、无 INTERNET）。

### 这轮没做（调研里看到但刻意排除）

- **峰值对焦 / 对焦放大镜**：需要高分辨率预览帧的边缘梯度；现有 160×120 降采样网格只够画斑马纹，
  硬做出来是马赛克，不如不做（等接上 CameraX 预览分析 YUV 全帧再上）。
- **RAW/DNG、曝光包围**：依赖设备可选能力与 Camera2 `captureBurst`，CameraX 不暴露，需重做采集链路；
- **LUT/胶片模拟、实时透视校正、间隔拍摄自动连拍**：工程量大或需重新设计取景器采集，留给后续版本。
- iOS 界面仍只有旧功能（`PhotoCalc` 与 RGB 直方图数据已编译进 iOS 框架），iOS 真机仍未验证。

## 1.3.8 (versionCode 47 / iOS build 15) - 2026-12-27 - 「拓宽：题材方案库 + 取景器斑马纹 / 水平尺」

> 范围按 clover 定：「共享逻辑 + Android 先行」（iOS 仅同步 commonMain 编译，不另做 SwiftUI 界面）。

### 一、题材方案库（12 条，手选题材，不依赖 AI 场景识别）

- 新增 `shared/src/commonMain/.../knowledge/ShootRecipe.kt`：`ShootRecipe` / `RecipeGroup` / `ShootRecipeBook`。
  4 组 × 3 条 = 12 个整场方案：**夜空奇观**（烟花 / 月亮 / 银河星空）、**水与天气**（流水瀑布 / 雨景倒影 / 雪景）、
  **城市与舞台**（车流光轨 / 舞台演唱会 / 灯会夜景）、**生活与人文**（宠物 / 儿童亲子 / 美食）。
- 每条含：一句话要点 / 时机 / 机位与器材 / 起手参数（ISO · 快门 · 色温 · 对焦）/ 3–5 步做法 / 为什么 /
  常见废片原因（≥2 条）/ 没有专业模式时的替代做法。色温方向与 `ParamRecommender` 同口径
  （数值调低 = 画面变冷，调高 = 变暖）。
- 为什么要有它：`SceneType` 只有 7 类，认不出烟花/月亮/银河/舞台这些「题材」，而它们恰恰是最需要成套方案、
  最容易拍废的场景（月亮按夜景测光成白饼、烟花快门慢成白团）。用户自己说拍什么 → 直接给整套做法。
- Android：技法页顶部新增「题材方案库」标题 + 横向题材胶囊（`llRecipeChips`），点题材弹详情
  （`ShootRecipeBook.detailText` 纯文本，Android/iOS 将来共用同一排版）；选中态高亮，不落盘。
- 与技法库 98 条分工：技法 = 单个动作（由画面推），题材方案 = 整场怎么拍（用户点选）。

### 二、取景器辅助：斑马纹（过曝 / 死黑）+ 水平尺

- **斑马纹**：
  - 新增 `shared/src/commonMain/.../analysis/ZebraMap.kt`（纯逻辑，可 `commonTest`）：
    逐格分类 `FrameStats.grid`（0..255 降采样亮度网格）为 `HIGHLIGHT`（≥250）/ `SHADOW`（≤8）/ `NONE`，
    阈值直接引用 `FrameStatsCore.HIGHLIGHT_THRESHOLD / SHADOW_THRESHOLD`，与界面「高光截断 / 死黑」同口径；
    尺寸不符 / NaN 一律安全处理（不足返回 null，NaN 归 NONE）。
  - `GuideOverlayView` 新增 `submitZebra(mask, cols, rows)`：按 PreviewView 的 FILL_CENTER 比例把网格居中裁切贴图
    （不把 4:3 硬拉成 20:9），逐行合并连续同类格子成矩形，用 dp 级斜纹 tile（BitmapShader REPEAT）绘制：
    **暖橙斜纹 = 高光溢出，冷蓝斜纹 = 暗部死黑**。
  - 功能页新增「斑马纹提示」开关（`swZebra`，默认关，`KEY_ZEBRA = zebra_enabled` 持久化）；
    `render()` 里每帧（约 220ms 节拍）按开关决定送掩码或 null；关闭即清空不残留。
- **水平尺**：`GuideOverlayView` 新增固定位置的 ±10° 横向刻度 + 倾斜标记 + 读数（「端平了」/「偏 3.2°」），
  由既有 `submitRoll(levelRoll)` 驱动；|roll| ≤ `LEVEL_OK_DEG`（2.5°）转主色，否则暖橙。
  与「水平参考线」互补：参考线贴地平线/画面中线、依赖构图结果；水平尺不依赖识别结果，有重力传感器读数就能看。
  随「网格/构图引导」开关一起隐藏（`showLevelGauge`）。
- 顺带：`submitRoll` 从 400ms 的 `renderComposition` 挪到约 220ms 的 `render()`，水平尺/参考线跟手更快。

### 测试与验证

- 新增 `ShootRecipeBookTest`（6 例）：12 条 / 4 组各 3 条 / 分组顺序 / id 集合与唯一 / 标题唯一 /
  各字段非空 / 步骤 3–5 / 废片 ≥2 / 参数形态（ISO 含数字、快门含「秒」、色温 NNNNK）/ `paramLine` /
  `detailText` 全部章节与编号步骤 / `byId`。
- 新增 `ZebraMapTest`（8 例）：阈值与 FrameStatsCore 同源、高光/死黑边界含等号、中间值与 NaN 归 NONE、
  行优先索引、开关单项关闭、非法尺寸返回 null、大网格只取前 cols*rows 格。
- 全量 `tools/run-tests.ps1`：427 个测试，426 执行，0 失败（上版 412）。

### 没做的（记着）

- iOS 这轮没有对应界面（题材方案弹窗、斑马纹/水平尺都是 Android 先做；commonMain 的
  `ShootRecipeBook` / `ZebraMap` 已随 iOS 框架编译，后续接 SwiftUI 可直接用）。
- 斑马纹按「亮度区域」标记，不逐像素对齐预览裁切与前摄镜像（遵循 `GuideOverlayView` 既有近似约定）。
- 取景器辅助的第三块「构图引导升级」这轮未动（现有三分线/水平参考/主体交点保持原样）。

## 1.3.7 (versionCode 46 / iOS build 14) - 2026-12-27 - 「修灰世界色偏指数恒为 0」

### 根因

`FrameStats.colorCastIndex`（`shared/src/commonMain/.../model/FrameStats.kt`）的护栏写成了
`if (meanR < 1f) 1f else meanR`，而 `meanR/meanB` 是 **0..1 的归一化均值**（`sum/像素数/255`），
不是 0..255 ⇒ 两边永远被替换成 1，`log2(1/1)` **恒等于 0**。
Python 参考实现 `python/shottuner/stats.py::color_cast_index` 写的是 `max(mean_r, 1e-6)`，
Kotlin 移植时把 `1e-6f` 写丢成了 `1f`。结果合法（不抛异常、不 NaN），只是悄悄失效。

### 影响（真 bug，两端共用 commonMain 同时受影响）

- `SceneClassifier` 室内规则的两档「暖色偏」加分（`colorCastIndex > 0.15` +0.40、`> 0.35` +0.20）
  **永远加不上** ⇒ 亮部不溢出的暖光室内只拿 0.30 分（通用底分），常输给风景 0.60
  ⇒ 暖光室内被教成拍风景（构图/参数建议整套跟着错）。
- `MainActivity.buildTechSignals` 的 `TechSignals.colorCast` 恒为 0（当前知识层尚无消费者，一并恢复真值）。
- 修复后 `colorCastIndex = log2(max(R,1e-6) / max(B,1e-6))`：正值偏暖、负值偏冷、1.0 = R/B 差一倍；
  NaN / ±Inf 返回 0（中性）。与 Python 参考实现同口径。

### 测试

- 新增 `FrameStatsTest`（7 例）：中性=0、偏暖 log2(2)=+1、偏冷=-1、真实暖室内 0.44/0.26 ≈ 0.759 越过两档阈值、
  0/极小值护栏有限、NaN/±Inf 回落 0。
- `SceneClassifierTest` 新增 2 例：同样的暖光室内构图（p95 0.62 不溢出、meanLuma 0.32）
  判 `INDOOR`（修前会输给 `LANDSCAPE`）；同构图换成偏冷色不加室内分、归 `LANDSCAPE`。
- `ScoreBoard.warmCoolShift` 的注释里「不用 colorCastIndex 因为它是坏的」已过期，改为口径不同（带符号对数 vs 0..1 幅度）。

### 没做的（记着，没混进这版）

- iOS 仍未在真机装过（unsigned ipa 需重签）；本轮只改 commonMain + 版本号，iOS 侧靠 CI 编译与静态门禁。
- 悬浮窗仍不知道当前前摄/后摄（按之前约定先不动）。

## 1.3.6 (versionCode 45 / iOS build 13) - 2026-12-27 - 「食物出得来 + 图鉴解锁口径更正 + 一批小修」

### 一、AI 判成「食物」时，美食技巧一条都出不来（真 bug，两端）

`SceneClassifier` 的 `AiScene → SceneType` 映射把 `FOOD` 跟 `PET/FLOWER` 一起塞进了 `GENERAL`，
而 `food_*` 技法的 `trigger.scenes` 写的是 `INDOOR`、`PromptEngine.sceneCategories` 也只有
`INDOOR` 那一支收 `TechCategory.FOOD` ⇒ 认出一盘菜 → 场景落 GENERAL（只有 2 条通用兜底）→
**美食技法永远轮不到**。

改成 `FOOD → INDOOR`，`PET/FLOWER` 仍 `GENERAL`（没有对应池子）。iOS 复用同一张表，自动一起修好。
连带变化（合理）：拍菜时兜底「精选」从「白加黑减 + 先保高光」变成「手肘抵住墙 + 白加黑减」，
`ParamRecommender` 的室内预设与 `needsTripod` 也更容易为真（暗饭桌）。
已核过 `PromptEngine` 全部按 scene 的分支：只有 3 处判断且只认 NIGHT/PORTRAIT，INDOOR 与 GENERAL 逐字等价，
**不会**把食物误判成室内弱光。

### 二、功能页在前置镜头下仍给「切 46mm 长焦」「别切长焦」

- iOS：`FeatureAdvisor` 用 `profile.main?.isBack == false` 判出前置（`CameraSession.currentDeviceProfile()`
  给的是当前镜头）⇒ 前置不再给长焦/焦段建议、能力表改为「前置镜头 …」。
- Android：`HardwareProbe` 只把后摄镜头塞进 `DeviceProfile`（`main.isBack` 恒 true），档案判不出前置。
  给 `FeatureAdvisor.advise / capabilitySheet` 加了显式 `isFront: Boolean = false`，
  `MainActivity.renderFeatures()` 传 `engine?.isFront == true`（与档案判据取「或」）。
  录屏浮窗 `ScreenCaptureService` 仍不传：浮在系统相机上方，手上是哪颗镜头我们不知道。

### 三、ScoreBoard 建议词表 7 → 20（按场景细分）

1.3.5 及以前只有 7 个 tipId。现在按 `scene` 细分到 20 条（`ScoreBoard.MISSION_TIP_IDS`）：
夜里有 `night_protect_highlights` / `night_iso_ceiling`、逆光有 `silhouette_meter_sky`、
室内偏色有 `indoor_one_color_temp`、街头竖边有 `street_vertical_lines` 等 ——
**它是让复盘建议更贴题**（「夜里亮部糊了」不会再说成通用那句），文案与技法语义逐条对齐。
原有 7 条在原有条件下仍产出原 id / 原文案；没有一条断言被放宽。

### 四、★ 更正一个此前说错的事实：可解锁不是 7 条，是 64 条

之前说「98 条图鉴只有 7 条能解锁、91 条永远点不亮」来自 `TechniqueDex` 文件头一段过期注释
（只算了 `ScoreBoard` 的 tipId 词表，**漏了「维度通道」**）。实际：
- `DexStore.tryUnlockByDimension`（`MainActivity.unlockDexByDimension` 拍照后就在调）：
  某一维达标就解锁该维度下一条未解锁的技法，每天最多一条，共用 `shouldUnlock` 的防刷门；
- `DIMENSION_OF` 里有维度归属的 **64 条**都能这样逐条解锁；只有 **34 条纯知识**（自拍 / 运镜 / 参数 / 避坑）不可解锁。
- `tryUnlock`（tipId 通道）目前没有调用点；`TaskPicker` 白名单只放行 3 个 tipId 派任务卡（设计，不是 bug）。

相关过期注释（`DexStore.kt` / `TechniqueDexBridge.kt` / 本文件）一并改成事实。

### 五、Android 小修

- **重试保留镜头朝向**：`retryCamera()` 重建 `CameraEngine` 时，新引擎 `isFront` 默认 `false` ⇒ 前置上出错点重试悄悄变回后摄。
  改为构造参数 `startOnFront`：`MainActivity` 存 `frontOnNextStart`，重试时读 `engine?.isFront` 传入 ——
  构造期即生效，不存在「标记改了、画面没变」的中间态。（`isFront` 仍 `private set`，没有开后门。）
- **锁定态开「本机写入」写入口径**：`toggleMode()` 原来用 `lastRecommendation`，而锁定（`locked`）时面板显示的是 `lockedRec`。
  抽 `currentDisplayRec()`：`if (locked && lockedRec != null) lockedRec else lastRecommendation`，`onFrame` 与 `toggleMode` 同源。
- **只留 arm64-v8a**：APK **38.5 MB → 26.8 MB**（实测 28,143,271 字节）。代价：32 位老机型不再兼容；现代机不受影响。
- 图鉴进度文案：`已解锁 N / 98 · 跟着练可点亮部分条目`。

### 六、iOS 小修

- **兜底提示节拍 48 秒 → 8 秒**：`TechniqueTipFallback.pick` 的下标从 `nowMs / FALLBACK_ROTATE_MS`（48000）
  改成 `nowMs / GUIDE_INTERVAL_MS`（8000），与 Android R10 同拍；池子滑窗仍 48 秒（`PromptEngine.fallbackPool` 未动）。
  测试改成按 8 秒步采样，仍断言「15 条批次 C 全可达」；另加「一个 48 秒周期 6 拍走遍整池」。
- 图鉴文案补「跟着练可点亮部分条目」，清掉 8 处过期 83。

### 验证

- 测试 **404 executed** 全绿（app 157 + shared 247）
- 7 道门禁 + APK 产物扫描（真件 + 真实 mapping）绿
- APK `versionCode 45` / 26.8 MB（仅 arm64-v8a）

### 这轮发现、但未在清单里、还没修的两处

1. **`FrameStats.colorCastIndex` 恒为 0**：护栏写成了 `if (meanR < 1f) 1f else meanR`，而 `meanR/meanB` 是 0..1 的归一化均值
   ⇒ 两边几乎永远是 1，`log2(1/1)=0`；连带 `SceneClassifier` 里两条「暖色 → 判室内」加分规则永远不触发。
   修是一行护栏 + 场景判定测试，改动会影响判场景，留到下一版单独做。
2. `ScreenCaptureService` 的录屏浮窗在前置时仍可能出后摄口径建议（不知道系统相机用的是哪颗镜头）。


## 1.3.5 (versionCode 44 / iOS build 12) - 2026-11-28 - 「iOS 补齐：配色与提示」

1.3.4 的两件改动只落了 Android。clover 问「苹果版本的呢」，一核发现 iOS 只吃到一半。

### 一、iOS 隐私门改白（与 Android 统一）

| 按钮 | 改前 | 改后 |
|---|---|---|
| 同意并继续（主） | `Palette.accent` 绿底 + 黑字 | **`Color.white` 实心 + 黑字**（21:1） |
| 查看完整隐私政策（次） | 绿字 + 10% 白底 | **1pt 白描边 + 白字**，透明填充 |
| 暂不同意（第三级） | 灰字无底 | **不动**（本来就对） |

政策全文 sheet 的「关闭」原本是绿字，一并改成白字，与 Android 的 `btnPrivacyClose` 对齐。

★ iOS **不存在** Android 那个「半透明底被 `SRC_IN` 着色变黑」的 bug —— SwiftUI 的
`.background(实色)` 本身不透明。这次是**统一风格**，不是修 bug。

### 二、iOS 取景提示接上技法库（这才是真正的缺口）

**改前的结构差异**：
- Android：`PromptEngine` 的 11 条规则 + R10 兜底轮播（1.3.4 改成 48 秒时间窗）
- iOS：`ScoreBoard.recommendations.firstOrNull()` —— 只有按分数维度的建议

结果：新增的 15 条技法上了 iOS 的图鉴（98 条），但**取景时一句都不会出现**。

**改法（最小侵入）**：
- 新增 `TechniqueTipFallback`（commonMain，纯函数），**复用** `PromptEngine` 的同一个
  `fallbackPool(scene, nowMs)` 与 `fallbackText(id)` —— 不另写一套池子（两套必然分叉）
- **剔掉精选 7 条**：那是 Android R10 的"保底话术"，iOS 不该退化成那两句
- 相位按 `nowMs / FALLBACK_ROTATE_MS` 取，同一窗口内 100 次调用返回同一条，跨窗口才换
- `IosBridge`：`primaryTip == null` 时才走兜底；**有建议时行为一个字不变**（连时钟都不读）

**场景映射没有第二份**：`AiScene → SceneType` 全仓只有 `SceneClassifier.classify()` 一处，
两端共用。`analyzeFrame` 拿到的 `sceneName` 已经是折好的 `SceneType` 枚举名。
所以本次 **Android 侧一行没动**。

**时钟**：用 `kotlin.time.TimeSource.Monotonic` 而不是墙钟。用户改表 / 系统校时会让墙钟往回跳，
表现是"刚换过的口诀又退回去"——那种 bug 永远复现不了。**两端相位不同源**
（Android 从开机算，iOS 从 `IosBridge` 首次加载算）：内容与节奏一致，"同时说同一句"没有。

### 三、验证

- 测试 **371 executed** 全绿（新增 6 条：窗口内稳定 / 跨窗轮换 / 永不选精选 /
  空池返回 null / 整窗文案可解析 / **15 条批次 C 在 iOS 兜底里 15/15 可达**）
- iosMain 做了真实编译验证：临时拷进 `androidMain` 编译（44 个 .class，含 `IosBridge`），
  跑完删除，`git status` 干净
- 门禁：common-purity（53 文件）/ no-network（100 文件）/ swift-contract-args（174 处构造点）全绿
- **Swift 本机编不了**，本次靠 CI 的 macOS job 验证（改动集中在修饰符换值 +
  一处 `.overlay` + `strokeBorder`，与 `GrowthView.swift:210` 同构）

### 四、这轮暴露的两端不对等（记下来，没改）

1. **iOS 没有冷却与驻留**：Android 的提示受 `PromptScheduler` 约束（8s 冷却 / 3s 最短驻留 /
   urgent 可打断），iOS 兜底只受 48 秒窗口约束 —— **窗口内每一帧都渲染同一条**
2. **食物技法在 AI 判成 FOOD 时不出现**：`AiScene.FOOD → GENERAL`，而 `food_*` 的
   `trigger.scenes` 写的是 `INDOOR`，只有规则判定为 INDOOR 时才进池（Android 一样，不是新引入）
3. **空卡片降级不对称**：某条 `oneLiner` 若为空，Android 只是这一拍不出牌（8 秒后换），
   iOS 会整个 48 秒窗口都不画提示


## 1.3.4 (versionCode 43 / iOS build 11) - 2026-11-28 - 「黑按钮的根因，与新技巧的最后一公里」

### 一、隐私门「一片黑」：不是配色，是不可滚动

覆盖层 `llPrivacyGate` 是 `gravity=center_vertical` 的 LinearLayout，**不能滚**。
五段说明 + 三个按钮总高约 500dp，可用高度不够时（小屏 / 分屏 / 系统字号调大 / 折叠外屏）
超出部分被父容器裁掉 —— 用户看到一大片近黑底、按钮全在屏幕外。

改成 `NestedScrollView` + 居中卡片（`fillViewport=true`，宽上限 480dp）：
内容不满一屏时居中，超过一屏时可滚，任何高度下三个按钮要么可见要么滚得到。

### 二、「那个按钮是黑的」：三行属性叠出来的

```xml
android:background="@drawable/bg_chip"       → solid #1FFFFFFF（alpha=0x1F，12%）
android:backgroundTint="@color/st_accent"    → SRC_IN 只换色相，保留 12% alpha
android:textColor="@color/st_bg"             → 近黑
```

`backgroundTint` 落到 `GradientDrawable` 上是 `PorterDuffColorFilter(tint, SRC_IN)`，
而 **SRC_IN 不改变原有 alpha**。薄荷绿被乘成 12% 不透明，叠在卡片底上算出来是 `#1F2F2E`，
与背景几乎同色；近黑的字压在上面，对比度 **1.37:1**（AA 要 4.5:1）。
底和字同时消失，整块读成一个黑条 —— 这就是「那个按钮是黑的」。

修法：**不透明白底 + 去掉 tint + 深字** ⇒ 19.1:1。白是不透明终态，
将来谁再叠一层 tint 也只会换成另一个实色，不可能退化回黑。

> ★ 这条值得记住：`SRC_IN` 保留 alpha 是 AOSP 的确定性行为。
> 半透明白的「淡胶囊」drawable 一旦被当作按钮底色再 tint，就一定会变成"看起来没有底"。

### 三、全仓扫描：同款只有一处，但必须改

11 处 `backgroundTint` 逐个核过：
- **10 处是 `MaterialButton`** —— 它的 `app:backgroundTint` 是「直接设填充色」，没有
  「预烘焙 alpha 再乘一次」这一步，所以 12% 白就是 12% 白（设计意图），不退化成黑；
- **1 处是真同款**：悬浮教练说明页的「开始」（`btnCoachIntroStart`），同一套三行组合 ⇒ 也是黑按钮。已改。

顺带做了反向核对：全文 `textColor="@color/st_bg"`（深字）只有 4 个元素，
改完后 4 个全在不透明亮底上 —— **「深字 + 半透明底」的组合已经归零**。

隐私门三个按钮按层级重做：实心白底深字（主）→ 白描边白字（次）→ 纯灰字（第三级）。
`st_accent` 在隐私门与全文页范围内清零（其他页面正常使用，未动）。

### 四、新增 15 条技巧，并且真的能被推出来

新增 15 条（人像 3 / 夜景 2 / 食物 2 / 风光 2 / 室内 2 / 避坑 2 / 参数 2），图鉴分母 83 → 98。

★★ 但只加数据是**没用的** —— `PromptEngine` 的兜底轮播池原来写死了 7 条 id + 7 句字面文案，
跟技法库没有连接。新条目"进了推送池"却**永远不会被推出来**，用户视角就是"说加了技巧，一次没见过"。

所以把 R10 兜底池改成「精选两条保底 + 技法库同场景候选」，并且**按时间窗轮换**：

- 精选那两条 id 与顺序不动（打磨过的，不给既有行为制造回归）
- 库内候选：`category ↔ scene` 对得上 **或** 该条 `trigger.scenes` 自己声明了当前场景
  （后一条扩大了口径，但不是我替它猜映射 —— `params_portrait_mode_distance` 本来就声明了 PORTRAIT）
- 排除仅浏览 / 自拍（后置口径）/ 运镜；按 id 字典序
- **每 48 秒（= 8s 引导间隔 × 6 个 tick）整窗向后滑 6 条**。为什么必须滑：
  固定取前 6 条会让 15 条里**只有 4 条**能被轮播到，剩下 11 条永远排在窗口外 ——
  那就成了"说加了技巧、用户一次没见过"。滑动后 3 个周期覆盖全量，周期长度不变。
- 窗口表按场景一次算好（`Map<Scene, List<List<Id>>>`），`fallbackPool(scene, now)` 退化成一次下标 ——
  **不能再用 `by lazy` 缓存单个池子**（依赖时间），也不能每个 tick 重建 list
- 文案优先精选表，其次该条的 `oneLiner`（不是 `title` —— 卡片第一段必须是一个动作），
  解析不出就跳过，绝不推空卡片
- `ALL_FALLBACK_POOL_IDS` 改成**全窗口并集**（73 个 id）。只按当前窗口算的话，
  「推出来的 id 必须在声明集合内」那条测试会在某个 `now` 下红，而且极难复现

测试钉的是两个口径，都是逐条断言：

- `batchCEntriesReachTheFallbackPool`：固定 `now=0`，第一批窗口里必须直接看到 4 条新条目
  （人像 / 夜景 / 室内 / 风光各一条），保证用户前 48 秒就能遇到新东西
- `allBatchCEntriesReachSomeFallbackWindow`：41 个周期 × 7 场景，**15 条全部至少出现一次**；
  另外还按"真实出牌"跑了 1722 次 `candidateFor`，同样 15/15 ——
  因为一个周期只有 6 个 tick、池子 8 条，理论上存在"进了池但本周期轮不到"的条目，只看池子会漏

### 这轮留下的产品风险（记下来，没改）

1. **场景判定抖动会被放大**：PORTRAIT ↔ GENERAL 两个池子几乎没有交集，分类器在边界抖动时提示会整批换
2. **没有回看路径**：48 秒后整窗换掉，用户对某条感兴趣时它已经切走，只能去技法页翻
3. 池子 8 条但一个周期只有 6 个 tick —— 每条要等两三个周期才第一次露脸

### 五、撤销了悬浮教练的桌面快捷方式与省电引导

clover 说这轮先不管悬浮窗，那部分改动（`bf96051`）已整体撤销，代码仍在 git 历史里。

### 验证

- 测试 **363 executed** 全绿（新增 5 条兜底池用例 + 图鉴分母相关调整）
- 7 道门禁 + APK 产物扫描（真件 + 真实 mapping）全绿
- 资源真重打证据：`packaged_res` 里 `bg_btn_solid` 出现 2 次、`android:backgroundTint` 计数 0


## 1.3.3 (versionCode 42 / iOS build 10) - 2026-11-22 - 「两个『界面说一套、相机做另一套』」

这一版没有新功能，修的是同一类病：**界面上写的状态，和相机的实际状态不一致。**

### Android：本机写入写一次就自我关闭

调用链是干净的：

```
点开「本机写入」→ autoMode = true → 写一次参数
  → applyManual() 内部 bind()          （CameraEngine.kt:244）
  → onCameraReady() 里 autoMode = false  （MainActivity.kt:1247）
  → 收敛循环停摆、按钮文案回落「本机写入（可选）」
```

结果：**写完一次参数，开关自己关了，而相机还锁在手动值上。**
用户会照着不生效的读数判断画面 —— 比不写入更糟。

根因是一句话：`autoMode` 是**用户的意图**，不是 bind 的产物。修法是把它从 `onCameraReady` 里删掉，
只在「意图真的变了」两处复位：镜头切换（`resetManualUiState`）与用户主动关（`toggleMode`）。
冷启动不受影响 —— 字段默认值就是 false。

**顺手补了两个同源漏洞**（不补就是修一半）：

1. **相机出错重试**会造新 `CameraEngine`，新引擎必然回到自动曝光，而 `autoMode` 保留 ⇒
   界面写「停止本机写入」而相机在自动，且收敛循环因为 `applied*` 跨引擎保留而**救不回来**（一直挂着）。
   解法不是补一次 `applyManual`（那时 provider 还没就绪，bind 必失败），而是把 `applied*` 清零 ——
   `ManualWriteGate` 把 0 当「不知道相机现在是什么」，下一帧必写。
2. **锁定 + 重建引擎**时同样对不上（`locked` 挡住了补写）⇒ 改成 `(!locked || appliedUnknown)`，
   只补写一次，写完条件立刻收回。

顺带把 `maybeApply` 的节流判据抽成纯算术 `ManualWriteGate`（11 条用例）。
抽取的理由不是「为了有测试」，而是补丁 1 依赖一条不变量：**`applied == 0 ⟹ 下一帧必写`**。
这条被人改掉，重试后的自愈会**静默失效**（不报错、只是界面和相机慢慢对不上），所以必须钉死。

### iOS：照拨接上阻尼

`IosParamBridge.recommend` 里 `current = null` 是 1.3.0 之前的事实（当时 iOS 确实不写相机）。
1.3.0 加了照拨真拨之后，这段就成了隐患：阻尼恒 1.0 ⇒ 调上去画面变亮 → 下一拍说该压 →
调下来又说该提，**可能每 500ms 来回振荡**。

现在传真实已应用值：锚点从「场景预设」变成「当前参数」，阻尼 0.7，几何收敛。

★ 不开照拨的人行为**零变化**：`ExposureAssist.appliedExposure` 先判 `isOn`，关着恒返回 nil，
ContentView 折成 `(0,0)`，Kotlin 侧 `>0 才算有当前值` ⇒ 走与改动前逐字一致的冷启动分支。

### 仍然缺什么

1. **同族还有 4 处**（已记录，本轮未修，都不影响「写入能用」）：
   - `toggleMode()` 开写入时用 `lastRecommendation` 而非 `lockedRec` ⇒ 锁定态下「关→再开」后，面板显示锁定组合、相机里是另一组
   - `retryCamera()` 会顺手把镜头丢掉（新引擎 `isFront` 默认 false）⇒ 前置出错重试会被丢回后摄，UI 不说
   - `bind()` 两级降级成「仅预览」时 `autoMode`/`locked` 都不动 ⇒ 界面写「在本机写入/已锁定」而连拍照都没有
   - `restoreAuto()` 先 `applyManual(null)` 再复位字段，功能对但日志会误导排查的人
2. **门禁盲区**：`check-swift-contract-args.sh` 只核 struct 契约，**不覆盖 Kotlin 门面的方法签名**。
   所以「Kotlin 加了参数、Swift 调用点没跟上」这类错误在本机流水线上零告警通过 ——
   1.3.3 的 iOS 改动只能靠人肉对齐四个标签。
3. T22 真机标定仍未做；iOS 真机仍 0 次。


## 1.3.2 (versionCode 41 / iOS build 9) - 2026-11-15 - 「悬浮窗横屏跟随」

clover 真机复现：小米 14 Pro 上用系统相机**横屏**拍，系统相机界面转了、自动旋转也开着，
但悬浮教练卡**竖着不动**。

### 根因

`CoachOverlay` 里 `windowSpaceModel` 写死是 `FOLLOW_DISPLAY`，而这个模式下
`contentRotationDegrees()` **直接返回 0f** —— 它赌「窗口自己会跟着 display 转」。

MIUI 的系统相机很可能是**竖屏锁定 + 界面内部旋转**：用户看到界面转了，
但 `Display.getRotation()` 仍是 `ROTATION_0`。于是：

- `DisplayListener` 不触发（rotation 从没变过）
- 就算触发，`FOLLOW_DISPLAY` 也不做任何补偿
- ⇒ 卡片竖着不动

### 修法（三层）

**① 加「设备物理朝向」作为第二信号**

新增纯函数 `OverlayOrientation.effectiveContentDegrees(displayRotation, deviceRollDeg, model)`：

| display | \|roll\| | 结果 |
|---|---|---|
| ≠ 0 | 任意 | `0f`（窗口自己转了） |
| 0 | ≥ 55° | `±90f`（**本次 bug 场景**） |
| 0 | < 55° | `0f`（竖持含手抖） |

55° 是竖持手抖（±20°）与横持（±90°）的中点，两边各留 35° —— 45 会在慢转时来回跳，
65 会判不出。`roll` 直接当补偿角用不取反：`LevelMath` 实测顶部朝左时 `atan2` = +90°，
而 `ROTATION_90` 的补偿正是 +90°。

**② 500ms 轮询兜底**

部分 OEM 对 overlay 不回调 `onDisplayChanged`。轮询绑在悬浮窗生命周期上，
`root == null` 时不再自排（即使有人漏掉 `hide()` 也不会无限排下去）。

**③ 手动开关**

功能页设置区加「悬浮窗方向」四档：`自动`（默认）/ `竖屏` / `顶部朝左` / `顶部朝右`。

★ 这一档不是补丁，是**承认现实**：真机旋转行为因 ROM 而异，自动判定不可能覆盖全部；
给用户一个十秒能自救的开关，比让我们再猜一轮便宜。

★ 标签刻意写「顶部朝左/朝右」而不是「左/右」：按 AOSP 口径，顶部朝左 = `ROTATION_90`
= 内容顺时针 +90°，若标成「左」用户第一次一定点反。

### 还会失效的两种情形（如实列出）

1. **MIUI 的 per-app 方向锁作用到 overlay 上**：display 真转了、但窗口被单独锁在竖屏坐标系，
   规则 1 会继续返回 0° —— 症状一模一样。此时只能靠手动开关。
2. **传感器被省电策略限流**：`deviceRoll` 恒 0，只剩 display + 轮询，而 display 本来就停在 0。
   同样靠手动开关。

### 验证

- 测试 332 → **345 executed**（新增 13 例），全绿
- 13 例里第 ② 条就是本次 bug 场景的直接回归测试（display=0、roll=90、FOLLOW → 90f）
- 门禁：no-network / common-purity / privacy-version 全绿


## 1.3.1 (versionCode 40 / iOS build 8) - 2026-11-15 - 「主屏改说人话」

这一版没有新功能，只改**主屏那两行字的说法**。但它是这一个系列里最接近产品本质的一次改动。

### 改了什么

| 位置 | 改前 | 改后 |
|---|---|---|
| 亮度行 | `亮度 42% · 高光截断 8%` | `有点暗，提亮一点（亮度 42%）` |
| 参数行（两端口径同源）| `ISO 400 · 1/60 · 5200K · EV +1.3` | `稍微提亮 · 400 · 1/60s · 5600K` |

### 为什么

对一个**不会拍照的人**，`高光截断 8%` 和 `EV +1.3` 都是**术语**，不是信息：
他知道这些词，但不知道 8% 算不算严重、更不知道该动哪个拨盘。
结果就是屏幕上信息很多，而他拍出来的照片没有任何变化。

所以新增了一层的 `PlainTalk`（`shared/src/commonMain/.../text/PlainTalk.kt`）：
**把判断和动作说到前面，把数字留到后面**。数字一个都没删，需要照抄的人照样拿得到。

### 三条纪律（写在文件头，因为它们会被人改回来）

1. **结论里不出现术语**：EV / 截断 / 直方图 / 档 只允许出现在括号里。
   配了一条测试 `noJargonInTheVerdict` 逐个扫。
2. **方向必须与参数建议同源**：亮度判断读的是 `evDelta`，与 `ParamRecommender` 同一个量。
   另算一套阈值一定会分叉，然后出现「上面说亮度正好、下面让你 ISO 加一档」。
   配了 `directionIsNeverInverted`（反了的话用户越调越远，界面上看不出错）。
3. **不确定就不说**：拿不到传感器读数时 `level()` 返回空串，由调用方退回原始提示，
   **不编一个「水平了」**。配了 `levelWithoutReadingSaysNothing`。

另外一条优先级：**糊掉的画面先处理糊**。`highlightClip > 0.10` 时即使 evDelta 说「正好」也先压暗 ——
过曝的像素救不回来，这时候谈「亮度正好」是骗人。

### EV 从参数行里去掉了

它是从目标亮度反推出来的派生量，**方向已经由结论词承载**（「稍微提亮」本身就是 EV 的结论）。
要精确值的人走功能页。Android 展开的四格面板里仍有偏差列。

### 一处刻意的取舍

iOS 的参数行**只有这一行**（没有四格面板），所以去掉 EV 之后 iOS 侧看不到精确偏差了。
我判断这个取舍是对的：不会拍照的人不需要 EV，而他需要的那句话现在有了。
如果以后发现有人真的要看，再在功能页里补。


## 1.3.0 (versionCode 39 / iOS build 7) - 2026-11-15 - 「前置摄像头 + 照拨真拨」

这一版补的是相机功能面上**根本没有**的东西，不是打磨。

### 两端：前置摄像头

之前两端的相机通路都硬编码后摄（Android `DEFAULT_BACK_CAMERA`、iOS `AVCaptureDevice.default(position: .back)`），
所以技法库里那 5 条自拍技法只能翻看、永远进不了推送池。

**★ 镜像我没按常规做**：预览与成片**都不镜像**。

大多数相机 App 自拍时镜像预览（像照镜子）。但这是个**构图教练** —— 镜像预览下说「往左移一点」，
成片里会变成往右，教练的指令和结果对不上。宁可手感不像照镜子，也不要每句话都反着执行。
代价写在这里：习惯镜像自拍的人会觉得别扭。

实现上有个不显然的坑：前置默认就是镜像的，而且「自动镜像为真时直接设 `isVideoMirrored`」会抛 ObjC 异常。
所以必须先 `automaticallyAdjustsVideoMirroring = false` 再设 `isVideoMirrored = false`，两行顺序不能换。
换镜头后 connection 会被重建，单次设置会漏，所以加了 `mirroringDirty` 兜底在第一帧补设。

### iOS：照拨真拨

`setManualExposure` 早就写好了，但**全仓 0 调用点** —— iOS 的「照拨」一直只是把数字念给你听，
而 Android 是真拨的。现在补上状态机（`ExposureAssist`）：

- 值没变就**一个相机 API 都不调**（避免每 500ms 抖一次相机）
- 在途只保留最新一条（避免 `setManualExposure` 与 `resumeAutoExposure` 争 `lockForConfiguration`）
- 离页 / 进后台 / 换镜头 / 关开关都会 `resumeAutoExposure`，不允许停在「开关亮着、相机在自动」
- **带锁时拒绝切 format/frameRate**，而不是内部静默解锁 —— 静默解锁会造成界面上看不出来的状态

### Android：自拍技法进入推送池（运行时条件）

`pushEligibleIds` 原来是静态排除：`byId.keys - BROWSE_ONLY_IDS - SELFIE_IDS`（75 条）。
保留这个无参版本（后置口径，老调用点语义不变），新增 `pushEligibleIds(includeSelfie:)`，
前置时 80 条。`PromptScheduler.setAvailableTipIds` 换池时会把不在新池里的当前卡撤掉。

### Android：翻转镜头时曝光回自动

曝光参数是**镜头级能力**，不能跨传感器搬。开着「本机写入」翻到前置，后摄的 ISO/快门照原样写进去，
若前置不支持 `AE_MODE_OFF`，bind 会降级成「仅预览」——用户点快门才发现相机废了。

所以翻之前先清手动参数，**并同步复位 UI**（5 个字段）+ 给一句可见提示。只复位引擎不复位 UI
会变成「界面说手动、相机在自动」，和 iOS 侧明确拒绝的那种状态是同一种病。

### Android：前置不再建议切长焦

`hasTele` / `equivFocalMm` 原来一直读后置档案，前置时会建议「切 2 倍拍人像」——
而前置的 2 倍是数码变焦，画质塌方。新增纯函数 `LensSignals` 统一出口，
`PromptSignals` 与 `TechSignals` 都改读它（后者不改的话，技法页照样会推「用长焦拍特写」）。

### CI：APK 产物扫描 + 隐私版本一致性

零网络的产物级保证此前**只覆盖 ipa**：源码门禁扫不到二进制，产物门禁只跑 iOS。
APK 里混进二进制网络 SDK，六道门禁一道都不会红。

新增 `scan-apk.sh`，三条判据：`lib/**.so` 白名单（穷举，一个都没有也红）、
`classes*.dex` 的网络 SDK 黑名单、`aapt2` 读 manifest 权限。

两个不显然的点：
- **`firebase` 不在黑名单里**。ML Kit 自己依赖 firebase-components / firebase-installations，
  真实合规包的 dex 里 `grep -F firebase` 命中 6 处。写进去 = 每个合规包都红。
- **同时也扫 debug 包**。release 开了 R8，`okhttp3` 会被重命名成 `a.b.c`，黑名单在混淆后的 dex 上基本失效。
  两个包互补：release 证明「发出去的包没有网络权限、没有陌生 .so」，debug 证明「依赖树里没混进联网 SDK」。

另新增 `check-privacy-version.sh`：Android 把政策版本编在**键名**里（`privacy_accepted_v1`），
改正文忘了改键名，老用户会静默沿用旧同意。现在核四处（正文文件名 / Android 键名 / `R.raw` 引用 / iOS `PrivacyText.version`）。

### ★ A2 判据改过一次 —— 这个过程值得记下来

第一次实现用 dex 字符串匹配，CI 一跑就红：debug 包的 dex 里有 `okhttp3` / `okio`。

查依赖树：`com.google.mlkit:image-labeling` → `vision-internal-vkp:18.2.3` → `okhttp:3.0.0` → `okio:1.6.0`。
**ML Kit 自带网络栈，删不掉**（删了场景识别就没了）。

我第一次的判断是错的：看到 `grep -c "^com\.squareup\.okhttp3\." mapping.txt` = 0，
就断定「R8 整块剥掉了」。实际是 **okhttp 3.0.0 的包名是 `okhttp3.*`**，用错前缀得到的是假绿。
用正确前缀数：

```
grep -c '^okhttp3\.' mapping.txt  → 84
grep -c '^okio\.'    mapping.txt  → 22
```

**发出去的 APK 里确实有 84 个 okhttp3 类 + 22 个 okio 类。** 这一点必须写在明处，
不能因为「它没被调用」就当作不存在。

所以判据最终这样定：
- **A2·r（权威）**：看 R8 `mapping.txt` 的**顶格类声明行**（不看内联帧，也不看任意子串 ——
  内联帧会把「方法被内联进别的类」误读成「SDK 还在」）。这才回答「它的类有没有留在包里」。
- **允许清单** `patterns/apk-network-allow.txt`：`okhttp3` / `okio` 在列，每条写明
  「来源坐标 + 删不掉的理由」，命中时打 `::notice::` —— **允许 ≠ 隐身**。
- **零网络的真正保证是 A3**：manifest 里没有 INTERNET 权限，Android 在 socket 层就拦住，
  **包里留着网络代码也开不了连接**。这句话写进了脚本文件头，因为必须一直说清楚：
  否则「允许清单」会慢慢变成自我安慰。


### 仍然缺什么（这一版没做，按优先级）

1. **iOS 参数建议的阻尼没接**。`IosParamBridge.recommend` 里 `current` 仍写死 `null`，
   照拨开着时每 500ms 按**绝对值**重算一次。场景稳定时没事，但「调上去 → 画面变亮 → 下拍说该压 →
   调下来 → 又说该提」这种闭环振荡是有可能的。要接真实 `ManualParams`，得同时改 Kotlin 签名与
   Swift 调用点，两处本机都编不了 —— 单独一版做，红了能单独回退。
2. **Android 一个既有 bug**：`onCameraReady()` 每次 bind 成功都会 `autoMode = false`，
   而手动档每写一次参数都触发 bind ⇒ 收敛循环停摆、按钮文案回落到「本机写入（可选）」，
   而相机其实还在手动。方向与第 1 条相反，但同样是「界面与实际不一致」，且**在 1.3.0 之前就有**。
3. **功能页在前置时仍给「拍人切到 46mm」**（`FeatureAdvisor` 在 shared，入参是 `DeviceProfile`，
   不知道当前是哪颗镜头）。要么给它加「当前镜头」入参，要么前置时加一句「以下建议基于后置主摄」。
4. **T22 真机标定仍未做**（CAL-1 场景映射 / CAL-2 四维分基线）。`VisionCalibrationCollector` 仍是零调用点。
5. **iOS 从未在真机安装过**。这一版新增的 Swift（前置切换、照拨状态机）同样只是「编译通过」。

## 1.2.0 (versionCode 38 / iOS build 6) - 2026-11-14 - 「两端对齐：补完单边缺的四块」

这一版没有新算法，补的是**两边不对称**的地方 —— 每一边都有对方已有、自己没有的东西。

### Android：补成长页

数据早就在写（每次拍照 `ScoreHistoryStore.append`），但 `activity_main.xml` 里
**没有任何历史控件** —— 用户拍了几十张，一次也看不到趋势。iOS 侧早就有这个页面。

新增第 5 个页签「成长」：首末对比卡 + 30 天参考分折线（`Canvas` 自绘，零图表库）。

三条口径逐字对齐 iOS：
- `firstTotal` / `bestTotal` 为 null → 印 `--`，**不印 0**
- `delta` 为 null → **整段不渲染**（既不印「+0」也不印「（--）」）
- 未测的记录**不进折线几何**，折线在那里断开，不连一条穿过未测点的斜线

19 个单元测试钉住「null 不印 0」，同时钉住「实测 0 分仍要印 0」—— 这两件事不能混。

### iOS：补隐私门 + 关于页 + 双清单（T16）

`ios/ShotTuner/Onboarding/` 之前**目录都不存在**。这是上架 App Store 的硬门槛，
也是本项目「照片不上传」这个核心资产的对外交代。

- 首次启动同意页；**未同意时不请求任何权限**
- 同意状态存的是**版本号**不是布尔值（政策升级能重新征得同意）
- 「暂不同意」→ 受限模式：四个非相机入口可用，相机与快门禁用
- 关于页可随时重看政策全文；双清单（个人信息收集 / 第三方共享）

### iOS：补技法图鉴解锁进度

Android 有「已解锁 N / 83 + 进度条 + 绿标」，iOS 只显示「共 83 条」。

- 解锁判定**完全复用 common 的 `shouldUnlock`**，Swift 侧零判定
- 落盘键与 Android 逐字对齐（`technique_dex` / `unlocked` / `last_unlock_date`）
- 分子与列表绿标同源，不可能出现「进度条说 12 条、列表亮 11 条」
- 解锁触发在**拍照那一刻**，不是打开图鉴页时补结算 —— 后者会把「打开册子」
  这个动作变成消耗当天额度的时机，切断「我这一张拍得好 → 解锁一条」的因果

### 修了一个可用性死角：相机权限被拒后无路可走

`permissionGate` 原来只有一个「申请相机权限」按钮。iOS 的权限弹窗一辈子只弹一次，
被拒之后只能去系统设置里开 —— 用户会永久卡死在一句提示上，
而技法图鉴 / 录像方案 / 功能页 / 关于页**一个都不需要相机**。

更不合理的是：受限模式（未同意隐私）反而给了四个入口。两个「进不了取景器」的状态
给了不对等的能力。现在两边入口完全一致。

### CI：补上 T21 缺的那一半 —— 产物二进制扫描

`tools/ci/scan-binary.sh` 之前**不存在**。也就是说「零网络」只保证**源码**干净：

> 现有 5 道门禁全部只扫文本。如果哪天引了一个二进制形式的第三方 SDK
> （xcframework / 预编译 .a），它带着自己的网络符号编进 ipa，
> **源码里搜不到任何特征串，门禁一道都不会红**。

新增 5 类判据（G4-a~e）：framework 白名单、遥测血统（原始字节 + `nm -u`）、
ATS 未放宽、entitlements 无网络、依赖清单落档。`test-gates.sh` 从 38 项加到 **47 项**，
每条都做了反向验证（注入违规必须红、注入 Foundation 自带符号必须绿）。

**exit code 有三档**：0 通过 / 1 违规 / **2 门禁自身出错**。
「没东西可扫」和「扫了没问题」必须能区分 —— 否则门禁会在它最该起作用的时候静默变绿。

## 1.1.2 (versionCode 37 / iOS build 5) - 2026-11-14 - 「iOS 接上场景识别」

**Android 无变化。** 这一版动的全是 iOS 侧。

### 补的是最后一个「门面补了但没人调」的洞

`VisionSceneDetector`（T11）和 `IosSceneBridge` 早就写完、也都编译通过，
但**两边都没人调**。于是 `ScoreCoordinator.sceneName` 恒为 `GENERAL`：

- 评分按通用场景算（夜景 / 逆光 / 人像三套专用阈值不生效）
- 照拨按通用预设给（`ParamRecommender` 的 PRESETS 只命中 GENERAL）
- 功能页只出通用建议，且拿不到「AI 看到 …」后缀
- `needsTripod` 只能传 `false`，「夜景长曝：别用手指戳快门」永不出现

**失效是静默的** —— 界面上看不出任何异常，只是所有建议都变得很"平"。

### 怎么接的：旁路，不动主链一行

`CameraSession.onFrame` 是**单槽**，`ScoreCoordinator` 已经占着（它的注释专门警告过：
谁再赋值就会静默杀死评分链）。所以没有去动那个槽，而是在**投递点**多开一个
显式命名的旁路槽 `onFrameTap`：两个消费者各占一个属性，谁也覆盖不了谁。

链路：`onFrameTap` → `SceneDriver.submit`（只转交，立刻返回）→
`VisionSceneDetector`（内部 ≤10fps 节流）→ `IosSceneBridge.classify`（融合留给 Kotlin）
→ 去抖 → `ScoreCoordinator.setScene`。

### ★ 最要紧的一条：`setScene` 不能每帧调

`setScene` 内部会 `gate.invalidate()`，会话代次 +1，**排队中的分析结果全部作废**。
每帧调一次的结果是：画面在两种场景间抖一下，评分就**永远落不了地** ——
界面上表现为「参考分一直不出来」，日志里什么都看不到。

所以 `SceneDriver` 有三道闸：
- **连续 3 次一致**才算数（约 0.3~0.6 秒，滤掉镜头扫过的一两帧）
- 两次切换**至少间隔 2 秒**（避免连续作废）
- 与当前值相同直接跳过（不白算，也不白触发）

### 为什么融合不写在 Swift 里

「人像优先于风景」那条规则刚在 1.1.1 修过，它在 Kotlin 的 `SceneClassifier` 里，
是**两端共用的一份实现**。在 Swift 里再写一遍就是第二份，早晚和 Android 分叉，
而且分叉后不会报错 —— 只会「同一张照片两端给的建议不一样」。

## 1.1.1 (versionCode 36 / iOS build 4) - 2026-11-10 - 「修两个真机上才看得见的错」

真机反馈两条，都是「代码看着对、用起来错」的那一类。

### ① 横屏时悬浮卡侧躺、用不了

**根因**：`CoachOverlay` 把窗口坐标系模型硬编码成了 `LOCKED_PORTRAIT`。

当初那套方向换算写得是完整的（`OverlayOrientation` 里两种模型、预旋转、拖动增量换算都有），
但它默认假设「Activity 锁 portrait 会把整个 display 一起锁住，所以悬浮窗的窗口坐标系仍是竖屏」。
真机不是这样：`portrait` 只约束**那一个 Activity 的窗口**，系统相机全屏且有焦点、请求横屏后
display 真的转了，而悬浮窗不属于任何 Activity，于是跟着 display 走。
这时再按 `LOCKED_PORTRAIT` 去「预旋转 R×90°」，就是在已经横过来的画面上又转了一次 —— 侧躺。

**修法**：切到 `FOLLOW_DISPLAY`（不预旋转、拖动增量不换算、宽度按逻辑宽算），
并把 `anchorFor` 补上模型参数 —— 它原来只看 rotation，切模型时这一处没跟着切，
横屏会跑成「画面正中」，正好压住主体。

**回归测试**：`followDisplayKeepsTopCenterInLandscape`（4 个 rotation 全覆盖）。

### ② 人像 / 风景识别精度不高

**根因是两条规则把最常见的户外人像判成了风景**，不是模型不行：

1. `AiVision.decide` 里写的是 `hasPeople && !hasSky -> 人像`。
   人在街上/海边、背景有天空时，条件不成立，掉进 `hasSky && hasNature -> 风景 0.93`。
   **而且风景给了 0.93、人像只有 0.74** —— 一旦判错，置信度反而更高，后面更难翻回来。
2. `SceneClassifier` 的融合规则是「AI 置信度 ≥ 0.85 才改判规则」。
   标签级人像只有 0.74~0.78，**永远够不到这条线**，于是规则（偏风景）赢。

**修法**：
- `decide`：`hasPeople -> 人像 0.76`，去掉 `!hasSky`。天空是背景，不是主体。
- `SceneClassifier`：标签级人像 ≥ 0.70 直接覆盖规则，来源标 `AI·人物`。
  理由是**错的方向更有害**：把风景判成人像只少两句风光建议，
  把人像判成风景则是整套建议都在讲错的对象。

**回归测试**：`SceneClassifierTest` 6 条，其中 `outdoorPortraitBeatsLandscapeRules`
做过反向验证 —— 把修复关掉后**只有这一条变红**（1/182），其余全绿，说明它精确钉住了这个 bug。

### 这一版没动的

`VisionSceneDetector`（iOS 侧）仍是 0 调用点；`setManualExposure` 仍是 0 调用点。
Android 侧的场景识别这次改的是判定规则，不是新功能。

## 1.1.0 (versionCode 35 / iOS build 3) - 2026-11-05 - 「iOS 补齐四块够不着的功能」

**Android：与 1.0.1 功能一致，无用户可见变化。** 这一版的 Android 包是重新构建的同源代码，
多出来的只是 `shared/src/iosMain` 下给 Swift 用的跨语言门面 —— 它们不参与 Android 编译，
R8 也碰不到。重出的理由是让产物与 tag 指向同一个提交。

**iOS：从「能看画面、能出分」变成「能拍、知道该开什么、有历史」。**

### 真正的原因：不是 UI 没写，是够不着

`shared/src/iosMain` 原来只有 4 个跨语言门面（`IosBridge` / `IosMissionBridge` /
`IosMissionDto` / `TechniqueDexBridge`）。commonMain 里那批「写完、有测试、Android 在用」的模块，
iOS 侧**一个函数都调不到** —— 这才是「iOS 版功能残缺」的真正原因。

### 补了四个门面

| 门面 | 打通的东西 |
|---|---|
| `IosFrameCache` | 全仓**唯一**的 `FrameStats` 缓存。没有它，Swift 要调建议就得自己传统计量，而 `FrameStats` 有 20 个必填字段 —— 只传被读到的 6 个、其余填 0，就等着某天有人多读一个字段时**静默拿到假 0** |
| `IosFeatureBridge` | 「这会儿该开什么」：光线 + 场景 → 该开夜景 / HDR / 人像 / RAW |
| `IosVideoBridge` | 8 种意图 → 分辨率 / 帧率 / 快门 / 码率 / 防抖 / LOG 方案 + 一键复制 |
| `IosGrowthBridge` | 参考分历史（环形 500 条）+ 首末与最佳对比 |
| `IosSceneBridge` | 融合场景判定，复用 common 的 `SceneClassifier`（不在 Swift 里重写第二份规则） |

### 新页面（入口已接）

顶栏那个圆按钮现在打开一个「更多」菜单，四条去路：
**这会儿该开什么** / **录像方案** / **参考分变化** / **技法图鉴**。

`FeatureView`（功能页）/ `VideoPlanView`（录像方案）/ `GrowthView`（成长页，折线自绘、零图表库）。

全 App 的 `.sheet` 收成了一个：原来图鉴单独挂了一个，再加三个就变成「同一节点四个 sheet」——
SwiftUI 同时为真时只有一个生效、且哪个生效不保证。收成 `.sheet(item:)` 之后
「同时只能开一页」由类型本身保证。

### 拍照 → 历史这条链

按快门那一瞬**冻结**一份分数快照，存进相册成功后才写一条历史。
两个「不能」：不能读实时 `coordinator.score`（拍照是异步的，回调回来画面已经又走了几帧，
读实时等于把「下一帧的分」记进这张照片）；不能在存失败时也记（一张没留下来的照片
不该算作一次练习）。

### 「照拨」：本产品名字的由来，终于接上了

取景器上的参考分面板多了一行：**`照拨  ISO 400 · 1/60 · 5200K · EV +1.3`**。

`ParamRecommender`（commonMain）一直能算出这四个值，Android 也一直有这块面板，
**iOS 侧却一次都没调过** —— 引擎在共享模块里，但没有跨语言门面，Swift 够不着。
于是「光影调参」在 iOS 上等于「光影打分」。

现在补了 `IosParamBridge`。三条口径都在 Kotlin 侧生成，Swift 只渲染：

- 快门吸附真实档位（给 `1/60`，不给 `1/63`）
- EV 显示 `±0` 而不是 `+0.0`，负号用 U+2212
- 摘要行与 Android 的 `tvParamsSummary` 逐字一致

顺带修好一个「已知缺失」：功能页的 `needsTripod` 原来是硬编码 `false`，
代价是「夜景长曝：别用手指戳快门」这条建议永远不出现。现在它从
`Recommendation.needsTripod` 搬过来，与 Android 同源。

### 这一版仍然缺的（列清楚，别当成有）

- **场景识别 `VisionSceneDetector` 仍是 0 调用点**，`IosSceneBridge` 也因此没人调 ——
  门面补了但没接线，结果和没补一样。当前 `sceneName` 恒为 `GENERAL`，
  夜景 / 逆光 / 人像三套专用规则**全部静默失效**（评分、照拨、模式建议都退到通用那支）。
  要接必须先改 `CameraSession.onFrame`（**单槽回调**，评分链已占用），
  或者从 `ScoreCoordinator` 的帧闭包里旁路一份 —— 但 `setScene` 会让会话代次 +1、
  作废排队中的旧结果，**每帧调一次会把评分饿死**，必须加滞回与最小间隔。
  风险高于收益，排在「CI 编译转绿」之后单独做。
- **手动曝光 `setManualExposure` 仍是 0 调用点**。照拨只给建议值，不会替用户拨。
- 水印开关只有「更多」菜单一个入口，没有独立设置页。
- 功能页拿不到「AI 看到 …」后缀（依赖上面那条场景识别）。

## 1.0.1 (versionCode 34 / iOS build 2) - 2026-11-05 - 「iOS 首次真正能拍」

**Android：与 1.0.0 功能一致，无用户可见变化。** 这一版的 Android 包是**重新构建的同源代码**，
只多了共享模块里给 iOS 用的扁平 DTO 与任务引擎的时间查询方法 —— 都不进 Android 的调用路径，
R8 会整条裁掉。重出的理由是让产物与 tag 指向同一个提交，不是修 bug。

**iOS：从「工程骨架」变成「能看画面、能出分」。** 1.0.0 的 iOS 包界面里写着
「本版本只搭骨架」，这一版把**取景与评分这条主链**接上了线：

- **相机取景接线完成**：`AVCaptureSession` + `AVCaptureVideoDataOutput` 取帧，
  预览层与覆盖层分离，覆盖层是透明 `Canvas`，不挡取景
- **四维参考分接线完成**：iOS 把 YUV420 三平面直接送进 `shared` 的同一份
  `FrameStatsCore → CompositionAnalyzer → ScoreBoard` 链路 —— 与 Android 是**同一份实现**，
  不是照抄一套。未测全时显示「参考分 --」，不印假数字
- **构图引导层**：三分线 / 中心十字 / 水平参考线 / 地平线倾角 / 主体标记 / 俯仰刻度六层。
  其中**后三层**（水平参考线、地平线倾角、俯仰刻度）挂 `hasReading` 闸门 ——
  冷启动还没读到画面时**一条线都不画**，而不是拿默认值画一条「你已经端平了」的绿线
- **实时直方图**：64 桶，`sqrt` 压缩动态范围（不压缩的话夜景会全挤在最左边一条）
- **首屏任务卡**：`MissionEngine` 与 Android 共用。Swift 侧每 400ms 送一次
  `now` / `roll` / `rollValid` 三个标量过去，判定、计时、文案全在 Kotlin。
  **频率必须 400ms 而不是跟着 10fps 走** —— 引擎内部是逐 tick 的 EMA 平滑，
  按 10fps 喂会让收敛快 4 倍，且两端分叉不会有任何报错
- **83 条技法图鉴**：与 Android 同源（`PhotographyBook`）

**⚠️ 这一版 iOS 仍然不完整，别当成功能对齐：**

- **没有快门** —— `CameraSession.capturePhoto(to:)` 写好了但没接 UI，**当前 iOS 包拍不了照**
- **场景识别没接线** —— `VisionSceneDetector`（466 行）写完了但零调用，场景恒为默认值
- **参数建议没接线** —— `setManualExposure` 零调用，ISO / 快门 / WB / EV 那套「照拨」建议还没进 UI
- **没有分数历史、没有录像页、没有关于页**

上面这些是 T17–T20，排在下一批。这一版刻意只验证「主链能编出来」——
6 949 行从未编译过的 Swift，一次验三件事不如一次验一件。

**零网络**：iOS 侧无 `URLSession` / `NSURLConnection` / `CFStream`，无第三方依赖
（无 CocoaPods、无 SPM），与 Android 同一条承诺。

**这一版最值得记的不是功能，是方法。** iOS 侧 6 949 行 Swift 在发布前**一次都没被编译过**
（开发机是 Windows，没有 Xcode；唯一能编的是 CI 的 macOS runner，按分钟计费所以攒着跑）。
Windows 上那 6 道 CI 门禁**一道都不编 Swift**，所以编译错误可以完整地躺在仓库里。

对策是**盲编译静态审计**：不靠编译器，靠读代码按八类高频错误逐条核 ——
不存在的类型（`Boolean`）、缺 `import`、`@MainActor` 隔离、`onChange` 形态、
`@Published` 可见性、`CaseIterable` rawValue 的可选性、Kotlin↔Swift 符号逐参数对照、
`Float` 与 `CGFloat` 不隐式提升。两轮审出 3 个确定性编译错误：

- `CameraSession` 里写成 `contains({...})` —— `Sequence.contains` 的两个重载
  分别是 `contains(_:)` 与 `contains(where:)`，省掉 `where:` 标签两个都匹配不上
- `ScoreCoordinator` 对 `split` 出来的 `Substring` 调 `trimmingCharacters` ——
  该方法只定义在 `String` 上
- `MissionModel` 用了 `ObservableObject` / `@Published` 却没 `import Combine` ——
  一个 import 决定整个任务卡功能能不能编译

另外抓出两条**不报错但会让功能静默失效**的：

- `updateMotion` 零调用 ⇒ `rollValid` 恒 false ⇒ 水平维度永远「未测」⇒
  **总分永远显示 `--`**。全程不崩、不报错、日志干净，肉眼回归抓不住
- 成绩卡把「四维不齐」标志在最后一米丢了 ⇒ 到位那一刻约 14/15 概率印出
  **偏低的假分数**。主面板守住了「未测就不印数字」这条线，成绩卡漏了

## 1.0.0 (versionCode 33) - 2026-10-29 - 「Android + iOS 双端」

**Android：功能完整版。** 横屏可用 + 数值口径修复。

**iOS：工程骨架 / 技术预览，不是功能版。** 本次一起发布的是**未签名 ipa**，
用来提前打通并验证这条链路 —— SideStore 侧载（免费 Apple ID，7 天重签）、
CI 出未签名 ipa 的流程、相机权限弹窗文案、`PrivacyInfo.xcprivacy`、零网络。
**iOS 版目前没有相机取景、没有评分、没有提示**，界面里明确写着
「本版本只搭骨架：相机取景与评分接入在后续批次」。


- **悬浮教练卡跟随物理方向**：横屏拍照时提示卡不再侧躺 —— 之前 MainActivity 锁死 portrait，
  而 Android 的方向请求是 per-display 的，**连带把同一 display 上的悬浮窗也锁成了竖屏**，
  系统相机转横屏而提示卡没转，用户根本读不了。现在悬浮窗自管方向：
  读 `Display.getRotation()`（物理旋转，不受方向锁影响）+ `Display.getRealSize()`（物理尺寸），
  横屏时内容预旋转、落位改居中、拖动增量做坐标系换算；**竖屏路径逐像素等价，零行为变化**
- **录屏画布等比例跟随物理方向**：原来画布尺寸取 `resources.displayMetrics`（受方向锁影响，
  永远是竖屏值），横屏时画面被塞进竖画布**留黑边**，黑边拉低平均亮度 → **夜景/日落判断跟着错**。
  现在按物理尺寸等比例缩放（横屏时 720×332，与屏幕同形，不留黑边），转屏时重建录屏管线
- **数值口径修复（用户可见）**：
  - `NumFmt` 舍入顺序从「先减整数部分再放大」改为「先放大再拆分」——
    旧写法会把双精度表示误差保留下来再放大 10 倍，「进光量差约 **1.2** 档」被输出成「**1.1** 档」
    （档位差一位 = 进光量差一档）。现与 `java.util.Formatter` 的 `%.Nf` 逐字一致
  - 大负数走科学计数法时不再丢负号（`-1e20` 曾输出成 `1.0E20`）
  - 负零归一（用户可见文案里不再出现「倾斜角 -0.00°」）
- **Locale 归一**：德语/法语区不再输出逗号小数点（`1,5` → `1.5`）。
  原用 `String.format` 走默认 Locale，是 **Android 版现存缺陷**，本次一并修掉
- 内部重构：算法内核迁入 `shared` KMP 公共模块（Android 与 iOS 共用同一份实现），
  单元测试迁入 `commonTest`（iOS 端复用同一份测试）

## 内部迭代记录（下列版本号**从未对外发布**，仅供追溯）

### 3.2.0 (versionCode 32) - 2026-10-29 - 「横屏可用 + 数值口径修复」

内容已并入上面的 1.0.0。

### 3.1.0 (versionCode 31) - 2026-10-20 - 「成长四件套」

- **G1 首屏任务卡**：取景时浮出**一条**当前可完成的任务 + 引导环灰→绿 + 到位震动 + 成绩卡；
  **不按快门也能得分**
- **G2 成绩水印**：成片右下角烧「光影调参 · 参考分 78 · 良好」，默认关闭、设置可开
- **G3 技法图鉴**：83 条技法的收集进度册子（有限可穷尽，是与竞品的差异化）
- **G4 分数历史**：每次拍照落盘四维分（`score_history.json`，环形 500 条），供成长曲线与首末对比

### 3.0.0 (versionCode 30) - 2026-10-20 - 「包名迁移 + 正式签名」

- **包名迁移到 `com.shottuner.app`** + 正式签名（此前是 `com.shottuner.app.debug` / 测试签名）
- 阶段 1 构建基建 + 阶段 2 合规 + 阶段 3 可靠性/可用性，**QA 五组（A–E）独立验证**
- 产物按历史命名规范归档到 `dist/ShotTuner-3.0.0-release.apk`（避免误传旧包）

### 1.9.0 (versionCode 19) - 2026-10-19 - 「沉浸 / 专业两档」

解决「一屏塞太多」的终极方案：不删功能，让默认档只留必要元素。

- `tvMode` 从「模式状态显示」改为「档位切换入口」，点击在 `沉浸 / 专业` 间循环，`SharedPreferences` key `ui_preset` 持久化，默认沉浸
- 沉浸档隐藏：四维明细 `tvScoreDetail`、`histogram`、构图细节 `tvCompose`、`llMoreActions` 整行（锁定/恢复自动/复制参数/怎么拨）、俯仰刻度、主体圈与目标交点
- 沉浸档保留：场景标签、教练提示条、参考分、三格参数 + 偏差、`tvAdvice`（手怎么动的唯一出口）、快门、缩略图、四页签
- `GuideOverlayView` 新增 `showPitchGauge` / `showSubjectMarks` 开关
- `tvMode` 不再显示「本机写入中 / 参数已锁定」（职责重复），改由 `btnMode` / `btnLock` 文案承担
- 档位只改可见性，不触碰提示调度器、不重置冷却、不改参数
- drawable 色值收口：`bg_chip` / `bg_thumb` / `bg_shutter` / `ic_app_icon` 的重复色值改用 `@color/st_*`

### 1.8.0 (versionCode 18) - 2026-10-19 - 「合并五个声音」

照片页曾有 5 处同时在说「现在该怎么做」（`tvTip` / `tvDetail` / `tvCompose` / `tvFraming` / 教练槽），用户每次要扫 5 遍。本版收敛：

- `tvTip` + `tvDetail` + `tvFraming` 三行合并为 `tvAdvice`（同一个 TextView 内用 Spannable 做两级字号：主句 13sp 粗 + 副句 11sp 灰），机位信息并入副句末尾
- `llCoachSlot` 从面板内移到取景区顶部（`top_toBottomOf=topBar`），紧贴画面；**无内容时 GONE 不占空间**；`tvCoachAction` 14sp 粗 2 行 + `tvCoachReason` 11sp 暗淡 1 行
- `tvCoachTag` 改为 8dp 色点（`bg_dot.xml` + `backgroundTintList` 按优先级上色），删除 `tvCoachDots`
- 参数区建立层级：快门 23→**26sp**（唯一不可逆的量）、ISO/色温 23→**20sp**、偏差 13→11sp + 符号配色、三格之间加 1dp 竖分隔线
- 数值变化高亮：值真变了才 setText，随后 200ms `alpha 0.6→1`（只动 alpha，避免 measure/layout 抖动）
- 按钮收敛：`btnMode` 与新增 `btnMore`（更多 ⌄）各占 50%，4 个低频按钮收进 `llMoreActions` 展开行，默认收起
- `panel` 加 `WindowInsetsCompat` bottom padding，系统导航栏滑出不压面板

### 1.7.1 (versionCode 17) - 2026-10-19 - 「UI 修复版」

QA 对 1.7.0 的独立验证查出 4 个 P1，本版全部回收（功能未变，纯修）：

- **P1-a 面板可能塌成 0 高**：`panel` 只有 `constraintBottom` 单锚点 + `0dp` + `percent` → 补 `constraintTop_toBottomOf="@id/topBar"`，并补 `constraintVertical_bias="1"`（双锚点后固定高度子 View 默认居中，不压底会从"贴着快门条"漂到屏幕中间）
- **P1-b 取景区不达标**：`percent 0.52 → 0.45`，360×640dp 小屏取景区从 30.8% 提到 38.6%（三档均 ≥ 验收线 34%）
- **P1-c 两个快门口径不一致**：屏幕快门在录像/功能/技法页也能拍，音量键却要求照片页 → 统一为「都只在照片页」，`applyShutterAvailability()` 挂在 `selectTab` + 拍照成功/失败三处回调（只挂 `selectTab` 会在拍照中切页后被点亮）
- **P1-d 复盘卡推走整页**：卡从内容容器 index 0 移到 index 2（页签之后），拍照不再把页签下推 100dp 再弹回
- P2-a 硬编码色值清零：`MainActivity` 18 处 + `GuideOverlayView`/`HistogramView`/`CoachOverlay` 13 处全部收进 `colors.xml`（`Color.parseColor` 与布局十六进制均零命中）
- P2-c 复盘卡显示时 `scrollTo(0,0)`，面板滚下去也看得见
- P2-b `bg_pill` 88% → 92%（纯白画面下 11sp 次要文本 4.46:1 → 达标）
- P2-f 网格黑底 40% → 50%（极亮背景下反差 1.71:1 → 1.90:1）
- P2-g `scaledDensity` deprecated → `TypedValue.applyDimension`

### 1.7.0 (versionCode 16) - 2026-10-19 - 「界面重构 P0」

依据 `docs/UI-v2-design.md`（对照 Google Material 3 Expressive 相机改版、vivo 模块化、相机 UX 十条反模式）做的第一批优化：

- **快门移出滚动面板**：新增底部固定 `llControlBar`，快门 56→72dp，任何时候都不会被滚走
- **面板高度改百分比**：`600dp` 硬编码 → `0.52 + min240/max560`，修掉「640dp 小屏上面板占 94%、取景只剩一条缝」
- **音量键快门**：`dispatchKeyEvent` 只拦 `VOLUME_DOWN`（`repeatCount==0`），功能页带开关，关掉后按键行为与未实现时完全一致
- **强光可读性**：新建 `colors.xml`；正文灰 `#5F6E77`(3.5:1) → `#7A8B96`(5.1:1)；`bg_panel` 80%→95%、`bg_pill` 70%→88%（透光才是强光下"有时清楚有时糊"的根因）
- **拍照反馈**：去掉「必须点确认」的 AlertDialog 与成功 toast，改为 90ms 白闪 + 180ms 缩略图飞入 + 面板顶部 5 秒自动收起的复盘卡；仅保存失败时 toast
- **构图网格线功能性修复**：白 18% 单描边在亮天空下不可见 → 黑 40% 底 + 白 35% 面的双描边，交点同步处理
- **删除 `installFramingLine()`**：原来靠「取父容器再插 view」实现，布局一改就静默失效；`tvFraming` 改为静态声明，机位信息不再动态插入

### 1.6.0 (versionCode 15) - 2026-10-17 - 「内建拍照 + 悬浮卡增强」

- 内建拍照：`CameraEngine` 新增 `ImageCapture` + `takePhoto()`，手动 ISO/快门通过 `Camera2Interop` 同步作用于拍照（预览手动档则成片同档，不再两张皮）
- 照片页新增圆形快门按钮（点按拍照、长按分享），拍照存系统相册 `Pictures/ShotTuner`，拍后弹四维参考分复盘
- 悬浮卡增强：建议 2→4 行、构图建议 2→3 行、新增参考分显示、卡片限宽 340dp 防窄屏溢出
- 新增 `FileProvider`（file_paths.xml）+ `WRITE_EXTERNAL_STORAGE` 权限，相册写入失败回退到缓存分享

### 1.5.0 (versionCode 13) - 2026-10-17 - 「技巧教练」

一次版本内的六个工作包（此前被误记成 versionCode 6/7/8/9/10/11 六行，实为同一版本）：

- P0-1：新增 `device/OrientationTracker.kt`，TYPE_ROTATION_VECTOR → pitch/roll，10Hz 输出 + 低通滤波
- P0-2：`GuideOverlayView` 叠加俯仰角刻度与「腰以下 / 45° / 90°」标记
- P0-3：新增纯 Kotlin `coach/FramingCoach.kt`（T01/T02/T04/T06）与 JVM 单测
- P0-4：`AiVisionResult` 补 faceCenterX/Y、faceBox、headEulerY，人脸框归一化到 0..1
- P0-5：逆光三步按序提示、夜景倒计时提示、两条专业模式 KNOW 卡
- P0-6：照片页新增一行「机位」提示，输入人脸 + 主体框 + 等效焦距

同版本内追加（技巧教练主体）：

- 技法库 39 → 83 条：新增 44 条（自拍 5 / 运镜 8 / 参数 3 / 避坑 4 / 人像 10 / 街头 2 / 风光 4 / 夜景 3 / 用光 3 / 食物 2），`TechCategory` 11 → 15
- 提示链路：`PromptEngine` 11 条规则 + `PromptScheduler` 状态机 + 教练槽 UI（500ms 独立循环，`elapsedRealtime`）
- 四维参考分（水平 25 / 曝光 30 / 构图 25 / 清晰度 20），未测维度显示「未测」而不计 0
- 功能页新增「提示密度」三档选择器（安静 / 标准 / 话多），`SharedPreferences` 持久化

### 1.4.0（内部迭代号） - 2026-10-17 - 补录：端侧 AI 场景识别、技法库与 39 条摄影技法（versionCode 5）
### 1.3.0（内部迭代号） - 2026-10-17 - 补录：构图分析、取景引导层与系统相机悬浮教练
### 1.2.0（内部迭代号） - 2026-10-17 - 补录：功能顾问、能力清单与品牌模式入口
### 1.1.0（内部迭代号） - 2026-10-17 - 补录：录像方案、帧率与 180 度快门建议
### 1.0.0（内部迭代号 · 与对外发布的 1.0.0 不是同一个） - 2026-10-17 - 补录：参数推荐、直方图与实时测光
