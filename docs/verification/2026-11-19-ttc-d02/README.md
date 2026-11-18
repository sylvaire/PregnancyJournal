# TTC-D02 隐私与安全覆盖验证

2026-11-19；schema19；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现与核对范围

- **应用锁**：锁定/超时后主界面不渲染任何档案内容（沿用既有 MainActivity 门禁）；本次核对新增备孕数据同样受该门禁约束，没有新增绕过路径。
- **最近任务与截图**：主窗口设置 `FLAG_SECURE`（仅 `-PvisualVerification=true` 的显式截图构建可关闭），系统无法为最近任务或截图捕获界面。
- **预览与临时文件**：附件预览在 private 目录生成解密文件，锁定清理（`clearPreviews`）与关闭预览都会删除该明文；加密原件保留且可再次预览。已有会话缓存清理回归覆盖运行时路径。
- **草稿**：备孕编辑器草稿落在同一 SQLCipher 库的 `drafts` 表；对库文件原始字节做标记搜索，未出现明文草稿内容；清理/保存后草稿行删除。
- **通知**：提醒通知 `VISIBILITY_PRIVATE`，通知本体固定文案「打开孕迹解锁后查看」，锁屏公开版本只用中性 `publicBody`；备孕就诊提醒标题为「就诊提醒」，公开文案不含产检/孕周/药名/医院/记录内容。
- **日志脱敏**：备孕相关实现无 `Log.`/`println` 调用；全仓库仅提醒接收器在 DEBUG 构建记录投递结果与异常类名、应用启动清理失败记录异常，均不含记录标题、备注、药名、医院或附件信息（见 `log-redaction-check.txt`）。
- 未进行 TalkBack 专项调试（按要求排除）。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384）：
  - `PreconceptionPrivacyTest` `OK (3 tests)`：草稿仅存在于加密库且原始字节无明文、清理后行消失；预览解密文件在锁定清理与关闭后均删除且原件保留；通知为 PRIVATE、本体文案固定、公开版本等于中性文案且不含标记/类型，备孕就诊事件标题与公开文案中性。
  - `PreconceptionPrivacyWindowTest` `OK (1 test)`：默认构建要求 `FLAG_SECURE`（`secureFlagRequired(false)==true`，仅显式截图构建为 false），启动后主窗口 flags 含 `FLAG_SECURE`。
  - 回归 `OK (12 tests)`：LockEntryMatrix 6 项（冷启动/重建/旋转/返回/失败解锁均无内容）、SessionCacheCleanup 2 项（锁定清理解密预览且不动已提交记录）、隐私 4 项。
  - 备孕全量 `OK (101 tests)`，281.262s（`regression-full-preconception.txt`）。
- JVM：62 类 386 项，0 失败/错误/跳过。lint：0 错误 31 警告。
- 本任务为安全属性核对，界面无可见改动，故未新增截图证据；日志核对文本见 `log-redaction-check.txt`。

## 未完成范围

- 未做真机（非模拟器）最近任务缩略图截取与系统级通知中心外观核对；未做 TalkBack 专项调试（按要求排除）。
- 未验证第三方输入法/剪贴板可能携带的敏感内容（当前实现不在剪贴板写入记录内容）。
- 备孕数据尚未进入完整加密备份与导出（D03/D04）。
