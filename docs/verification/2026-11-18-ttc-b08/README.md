# TTC-B08 共用编辑、删除与草稿验证（附件未含）

2026-11-18；schema16；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

- 六类备孕记录（月经、日常观察、排卵试纸、基础体温、同房、验孕）共用同一套编辑约定：编辑带 revision 并发校验、取消不写库、草稿按「记录类型 + 档案 + 记录/日期」隔离加密保存并在重新打开时恢复。
- 删除改为显式二次确认的软删除：`deletedAt` + revision+1 + 变更日志；原始日期、数值、单位、比较符与备注逐字保留，不做归零或改写成"正常"值；删除请求带独立幂等 ID，重复请求不二次删除也不重复提升 revision。
- 各类型删除的连带规则：体温删除同时释放当天的趋势主记录（不自动提升另一条）；日常观察删除把 `activeDate` 置空，使同一日期可以重新记录，同时保留原观察值与文本；月经删除后该区间不再参与重叠校验，可重新记录。
- 列表只展示未删除记录；删除后不进入任何统计或趋势点。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384，深色）：备孕相关 6 个测试类共 `OK (42 tests)`，164.189s（`regression-all-preconception.txt`），含 `PreconceptionEditDeleteUiTest` 6 项与 `PreconceptionDataTest` 10 项。
- 删除语义覆盖：确认对话框可取消且不改变记录；确认后 `deletedAt` 写入、revision 2、原始值不变；列表隐藏并回到空态；月经已删除区间可重新记录；体温主记录被清空且同一天另一条读数不受影响；观察删除释放当天并可新建；过期 revision 删除被拒且记录保持为最新值（`04-stale-delete-rejected.png`）。
- 草稿覆盖：编辑备注后取消，数据库仍为原始备注；重新打开时草稿值恢复（`01-draft-restored.png`）。
- JVM：62 类 385 项，0 失败/错误/跳过（`jvm-summary.json`）。lint：0 错误 31 警告（`lint-summary.txt`）。
- 重复执行命令：`./gradlew -g .gradle-user :app:assembleDebug :app:assembleDebugAndroidTest`、`adb shell am instrument -w -e class '…PreconceptionProfileUiTest,…PreconceptionDataTest' cn.yunji.journal.test/androidx.test.runner.AndroidJUnitRunner`。本机默认 `GRADLE_USER_HOME` 的镜像 init 脚本与 settings 仓库模式冲突，必须使用项目内 `-g .gradle-user`。
- 截图：`screens/` 3 张（草稿恢复、删除后列表、过期删除被拒），来自测试构建 `captureToImage`，不是真机像素验收。

## 未完成范围

B08 的**附件导入/查看与删除后处理尚未实现**：AttachmentEntity/ImportJob 目前只允许产检与药品归属，把备孕记录接入需新增归属列与 16→17 迁移、备份 schema 同步与资料回收规则；本轮未改动数据库版本，因此不勾选 B08。B04 的试纸照片、B07 的报告关联同属该缺口，B04–B07 仍不勾选。修复/回收站、跨档案资料共享和完整备份恢复（D02/D03）也未实现。未操作用户真实手机资料、未调试 TalkBack、未运行全量设备矩阵或正式 release 构建。
