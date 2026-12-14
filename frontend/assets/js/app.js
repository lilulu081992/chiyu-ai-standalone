/* 交互逻辑 */
let currentScenario='implant',demoRunning=false,timers=[];
function switchPage(id,navEl){
  document.querySelectorAll('.page').forEach(p=>p.classList.remove('active'));
  document.getElementById('page-'+id).classList.add('active');
  document.querySelectorAll('.nav-item').forEach(n=>n.classList.remove('active'));
  if(navEl&&navEl.classList.contains('nav-item'))navEl.classList.add('active');
  else{const map={dashboard:0,demo:1,appointments:2,kb:3,stores:4,roi:5};const items=document.querySelectorAll('.nav-item');if(items[map[id]])items[map[id]].classList.add('active');}
  window.scrollTo({top:0,behavior:'smooth'});
}
function selectScenario(key){
  if(demoRunning)return;
  currentScenario=key;
  ['implant','clean','emergency'].forEach(k=>document.getElementById('sc-'+k).classList.toggle('active',k===key));
  resetDemo();
  const s=scenarios[key];
  document.getElementById('callerAvatar').textContent=s.avatar;
  document.getElementById('callerName').textContent=s.caller;
  document.getElementById('callerNum').textContent=s.num;
}
function resetDemo(){
  timers.forEach(clearTimeout);timers=[];demoRunning=false;
  document.getElementById('chatArea').innerHTML='<div class="chat-placeholder"><svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="#cbd5e1" stroke-width="1.5"><path d="M22 16.9v3a2 2 0 0 1-2.2 2 19.8 19.8 0 0 1-8.6-3.1 19.5 19.5 0 0 1-6-6A19.8 19.8 0 0 1 2.1 4.2 2 2 0 0 1 4.1 2h3a2 2 0 0 1 2 1.7c.1 1 .4 2 .7 2.9a2 2 0 0 1-.5 2.1L8.1 9.9a16 16 0 0 0 6 6l1.2-1.2a2 2 0 0 1 2.1-.5c.9.3 1.9.6 2.9.7a2 2 0 0 1 1.7 2z"/></svg>点击「开始模拟来电」观看演示</div>';
  const cs=document.getElementById('callStatus');cs.textContent='待接通';cs.className='call-status';
  document.getElementById('demoSummary').innerHTML='<div class="summary-item">通话状态<strong>未开始</strong></div><div class="summary-item">识别意图<strong>—</strong></div><div class="summary-item">响应时间<strong>—</strong></div><div class="summary-item">最终结果<strong>—</strong></div>';
}
function startDemo(){
  if(demoRunning)return;
  const s=scenarios[currentScenario],area=document.getElementById('chatArea');
  area.innerHTML='';demoRunning=true;
  const cs=document.getElementById('callStatus');cs.textContent='通话中 · 正在识别';cs.className='call-status active';
  document.getElementById('demoSummary').innerHTML='<div class="summary-item">通话状态<strong>通话中</strong></div><div class="summary-item">识别意图<strong>识别中…</strong></div><div class="summary-item">响应时间<strong>—</strong></div><div class="summary-item">最终结果<strong>—</strong></div>';
  let i=0;
  function next(){
    if(i>=s.steps.length){
      cs.textContent='通话结束';cs.className='call-status end';demoRunning=false;
      const su=s.summary;
      document.getElementById('demoSummary').innerHTML='<div class="summary-item">通话状态<strong>已结束</strong></div><div class="summary-item">识别意图<strong>'+su.intent+'</strong></div><div class="summary-item">响应时间<strong>'+su.latency+'</strong></div><div class="summary-item">最终结果<strong style="color:var(--primary)">'+su.result+'</strong></div>';
      return;
    }
    appendMsg(s.steps[i]);i++;
    timers.push(setTimeout(next,s.steps[i-1].role==='ai'?1700:1000));
  }
  timers.push(setTimeout(next,600));
}
function appendMsg(step){
  const area=document.getElementById('chatArea');
  const isAi=step.role==='ai';
  const div=document.createElement('div');div.className='msg '+(isAi?'ai':'patient');
  let bookingHtml='';
  if(step.booking){
    bookingHtml='<div class="booking-card"><div class="bc-title"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><path d="M20 6L9 17l-5-5"/></svg>'+step.booking.title+'</div>'+step.booking.rows.map(r=>'<div class="bc-row"><span>'+r[0]+'</span><span>'+r[1]+'</span></div>').join('')+'</div>';
  }
  div.innerHTML='<div class="msg-avatar">'+(isAi?'AI':'患')+'</div><div class="msg-body"><div class="bubble">'+step.text+'</div>'+bookingHtml+(isAi?'<div class="msg-meta"><span class="chip">'+step.intent+'</span><span>响应 '+step.latency+'</span><span>来源 '+step.source+'</span></div>':'')+'</div>';
  area.appendChild(div);area.scrollTop=area.scrollHeight;
}
function switchTab(el,id){
  el.parentElement.querySelectorAll('.tab').forEach(t=>t.classList.remove('active'));el.classList.add('active');
  ['tab-price','tab-doctor','tab-faq'].forEach(t=>document.getElementById(t).style.display=t===id?'block':'none');
}
function calcROI(){
  const stores=+document.getElementById('roiStores').value||0;
  const calls=(+document.getElementById('roiCalls').value||0)*stores;
  const cost=+document.getElementById('roiCost').value||0;
  const value=+document.getElementById('roiValue').value||0;
  const covered=Math.round(calls*.98);
  const manual=Math.round(calls*.65);
  const extraCalls=covered-manual;
  const saved=Math.round(extraCalls*.28);
  const revenue=saved*value;
  const labor=cost*stores;
  document.getElementById('roiSaved').textContent=saved.toLocaleString();
  document.getElementById('roiRevenue').textContent='¥'+Math.round(revenue/10000).toLocaleString()+'万';
  document.getElementById('roiLabor').textContent='¥'+Math.round(labor/10000).toLocaleString()+'万';
  document.getElementById('roiCovered').textContent=covered.toLocaleString();
  document.getElementById('roiRatio').textContent=(revenue+labor>0?((revenue+labor)/Math.max(cost*stores*.3,1)).toFixed(1):'0')+'x';
}
function openModal(){document.getElementById('modal').classList.add('show')}
function closeModal(){document.getElementById('modal').classList.remove('show')}
document.getElementById('modal').addEventListener('click',function(e){if(e.target===this)closeModal()});
let toastTimer;
function toast(msg){
  const t=document.getElementById('toast');t.textContent=msg;t.classList.add('show');
  clearTimeout(toastTimer);toastTimer=setTimeout(()=>t.classList.remove('show'),2200);
}
calcROI();
