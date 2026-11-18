async () => {
  const a=window.ardot, spec=window.__ttcSpec;
  if(!spec || a.currentPage.id!=='108:1')throw Error('Wrong page or missing specification');
  await a.loadFontAsync({family:'Noto Sans SC',style:'Regular'});
  await a.loadFontAsync({family:'Noto Sans SC',style:'Bold'});
  const page=a.currentPage, nodes=[], links=[], screens=[];let currentScale=1;
  if(window.__ttcResult?.pageId===page.id){for(const old of window.__ttcResult.screens){a.getNodeById(old.nodeId)?.remove()}}
  const palettes={light:{bg:'#F7F8F3',surface:'#FFFFFF',ink:'#233D33',muted:'#65796D',primary:'#356D57',soft:'#E6F0E5',line:'#91A294',danger:'#A43D35'},dark:{bg:'#121B17',surface:'#1E2B23',ink:'#E1EBE0',muted:'#B1C3B4',primary:'#A4D5B5',soft:'#2E4B3A',line:'#819B88',danger:'#FFB4AA'}};
  function paint(hex){return [{type:'SOLID',color:{r:parseInt(hex.slice(1,3),16)/255,g:parseInt(hex.slice(3,5),16)/255,b:parseInt(hex.slice(5,7),16)/255}}]}
  function box(parent,name,x,y,w,h,color,r=0){const n=a.createFrame();parent.appendChild(n);n.name=name;n.x=x;n.y=y;n.resize(w,h);n.fills=color?paint(color):[];n.cornerRadius=r;n.clipsContent=false;nodes.push(n);return n}
  function label(parent,s,x,y,w,size,color,bold=false){const n=a.createText();parent.appendChild(n);n.fontName={family:'Noto Sans SC',style:bold?'Bold':'Regular'};n.fontSize=size;n.lineHeight={value:Math.round(size*1.55),unit:'PIXELS'};n.characters=s;n.fills=paint(color);n.resize(w,Math.round(size*1.55));n.textAutoResize='HEIGHT';n.x=x;n.y=y;n.name=s.slice(0,50);nodes.push(n);return n}
  function button(parent,s,x,y,w,c,kind='secondary',to=null){let bg=kind==='primary'?c.primary:c.surface,fg=kind==='primary'?c.bg:kind==='danger'?c.danger:c.primary;const n=box(parent,'操作 · '+s,x,y,w,52,bg,16);if(kind!=='primary'){n.strokes=paint(kind==='danger'?c.danger:c.line);n.strokeWeight=1}const t=label(n,s,12,12,w-24,16*currentScale,fg,true);n.resize(w,Math.max(52,t.height+24));t.textAlignHorizontal='CENTER';if(to)links.push({node:n,to});return n}
  for(let index=0;index<spec.length;index++){
    const s=spec[index],c=palettes[s.dark?'dark':'light'],w=s.landscape?760:412,scale=s.large?2:1;
    currentScale=scale;
    const f=box(page,s.id+' · '+s.title,(index%6)*840,Math.floor(index/6)*2100,w,915,c.bg,28);f.clipsContent=true;
    const tiny=label(f,'9:41',24,14,w-48,12,c.ink);label(f,'‹',24,50,28,28,c.primary);const title=label(f,s.title,60,52,w-84,24*scale,c.ink,true);
    const subtitle=label(f,s.subtitle||'我的备孕',24,title.y+title.height+8,w-48,12*scale,c.muted);const bodyY=subtitle.y+subtitle.height+16;
    if(s.id==='T03'||s.id==='V01'){const cal=label(f,'日历',w-80,58,56,14*scale,c.primary,true);links.push({node:cal,to:'T19'})}
    const body=box(f,'内容 · 可滚动',24,bodyY,w-48,100,undefined);let y=0;
    for(const b of s.blocks){const bw=w-48;
      if(b.type==='heading'){const t=label(body,b.text,0,y,bw,18*scale,c.ink,true);y+=t.height+12;continue}
      if(b.type==='button'){const q=button(body,b.text,0,y,bw,c,b.kind,b.to);y+=q.height+14;continue}
      if(b.type==='actions'){const ww=(bw-12)/2;const q=button(body,b.items[0].text,0,y,ww,c,b.items[0].kind,b.items[0].to);const v=button(body,b.items[1].text,ww+12,y,ww,c,b.items[1].kind,b.items[1].to);y+=Math.max(q.height,v.height)+14;continue}
      if(b.type==='grid'){const cell=(bw-12)/2;for(let j=0;j<b.items.length;j+=2){let hh=0;for(let k=0;k<2;k++){const it=b.items[j+k];if(!it)continue;const q=button(body,it.text,k*(cell+12),y,cell,c,'secondary',it.to);hh=Math.max(hh,q.height)}y+=hh+12}y+=2;continue}
      if(b.type==='chips'){let xx=0,yy=0;for(const text of b.items){const cw=Math.min(bw,Math.max(64,text.length*14*scale+24));if(xx+cw>bw){xx=0;yy+=Math.max(48,38*scale+10)}const z=box(body,'选项 · '+text,xx,y+yy,cw,Math.max(48,38*scale),text===b.selected?c.soft:c.surface,14);const t=label(z,text,10,8,cw-20,14*scale,text===b.selected?c.primary:c.muted,text===b.selected);t.textAlignHorizontal='CENTER';xx+=cw+8}y+=yy+Math.max(48,38*scale)+14;continue}
      if(b.type==='calendar'){const z=box(body,'2026年11月 · 仅实录',0,y,bw,330,c.surface,20);label(z,'‹     2026年11月     ›',16,14,bw-32,18,c.ink,true);['一','二','三','四','五','六','日'].forEach((t,i)=>label(z,t,16+i*(bw-32)/7,56,32,12,c.muted));const days=[...Array(6).fill(''),...Array.from({length:30},(_,i)=>String(i+1))];days.forEach((d,i)=>{if(!d)return;let xx=16+(i%7)*(bw-32)/7,yy=88+Math.floor(i/7)*34;if(+d===17)box(z,'选中日期',xx-4,yy-2,32,30,c.soft,12);label(z,d,xx,yy,30,14,c.ink,+d===17);if([1,2,3,4,5,16,17].includes(+d))box(z,'实录标记',xx+8,yy+25,4,4,+d<6?c.danger:c.primary,2)});label(z,'● 月经实录',16,296,120,12,c.danger);label(z,'● 已有记录',144,296,bw-160,12,c.primary);y+=344;continue}
      if(b.type==='chart'){const z=box(body,'体温实录趋势 · 缺测不填零',0,y,bw,180,c.surface,20);label(z,'基础体温 / °C',16,12,bw-32,14,c.muted);[36.42,36.50,null,36.47,36.55,36.51].forEach((v,i)=>{label(z,String(12+i),22+i*(bw-48)/6,144,38,12,c.muted);if(v!=null){const py=118-(v-36.4)*300;box(z,String(v),27+i*(bw-48)/6,py,8,8,c.primary,4);label(z,String(v.toFixed(2)),12+i*(bw-48)/6,py-24,54,10,c.ink)}});y+=194;continue}
      const z=box(body,(b.type==='field'?'字段 · ':'卡片 · ')+(b.title||''),0,y,bw,80,b.type==='hero'?c.soft:c.surface,20);let yy=16;
      if(b.title){const t=label(z,b.title,16,yy,bw-(b.to?56:32),(b.type==='field'?12:16)*scale,b.type==='field'?c.muted:c.ink,b.type!=='field');yy+=t.height+6}
      if(b.value){const t=label(z,b.value,16,yy,bw-32,(b.type==='hero'?28:16)*scale,b.type==='error'?c.danger:c.ink,b.type==='hero');yy+=t.height+4}
      if(b.detail){const t=label(z,b.detail,16,yy,bw-32,12*scale,c.muted);yy+=t.height+4}
      if(b.rows){for(const r of b.rows){const lhs=label(z,r[0],16,yy,bw*.43-16,13*scale,c.muted);const rhs=label(z,r[1],bw*.43,yy,bw*.57-16,14*scale,c.ink,true);yy+=Math.max(lhs.height,rhs.height)+10}}
      if(b.to){label(z,'›',bw-32,18,18,22,c.primary);links.push({node:z,to:b.to})}
      if(b.type==='field'){z.strokes=paint(c.line);z.strokeWeight=1}
      z.resize(bw,yy+12);y+=z.height+14;
    }
    body.resize(w-48,Math.max(y,100));let h=Math.max(915,y+bodyY+(s.nav?100*scale:48));f.resize(w,h);
    if(s.nav){const nav=box(f,'主导航',0,h-88*scale,w,68*scale,c.surface);const items=['今天','就诊','记录','我的'];for(let i=0;i<4;i++){const n=box(nav,'导航 · '+items[i],i*w/4,8,w/4,50*scale,i===s.navIndex?c.soft:undefined,16);const t=label(n,items[i],4,12,w/4-8,14*scale,i===s.navIndex?c.primary:c.muted,i===s.navIndex);t.textAlignHorizontal='CENTER';links.push({node:n,to:['T03','T20','T09','T01'][i]})}}
    box(f,'手势条',w/2-48,h-10,96,4,c.ink,2);screens.push({id:s.id,nodeId:f.id,title:s.title,width:w,height:h,dark:!!s.dark,large:!!s.large});
  }
  const byId=Object.fromEntries(screens.map(s=>[s.id,s.nodeId]));const proto=[];
  for(const l of links){if(!byId[l.to])continue;try{l.node.name+=' → '+l.to+' ['+byId[l.to]+']';proto.push({fromNode:l.node.id,toScreen:l.to,toNode:byId[l.to],nativePrototype:false,mappingSavedInLayerName:true})}catch(e){proto.push({fromNode:l.node.id,toScreen:l.to,error:String(e)})}}
  window.__ttcResult={pageId:page.id,fileId:'737849992357132',revision:'TTC-v2-2026-11-17',screens,prototype:proto,nodeCount:nodes.length};
  a.viewport.scrollAndZoomIntoView([a.getNodeById(screens[2].nodeId)]);
  return window.__ttcResult;
}
