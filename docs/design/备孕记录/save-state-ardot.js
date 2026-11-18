async (page) => {
  const data=await page.evaluate(()=>{
    const a=window.ardot,serialize=n=>{
      const o={};
      for(const k of ['id','type','name','x','y','width','height','fills','strokes','strokeWeight','cornerRadius','clipsContent','opacity','visible','fontName','fontSize','lineHeight','characters','textAutoResize','textAlignHorizontal']){
        try{const v=n[k];if(v!==undefined&&typeof v!=='symbol')o[k]=v}catch{}
      }
      if(n.children)o.children=n.children.map(serialize);return o;
    };
    const issues=[];
    for(const s of window.__ttcResult.screens){
      for(const n of a.getNodeById(s.nodeId).findAll(()=>true)){
        const p=n.parent;
        if(p?.type==='FRAME'&&(n.x<-.5||n.y<-.5||n.x+n.width>p.width+.5||n.y+n.height>p.height+.5))issues.push({screen:s.id,node:n.id,parent:p.id});
      }
    }
    return {result:window.__ttcResult,native:{fileId:'737849992357132',pageId:a.currentPage.id,pageName:a.currentPage.name,revision:window.__ttcResult.revision,nodes:a.currentPage.children.map(serialize)},bounds:{screenCount:window.__ttcResult.screens.length,issues,viewports:window.__ttcResult.viewports,nativePrototype:false}};
  });
  for(const [name,obj] of [['ardot-result.json',data.result],['native-nodes.json',data.native],['layout-checks.json',data.bounds]]){
    const pending=page.waitForEvent('download');
    await page.evaluate(({name,text})=>{const a=document.createElement('a');a.href='data:application/json;charset=utf-8,'+encodeURIComponent(text);a.download=name;document.body.appendChild(a);a.click();a.remove()},{name,text:JSON.stringify(obj,null,2)});
    await(await pending).saveAs('D:/Devtools/Code/CodexWorkspace/PregnancyJournal/docs/design/备孕记录/'+name);
  }
  return {screens:data.bounds.screenCount,boundsIssues:data.bounds.issues.length,rootNodes:data.native.nodes.length};
}
