# 孕迹 App 设计指南

给维护孕迹 Android UI 的开发者和编码智能体使用。新增或修改页面前先查本指南，再对照同类页面及共享组件。本文记录当前实现和后续设计约定，具体参数以所链接的源码为准。文档结构参考 [Awesome DESIGN.md](https://github.com/VoltAgent/awesome-design-md#whats-inside-each-designmd)。

## 1. 视觉风格

暖白画布、深绿文字、低饱和绿和圆润表面。用字号、留白和卡片分组建立层级，优先让用户看见记录值、当前状态和下一步。备孕与孕期共享配色、页头、卡片和操作层级，各自展示对应的记录内容。

## 2. 颜色与用途

从 `MaterialTheme.colorScheme` 读取语义色。应用通过 `PregnancyTheme` 跟随系统深浅色。下表可用于评审和设计交接，避免在业务页面复制十六进制色值。

| 用途 / 角色 | 浅色 | 深色 |
|---|---|---|
| 页面背景 `background` | `#F7F8F3` | `#141D17` |
| 普通卡片 `surface` | `#FFFFFF` | `#1D2921` |
| 主文字 `onSurface` | `#223C32` | `#E3EADF` |
| 次要文字 `onSurfaceVariant` | `#5F7166` | `#B9C8BB` |
| 主操作 `primary / onPrimary` | `#356B53 / #FFFFFF` | `#A5D0B3 / #173D2A` |
| 强调容器 `primaryContainer / onPrimaryContainer` | `#E7F0E6 / #356B53` | `#294C39 / #D5EBD8` |
| 控件描边 `outline` | `#788A7D` | `#8A9D8D` |
| 弱描边 `outlineVariant` | `#DDE4DA` | `#405647` |
| 错误 `error / onError` | `#A44238 / #FFFFFF` | `#F2B8B5 / #601410` |
| 错误容器 `errorContainer / onErrorContainer` | `#FCECE7 / #A44238` | `#8C1D18 / #F9DEDC` |
| 日常备注卡 `LocalNoteCardColors` 背景 / 文字 | `#FAEAD8 / #80582C` | `#3A2E1F / #F0D5B4` |

绿色标识主要操作或选中项，红色用于错误和高风险操作。状态同时有文字和语义，颜色只作辅助。

## 3. 字体与信息层级

使用系统无衬线字体 `FontFamily.SansSerif`。字号和行高均为 sp，随系统字体设置缩放。

| Token | 字号 / 行高 | 字重 |
|---|---|---|
| `displaySmall` | 40 / 60 | Bold |
| `headlineMedium` | 28 / 42 | Bold |
| `titleLarge` | 20 / 30 | Medium |
| `titleMedium`、`labelLarge` | 16 / 24 | Medium |
| `titleSmall`、`labelMedium` | 14 / 21 | Medium |
| `bodyLarge` | 16 / 24 | Normal |
| `bodyMedium` | 14 / 21 | Normal |
| `bodySmall`、`labelSmall` | 12 / 18 | Normal |

页头用标题建立位置感，卡片突出记录名称和关键值。日期、单位和必要状态放在对应数据附近。长药名、文件名和标签允许换行，关键内容避免省略。

## 4. 组件

| 组件 | 用法与规格 |
|---|---|
| `JournalPageHeader` / `JournalFullScreenHeader` / `PageHeader` | 二级页与全屏页统一标题与返回；带返回按钮时起始边距收紧至 12 dp，使返回箭头与页面 24 dp 主内容光学左对齐。首页页头承载问候与档案入口。仅在副标题提供独有信息时使用。 |
| `JournalButton` / `JournalSecondaryButton` | 主操作使用实底，次操作使用描边，圆角 26 dp。按钮用动作命名，如「新建产检预约」「保存服药记录」。 |
| `JournalTextAction` / `JournalDangerButton` | 就地操作使用文字按钮，文字操作最小高度 48 dp。危险操作要指出对象和后果，并使用现有确认流程。 |
| `JournalTag` | 筛选或状态切换，圆角 12 dp、最小宽 64 dp、最小高 48 dp。选中态应可从语义树读取。 |
| `JournalCard` / `RecordRow` | 20 dp 卡片圆角。普通卡用 `surface`，重点卡用主题强调容器。记录行由主标题、按需显示的副标题及语义图标组成；展开/收起行传入 `expanded` 状态以获得 180 ms 平滑箭头旋转。 |
| `JournalField` / `JournalSearchField` / `JournalPickerField` | 统一 16 dp 圆角、最小 56 dp 高的表单族：`JournalField` 用于文本输入，`JournalSearchField` 用于搜索并自动提供「清除」按钮，`JournalPickerField` 用于下拉/日期/时间等点击选择项（1 dp `outline` 描边、16 dp 内缩、主次文字层级与尾图标）。 |
| `DateField` / `JournalDatePickerDialog` / `RecordTimeField` / `JournalTimePicker` | 复用基于 `JournalPickerField` 与 24 dp 纯主题表面弹窗的日期、时间选择体验。保留确定、取消及原有回写规则。 |
| `JournalDropdownMenu` / `JournalMenuItem` | 全站唯一下拉菜单容器：20 dp 圆角、`surface` 纯表面（无 tonal 灰雾）、1 dp `outlineVariant` 描边与轻量阴影；菜单项统一 `labelLarge` 字阶与 12 dp 圆角裁剪反馈，当前选中项配 `ic-check.svg`，破坏性动作单独用分隔线隔开并标 `error` 色。 |
| `JournalAlertDialog` / `JournalFullScreenDialog` | 确认弹窗统一 24 dp 圆角、纯 `surface` 容器、48 dp 最小按钮高度，不可逆/删除类确认按钮使用 `confirmDanger = true`；全屏模态页（安全设置、恢复、自定义提醒编辑、原件预览）统一平滑淡入上浮/缩放过渡，隐私锁屏除外（保持 0 ms 即刻遮挡）。 |
| `JournalCalendarDayCell` / `JournalExpandable` | 月历日期格统一 12 dp 圆角、48 dp 最小高度、160 ms 选中色过渡、「今天」`outline` 描边与 5 dp 状态点；页内折叠/展开统一使用 `JournalExpandable`（200 ms 展开 / 160 ms 收起）。 |
| `JournalCheckboxRow` / `JournalSettingRow` | 用整行承载可切换选项，让标签与选中状态归属于同一操作。 |
| `JournalEmptyState` / `JournalError` / `JournalLoading` | 空态、失败和加载分别表达。无搜索结果可提供「清除搜索」，缺少前置记录时提供进入相应流程的入口，失败时按需提供重试。 |
| `DesignIcon` | 复用项目图标，默认 24 dp，随主题着色。同一语义保持一致，不同动作使用易区分的图标。纯图标操作提供可访问名称。 |

## 5. 布局、表面与动效

- **统一按压反馈**：全站可点击卡片与入口行统一使用 `Modifier.journalClickableCard`（65 ms 轻按缩至 `0.975` / 140 ms 无过冲回弹 + 沿控件圆角裁剪的主题色轻水波纹）。自定义圆角控件必须在交互修饰符之前裁剪，让背景、描边和按压反馈共用同一形状。
- **页面与页内过渡动效**：
  - 根页切换：底部 `NavigationBar` 固定在共享根壳并配顶部 `JournalDivider`，切换底栏不闪烁、保留 M3 指示器平滑过渡，仅内容区做 160 ms / 120 ms 淡入淡出。
  - 二级页推进/返回：270 ms 水平滑入滑出，底层页面同步 1/4 视差位移与轻微压暗（12% 遮罩感），预测返回（Predictive Back）保持同向连续反馈。
  - 全屏模态与页内展开：`JournalFullScreenDialog` 提供轻上浮淡入（设置/表单/恢复）与缩放淡入（原件预览）；页内详情折叠统一 `JournalExpandable`（200 ms / 160 ms）+ 180 ms 箭头旋转。隐私锁屏覆盖始终 0 ms 即刻遮挡，不做延迟入场。
- **轻提示与底栏安全区**：根页底部 `SnackbarHost` 按底栏实测高度上浮 8 dp；无操作按钮的保存提示不拦截底层按钮点击，带「撤销」等交互动作的提示使用可点 `Snackbar`。
- **散点趋势图规范**：孕期健康指标与备孕基础体温均保留真实原始散点（不连线暗示插值），统一使用 14 dp 浅背景画布、3 条轻水平参考线、纵轴最值刻度、左右安全点距、最新读数浅光晕强调，并支持点选打开对应原始记录。
- 页面常用水平边距为 24 dp。优先沿用页头及列表现有的内边距，避免子组件和页面重复缩进。
- 用背景、普通表面与强调表面区分层次。使用同组间距和弱描边组织信息，弹窗与菜单沿用主题容器和已有组件。
- 产检列表优先展示最近一场预约的日期、时刻、项目与地点，其余预约用紧凑行（统一 20 dp 卡片圆角）。「时间待定」是有效状态，有填写时才展示准备事项。
- 两套首页沿用共同的页头和快捷入口层级。首页保留按本地日期轮换的标语。欢迎页保留已确认的标语卡；介绍卡不承担状态或操作，已按最新决策移除，本机加密与无需注册账号的说明放在页脚，三个建档入口保留。

## 6. 文案、适配与实现检查

- 让状态旁边就有下一步。用「还没有用药方案」配合「添加用药方案」，省去解释禁用按钮的句子。文件限制放在添加资料弹窗，导入进度留在资料列表。
- 保留影响决定的内容，例如数据保留、权限、隐私、删除与恢复后果。历史时区等追溯信息使用可读名称，显示格式与存储格式各自沿用现有规则。
- 用 dp 布局和 sp 排版。窄屏、大字号或横屏中让操作组换行、表单滚动，确保保存、取消和返回可达。交互目标以至少 48 × 48 dp 为目标。
- 新页面优先复用现有主题和组件。自动化优先使用稳定定位标识、操作语义和状态，避免依赖每日变化的标题。为返回、图标按钮和选中状态保留可读取的语义。
- 改动涉及界面时，检查浅色、深色和 200% 字号加横屏。按流程核对正常、空态、加载、失败与返回。使用小米 11 Ultra 独立检查版与合成数据做真机复验，分别记录模拟器与真机结果。

## 7. 源码与开发提示

- [颜色与字体](app/src/main/java/cn/yunji/journal/core/designsystem/Theme.kt)
- [按钮、导航页头、卡片和图标](app/src/main/java/cn/yunji/journal/core/designsystem/Components.kt)
- [表单、设置、错误和文字操作](app/src/main/java/cn/yunji/journal/core/designsystem/Components2.kt)
- [日期与时间选择](app/src/main/java/cn/yunji/journal/feature/PickerFields.kt)
- [产品设计方案](docs/APP设计方案.md) · [界面减负决策](docs/阶段记录/M7-界面减负复核.md)

给后续开发的提示词：先读根目录 `design.md`，从同类页面选择现有组件与状态模式。用主题角色组织深浅色，用信息层级和明确的操作替代重复解释。提交时说明复用的组件、保留的业务路径与实际验证覆盖。
