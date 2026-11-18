# TTC-E01 规则与迁移兼容自动化验证

2026-11-19；schema19；应用版本号未改变。

## 覆盖范围

| 验收点 | 证据来源 |
| --- | --- |
| 日期与未来日期拒绝、闰年、区间包含 | `PreconceptionRulesTest.actualDateRejectsFutureAndInvalidDates`、`periodsUseInclusiveDatesAndUnknownEndRemainsOpen`（JVM，随 `:app:testDebugUnitTest`） |
| 时区与夏令时：不存在的本地时刻拒绝、折叠时刻必须显式偏移、记录用自身时区且未来瞬间仍拒绝 | `PreconceptionRulesTest.daylightSavingGapIsRejectedAndFoldRequiresExplicitOffset`、`recordDateUsesItsOwnZoneAndFutureInstantStillFails` |
| 重叠区间与未结束区间 | `PreconceptionRulesTest.periodsUseInclusiveDatesAndUnknownEndRemainsOpen`；设备：`PreconceptionDataTest.conflictingPeriodsAndDailyObservationsRollbackWithoutHalfRecords` |
| 同日多条（试纸/同房/验孕各多条、体温同日多条保留且主记录切换、观察每日一条） | 新增 `PreconceptionRuleCoverageTest.sameDayMultipleSpecimensAndTestsAllRemainDistinct`、`temperaturePrimaryMovesWithoutLosingEarlierSameDayMeasurements` |
| 单位与精度（体温 2 位小数、检验值 6 位小数与比较符、干扰因素未知/未选区分） | `PreconceptionRulesTest.temperaturePrecisionIsPreservedWithoutFloatingPoint`、`factorsDistinguishUnknownAndExplicitNone`、`labComparisonAndExactDecimalArePreserved` |
| 档案隔离（跨档案编辑、跨档案资料关联、共用表归属、care root 类型） | `PreconceptionDataTest.saveRequestsAreIdempotentAndRevisionsRejectStaleOrCrossOwnerWrites`；新增 `PreconceptionRuleCoverageTest.recordsAndReportOriginalsCannotCrossArchives`、`sharedRowsRejectForeignArchiveOwnership` |
| 迁移兼容（schema15→19、旧行保留、失败回滚与版本不前进、密文非明文） | `PreconceptionMigrationTest` 2 项 |
| 备份兼容（schema12 旧备份可恢复、完整备孕往返、悬空关联拒绝） | `PreconceptionBackupTest` 3 项 |
| 既有孕期数据不损坏 | `PreconceptionMigrationTest.encryptedSchema15GraphMigratesWithAllOldRowsAndNewOwnershipIntact`（逐表比对旧行）与 `PreconceptionDataTest.profilesHaveIndependentIdentityAndLegacyPregnanciesRemainPregnancies` |

## 证据与结果

- 新增设备测试 `PreconceptionRuleCoverageTest` `OK (4 tests)`（`device-rule-coverage.txt`）：
  - 同一天两条试纸、两条同房（可无时刻）、两条验孕各自独立；观察同日第二次保存被拒且不产生重复行；
  - 同日两次体温都保留，后一次成为主记录，编辑前一条可把主记录切回，数值不合并；
  - 跨档案编辑/关联被拒；资料原件只在所属档案内可共享，解绑不删除加密原件；
  - 共用表（就诊、药品）不能改挂到另一个 care root；孕期与备孕根类型保持分离。
- 规则相关回归批次 `OK (31 tests)`（`device-rule-batch.txt`）：规则覆盖 4 + 数据 10 + 迁移 2 + 备份往返 3 + 提醒 6 + 编辑删除 UI 6。
- JVM：62 类 387 项，0 失败/错误/跳过（含 `PreconceptionRulesTest` 全部规则用例）。
- lint：0 错误 31 警告。

## 未覆盖/说明

- 时区数据库取自设备 JVM（`America/New_York`、`Asia/Shanghai` 已覆盖 DST 空档与折叠），未穷举全部 IANA 时区。
- 迁移测试覆盖 15→19 的自动链与失败回滚；更早 schema 的备份读取以 `OLDEST_READABLE_SCHEMA=12` 校验，未逐一构造 12–14 的数据库文件。
- 规则正确性不等于 UI 可达性；交互路径由 E02 完整操作流程覆盖。
