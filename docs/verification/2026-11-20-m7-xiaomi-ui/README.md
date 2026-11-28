# 小米 11 Ultra 全界面复核证据

设备为 M2102K1C（star），Android 13。使用独立测试应用与合成档案。截图及页面标签文本均来自本轮设备操作。带有返回副标题的截图用于记录调整前的界面。

## 已到达的页面

| 页面 | 证据 | 观察 |
|---|---|---|
| 欢迎 | [调整前](welcome.png)、[调整后](welcome-after.png) | 标语和介绍卡挤占首屏，已移除。两个入口移动到标题下 |
| 孕期、备孕建档 | [孕期](pregnancy-create.png)、[备孕](preconception-create.png) | 两个入口均到达对应表单。孕期表单重复解释日期可选与返回动作，相关代码已精简 |
| 备孕主导航 | [今天](preconception-home.png)、[就诊](preconception-visits.png)、[记录](preconception-records.png)、[我的](preconception-profile.png) | 四个标签实际切页。检查「我的」时发现副标题重复下面的分组内容，已删除副标题 |
| 共用设置入口 | [档案](archives.png)、[用药](medications.png)、[服药](intakes.png)、[回收站](trash.png)、[安全](security.png)、[云盘](cloud.png)、[本地备份](backup.png) | 打开首屏。恢复密钥遗失与密钥有效性说明会影响决策，保留在评审范围内 |
| 孕期主导航 | [今天](pregnancy-home.png)、[产检](pregnancy-visits.png)、[记录](pregnancy-records.png)、[我的](pregnancy-profile.png) | 保存合成孕期档案后实际切页。去掉首页标题标语及产检页重复介绍 |
| 孕期下钻 | [健康指标](pregnancy-measurements.png)、[全部资料](documents.png)、[产检日历](prenatal-calendar.png)、[预约编辑](prenatal-editor.png) | 确认页面及编辑入口可达，留存空态和字段布局 |
| 其他设置入口 | [导出](export.png)、[提醒](reminders.png)、[恢复](restore.png) | 确认首屏可达，未执行实际导出、通知调度或恢复 |
| 备孕下钻 | [实录日历](preconception-calendar.png)、[月经](record-period.png)、[排卵试纸](record-lh.png)、[体温](record-temperature.png)、[同房](record-intimate.png)、[验孕](record-test.png)、[观察](record-observation.png) | 最终真机验收包可打开各编辑器，日期、结果和业务操作标签有据可查。此次验证表单可达与布局 |
| 最终包复验 | [首页](final-pregnancy-home.png)、[产检](final-pregnancy-visits.png)、[我的](final-profile.png)、[建档](final-pregnancy-create.png)、[返回后的档案页](final-archives-return.png) | 最终独立包更新后检查标题及精简表单。通过语义名点击返回，正确回到档案页 |

## 验证限制

Compose 仪器测试 APK 可安装。首页截图用例启动后未返回结果，已停止独立测试进程，随后用真机 UI 结构与截图完成当前走查。底部导航标签子节点在小米的层级输出中返回零面积，使用可点击父节点可正常导航。

默认安全构建及测试包编译均通过，JVM 387 项通过，lint 0 错误、31 警告。模拟器自动回归首轮发现首页标题子节点合并到可点击父节点后，原定位无法识别。导航测试改用既有父节点标识，大字检查继续在未合并结构中定位标题。修订后 [11 项快照回归](emulator-regression-rerun.txt)全部通过。
