const $=s=>document.querySelector(s), info=document.body.dataset;
const sale=$('#sale');
function amount(){
 const n=[...document.querySelectorAll('select')].reduce((a,x)=>a+x.value*x.dataset.price,0);
 if($('#total'))$('#total').textContent=n.toLocaleString()+'원';
 return n;
}
if(sale){
 document.onchange=amount;amount();
 sale.onsubmit=()=>{const n=amount();if(!n){alert('수량을 선택해 주세요');return false}
 return confirm(n.toLocaleString()+'원 주문을 등록할까요? 매장에서 결제 후 운영자가 접수를 승인합니다.')};
}
const labels=['미접수','조리중','완료','취소'];
const known=new Map([...document.querySelectorAll('[data-watch]')].map(el=>[el.dataset.watch,+el.dataset.stage]));
let busy=false;
async function refresh(){
 if(document.hidden||busy||Number($('#state')?.dataset.stage)>=2)return;
 busy=true;
 try{
  const admin=['admin','counter'].includes(info.page);
  const r=await fetch('/live?number='+(info.number||0)+'&admin='+admin,{cache:'no-store'});
  if(!r.ok)return;
  const data=await r.json();
  if(info.page==='admin'){
   if(info.rev!==data.rev||info.day!==data.day)location.reload();
   return;
  }
  if(info.menu!==data.menu && !$('details input:focus') && !$('input[type=file]')?.files.length && !$('input[name=name]')?.value){
   location.reload();return;
  }
  const messages=[];
  for(const [id,stage] of Object.entries(data.stages)){
   const prev=known.get(id);
   known.set(id,stage);
   const el=document.querySelector('[data-watch="'+id+'"]');
   if(el)el.textContent=labels[stage];
   if(id===info.number){
    if(prev!==stage){location.reload();return;}
    $('#state').dataset.stage=stage;
    $('.pass').dataset.stage=stage;
    if(stage>=2)$('#hint')?.remove();
    $('#steps').hidden=stage===3;
    document.querySelectorAll('li').forEach((li,i)=>li.classList.toggle('reached',i<=stage));
    if(stage!==0)$('#cancel')?.remove();
   }
   if(prev!=null && prev!==stage)messages.push('#'+id+' '+['접수 대기','조리를 시작했어요','준비 완료! 수령해 주세요','주문이 취소됐어요'][stage]);
  }
  if(messages.length){$('#toast').textContent=messages.join(' · ');document.title=messages[0];}
 }catch(e){$('#toast').textContent='연결을 확인하고 있어요. 잠시 후 다시 조회합니다.'}
 finally{busy=false}
}
if(info.page&&info.static!=='true'){
 setInterval(refresh,info.page==='admin'?4000:5000);
 document.addEventListener('visibilitychange',refresh);
 window.addEventListener('pageshow',e=>{if(e.persisted)location.reload()});
}