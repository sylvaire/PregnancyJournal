# TTC-B02 备孕档案与入口验证

2026-11-18；schema16；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

- 欢迎页新增「开始记录备孕」入口，创建表单只要求档案名称、开始备孕日期和备注，不要求末次月经或预产期；创建后选中新档案进入今天页。
- 档案列表合并展示当前档案、备孕档案与孕期档案；切换只改变查看对象，不改变任何档案状态或提醒。
- 档案设置支持编辑档案、暂停、恢复、结束、重新开始；阶段操作校验 revision、允许状态集合、阶段日期不早于开始日期，并记录阶段历史。
- 备孕与孕期根归属互斥：显式备孕选择不会回落到孕期数据，显式孕期选择清除备孕选择；进程重建后从持久化选择恢复。
- 编辑草稿按档案加密保存；保存冲突时保留本地输入并要求显式重新载入，不覆盖已保存的新版本。
- 备孕状态下的今天/记录/就诊根页使用备孕文案与页面，不渲染孕期摘要。

## 证据与结果

- JVM：62 个测试类 385 项，0 失败/错误/跳过（`jvm-summary.json`），含 `CareSelectionTest` 4 项与 `PreconceptionRulesTest`；`build-tests-final.log`。
- lint：0 错误 31 警告（`lint-summary.txt`），与 B01 基线一致。
- API36 / PAGE_SIZE=16384 模拟器：`OK (6 tests)`，36.911s（`device-result.txt`），覆盖：
  - 新用户从欢迎页创建备孕档案，表单不出现预产期/末次月经字段，创建后不产生孕期档案；
  - 取消创建不写档案，加密草稿在重新打开时恢复；
  - 编辑取消不覆盖原记录，另存改名后既有月经记录逐字段不变；
  - 暂停→恢复→结束→重新开始后记录保留、阶段历史 5 条；
  - 已有孕期用户通过「我的档案」新建并切换备孕档案，三个根页不显示孕期档案名；新 ViewModel 恢复备孕选择；切回孕期清除备孕选择；
  - 保存冲突触发显式重新载入，重新载入后标题为已保存的新版本。
- 截图 8 张见 `screens/`（创建、首页、设置、档案列表、冲突、三种阶段确认页），来自测试构建的 `captureToImage`，不是真机像素验收。
- 浅色 + 200% 字体复跑：`OK (6 tests)`，36.726s（`device-light-200.txt`），截图 8 张见 `screens-light-200/`；创建页与设置页无裁切/遮挡，按钮与阶段操作均可达。测试后已恢复系统字体 1.0 与深色模式。
- 复跑命令：`adb install -r -t app-debug.apk`、`adb install -r -t app-debug-androidTest.apk`、`adb shell am instrument -w -e class cn.yunji.journal.PreconceptionProfileUiTest cn.yunji.journal.test/androidx.test.runner.AndroidJUnitRunner`；截图目录是设备 `Android/data/cn.yunji.journal/files/verification/ttc-b02/`。

## 未完成范围

这是 B02 档案与入口任务验收，不是完整备孕功能验收。六类记录页面与日历、资料关联、完整备份恢复、选择性导出、转孕期及撤销仍未实现；不得用本记录宣称记录功能可用。未操作用户真实手机资料、未调试 TalkBack、未运行全量设备矩阵或正式 release 构建。
