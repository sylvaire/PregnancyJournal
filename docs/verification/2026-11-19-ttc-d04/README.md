# TTC-D04 选择性导出验证

2026-11-19；schema19；应用版本号未改变，尚不可据此发布完整备孕功能。

## 实现范围

- `ExportScope` 新增 10 个备孕分区：备孕档案、阶段历史、月经、日常观察、排卵试纸、基础体温、体温主记录、验孕、资料与记录关联、同房；新增敏感分区集合与默认范围（默认 = 全部 − 同房），日期范围只过滤记录、不过滤档案本身，避免「档案开始日期早于范围」时整档丢失。
- 选择性导出新增显式开关 `includeSensitive`（默认关闭）：
  - 请求默认不含同房分区；即使请求里列出同房分区，未打开 `includeSensitive` 也不会投影同房行；
  - UI 新增「包含同房等敏感记录」开关（`export-sensitive`），未打开时同房分区复选框禁用，打开后才加入范围；关闭开关会同时移出该分区；
  - SAF 交接编解码同时接受旧请求（无 `includeSensitive` 字段）与新请求，旧请求不会自动带上敏感项。
- 字段目录（`ExportFieldCatalog`）补齐 10 个分区的字段说明（含数值精度、单位、时区偏移、参考范围等），并在排除项中明确写出「同房等敏感记录（除非用户明确勾选）」；资料分区新增 `preconceptionKind`/`preconceptionRecordId` 归属字段；自定义提醒补 `skipDate`。
- 行映射（`ExportRowMapper`）逐字段导出：体温保留原始 `decimalValue` 与 `unit`（36.50 / CELSIUS）、验孕保留 `method`/`comparator`/`decimalValue`/`unit`/`referenceRange`、试纸保留本人判读、同房保留可选时刻三元字段。
- 投影与原件一致：共用表按「孕期或备孕档案」归属选取；资料原件按所选就诊/药品/**所选备孕记录**归属选取，未选中的记录不会带出原件；资料关联只导出 owner 与附件都在范围内的行。

## 证据与结果

- 设备测试（API36 / PAGE_SIZE=16384）：
  - `PreconceptionExportTest` `OK (5 tests)`（`device-export-projection.txt`）：
    1. 默认请求导出备孕档案与全部非敏感记录，体温 36.50/CELSIUS/FEVER、验孕 BLOOD/125.50/GE/mIU/mL/<5 原样；默认不含同房分区，强制列分区但未确认时同房为空，开启确认后为 1 条；
    2. 资料原始件随其记录导出：`preconceptionKind=PERIOD`、`preconceptionRecordId=记录id`，关联行的 owner/record/attachment 一致；
    3. 日期范围排除月经记录与其原件，保留范围内验孕；同房需确认后才出现；
    4. 两个备孕档案同时导出时，所有记录与关联行的 owner 都属于已导出档案；范围过滤后不会借用其他档案的行；
    5. 旧版 SAF 请求载荷可解码且不自动包含敏感项，新请求往返保留 `includeSensitive`。
  - 导出相关回归 `OK (30 tests)`（`device-export-regression.txt`）：ExportServiceDevice、ExportUi、ExportSystemJourney、ExportSafWriter、SummaryPdf 与新增投影用例全部通过。
- JVM：62 类 387 项，0 失败/错误/跳过（新增导出向导敏感开关用例：未确认时勾选被拒、开关加入/移除分区、请求标记同步）。
- lint：0 错误 31 警告。
- 本任务以数据投影与包内容准确性为验收对象，导出页新增一行开关，未新增截图证据。

## 未完成范围与说明

- 就诊摘要 PDF 仍只覆盖孕期档案：备孕档案尚未生成摘要（数据结构与排版需单独设计），结构化数据包已覆盖备孕数据。
- 导出的日期范围按记录自身日期过滤，档案行本身总是导出（否则范围外的档案会被误判为不存在）；这是有意行为。
- 未做真机大文件导出与 SAF 目标提供方差异验证；未覆盖导出期间的存储空间不足路径（既有服务会明确报错中止）。
