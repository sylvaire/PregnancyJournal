async () => {
  // Set window.__ttcNative to native-nodes.json before running in the Ardot editor.
  // Always creates a separate recovery page; never replaces an existing page.
  const a=window.ardot,data=window.__ttcNative;
  if(!data?.nodes?.length)throw Error('Missing native-nodes.json');
  const fonts=new Map();
  function scan(n){if(n.type==='TEXT')fonts.set(JSON.stringify(n.fontName),n.fontName);for(const c of n.children||[])scan(c)}
  data.nodes.forEach(scan);for(const f of fonts.values())await a.loadFontAsync(f);
  const page=a.createPage();page.name='备孕记录 · 恢复副本 · '+data.revision;a.currentPage=page;
  const ids={},warnings=[];
  function create(source,parent){
    if(!['FRAME','TEXT'].includes(source.type))throw Error('Unsupported node '+source.type);
    const node=source.type==='TEXT'?a.createText():a.createFrame();parent.appendChild(node);ids[source.id]=node.id;
    node.name=source.name;
    if(source.type==='TEXT'){node.fontName=source.fontName;node.fontSize=source.fontSize;node.lineHeight=source.lineHeight;node.characters=source.characters;node.textAlignHorizontal=source.textAlignHorizontal}
    node.resize(source.width,source.height);node.x=source.x;node.y=source.y;
    for(const key of ['fills','strokes','strokeWeight','cornerRadius','clipsContent','opacity','visible']){
      if(source[key]===undefined)continue;
      try{node[key]=source[key]}catch(e){warnings.push({oldNode:source.id,key,error:String(e)})}
    }
    if(source.type==='TEXT')node.textAutoResize=source.textAutoResize;
    for(const c of source.children||[])create(c,node);
    return node;
  }
  const roots=data.nodes.map(n=>create(n,page));
  for(const node of roots.flatMap(n=>[n,...n.findAll(()=>true)]))node.name=node.name.replace(/\[(\d+:\d+)\]/g,(match,id)=>ids[id]?'['+ids[id]+']':match);
  a.viewport.scrollAndZoomIntoView(roots.slice(0,3));
  return JSON.stringify({pageId:page.id,rootCount:roots.length,nodeCount:Object.keys(ids).length,idMap:ids,warnings});
}
