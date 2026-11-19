# TTC-E03 视觉与设备验证

2026-11-20 执行；schema19；应用版本号未改变。全程隔离合成资料；真实手机（小米 shennong）虽已接入 adb，但**未在其上执行任何操作**。

## 配置矩阵与结果

| 配置组合 | 证据 | 结果 |
| --- | --- | --- |
| 普通字号 + 浅色 + 竖屏 | `regression-full-preconception.txt`（浅色基线，本目录） | 备孕全量 117 项通过（340.8s），旅程截图 `screens-light/`（创建/六类记录/更正删除/日历/就诊/用药/暂停/转入/撤销 10 张，浅色渲染） |
| 系统字体200% + 深色 + 横屏 | `device-extreme-matrix.txt`、截图 `screens-extreme/` | 新增 `PreconceptionPagesMatrixTest` 5 项通过（43.8s）：首页、记录六分区、实录日历、就诊列表+编辑表单、档案设置+暂停确认+转入确认、提醒设置+导出资料（含敏感开关） |
| 同上（既有页面回归） | `device-extreme-regression.txt` | 既有 `ExtremeLayoutMatrixPagesTest`+`UiStateMatrixTest` 15 项通过（92.8s），证明夹具重构未破坏原矩阵 |
| 深色 + 普通字号 + 竖屏 | 此前各轮全量套件（如 `../2026-11-19-ttc-e02/regression-full-preconception.txt`） | 已有证据沿用；本轮未重复 |
| 横屏（其余组合） | 未执行 | 见“未执行场景” |

极端配置 readback（执行时实测）：`font_scale=2.0`、`Night mode: yes`、`mCurrentRotation=ROTATION_90 mUserRotationMode=USER_ROTATION_LOCKED`；用例内 `assertExtreme()` 逐项复核。运行后已恢复基线：`font_scale=1.0`、`Night mode: no`、`ROTATION_0` + 自由旋转（`device-baseline-readback.txt`）。

## 本轮发现并修复的真实缺口

**D04 记录的导出页敏感开关当时并未真正落进界面**：E03 极端矩阵进入导出资料页时找不到「包含同房等敏感记录」——核查发现 D04 当轮只改了 `ExportController`（开关状态机与 JVM 用例）与投影服务，`ExportScreen` 的开关行、敏感分区禁用与备孕分区中文标签没有写入（此前文档描述与实现不符，属于记录失实，在此更正）。本轮补齐：

- `ExportScreen` 新增 `setSensitive` 参数与「包含同房等敏感记录」开关行（`export-sensitive`）；
- 范围卡片中敏感分区显示「同房记录（敏感，默认不导出）」标注，且未打开确认开关时复选框禁用；
- 新增 10 个备孕分区的中文标签（此前显示英文键名）。
- 同步更新 `ExportUiTest` 4 处与 `UiSnapshotCoverageTest` 1 处调用签名；导出相关回归 `device-export-regression.txt`（ExportUi/UiSnapshotCoverage/ExportSystemJourney/ExportServiceDevice/ExportSafWriter/SummaryPdf/PreconceptionExport）共 50 项中 49 项通过，1 项为 `ExportServiceDeviceTest.shutdown…` 并发关闭用例在批量负载下超时，单独重跑 `OK (12 tests)`（`device-export-service-rerun.txt`），判定为负载抖动而非回归。

## 顺带加固（测试侧，不改产品）

- `PreconceptionMedicationUiTest` 的方案行断言改为先等行文本出现（全量批次下数据流偶发慢一拍）；重跑全量 117 项通过。
- `PageMatrixBaseTest` 增加 `seedExtraArchives()`/`createPreferences()`/`createExportAccess()` 三个可覆写钩子（默认行为与原实现一致），使极端矩阵夹具可表达备孕归属与导出依赖；以既有矩阵 15 项全通过验证该重构无回归。

## 证据清单

- `device-extreme-matrix.txt`：极端配置 5 项。
- `device-extreme-regression.txt`：既有矩阵 15 项（同配置）。
- `regression-full-preconception.txt`：浅色基线全量 117 项。
- `device-export-regression.txt` / `device-export-service-rerun.txt`：导出回归 50 项（1 项负载抖动 + 单独重跑 12 项通过）。
- `device-baseline-readback.txt`：恢复基线后的配置读回。
- `screens-extreme/`：极端配置 22 张（新增备孕 8 张 + 既有矩阵 14 张；`pre-p3-visit-editor.png` 为失败运行的空文件已删除）。
- `screens-light/`：浅色旅程 10 张。
- JVM：62 类 387 项 0 失败（`jvm-summary.json`）；lint：0 错误 31 警告（`lint-summary.txt`）。

## 未执行场景（如实列出）

- **小米真机代表页面**：用户真实手机（23116PN5BC）通过 adb 接入本机，但按“不触碰用户真机”约束未安装、未运行、未截屏；OEM 字体/厂商桌面层验证未做。
- TalkBack 实际读屏与焦点顺序未做（按 D02 口径排除）；深色对比度量化未做。
- 横屏未在普通字号/浅色下单独枚举（仅作为 200%+深色+横屏组合覆盖）；200% 字体未在浅色下单独枚举。
- 多窗口/分屏、外接键盘输入路径未覆盖。
