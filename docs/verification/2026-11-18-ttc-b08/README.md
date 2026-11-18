# TTC-B08 共用编辑、删除、草稿与附件归属验证

2026-11-18；数据库 schema15→16→17；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

### 编辑、草稿与软删除

- 六类备孕记录（月经、日常观察、排卵试纸、基础体温、同房、验孕）共用同一套编辑约定：编辑带 revision 并发校验、取消不写库、草稿按「记录类型 + 档案 + 记录/日期」隔离加密保存并在重新打开时恢复；保存成功后清理对应草稿。
- 删除为显式二次确认的软删除：`deletedAt` + revision+1 + 变更日志；原始日期、数值、单位、比较符与备注逐字保留，不做归零或改写成"正常"值；删除请求带独立幂等 ID，重复请求不二次删除也不重复提升 revision。
- 各类型删除的连带规则：体温删除释放当天的趋势主记录（不自动提升另一条）；日常观察删除把 `activeDate` 置空，使同一日期可以重新记录；月经删除后该区间不再参与重叠校验。

### 附件归属（schema17）

- `attachments` 与 `import_jobs` 新增 `preconceptionKind` / `preconceptionRecordId`，与既有 `visitId`/`medicationId` 组成互斥的单一归属；`SnapshotRelations` 与导入校验都按"三选一"验证。
- 新增 `enqueueForRecord(kind, recordId, uris)`：导入前与每次写入都核对记录存在、未删除、所属备孕档案未删除；记录不存在时拒绝，不会产生无主附件。
- 导入完成后写入一行有序关联（`preconception_attachment_links`，kind+recordId+attachmentId+ordinal），记录编辑器按序显示"照片或报告"，点击进入既有加密预览（预览前先认证解密）。
- `linkAttachment` 允许把同一档案内已加密的原件共享给另一条记录（只加关联行，不复制文件）；`unlinkAttachment` 只软删关联行。跨档案关联被拒绝。删除记录只隐藏它自己的关联，原件与其它记录的关联保持。
- 数据库升级：16→17 为自动迁移（仅新增可空列），15→16 仍走原有 `PreconceptionMigration`；备份 `SCHEMA_VERSION` 同步为 17。
- 记录编辑器使用全站共用的加密资料管线，未新增明文临时文件路径；添加入口在已保存记录中显示，未保存记录不提供入口。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384，深色）：
  - 备孕全量 55 项 `OK (55 tests)`，181.447s（`device-full-preconception.txt`），含档案 6、月经 8、试纸 3、体温/同房/验孕 9、编辑删除 6、数据 10、迁移 2、附件数据 4、加密库 7。
  - 附件与迁移专项 `OK (6 tests)`，8.629s（`device-attachment-migration.txt`）。
  - 附件 UI 1 项 `OK (1 test)`（`device-attachment-ui.txt`），截图 `screens/05-record-attachment.png`。
  - 附件/备份/恢复受影响旧类回归 `OK (75 tests)`，91.898s（`device-attachment-regression.txt`）：DocumentImport、FileHandoff、OriginalShare、SessionCacheCleanup、RestoreGenerationDatabase、IsolatedRestore、MainRestoreCommit、ExportServiceDevice、LocalRestoreAccess。
- 迁移证据：schema15 机械图升级到 17 后旧 19 张业务表逐列（按旧 schema 列清单比对）保留、外键检查 0 问题、`import_jobs` 旧列值不变且新列为 null（`PreconceptionMigrationTest` 两项）。
- 附件证据：文件归属落在记录上（visit/medication 均为空）、关联行唯一且含 ownerId、预览解密后可读且关闭即删除临时明文；同一档案第二条记录共享后只有一行附件、卸载关联后原件与所有者关联不变；跨档案关联被拒；记录删除只隐藏关联；记录不存在或类型非法时导入被拒。
- JVM：62 类 385 项，0 失败/错误/跳过（`jvm-summary.json`）。lint：0 错误 31 警告（`lint-summary.txt`）。
- 重复执行命令：`./gradlew -g .gradle-user :app:assembleDebug :app:assembleDebugAndroidTest`、`adb shell am instrument -w -e class '…PreconceptionAttachmentTest,…PreconceptionMigrationTest' cn.yunji.journal.test/androidx.test.runner.AndroidJUnitRunner`。本机默认 `GRADLE_USER_HOME` 的镜像 init 脚本与 settings 仓库模式冲突，必须使用项目内 `-g .gradle-user`。
- 截图：`screens/` 4 张（草稿恢复、删除后列表、过期删除被拒、记录内附件），来自测试构建 `captureToImage`，不是真机像素验收。

## 未完成范围（因此 B06/B08 暂不勾选）

- 备孕记录与其附件尚未接入全局回收站与彻底删除（删除批次只覆盖旧孕期/用药资料），也未接入结构化导出与摘要（D04）和完整备份快照（D03）。因此"删除及导出遵循敏感记录规则""删除后处理"只有软删除部分有证据。
- 独立的只读详情页未做：当前详情即编辑页，列表行可直接进入；若后续要求只读详情需按 Ardot 补设计再实现。
- 未做附件替换、原件导出到外部、缩略图墙；未操作用户真实手机资料、未调试 TalkBack、未运行全量设备矩阵或正式 release 构建。
