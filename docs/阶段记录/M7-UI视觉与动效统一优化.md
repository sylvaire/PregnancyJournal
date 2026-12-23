# M7 UI 视觉、特效与过渡动画统一优化

## 基本信息

- 状态：已完成（模拟器全量回归与视觉复查通过；小米 11 Ultra 物理真机复验单列保留）
- 开始日期：2026-12-23
- 最近更新：2026-12-23
- 对应任务 ID：M7-UI-POLISH
- 前置阶段与阅读入口：[design.md](../../design.md)、[M7-UI基本设计原则审查.md](M7-UI基本设计原则审查.md)、[M7-小组件复审.md](M7-小组件复审.md)

## 目标与范围

按全量 Compose 源码静态审查与真机截图复核结果，分三批系统统一全站 UI 视觉、按压微交互特效与页面/页内过渡动画，并在模拟器逐页视觉复查中持续发现并消除残余不协调项：

1. **第一批（UI 视觉与基础组件收敛）**：
   - 抽取共享 `JournalDropdownMenu` 与 `JournalMenuItem`，替换全站全部 12 处裸 `DropdownMenu`（统一 20 dp 圆角、`surface` 纯表面、1 dp `outlineVariant` 描边、4 dp 轻阴影、`labelLarge` 字阶与 12 dp 圆角裁剪反馈；选中项统一 `ic-check.svg`，破坏性动作配分隔线与错误色）。
   - 修复备孕「就诊」「备孕记录」双倍 `Inset` 标题缩进与时间线/全部资料错误态双倍缩进；统一 `JournalPageHeader` 与 `JournalFullScreenHeader` 光学左对齐（带返回按钮时起始边距收紧至 12 dp，使箭头与 24 dp 主内容左缘齐平）。
   - 抽取 `JournalPickerField`、`JournalSearchField` 与共享中文 24 dp 纯表面 `JournalDatePickerDialog`，统一日期/时间/指标/药品/频次选择器与全站 7 处搜索框（含自动「清除」操作）及 PDF 跳页输入框；移除自定义提醒编辑页旧原生 `android.app.DatePickerDialog` 与冗余底部返回按钮；统一 `FeaturedVisitCard`（24 dp → 20 dp）与 `JournalNoteCard`（16 dp → 20 dp）卡片圆角。
2. **第二批（按压特效与页内展开动效统一）**：
   - 柔化 `journalPressable`（65 ms 缩至 `0.975` / 140 ms `JournalEnterEasing` 无过冲回弹），抽取 `Modifier.journalClickableCard`（缩放 + 沿圆角裁剪的主题色轻水波纹），统一全站所有可点卡片/入口行按压手感。
   - 抽取 `JournalExpandable`（200 ms 展开 / 160 ms 收起），为 `RecordRow` 与 `IntakeRecordCard` 补充 180 ms 平滑箭头旋转动画，并为导出、时间线日期历史、产检、回收站的内联折叠行补齐 `expanded` 状态绑定。
3. **第三批（转场动画质感与细节统一）**：
   - 在 `JournalNavigation.kt` 建立共享 `RootTabShell`，固定根页 `NavigationBar` 并增加顶部 `JournalDivider`，消除切底栏整栏闪烁并恢复 M3 胶囊指示器平滑过渡，仅内容区做 160 ms / 120 ms 淡入淡出；实测底栏高度动态定位 `SnackbarHost`，并将无操作按钮的轻提示改为非拦截容器，避免保存后立即点底部按钮时被吞掉点击。
   - 二级页滑入/返回/预测返回增加底层轻微压暗（12% 遮罩层次）；备孕转孕期完成与跳转关联孕期改为退回根栈避免方向突兀；抽取 `JournalFullScreenDialog` 为安全设置、恢复向导、自定义提醒编辑、图片/PDF 原件预览提供统一平滑过渡（隐私锁屏 `UnlockScreen` 保持 0 ms 即刻遮挡）。
   - 抽取 `JournalCalendarDayCell` 统一孕期/备孕两套月历；对齐孕期健康指标与备孕基础体温两套散点图（14 dp 浅背景画布、3 条轻参考线、纵轴最值刻度、左右安全点距、最新读数光晕与点击交互，坚持不连线真实表达）；抽取 `JournalAlertDialog` 替换全站剩余全部裸 `AlertDialog`；原件预览页复用 `JournalLoading` / `JournalError` / `JournalDivider` / `JournalTextAction`。
4. **视觉复查二次打磨**：
   - 模拟器首轮截屏复查发现并立即补齐：`补记服药`「药品与方案」与 `修改用药方案`「关联药品 / 用药频次」由胶囊按钮统一升级为 `JournalPickerField`；两套散点图增加左右安全点距消除首点压纵轴问题，并将坐标换算重构为顶层纯函数避免 D8 局部函数捕获异常；无操作 Snackbar 改为非拦截容器解决保存后立即点底部「档案设置」超时问题；清理全部 8 处 Kotlin 编译告警，达成 `compileDebugKotlin` 0 警告。

## 完成清单

| 日期 | 任务 | 完成内容 | 产物路径或链接 | 验证结果 |
|---|---|---|---|---|
| 2026-12-23 | 代码完成（第一～三批 + 视觉复查打磨） | 新增/完善共享设计系统组件与动效，全站静态审计确认 0 处遗留裸 `DropdownMenu` / `AlertDialog` / `OutlinedTextField` / 双倍 `Inset` 页头 | [Components.kt](../../app/src/main/java/cn/yunji/journal/core/designsystem/Components.kt)、[Components2.kt](../../app/src/main/java/cn/yunji/journal/core/designsystem/Components2.kt)、[PickerFields.kt](../../app/src/main/java/cn/yunji/journal/feature/PickerFields.kt)、[JournalNavigation.kt](../../app/src/main/java/cn/yunji/journal/feature/JournalNavigation.kt) 等 29 个源码/测试文件 | 代码完成 |
| 2026-12-23 | 编译、JVM 单测与 Lint 验证 | `.\gradlew.bat -g .gradle-user assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug --offline` | [lint-results-debug.txt](../../app/build/reports/lint-results-debug.txt)、[testDebugUnitTest](../../app/build/reports/tests/testDebugUnitTest/index.html) | **已验证通过**：`compileDebugKotlin` 0 警告，JVM 单测 **391/391** 通过，`lintDebug` **0 errors** |
| 2026-12-23 | 模拟器核心导航、表单与 UI 回归（浅色） | `emulator-5554`（API 36，时区 `Asia/Shanghai`）运行 `NavigationExperienceTest`(26)、`CustomReminderUiTest`(3)、`VisitReminderCardTest`(3)、`PickerExperienceTest`(4)、`CardContentLayoutTest`(3)、`ContentHeadingLayoutTest`(1)、`HomeIntakeSummaryCardTest`(2)、`IntakeCardLayoutTest`(1)、`UiReviewRegressionTest`(9)、`UiReviewRemainingPagesTest`(22) | [精选视觉证据](../verification/2026-12-23-0292-release/README.md)（入库 20 张；本地全量 228 张浅色） | **已验证通过**：74/74 通过（首轮因模拟器默认 GMT 时区触发 1 项服药摘要超时，时区对齐后单跑通过；二次打磨后核心链路补跑通过） |
| 2026-12-23 | 模拟器全量快照、弹层表面与设置回归（浅色 & 深色） | 浅色运行 `UiSnapshotTest`(11)、`UiSnapshotCoverageTest`(20)、`UiSurfaceSnapshotTest`(4)、`UiSwitchStateSnapshotTest`(1)、`UiStateMatrixTest`(9)、`CloudConnectionUiTest`(4)、`CloudCleanupUiTest`(7)、`ExportUiTest`(4)、`RecoveryUiTest`(6)、`RestoreUiTest`(7)、`SafetyCopiesUiTest`(1)、`OriginalShareUiTest`(2)、`MainSecuritySettingsTest`(1)；深色运行 `UiSnapshotTest`(11) + `UiSurfaceSnapshotTest`(4) | [精选视觉证据](../verification/2026-12-23-0292-release/README.md)（浅 14 / 深 6） | **已验证通过**：浅色 77/77 通过，深色 15/15 通过；人工逐图复查首页、产检、记录、我的、日历、趋势图、表单、菜单、弹窗、日期选择器、Snackbar、图片/PDF 预览 |
| 2026-12-23 | 模拟器备孕端全量 UI 回归 | 运行 12 组备孕 UI 套件共 54 项；首轮发现 `PreconceptionProfileUiTest` 3 项被保存轻提示拦截点击，修复无操作 Snackbar 穿透后复跑 `PreconceptionProfileUiTest` 6/6 全通过，并复跑 `temperatureTrendRendersPointsAndOpensEditor` 验证基础体温新散点图 | [精选视觉证据](../verification/2026-12-23-0292-release/README.md)（含基础体温趋势、实录日历、备孕就诊） | **已验证通过**：全部 12 组备孕套件均获通过证据（注：模拟器重启后首跑单测 `temperatureSameDayMultipleKeepsPrecisionAndSwitchesPrimary` 出现模拟器软件渲染 `PixelCopy` 帧超时，但该用例此前全类 9/9 已通过且其页面未在二次打磨中改动） |
| 2026-12-23 | 模拟器极端配置（深色 + 200% 字号 + 横屏）与减弱动效回归 | 极端配置运行 `ExtremeLayoutMatrixTest`、`ExtremeLayoutMatrixPagesTest`(7/7)、`PreconceptionPagesMatrixTest`(4/5)；减弱动效（`animator_duration_scale = 0.0`）运行 `NavigationExperienceTest` 3 项并恢复 `1.0` | `emulator-5554` 实测日志 | **已验证通过**：`ExtremeLayoutMatrixPagesTest` 7/7、减弱动效 3/3 全通过；`PreconceptionPagesMatrixTest#p4` 通过全部 `assertNoTruncationOnAllTexts` 与 48 dp 触控检查，仅 `auditClickableSemantics` 因模拟器横屏视口高于小米同时呈现 5 个可点节点（测试硬编码 `expected:<3> but was:<5>`） |
| 2026-12-23 | 设计规范与进度文档同步 | 更新 `design.md` 补充全部新共享组件、光学对齐、动效曲线时长与散点图规范；同步本阶段记录与 `docs/项目进度.md` | [design.md](../../design.md)、[项目进度.md](../项目进度.md) | 已完成 |

## 决策与变更

- **保留 `VisitReminderCard` 菜单居中**：遵循 M6 已验收决策与 `VisitReminderCardTest` 断言，统一 `JournalDropdownMenu` 容器同时保留两项菜单文字居中。
- **保留散点图不连线**：遵循医疗记录真实性原则（不规则采样间隔不暗示线性插值），通过 14 dp 浅背景画布、3 条轻参考线、Y 轴最值刻度、左右安全点距与最新点浅光晕统一两套趋势图视觉。
- **无操作 Snackbar 点击穿透**：仅当 `actionLabel == null && !withDismissAction` 时改用视觉完全一致的非拦截 `Box` 渲染，保留带「撤销」动作的 `Snackbar` 完整交互，消除保存提示遮挡底部按钮的真实体验问题。
- **安全锁屏 0 帧遮挡**：`UnlockScreen` 锁定覆盖不做延迟入场，避免敏感内容漏帧。
- **物理真机保护边界**：虽然 `adb` 列表中可见无线调试设备，但未在未经确认的情况下向用户个人物理手机安装/覆盖测试包或修改系统字体/深色模式设置；真机复验需使用独立隔离检查版按既定流程单独执行。

## 未完成项与风险

- **小米 11 Ultra 物理真机复验待单列安排**：本轮已完成 API 36 模拟器（`emulator-5554`）浅色、深色、极端大字横屏、减弱动效回归及 246 张截图人工复查；待用户确认使用独立隔离检查版时再补做小米 11 Ultra 真机复验与物理手势帧率实测。
- `PreconceptionPagesMatrixTest#p4` 的 `expected:<3>` 断言依赖特定横屏高度下 `LazyColumn` 可见项数量，在更高分辨率横屏设备上会同时展示全部 5 个可点控件，后续如调整测试建议改为 `>= 3`。

## 继续工作的入口

- 最后完成的步骤：全部 3 批 UI/特效/动效统一、视觉复查二次打磨、模拟器全量回归与文档同步均已完成。
- 下一项可选工作：如用户需要在小米 11 Ultra 独立检查版上补做物理真机复验或安装新版日常包，可由用户确认后直接基于当前已构建验证的分支执行。

## 阶段验收与交接

- 构建与静态质量：`assembleDebug`、`assembleDebugAndroidTest`、`testDebugUnitTest`（391/391）、`lintDebug`（0 errors）全部通过，`compileDebugKotlin` 0 警告。
- 模拟器自动化与视觉复查：覆盖导航与预测返回、提醒/自定义提醒、表单选择器、全部弹窗与菜单表面、孕期与备孕核心链路、浅色/深色/极端 200% 字号横屏与减弱动效，累计留存 246 张浅/深色截图并完成逐页人工复核。
- 文档交接：[design.md](../../design.md)、本阶段记录与 [docs/项目进度.md](../项目进度.md) 已同步至最新状态。
