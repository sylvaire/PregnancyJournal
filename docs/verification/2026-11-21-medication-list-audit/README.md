# 用药方案列表审查

日期：2026-11-21。设备：API 36、1080 × 2400 模拟器；小米 11 Ultra 本轮未连接。

## 步骤与结果

1. **检查已有方案**：新增方案、管理药品、方案状态、用量、日期和四项操作层级清楚，不依赖额外说明。[已有方案](03-populated-after.png)。健康。
2. **检查空态**：空态标题可以确认列表已加载完成，但「药品名称、用量和医嘱都可以在这里留存」重复了上方新增与管理入口。[修改前空态](01-empty-before.png)。需要精简。
3. **复核精简后空态**：保留「还没有用药方案」，删除宣传式副文案；新增方案和管理药品入口不变。[修改后空态](02-empty-after.png)。健康。

## UX、DX 与 AX 结论

- UX：空态只表达状态，下一步直接由两个可点击入口承担。
- DX：不改列表数据、方案状态操作、药品目录或导航协议，只删除冗余展示节点。
- AX：空态测试明确锁定状态标题存在、副文案不存在；入口和列表仍使用原语义节点。
- 可访问性：截图确认普通字号竖屏没有明显截断。TalkBack 阅读顺序、对比度数值及大字号回流仍需专项验证。

## 验证

- `assembleDebug`、`assembleDebugAndroidTest`、`testDebugUnitTest`、`lintDebug`：通过；lint 0 错误、15 警告。
- `UiReviewRemainingPagesTest#medicationListEmptyState`：1 项通过，0 失败；见 [空态日志](emulator-empty.txt)。
- `UiSnapshotTest#snap05Medications`：1 项通过，0 失败；见 [已有方案日志](emulator-populated.txt)。
