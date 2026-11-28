# 小米 11 Ultra 全功能与界面复审

2026-11-28。无线 ADB，当前源码构建的独立验证包，使用合成档案。以 design.md 为视觉与交互基准。

## 截图复核

1. [云盘连接](figma-ui-alignment/cloud-connection.png)。最近一次成功与最近一次尝试同为一次成功时重复展示时刻。建议仅在最近尝试与成功记录不同时补充失败或进行中信息，给连接测试留出更高的位置。
2. [恢复资料](figma-ui-alignment/restore-wizard.png)。醒目的本地与云端入口下方才说明会替换当前记录。建议将影响说明放在来源选择前，让用户先看到替换后果和安全副本安排。
3. [导出资料](figma-ui-alignment/export-screen.png)。「已选择 23 类资料」看起来是状态摘要，修改入口主要靠行尾箭头表达。建议将标题改为「选择导出内容」，把数量移到摘要，使首读就能理解这行可点。保留明文确认和敏感记录开关。
4. [分享原件确认](verification/ui-review-remaining/original-share-long-name.png)。极长文件名占据弹窗正文的大部分空间。建议默认显示两至三行、保留扩展名，并允许展开完整名称，让分享影响与操作始终易读。
5. [资料分类](verification/ui-review-remaining/document-selected-category.png)和[排序](verification/ui-review-remaining/document-selected-sort.png)。这些弹出菜单的容器比产检详情菜单更方。建议共用菜单容器圆角、边线和阴影，保留勾选标记和已有锚点。
6. [药品列表](verification/ui-review-remaining/drug-catalog-selected-last.png)。当前行向右箭头提示跳转，实际在下方展开操作卡。建议改用随展开状态翻转的箭头，并把操作区与选中药品保持在同一视觉分组。

## 真机运行证据

| 范围 | 结果 |
|---|---|
| 页面、组件与状态 | [63 项通过](screens.txt) |
| 孕期与导航 | 初始批次被两个动画用例先后中断。按 [逐项 TestRunner 记录](navigation-cases.txt) 聚合，并补跑未执行的 [10 项](pregnancy-completion.txt)，全部通过。资料封面与重新关联独立复跑通过。补记服药入口断言失败，两个转场/预测返回用例未验收。 |
| 备孕 | [23 项中 21 项通过](preconception.txt)。新建后立即打开档案设置的两条用例超时，[独立复现](rerun.txt)。预置档案从首页进入同一设置页、打开暂停与转换确认，在大字号横屏组通过。建议优先检查新建成功后入口就绪与触控反馈。 |
| 深色横屏 200% | [13 项中 12 项通过](extreme.txt)。用药列表单项查找已预置药名失败，需区分异步加载与布局问题。 |
| 本地恢复 | [3 项通过](restore.txt)。专用隔离包实际打开系统选择器，覆盖提交、取消和恢复页重建。 |
| 云盘 | [4 项界面用例通过](system.txt)。模拟连接状态为测试夹具，真实服务商上传与下载仍待验证。 |

## 验收限制

预测返回和动画用例在真实设备上不稳定，前者运行时 MIUI 蓝牙配对窗抢占前台。系统组总数含前置条件跳过的用例。针对 API 36 模拟器的系统导出选择器和权限对话框用例未计作真机通过。沿用此前真机应用锁实际认证的验收约定。

导出服务、导出界面和提醒投递补测合计 18 项通过，包含真实精确闹钟通过接收器产生私密通知。通知权限仅临时授予隔离包，测试后已撤回。[原始结果](export-notification.txt)。

## 六项优化回归

应用及仪器包构建通过，391 项单元测试通过。小米常规首轮 50 项中 49 项通过。药品用例原先假定点击已展开首项仍保持展开，更新为验证收起、重开和末项展开，专项复跑通过。[首轮](optimization.txt) · [复跑](optimization-rerun.txt) · [分享](optimized/ui-review-remaining/original-share-long-name.png) · [药品](optimized/ui-review-remaining/drug-catalog-selected-last.png) · [恢复](optimized/figma-ui-alignment/restore-wizard.png)。
