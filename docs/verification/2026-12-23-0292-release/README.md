# 0.29.2 UI 视觉、特效与动效统一优化精选截图

设备：Android 模拟器 `emulator-5554`（`sdk_gphone16k_x86_64`，API 36 / 16 KiB，仅使用合成测试夹具）。
本目录留存 20 张浅/深色核心对比截图（完整 246 张全量复查截图保留在本地未入库）。

## 浅色主题（14 张）

- [01-today.png](light/01-today.png)：首页根页与固定底栏顶部分隔线
- [02-visits.png](light/02-visits.png)：产检主卡统一 20 dp 圆角与列表层次
- [03-records-hub.png](light/03-records-hub.png)：记录页统一 `JournalSearchField` 与入口行
- [04-profiles.png](light/04-profiles.png)：「我的」根页统一图标行与底栏
- [05-custom-reminder-editor.png](light/05-custom-reminder-editor.png)：自定义提醒编辑页统一 `JournalPickerField` 与 16 dp 表单族
- [06-intake-editor.png](light/06-intake-editor.png)：补记服药「药品与方案」升级为 `JournalPickerField`
- [07-medication-editor.png](light/07-medication-editor.png)：修改用药方案「用药频次」升级为 `JournalPickerField`
- [08-measurement-trend.png](light/08-measurement-trend.png)：健康指标真实散点趋势图（浅底画布、轻参考线、最值刻度、安全点距与最新点光晕）
- [09-temperature-trend.png](light/09-temperature-trend.png)：基础体温散点趋势图（与健康指标完全对齐）
- [10-preconception-calendar.png](light/10-preconception-calendar.png)：备孕实录日历统一 `JournalCalendarDayCell`
- [11-preconception-visits.png](light/11-preconception-visits.png)：备孕就诊顶栏双倍 `Inset` 修复后左缘齐平
- [12-timeline-note-card.png](light/12-timeline-note-card.png)：时间线日常备注卡统一 20 dp 圆角
- [13-dropdown-menu.png](light/13-dropdown-menu.png)：统一 20 dp `JournalDropdownMenu`、图标与危险项分隔线
- [14-image-preview.png](light/14-image-preview.png)：原件预览页统一顶栏、分隔线与底部操作条

## 深色主题（6 张）

- [01-today.png](dark/01-today.png)：深色首页与底栏层次
- [02-visits.png](dark/02-visits.png)：深色产检列表
- [03-dropdown-menu.png](dark/03-dropdown-menu.png)：深色 `JournalDropdownMenu` 描边与勾选态
- [04-alert-dialog.png](dark/04-alert-dialog.png)：深色 `JournalAlertDialog` 纯主题表面
- [05-date-picker.png](dark/05-date-picker.png)：深色 `JournalDatePickerDialog` 24 dp 容器与选中态
- [06-snackbar.png](dark/06-snackbar.png)：深色可撤销 Snackbar 贴合底栏上浮
