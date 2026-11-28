# 0.29.1 孕期全流程修复验证

- 日期：2026-11-29
- 设备：小米 11 Ultra（M2102K1C，Android 13 / MIUI 14，1440×3200）
- 包名：`cn.yunji.journal.journeycheck`（隔离测试包，与正式包数据隔离）
- 版本：0.29.1（versionCode 32）

## 验证范围

针对 [孕期全流程实机报告](../2026-11-28-m7-lifecycle/README.md) 中四项界面问题的修复：

1. 已结束档案摘要旁的「查看本次记录」入口，以及新建档案的次操作样式。
2. 转入孕期的成功提示移入首页内容区，不遮挡可点击入口。
3. 转入确认页的目标与日期选项自适应换行，无可关联档案时说明下一步。
4. 孕期管理页按档案资料、档案状态和删除操作分组。

## 结果

| 检查 | 结果 | 证据 |
|---|---|---|
| 本地 391 项单元测试 | 通过 | [build.log](build.log) |
| 小米 11 Ultra `PreconceptionJourneyUiTest#convertedPregnancyEndsAndKeepsVisit` | 1/1 通过，14.354 秒 | [device-test.txt](device-test.txt) |
| 转入确认页 | 通过，截图见 `ttc-e02/08-convert-confirm.png` | 真机截图 |
| 转入后首页 | 通过，提示位于内容区 | [09-pregnancy-home-after-convert.png](ttc-e02/09-pregnancy-home-after-convert.png) |
| 结束后的档案管理 | 通过，「查看本次记录」与次操作样式可见 | [11-ended-pregnancy.png](ttc-e02/11-ended-pregnancy.png) |

截图目录：[`ttc-e02/`](ttc-e02/)。

## 环境说明

本机 MIUI 默认拒绝仪器测试进程从后台启动 Activity（`MIUILOG- Permission Denied Activity`），
测试会停在 `Instrumentation.startActivitySync` 且没有窗口。为隔离测试包授予 MIUI
「后台弹出界面」权限后，同一用例正常通过。该设置只影响设备上的自动化测试环境，不是应用缺陷。
测试结束后已恢复屏幕常亮设置。

## 未覆盖

- 本轮只跑与四项修复直接相关的转换、结束和时间线入口用例，未重跑全量仪器矩阵。
- 真实云盘、提醒到点、TalkBack 连续读屏不在本次验证范围。
