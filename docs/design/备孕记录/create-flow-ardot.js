() => {
  const a=window.ardot,p=a.currentPage;
  if(p.id!=='108:1')throw Error('Wrong design page');
  const paint=hex=>[{type:'SOLID',color:{r:parseInt(hex.slice(1,3),16)/255,g:parseInt(hex.slice(3,5),16)/255,b:parseInt(hex.slice(5,7),16)/255}}];
  const root=a.createFrame();p.appendChild(root);root.name='TTC-FLOW · 记录首版交互索引 · v2';root.x=0;root.y=-1750;root.resize(1640,1520);root.fills=paint('#F7F8F3');root.cornerRadius=24;
  function text(parent,s,x,y,w,size=20){const t=a.createText();parent.appendChild(t);t.fontName={family:'Noto Sans SC',style:'Regular'};t.fontSize=size;t.lineHeight={value:size*1.5,unit:'PIXELS'};t.characters=s;t.resize(w,size*1.5);t.textAutoResize='HEIGHT';t.x=x;t.y=y;t.fills=paint('#233D33');return t}
  text(root,'孕迹 / 备孕记录首版',40,32,1520,36);
  text(root,'TTC-v2 · 2026-11-17 · 本页及全部画板均使用虚构示例 · 先审阅设计，再实现',40,92,1520,18);
  text(root,'交互流索引：画板编号对应下方设计；图层名称包含目标编号。原型自动连线API不支持写入，尚未提供可点击原型。',40,130,1520,18);
  const flows=[
    ['01 档案与首页','T01 我的档案 → T02 创建 → T03 今天\nT03 首页 → T04 档案设置 / T19 实录日历\nT04 编辑 → T46 编辑已有档案'],
    ['02 六类记录','T03 快捷入口 / T09 新增 → T10 记录类型\nT11 月经 / T12 试纸 / T13 体温\nT14 日常观察 / T15 同房 / T16 验孕'],
    ['03 查阅与更正','保存 → T09 记录 / T19 日历 → T18 详情\nT17 私密详情 → 编辑T15 / 删除T33\nT30 体温实录 → T13 新增测量'],
    ['04 暂停与结束','T04 → T05 暂停确认 → T07 已暂停\nT07 → T29 重新选择提醒 → T03 进行中\nT04 → T06 结束确认 → T08 历史'],
    ['05 转孕期','T04 → T24 新建或关联 → T25 / T37\n→ T26 影响确认 → T42 处理中\n成功T27；失败T43重试或返回'],
    ['06 撤销关联','T27 / T38 → T28 撤销关联\n选择来源状态，目标孕期资料保留\n来源提醒不自动恢复，目标设置需明确处理'],
    ['07 用药、就诊与资料','T20 就诊 → T34 新增 → 返回就诊\nT35 用药方案 → T45 编辑 → T21 实服\nT32 资料关联 → T48 长文件名确认'],
    ['08 提醒与导出','T04 → T22 提醒设置\nT04 → T44 备份与导出 → T23 选择类型\n→ T36 完成；同房记录默认不选'],
    ['09 错误与空态','T39 首页无月经 / T50 无任何记录\nT40 日期倒置 / T47 经期重叠\nT41 保存失败 / T49 筛选无结果'],
    ['10 显示变体与实施边界','V01/V02 深色；V03/V05 200%文字\nV04 深色大字宽屏；V06 深色宽屏\n长画板展示滚动内容，非真机/运行验收']
  ];
  flows.forEach(([title,body],i)=>{const n=a.createFrame();root.appendChild(n);n.name=title;n.x=40+(i%2)*790;n.y=200+Math.floor(i/2)*248;n.resize(760,228);n.fills=paint('#FFFFFF');n.cornerRadius=20;text(n,title,24,20,712,24);text(n,body,24,66,712,19)});
  window.__ttcResult.flowNodeId=root.id;return JSON.stringify({nodeId:root.id,flows:flows.length});
}
