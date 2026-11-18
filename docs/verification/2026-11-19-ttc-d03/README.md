# TTC-D03 完整加密备份与恢复验证

2026-11-19；schema19（备份格式版本沿用 formatVersion=1，schemaVersion=19）；应用版本号未改变。

## 实现范围

- `LogicalSnapshot` 新增备孕数据：备孕档案、阶段历史、月经、日常观察、排卵试纸、基础体温、体温主记录、同房、验孕、以及「资料↔记录」关联行；旧备份缺少这些键时按空列表解码（默认值），旧版本 App 读取含新键的备份会被拒绝而不是静默丢弃。
- 快照捕获（`ObjectProtection.capture`）与回读校验（`SnapshotReadback.verify`）纳入全部新表；报告原件沿用既有对象保护与对象清单（`BackupManifest.objects`），备孕附件与其记录关联一同进入备份。
- 关系校验（`SnapshotRelations`）：
  - 档案、阶段历史、六类记录、体温主记录、资料关联的归属与唯一性；资料关联必须指向存在且归属一致的记录，且与原件 `preconceptionKind/RecordId` 一致；
  - 共用表（就诊、药品、方案、计划点、服药、指标、测量、日常备注、自定义提醒）的归属从「必须是孕期」放宽为「孕期**或**备孕档案」，与 schema16 以来的共用根模型一致；
  - 备孕档案 `convertedPregnancyId` 必须指向快照内孕期，且与 `CONVERTED` 状态一致（D01 关联可恢复）。
- 内容校验（`SnapshotContent`）覆盖新表的日期/时刻/时区/枚举/数值/配对规则（含试纸与血液验孕的不同字段集、体温干扰因素、同房可选时刻的三元一致性）。
- 恢复（`IsolatedRestore`）先在隔离库插入 care profile 根行，再按外键顺序写入档案、记录、体温主记录、共用表、原件与导入任务（保留 `preconceptionKind/RecordId`），最后写资料关联；完成后仍用 `SnapshotReadback.verify` 全表比对。
- 恢复预览（`RestorePreview`）新增「备孕档案」「备孕记录」计数，恢复页显示；提交/回滚/安全副本机制不变（失败不切换指针、不覆盖当前资料）。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384）：
  - `PreconceptionBackupTest` `OK (3 tests)`（`device-backup-roundtrip.txt`）：
    1. 完整备孕档案（档案+阶段+六类记录+体温主记录+就诊+药品+方案+自定义提醒+报告原件+资料关联）经 `LocalBackupArchive.write/verify` 与 `IsolatedRestore.withDatabase` 后逐表一致；care root 为 PRECONCEPTION；导入任务保留记录归属并重建为 READY；恢复后报告原件解密字节与原文件一致；
    2. 旧版 `schemaVersion=12` 备份（无备孕表）可正常恢复，新表为空；
    3. 资料关联指向缺失记录时，写归档前即被拒绝且不产生文件。
  - 备份/恢复回归 `OK (25 tests)`（`device-backup-regression.txt`）：IsolatedRestore、LocalRestoreAccess、MainRestoreCommit、RestoreGenerationDatabase、LargeBackupArchive、BackupProcessBoundary、SafetyCopyStoreDevice、SafetyCopyExporter、RestoreDeviceSettings 全部通过。
- JVM：62 类 386 项，0 失败/错误/跳过（含 `LogicalSnapshotTest` 的 schema 版本一致性与旧版本读取下限校验）。
- lint：0 错误 31 警告。
- 本任务为数据格式与恢复链路验证，界面仅新增两行恢复预览计数，未新增截图证据。

## 未完成范围

- 云端链路（`CloudSnapshotFetcher`/`CloudCommit`/保留策略）未单独做设备级联调；其快照载荷与本地归档共用同一 `LogicalSnapshot` 编解码与全套校验，但未用真实 WebDAV 端点回归。
- 备孕记录的回收站/彻底删除尚未纳入删除批次（B08 缺口）：当前软删除行会随备份保留并在恢复后仍为软删除，但没有「已彻底删除」墓碑语义。
- 选择性导出（D04）与日常备份定时器未覆盖备孕专属字段的展示清单。
- 未做真机跨设备实机换机演练（E02 覆盖）。
