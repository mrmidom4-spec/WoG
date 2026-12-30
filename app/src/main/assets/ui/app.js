const SECTIONS=['الرئيسيه','ورق','لوحية','استراتيجية','أكشن','مغامرة','رعب','ألغاز','أركيد','سباقات','رياضة'];
const THEMES={system:'النظام',light:'نهاري',dark:'ليلي'};
const CATS=['','cards','board','strategy','action','adventure','horror','puzzle','arcade','racing','sports'];
let games=[], page=SECTIONS[0], back=SECTIONS[0], current=null;
const $=id=>document.getElementById(id);
const load=k=>JSON.parse(localStorage.getItem(k)||'[]');
const save=(k,v)=>localStorage.setItem(k,JSON.stringify(v));
const esc=t=>String(t).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const refresh=()=>{games=window.Android?JSON.parse(Android.getGames()):[];};
const byIds=ids=>ids.map(i=>games.find(g=>g.id===i)).filter(Boolean);
const getTheme=()=>localStorage.getItem('theme')||'system';

function applyTheme(){
  const t=getTheme();
  const dark=t==='system'
    ?(window.Android?Android.isSystemDark():matchMedia('(prefers-color-scheme:dark)').matches)
    :t==='dark';
  document.documentElement.dataset.theme=dark?'dark':'light';
  if(window.Android)Android.setBars(dark);
}
const cards=(list,cls)=>`<div class="${cls}">${list.map(g=>
  `<button class="game" data-open="${g.id}"><img src="${g.cover}" alt=""><span>${esc(g.name.ar)}</span></button>`).join('')}</div>`;

function gamePage(g){
  const fav=load('fav').includes(g.id);
  return `<div class="top"><button data-act="del">🗑️ حذف</button>
    <button data-act="fav">${fav?'★ في المفضلة':'☆ أضف للمفضلة'}</button></div>
    <img class="cover" src="${g.cover}" alt=""><p>${esc(g.description.ar)}</p>
    <button class="btn primary" data-act="start">ابدأ اللعب</button>
    <div id="modes"></div>
    <button class="btn" data-act="hot">HotSpot</button>`;
}

function show(p){
  page=p;
  const v=$('view'), g=games.find(x=>x.id===current);
  $('title').textContent=p==='game'?g.name.ar:p;
  if(p==='game'){
    v.innerHTML=gamePage(g);
  }else if(p===SECTIONS[0]){
    const fav=byIds(load('fav')), recent=byIds(load('recent'));
    v.innerHTML=(fav.length?'<h2>المفضلة</h2>'+cards(fav,'row'):'')+
      '<h2>السجل</h2>'+(recent.length?cards(recent,'row'):'<div class="empty">لا يوجد سجل 🤷🏻‍♂️</div>');
  }else if(p==='الإعدادات'){
    v.innerHTML='<h2>الثيم</h2>'+Object.entries(THEMES).map(([k,n])=>
      `<label><input type="radio" name="theme" value="${k}" ${k===getTheme()?'checked':''}>${n}</label>`).join('');
  }else{
    const list=games.filter(x=>x.category===CATS[SECTIONS.indexOf(p)]);
    v.innerHTML=list.length?cards(list,'grid'):'<div class="empty" dir="ltr">nothing 💤</div>';
  }
  [...$('sections').children].forEach(b=>b.classList.toggle('on',b.textContent===p));
}

function play(mode){
  save('recent',[current,...load('recent').filter(i=>i!==current)].slice(0,5));
  Android.play(current,mode);
  show('game');
}

$('view').onchange=e=>{localStorage.setItem('theme',e.target.value);applyTheme();};
$('view').onclick=e=>{
  const b=e.target.closest('button');
  if(!b)return;
  const {open,act,mode}=b.dataset;
  if(open){back=page;current=open;show('game');}
  else if(mode)play(mode);
  else if(act==='hot')Android.showMessage('Coming Soon…');
  else if(act==='fav'){
    const f=load('fav');
    save('fav',f.includes(current)?f.filter(i=>i!==current):[...f,current]);
    show('game');
  }else if(act==='del'&&confirm('حذف اللعبة؟')){
    Android.deleteGame(current);
    for(const k of ['fav','recent'])save(k,load(k).filter(i=>i!==current));
    games=games.filter(x=>x.id!==current);
    show(back);
  }else if(act==='start'){
    const list=games.find(x=>x.id===current).modes.filter(m=>m!=='hotspot');
    if(!list.length)Android.showMessage('هذه اللعبة تدعم HotSpot فقط');
    else if(list.length===1)play(list[0]);
    else $('modes').innerHTML=list.map(m=>
      `<button class="btn" data-mode="${m}">${m==='bot'?'ضد الحاسوب':'مرّر والعب'}</button>`).join('');
  }
};

function onInstalled(id){
  refresh();
  const g=games.find(x=>x.id===id);
  show(SECTIONS[CATS.indexOf(g.category)]);
}
const drawer=open=>document.body.classList.toggle('open',open);
const go=p=>{show(p);drawer(false);};

SECTIONS.forEach(s=>{
  const b=document.createElement('button');
  b.textContent=s; b.onclick=()=>go(s);
  $('sections').appendChild(b);
});
$('add').onclick=()=>{drawer(false);Android.pickGame();};
$('gear').onclick=()=>go('الإعدادات');
$('scrim').onclick=()=>drawer(false);

let x=0,y=0;
addEventListener('touchstart',e=>{x=e.touches[0].clientX;y=e.touches[0].clientY;},{passive:true});
addEventListener('touchend',e=>{
  const dx=e.changedTouches[0].clientX-x, dy=e.changedTouches[0].clientY-y;
  if(Math.abs(dx)<60||Math.abs(dx)<Math.abs(dy))return;
  drawer(dx<0);
},{passive:true});

function onBack(){
  if(document.body.classList.contains('open')){drawer(false);return true;}
  if(page!==SECTIONS[0]){show(page==='game'?back:SECTIONS[0]);return true;}
  return false;
}
applyTheme();
refresh();
show(page);
