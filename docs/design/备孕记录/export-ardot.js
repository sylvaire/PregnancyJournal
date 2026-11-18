async (page) => {
  const range=await page.evaluate(()=>window.__ttcExportRange||[0,7]);
  const info=await page.evaluate(()=>window.__ttcResult);
  const items=info.screens.slice(range[0],range[1]);
  const base='D:/Devtools/Code/CodexWorkspace/PregnancyJournal/docs/design/备孕记录/';
  const saved=[];
  for(const item of items){
    const b64=await page.evaluate(async id=>{const bytes=await window.ardot.getNodeById(id).exportAsync({format:'PNG',constraint:{type:'SCALE',value:1}});let s='';for(const b of bytes)s+=String.fromCharCode(b);return btoa(s)},item.nodeId);
    const waiting=page.waitForEvent('download');
    await page.evaluate(({b64,name})=>{const a=document.createElement('a');a.href='data:image/png;base64,'+b64;a.download=name;document.body.appendChild(a);a.click();a.remove()},{b64,name:item.id+'.png'});
    const download=await waiting;await download.saveAs(base+'screens/'+item.id+'.png');saved.push({id:item.id,bytes:Buffer.from(b64,'base64').length});
  }
  return saved;
}
