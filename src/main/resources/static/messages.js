import {avatar,icon,item} from './icons.js'
import {createVoice} from './voice.js'
import {openInterview} from './interview.js'

export function createMessages(ctx) {
  const {api,esc,toast,ask,state,openJob,tile,time,show,heading,modal}=ctx
  const voice=createVoice(ctx)
  const badge=document.querySelector('#unread')
  const drafts=new Map()
  let polling=false
  function setUnread(n) {
    badge.hidden=!n
    badge.textContent=n>99?'99+':n
    document.title=(n?`(${n}) `:'')+'失业者公会 · 虚拟岗位广场'
  }
  async function inbox() {
    if(polling) return
    polling=true
    try {
      const data=await api('inbox')
      setUnread(data.unread)
      for(const s of data.signals) await voice.receive(s)
    } catch { /* A temporary disconnect should not interrupt writing. */ }
    finally {polling=false}
  }
  function start() {
    // Create any demo invitations once, before the first unread count is painted.
    api('chats').then(inbox,inbox)
    setInterval(inbox,2200)
    window.addEventListener('focus',inbox)
  }
  async function mount(context,root,signal,chatId) {
    const $=s=>root.querySelector(s)
    let chats=await api('chats')
    if(signal.aborted) return
    const interviewId=chatId?.match(/^(\d+)\/interview$/)?.[1]
    let active=chats.find(c=>c.id===Number(interviewId||chatId))
    if(!active&&matchMedia('(min-width:761px)').matches) active=chats[0]
    const id=active?.id
    let tab='全部', last=0, generation=0
    root.className='messenger surface'+(active?' chat-active':'')
    root.innerHTML=`<aside class="mail-list">
      <div class="mail-head"><h1>消息</h1><button id="reload-chats" aria-label="刷新消息">${icon('refresh')}</button></div>
      <div class="contact-search">${icon('search')}<input aria-label="搜索联系人或岗位" type="search" placeholder="搜索联系人或岗位"></div>
      <div class="mail-tab">${['全部','未读','我发布的'].map(t=>`<button data-tab="${t}" aria-pressed="${t===tab}">${t}</button>`).join('')}</div>
      <div class="contacts"></div>
    </aside>
    <div class="conversation">${active?'':`<div class="empty">${item(10)}<p>从岗位详情点击「立即沟通」，开始一段对话。</p><a href="#home" class="soft">去岗位广场</a></div>`}</div>`
    function offerLabel(chat) {
      if(chat.offer?.status==='JOINED') return '<b class="offer-joined">已入职</b>'
      if(chat.offer?.status!=='PENDING'||chat.deleted) return ''
      return `<b class="offer-pending">${chat.recruiter?'已邀请':'待确认'}</b>`
    }
    function list() {
      const term=$('.contact-search input').value.trim().toLowerCase()
      const rows=chats.filter(c=>(tab==='全部'||(tab==='未读'?c.unread:c.recruiter)) &&
        [c.title,c.peer,c.world].join(' ').toLowerCase().includes(term))
      const html=rows.map(c=>`<a class="chat-row ${c.id===id?'selected':''}" href="#messages/${c.id}">
        ${avatar(c.avatar)}
        <div><div class="space-between"><strong>${esc(c.peer)}</strong>${time(c.updatedAt)}</div>
        <div class="row-job">${offerLabel(c)}${esc(c.title)}</div>
        <div class="space-between"><span>${esc(c.preview||'尚未发送消息')}</span>
        ${c.unread?`<b class="badge">${c.unread}</b>`:''}</div></div>
      </a>`).join('')||'<p class="empty">暂无相关消息</p>'
      const contacts=$('.contacts')
      if(contacts.dataset.current!==html) {
        contacts.innerHTML=html
        contacts.dataset.current=html
      }
      setUnread(chats.reduce((n,c)=>n+c.unread,0))
    }
    function drawHeader() {
      const c=active
      $('.chat-heading').innerHTML=`
        <a class="chat-back" href="#messages" aria-label="返回消息列表">${icon('left')}</a>
        ${avatar(c.avatar)}<div><h2>${esc(c.peer)}</h2>
        <p>${c.demo?'虚拟联系人 · 自动回复':c.recruiter?(c.offer?.status==='JOINED'?'已入职员工':'求职者'):'岗位联系人'}</p></div>
        <button class="soft" id="make-call" ${c.demo?'title="虚拟联系人仅支持文字"':''}>${icon('phone')}语音通话</button>`
      $('.linked-job').disabled=c.deleted
      $('.linked-job').innerHTML=`
        ${tile(c)}<strong>${esc(c.title)}</strong><span>${c.deleted?'岗位已删除':esc(c.world)}</span>
        ${c.deleted?'':icon('right')}`
      $('#make-call').onclick=()=>c.demo?toast('虚拟联系人只回复文字，和真实访客可以语音通话'):voice.dial(c)
    }
    function pay(offer) {
      return `${offer.amount} ${offer.currency} / ${offer.period}`
    }
    function drawOffer() {
      const {offer,deleted,recruiter}=active
      $('#send-offer').hidden=!recruiter||deleted||!!offer
      const card=$('.offer-card')
      card.hidden=!offer
      if(!offer)return
      const pending=offer.status==='PENDING'
      const status=pending&&deleted?'EXPIRED':offer.status
      const label={
        PENDING:recruiter?'已邀请，等待对方确认':'收到入职邀请',
        JOINED:'已入职',
        DECLINED:recruiter?'对方已拒绝':'已拒绝',
        EXPIRED:'邀请已失效'
      }[status]
      const terms=`${offer.world} · ${offer.location} · ${pay(offer)}`
      card.dataset.status=status
      card.innerHTML=`<div class="offer-info">
          <div class="offer-title"><b>${icon(status==='JOINED'?'check':'case')}${label}</b>
            <strong title="${esc(offer.title)}">${esc(offer.title)}</strong>
          </div>
          <p title="${esc(terms)}"><span>${esc(pay(offer))}</span> · ${esc(offer.world)} · ${esc(offer.location)}</p>
        </div>
        ${status==='PENDING'&&!recruiter?`<div class="offer-actions">
          <button type="button" id="decline-offer" class="secondary">拒绝</button>
          <button type="button" id="accept-offer" class="primary">接受工作</button>
        </div>`:''}`
    }
    async function handleOffer(event) {
      const button=event.target.closest('button')
      if(!button||active.deleted)return
      const {offer,peer,title}=active
      const sending=button.id==='send-offer'
      const accept=button.id==='accept-offer'
      let prompt
      if(sending) {
        prompt=['发送入职邀请？',`邀请 ${peer} 担任「${title}」。对方确认入职后，将加入这个岗位的员工列表。`,'发送邀请']
      } else if(accept) {
        prompt=['确认入职？',`「${offer.title}」 · ${offer.world} · ${offer.location}，薪酬为 ${pay(offer)}。确认后，你将加入这个岗位的员工列表。`,'确认入职']
      } else {
        prompt=['拒绝入职邀请？',`拒绝「${offer.title}」的邀请后，将无法再次接受这份邀请。`,'确认拒绝']
      }
      if(!await ask(...prompt)||signal.aborted||!button.isConnected||button.hidden)return
      const controls=[$('#send-offer'),...root.querySelectorAll('.offer-actions button')]
      controls.forEach(el=>el.disabled=true)
      try {
        const result=await api(`chats/${id}/offer`,sending?'POST':'PUT',sending?{}:{offerId:offer.id,accept})
        if(signal.aborted)return
        active.offer=result
        drawOffer()
        toast(sending?'入职邀请已发送':accept?'已确认入职':'已拒绝邀请')
      } catch(error) {
        toast(error.message)
      } finally {
        controls.forEach(el=>el.disabled=false)
        if(!signal.aborted)refresh(true).catch(error=>toast(error.message))
      }
    }
    function conversation() {
      if(!active) return
      $('.conversation').innerHTML=`<div class="chat-heading"></div>
      <div class="chat-job">
        <button class="linked-job" type="button"></button>
        <button type="button" class="soft" id="send-offer" hidden>${icon('case')}发送入职邀请</button>
      </div>
      <section class="offer-card" aria-live="polite" hidden></section>
      <section class="messages-stream" role="log" aria-label="消息记录"></section>
      <form id="send-chat">
        <div class="chat-toolbar">
          <button type="button" id="suggest">${icon('magic')}打个招呼</button>
          <button type="button" id="attach">${icon('paper')}发送伪简历</button>
          <button type="button" id="open-interview">${icon('team')}反向面试</button>
        </div>
        <textarea name="body" rows="2" maxlength="2000" required placeholder="输入消息…" aria-label="私信内容">${esc(drafts.get(id))}</textarea>
        <div class="actions"><small>Enter 发送，Shift + Enter 换行</small><button class="primary">${icon('send')}发送</button></div>
      </form>`
      drawHeader()
      drawOffer()
      $('#send-offer').onclick=handleOffer
      $('#open-interview').onclick=()=>openInterview(ctx,active,signal,()=>refresh(true))
      if(Number(interviewId)===active.id){
        history.replaceState(null,'','#messages/'+active.id)
        $('#open-interview').click()
      }
      $('.offer-card').onclick=handleOffer
      const form=$('#send-chat'), text=form.elements.body
      text.oninput=()=>drafts.set(id,text.value)
      text.onkeydown=e=>{
        if(e.key==='Enter'&&!e.isComposing&&!e.shiftKey&&e.keyCode!==229) {
          e.preventDefault()
          if(!form.querySelector('.primary').disabled) form.requestSubmit()
        }
      }
      $('#suggest').onclick=()=>{
        if(!text.value) text.value=active.recruiter?'你好！想聊聊你对这个岗位的想法。':`你好，我对「${active.title}」很感兴趣，可以聊聊这个岗位吗？`
        drafts.set(id,text.value)
        text.focus()
      }
      $('.linked-job').onclick=()=>openJob(active.jobId).catch(err=>toast(err.message))
      $('#attach').onclick=async()=>{
        try {
          const r=await api('resume')
          if(signal.aborted) return
          const entries=[['自我介绍',r.intro],['我眼中的公会',r.understanding],['我脑补过的世界',r.ideas],['理想岗位',r.wish]].filter(([,v])=>v)
          if(!entries.length) {
            if(await ask('还没有伪简历','保存一份伪简历后，就可以发给对方。','去填写')) location.hash='resume'
            return
          }
          show(`${heading('确认发送伪简历')}
            <p class="muted">发给 ${esc(active.peer)} · ${esc(active.title)}。对方将保留下面这份副本。</p>
            <div class="resume-body">${entries.map(([k,v])=>`<h3>${k}</h3><p>${esc(v)}</p>`).join('')}</div>
            <div class="actions"><button class="secondary" data-action="close">取消</button>
            <button id="send-copy" class="primary">确认发送</button></div>`,'send-copy')
          const btn=document.querySelector('#send-copy')
          btn.onclick=async()=>{
            btn.disabled=true
            try {
              await send('',true,r)
              if(btn.isConnected) modal.close()
            } catch(e) {toast(e.message)}
            finally {btn.disabled=false}
          }
        }catch(e){toast(e.message)}
      }
      form.onsubmit=async e=>{
        e.preventDefault()
        const body=text.value
        if(!body.trim()) return toast('先写一条消息吧')
        form.querySelector('.primary').disabled=true
        try {await send(body,false)}
        catch(e){toast(e.message)}
        finally {form.querySelector('.primary').disabled=false; text.focus()}
      }
    }
    function drawMessages(rows,force=false) {
      const stream=$('.messages-stream')
      const latest=rows.at(-1)?.id||0
      if(stream.dataset.latest===String(latest)&&!force)return
      const bottom=stream.scrollHeight-stream.scrollTop-stream.clientHeight<80
      stream.dataset.latest=String(latest)
      stream.innerHTML=rows.map((m,i)=>{
        const divider=!i||Date.parse(m.createdAt)-Date.parse(rows[i-1].createdAt)>300000
        const stamp=new Date(m.createdAt).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})
        return `${divider?`<div class="msg-time">${stamp}</div>`:''}
          <div class="bubble-line ${m.mine?'sent':''}">${avatar(m.mine?state.me.avatar:active.avatar)}
          <div class="bubble ${m.resume?'attachment':''}" title="${stamp}">${m.resume?`<h4>${icon('paper')}伪简历</h4>`:''}${esc(m.body)}</div></div>`
      }).join('')||`<div class="empty">${item(10)}<p>和 ${esc(active.peer)} 打个招呼吧</p></div>`
      if(bottom||force||!last) stream.scrollTop=stream.scrollHeight
    }
    async function send(body,resume,expected) {
      await api(`chats/${id}/messages`,'POST',{body,resume,expected})
      if(!resume && drafts.get(id)===body) {
        drafts.delete(id)
        $('#send-chat textarea').value=''
      }
      if(!signal.aborted) await refresh(true)
    }
    async function refresh(force=false) {
      const v=++generation
      const [next,rows]=await Promise.all([api('chats'),id?api(`chats/${id}/messages`):null])
      if(signal.aborted||v!==generation) return
      chats=next
      const current=chats.find(x=>x.id===id)
      if(current) {
        const changed=['title','peer','avatar','deleted','world','icon'].some(k=>active[k]!==current[k])
        const offerChanged=active.offer?.id!==current.offer?.id || active.offer?.status!==current.offer?.status
        active=current
        if(changed||offerChanged) drawHeader()
        if(changed||offerChanged) drawOffer()
        drawMessages(rows,force)
        const latest=rows.at(-1)?.id
        if(!document.hidden && latest && (latest!==last||active.unread)) {
          await api(`chats/${id}/read`,'PUT',{lastId:latest})
          if(signal.aborted||v!==generation) return
          active.unread=0
          last=latest
        }
      }
      list()
    }
    list()
    conversation()
    $('.contact-search input').oninput=list
    $('.mail-tab').onclick=e=>{
      if(!e.target.dataset.tab)return
      tab=e.target.dataset.tab
      root.querySelectorAll('[data-tab]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.tab===tab))
      list()
    }
    $('#reload-chats').onclick=()=>refresh().then(()=>toast('消息已刷新')).catch(e=>toast(e.message))
    window.addEventListener('profile-updated',()=>refresh(true).catch(()=>{}),{signal})
    if(active) await refresh(true)
    if(signal.aborted) return
    const timer=setInterval(()=>{
      if(!document.hidden) refresh().catch(()=>{})
    },2400)
    signal.addEventListener('abort',()=>clearInterval(timer),{once:true})
  }
  return {mount,start}
}
