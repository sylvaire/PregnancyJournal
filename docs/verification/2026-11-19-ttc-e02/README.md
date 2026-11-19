# TTC-E02 完整操作流程验证

2026-11-19；schema19；应用版本号未改变。全程隔离合成资料，未使用真实手机数据。

## 覆盖的操作链（UI 真实交互）

`PreconceptionJourneyUiTest`（`OK (2 tests)`，`device-journey-ui.txt`，截图 `screens/01–10`）：

1. **创建备孕**：欢迎页 → 开始记录备孕 → 填写名称 → 创建档案。
2. **六类记录逐项录入**：月经（备注）、日常观察（经量=多）、排卵试纸（阳性）、基础体温（36.6）、同房（仅日期）、验孕（试纸阴性）；每类保存后返回记录页并逐项校验库内原值。
3. **更正与删除**：打开月经记录改备注保存（修订2）；打开试纸记录确认删除（软删除，原值保留），列表不再显示。
4. **查询**：今天页 → 实录日历，按日期聚合当日记录（`cal-day-<今天>` 存在）。
5. **就诊（共用表）**：就诊页 → 记录就诊或预约 → 孕前咨询 + 合成医院 → 保存预约（SCHEDULED）。
6. **用药（共用表）**：我的 → 用药方案 → 新增 → 药品名称 + 固定时刻 08:00 → 保存（DAILY_TIMES 方案，归属备孕档案）。
7. **暂停 → 恢复**：档案设置 → 暂停备孕（确认页）→ 状态 PAUSED → 恢复备孕 → 状态 ONGOING。
8. **转入孕期 → 撤销**：档案设置 → 转入孕期（末次月经取本档案实际开始=今天）→ 落到目标孕期首页（`home-list`，lmpDate=今天）；撤销关联 → 恢复 ONGOING、关联清空、目标孕期与就诊/方案保留。

## 备份换机与导出（同一旅程状态）

`PreconceptionJourneyBackupTest`（`OK (1 test)`，`device-journey-backup.txt`）：

- 用仓储镜像同一旅程状态（档案+六类记录+就诊+方案+服药记录+自定义提醒+报告原件+资料关联），走 **真实备份捕获路径** `ObjectProtection.capture`（含全部关系/内容校验）→ `LocalBackupArchive.write` → 密钥恢复校验 → `IsolatedRestore` 逐表比对；原件解密可读，care root 为 PRECONCEPTION。
- 导出投影：默认范围不含同房；显式确认后包含，体温 36.50 与原件行原样进入所选范围。

## 发现并修复的真实缺陷

- **共用编辑器草稿在备孕档案上丢失**：`JournalRepository.saveDraft` 对 medicationPlan/drug/intake/journalEntry/measurement/visit 的父档案校验原来要求 `dao.pregnancy(parentId)` 存在——备孕根不是孕期行，导致在备孕档案的用药编辑器中每次按键后的草稿落盘都失败（界面提示「草稿暂未保存，请返回编辑后重试」）。已改为接受「孕期或备孕」两种根；**只有已删除（墓碑）的父档案才拒绝**，父行不存在时保持旧版宽松行为（`EncryptedDatabaseTest.legacyDraftMove…` 的合成 id 契约不变）。
- 新增回归用例 `PreconceptionRuleCoverageTest.sharedEditorDraftsAcceptPreconceptionOwners`：备孕归属的用药/就诊草稿可保存，未知 id 仍允许（只有墓碑拒绝）。

## 顺带加固（测试基础设施，不改产品行为）

- 每次保存后的「已保存到本机」提示会盖住列表底部按钮：保存后先推进主时钟使提示过期，再继续点击（此前全量批次偶发「找不到 add-observation」即此因）。
- 用药编辑器保存按钮在软键盘之下：改为经 insets 控制器隐藏 IME 并确认不可见后再点击（此前点击落在键盘窗口上、保存从未触发，且该症状暴露了上面的草稿缺陷）。
- 数据流竞态：提醒列表的 `custom-reminder-row` 与转入页的 `convert-lmp-<date>` 选项均改为先等节点出现再滚动（全量批次两处偶发超时，单独重跑稳定通过）。
- LazyColumn 底部条目改用容器级 `performScrollToNode`（条目未组合时节点级 `performScrollTo` 会失败）。

## 证据与结果

- 旅程 UI `OK (2 tests)`；备份换机+导出 `OK (1 test)`。
- 草稿相关回归批次 `OK (84 tests)`（`device-journey-regression.txt`）：EncryptedDatabase、DocumentImport、JournalEntryRepository、MeasurementRepository、MedicationRepository、ProcessRecovery、BackupExporter + 新增规则用例 + 旅程用例。
- 备孕全量 `OK (117 tests)`（352.672s，`regression-full-preconception.txt`）。
- JVM：62 类 387 项，0 失败/错误/跳过。lint：0 错误 31 警告。
- 截图 10 张：创建、六类记录完成、更正/删除后、日历查询、就诊编辑、用药编辑、暂停确认、转入确认、转后孕期首页、撤销页。

## 未覆盖/说明

- 换机的 SAF 文件选择 UI 路径未在旅程中重复（由既有 MainRestoreCommitTest、BackupProcessBoundaryTest、RestoreDeviceSettingsTest 覆盖）；旅程中的换机以数据层完整归档往返完成。
- 就诊完成/取消/复诊与提醒设置细枝未在旅程中重复（C04/C05 已覆盖）。
- 真实手机（小米 shennong）已通过 adb 接入本机，但**未在其上执行任何操作**；全部验证仅在 emulator-5554 完成。
