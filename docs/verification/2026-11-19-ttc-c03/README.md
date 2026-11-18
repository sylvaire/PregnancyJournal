# TTC-C03 用药和补充剂复用验证

2026-11-19；schema17；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

- 共用业务表（`medications`/`medication_plans`/`medication_occurrences`/`medication_intakes`）此前只校验「存在未删除的孕期详情行」，因此备孕档案无法记录药品与方案。新增共享归属校验 `requireActiveCareRoot`：只要该 ID 对应未删除的孕期详情**或**未删除的备孕档案即可写入；两者都不是时拒绝。
- `MedicationRepository`（保存药品、保存方案、修改方案、状态变更）与 `IntakeRepository`（当日计划生成、表单读取、实际服用保存的父档案校验）改用共享校验；仍保留"药品与所属档案不匹配""方案与档案不匹配"等原有归属约束，跨档案复用药品会被拒绝。
- 「我的」根页原有「用药方案」「服药记录」入口在备孕档案下直接可用；导航从 `state.active?.id`（孕期详情）改为 `state.activeOwnerId`（当前档案根 ID），药品目录与新增方案/补记也改用同一归属。
- 空态文案由「请先创建或恢复孕期档案」改为档案中立表述，避免备孕用户被误导。
- 不新增任何药品/剂量建议；界面保持「记录医生交代的方案」「不提供补服或剂量建议」的既有文案。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384，深色）：
  - `PreconceptionMedicationTest` `OK (3 tests)`：备孕档案下保存药品→方案→实际服用，且**不存在孕期详情行**；`ensureDay` 在备孕档案下可运行；两个备孕档案的药品/方案互不可见，跨档案复用药品被拒绝；档案结束仍允许更正写入，档案软删除后写入被拒绝且已有药品保留。
  - `PreconceptionMedicationUiTest` `OK (2 tests)`：从「我的」进入用药方案可见备孕档案下的方案（无「请先创建或恢复档案」提示）、服药记录历史可见「已服用」；切换到另一个备孕档案后方案列表随归属变化。
  - 既有用药/服药回归 `OK (21 tests)`：MedicationRepository、IntakeRepository、IntakeCardLayout、HomeIntakeSummaryCard 均通过，说明孕期路径未被共享校验改变。
  - 备孕全量 `OK (72 tests)`，235.42s（`regression-full-preconception.txt`）。
- JVM：62 类 386 项，0 失败/错误/跳过（`jvm-summary.json`）。lint：0 错误 31 警告（`lint-summary.txt`）。
- 截图：`screens/` 2 张（备孕档案用药方案、服药历史），来自测试构建 `captureToImage`，不是真机像素验收。

## 未完成范围与提醒说明

- **备孕用药提醒尚未接入**：「提醒重建」目前只遍历状态为进行中的孕期档案，因此备孕方案不会产生任何通知——这是"没有串档通知"的证据，但不是"备孕提醒已正确隔离并可用"的验收；自主提醒与暂停属 C05。
- 备孕记录与用药尚未进入完整加密备份/导出（D03/D04）：当前 `SnapshotRelations` 仍要求方案的归属在孕期集合内，**制作包含备孕用药的备份会被拒绝**，因此不能据本轮宣称备孕用药可换机恢复。
- 未做备孕用药的 UI 像素验收与 TalkBack 调试，未操作用户真实资料。
