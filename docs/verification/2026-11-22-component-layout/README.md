# 组件布局优化验证

测试使用独立包名与合成档案。默认应用与测试 APK 离线构建通过，JVM 391 项通过，Lint 0 错误、32 警告。

- 模拟器浅色竖屏 16 项通过，覆盖首页、日历、时间线筛选和备注草稿及返回。[日志](emulator.txt) · [空首页](01-home-empty.png) · [周期摘要](02-home-cycle.png) · [时间线](timeline.png) · [备注](journal-entry-editor.png)
- 模拟器深色横屏、200% 字号 4 项通过，覆盖备孕首页与日历、时间线内容与备注保存。测试后恢复原系统设置。[日志](emulator-extreme.txt) · [首页](pre-p1-home.png) · [时间线内容](p2-timeline.png) · [备注](t7-journal-editor.png)
- 小米 11 Ultra 浅色竖屏 3 项通过。首轮 MIUI 拦截了隔离测试 Activity 后台启动，终止后仅对隔离测试包临时放行并复跑。已恢复其权限并移除真机隔离包。[首轮日志](xiaomi.txt) · [复跑日志](xiaomi-rerun.txt) · [首页](xiaomi-home.png) · [时间线](xiaomi-timeline.png) · [备注](xiaomi-journal-entry-editor.png)
