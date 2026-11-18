# TTC-B01 数据存储与迁移验证

2026-11-18；开发数据库schema15→16；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

新增13张基础表：公共档案根、备孕详情/阶段历史、六类记录、体温主记录、附件关系、阶段关系、本机幂等请求。共用业务表指向公共根，旧pregnancyId列与原ID保持。迁移为安全替换依赖图，实际复制并重建12张表。

仓储实现新建档案、六类记录保存与更正、请求幂等、revision并发检查、归属和状态检查、日期/时区/夏令时、月经重叠、空值与十进制精度规则。症状与检测结果初始为空，实际记录不触发预测或自动转孕期。

## 证据与结果

- Room导出schema16；生成的101条迁移语句见migration-statements.json，源码PreconceptionMigration.kt。
- 桌面SQLite机械合成图：19张旧业务表所有测试行在迁移后保持，外键检查0问题；见migration-host-check.json。
- 正式debug与设备测试编译成功；JVM61类381项，0失败/错误/跳过；lint0错误31警告，见build-final.log、check-summary.json。
- API36、PAGE_SIZE=16384模拟器：`OK (16 tests)`，33.443s，无失败或Assume跳过，见device-result.txt。
- 设备范围：PreconceptionDataTest六项、PreconceptionMigrationTest两项、EncryptedDatabaseTest七项、DocumentImportTest历史schema1–14循环一项。
- 实际SQLCipher旧库按schema15创建，每张旧表有机械合成行，升级后Room结构校验通过；逐表数据对账、外键检查、原孕期ID、新备孕独立归属、错误密钥拒绝读取均通过。该机械图用于迁移保留验证，不冒充真实就诊业务样本。
- 失败路径：故意制造旧库缺失父记录，升级失败后版本仍15、原行保留、无care_profiles或临时迁移表，确认事务回滚。
- 仓储覆盖：全部记录类型保存、未知时刻无伪造午夜、空观察值、精确小数、重复保存、修改请求拒绝、过期revision、跨档案修改、区间重叠、主记录外键及试纸/血液指标隔离。

## 失败与修正

迁移最初逐表替换导致延迟外键计数在提交时失败，改为先复制完整临时依赖图，再逆序删除旧图及正序重命名；最终检查与提交通过。没有关闭外键约束绕过错误。

新增设备测试首轮因RoomDatabase不是Closeable而编译失败，改为显式try/finally关闭后通过；原失败日志保留build-first-failed.log。最后追加回滚测试的设备APK编译另见device-test-build.log。

## 未完成范围

这是B01基础数据任务验收，不是全部备孕功能验收。档案页面和六类记录页面、附件/回收/阶段流转、完整新增数据备份与恢复、选择性导出均待后续任务；不要使用现有只覆盖旧表的备份路径宣称新记录可换机恢复。未更新用户手机、未修改真实资料、未调试TalkBack，未运行全量设备回归或正式release构建。
