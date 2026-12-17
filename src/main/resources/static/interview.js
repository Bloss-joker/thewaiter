import {icon,item} from './icons.js'

const prompts=[
  ['周三放假吗','可以把周三也设为周末吗？'],
  ['下班后失联','下班后我变成一棵树，联系不上我怎么办？'],
  ['想休息了','如果我突然想休息一个月，可以吗？'],
  ['公司存在的意义','贵公司存在的意义是什么？'],
  ['聪明的员工','能接受员工比老板聪明吗？']
]

export function openInterview({api,esc,toast,ask},chat,signal,refreshChat){
  const box=document.querySelector('#interview')
  if(box.open||signal.aborted)return
  const path='chats/'+chat.id+'/interview'
  const q=s=>box.querySelector(s)
  let state,busy=false,reading=false,closed=false,version=0
  box.innerHTML=`<div class="interview-head">
    ${item(10)}<div><h2 id="interview-title">反向面试</h2>
    <span>${esc(chat.title)} · ${esc(chat.peer)}</span></div>
    <button class="close" id="interview-close" aria-label="关闭反向面试">${icon('close')}</button></div>
    <div class="interview-main">
      <p id="interview-note">正在翻开面试记录…</p>
      <div id="interview-thread" aria-live="polite"></div>
      <form id="interview-question" hidden>
        <div class="space-between"><b>这次你来问老板</b><small></small></div>
        <div class="interview-presets">${prompts.map(([label],i)=>`<button class="interview-preset" type="button" data-index="${i}">${label}</button>`).join('')}</div>
        <textarea rows="3" aria-label="向老板提问" required maxlength="240" placeholder="挑个话题改一改，或直接写下想问的问题。"></textarea>
        <button class="primary">${icon('send')} 发送问题</button>
      </form>
      <section id="interview-choice" hidden>
        <b>这位老板合适吗？</b>
        <p>由你决定，也可以先聊聊，改天再选。</p>
        <div><button id="interview-hire" class="soft">录用这位老板</button>
          <button id="interview-pass" class="secondary">礼貌婉拒</button></div>
      </section>
      <form id="interview-letter" hidden>
        <div class="space-between"><b></b><button type="button">再想想</button></div>
        <textarea aria-label="面试结果信" required rows="4" maxlength="500"></textarea>
        <button class="primary">发送结果信</button>
      </form>
      <section id="interview-verdict" hidden></section>
      <small class="interview-foot">问答与结果只发到本次私聊。反向面试不会改变入职邀请和员工身份。</small>
    </div>`
  const thread=q('#interview-thread'),question=q('#interview-question'),choice=q('#interview-choice')
  const letter=q('#interview-letter'),verdict=q('#interview-verdict'),note=q('#interview-note')
  const close=()=>box.close()
  q('#interview-close').onclick=close
  signal.addEventListener('abort',close,{once:true})
  const timer=setInterval(()=>{if(!document.hidden)read()},3000)
  box.onclose=()=>{
    closed=true
    clearInterval(timer)
    signal.removeEventListener('abort',close)
    box.replaceChildren()
  }
  box.showModal()

  function render(next){
    if(signal.aborted||closed)return
    if(JSON.stringify(state)===JSON.stringify(next))return
    state=next
    const {applicant,demo,deleted,questions,decision}=state
    const editable=!decision&&!deleted
    note.textContent=deleted?'岗位已下架，仍可查看之前的问答。':
      decision?'本场反向面试已结束。':
      demo?'对方是虚拟联系人，会自动回答你的问题。':
      applicant?'对方会收到私信，有空时就能回来作答。':
      questions.length?'这次由求职者提问。想答哪一道都可以。':'求职者还没出题。收到问题后，可在这里作答。'
    // Keep drafts mounted when another question arrives.
    for(const entry of questions){
      let row=q('#interview-q-'+entry.id)
      if(!row){
        row=document.createElement('article')
        row.id='interview-q-'+entry.id
        row.innerHTML=`<small>第 ${thread.childElementCount+1} 问 · 求职者</small><p>${esc(entry.question)}</p><div></div>`
        thread.append(row)
      }
      const area=row.querySelector('div')
      if(entry.answer){
        area.innerHTML=`<p class="interview-reply"><strong>${demo?'虚拟老板':'招聘方'}</strong> ${esc(entry.answer)}</p>`
      }else if(!editable||applicant){
        area.innerHTML=editable?'<small>等待老板作答</small>':'<small>未作答</small>'
      }else if(!area.querySelector('form')){
        area.innerHTML=`<form class="interview-answer">
          <textarea aria-label="回答问题" rows="2" maxlength="500" placeholder="想好怎么回答了吗？" required></textarea>
          <button class="primary">发送回答</button></form>`
        const form=area.querySelector('form')
        form.onsubmit=e=>{
          e.preventDefault()
          write(form,'/questions/'+entry.id,'PUT')
        }
      }
    }
    question.hidden=!editable||!applicant||questions.length>=6
    question.querySelector('small').textContent=questions.length+' / 6 问'
    choice.hidden=!editable||!applicant||!questions.length||!letter.hidden
    if(!editable)letter.hidden=true
    verdict.hidden=!decision
    if(decision){
      verdict.innerHTML=`<b>${decision.accept?'反向面试通过 · 录用这位老板':'反向面试结束 · 礼貌婉拒'}</b>
        <p>${esc(decision.body)}</p>`
    }
  }
  async function read(){
    if(busy||reading||closed||state?.decision||state?.deleted)return
    const at=version
    reading=true
    try{
      const result=await api(path)
      if(at===version)render(result)
    }catch(err){
      if(!closed&&!state)note.textContent=err.message+'，稍后自动重试'
    }finally{reading=false}
  }
  async function write(form,suffix,method,accept){
    const body=form.querySelector('textarea').value.trim()
    if(!body)return toast('先写点内容吧')
    if(busy)return
    busy=true
    version++
    const button=form.querySelector('.primary')
    button.disabled=true
    try{
      const result=await api(path+suffix,method,{body,accept})
      if(!closed&&!signal.aborted){
        form.reset()
        render(result)
        if(result.decision)verdict.scrollIntoView({block:'nearest'})
        else if(form===question)thread.lastElementChild?.scrollIntoView({block:'nearest'})
      }
      if(!signal.aborted)refreshChat().catch(()=>{})
    }catch(err){if(!closed)toast(err.message)}
    finally{busy=false;button.disabled=false}
  }
  for(const button of question.querySelectorAll('.interview-preset')){
    button.onclick=()=>{
      const input=question.querySelector('textarea')
      input.value=prompts[Number(button.dataset.index)][1]
      input.focus()
    }
  }
  question.onsubmit=e=>{e.preventDefault();write(question,'/questions','POST')}
  let hire
  function compose(accept){
    hire=accept
    choice.hidden=true
    letter.hidden=false
    letter.querySelector('b').textContent=accept?'写一封老板录用信':'写一封婉拒信'
    const text=letter.querySelector('textarea')
    text.value=accept?
      `恭喜你，通过了「${chat.title}」的反向面试！我愿意录用你当老板。第一场会，就用来讨论怎样少开会吧。`:
      `谢谢你来面试「${chat.title}」的老板。慎重考虑后，我决定继续寻找更合拍的搭档。祝你早日遇到理想的同事！`
    text.focus()
    letter.scrollIntoView({block:'nearest'})
  }
  q('#interview-hire').onclick=()=>compose(true)
  q('#interview-pass').onclick=()=>compose(false)
  letter.querySelector('button[type=button]').onclick=()=>{letter.hidden=true;choice.hidden=false}
  letter.onsubmit=async e=>{
    e.preventDefault()
    if(!letter.querySelector('textarea').value.trim())return toast('请填写结果信')
    if(!await ask(hire?'发出老板录用信？':'发出婉拒信？','信件将发给对方，本场反向面试随之结束。你仍然可以继续私聊，原来的入职状态不会改变。','发送结果信'))return
    if(!closed&&!signal.aborted)write(letter,'/decision','POST',hire)
  }
  read()
}
