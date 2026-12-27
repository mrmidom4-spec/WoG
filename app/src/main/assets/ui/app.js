const SECTIONS=['الرئيسيه','ورق','لوحية','استراتيجية','أكشن','مغامرة','رعب','ألغاز','أركيد','سباقات','رياضة'];
const THEMES={system:'النظام',light:'نهاري',dark:'ليلي'};
const favorites=[], history_=[]; // تُملأ عند إضافة دعم الألعاب
let page=SECTIONS[0];
const $=id=>document.getElementById(id);
const getTheme=()=>localStorage.getItem('theme')||'system';

function applyTheme(){
  const t=getTheme();
  const dark=t==='system'
    ?(window.Android?Android.isSystemDark():matchMedia('(prefers-color-scheme:dark)').matches)
    :t==='dark';
  document.documentElement.dataset.theme=dark?'dark':'light';
  if(window.Android)Android.setBars(dark);
}
const cards=list=>`<div class="row">${list.map(g=>`<div class="game">${g.name}</div>`).join('')}</div>`;

function show(p){
  page=p;
  $('title').textContent=p;
  const v=$('view');
  if(p===SECTIONS[0]){
    v.innerHTML=(favorites.length?'<h2>المفضلة</h2>'+cards(favorites):'')+
      '<h2>السجل</h2>'+(history_.length?cards(history_):'<div class="empty">لا يوجد سجل 🤷🏻‍♂️</div>');
  }else if(p==='الإعدادات'){
    v.innerHTML='<h2>الثيم</h2>'+Object.entries(THEMES).map(([k,n])=>
      `<label><input type="radio" name="theme" value="${k}" ${k===getTheme()?'checked':''}>${n}</label>`).join('');
    v.onchange=e=>{localStorage.setItem('theme',e.target.value);applyTheme();};
  }else{
    v.innerHTML='<div class="empty" dir="ltr">nothing 💤</div>';
  }
  [...$('sections').children].forEach(b=>b.classList.toggle('on',b.textContent===p));
}
const drawer=open=>document.body.classList.toggle('open',open);
const go=p=>{show(p);drawer(false);};

SECTIONS.forEach(s=>{
  const b=document.createElement('button');
  b.textContent=s; b.onclick=()=>go(s);
  $('sections').appendChild(b);
});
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
  if(page!==SECTIONS[0]){show(SECTIONS[0]);return true;}
  return false;
}
applyTheme();
show(page);
