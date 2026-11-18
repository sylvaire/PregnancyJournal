() => {
  const a=window.ardot,r=window.__ttcResult,created=[];
  if(a.currentPage.id!==r.pageId)throw Error('Wrong page');
  for(const id of ['V04','V06']){
    const src=r.screens.find(s=>s.id===id),n=a.getNodeById(src.nodeId).clone();a.currentPage.appendChild(n);
    n.name=id+'-VIEWPORT · 760×412横屏视口';n.x=840*(id==='V04'?1:2);n.y=21000;n.resize(760,412);
    const body=n.children.find(x=>x.name==='内容 · 可滚动'),by=body.y,nav=n.children.find(x=>x.name==='主导航');
    if(nav)nav.y=324;
    const clip=a.createFrame();n.appendChild(clip);clip.name='滚动视口 · 内容详见'+id;clip.x=24;clip.y=by;clip.resize(712,(nav?324:392)-by);clip.fills=[];clip.clipsContent=true;
    clip.appendChild(body);body.x=0;body.y=0;n.children.find(x=>x.name==='手势条').y=402;
    created.push({id:id+'-VIEWPORT',nodeId:n.id,source:id,width:760,height:412});
  }
  r.viewports=created;return JSON.stringify(created);
}
