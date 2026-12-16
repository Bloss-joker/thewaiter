import {icon,avatar} from './icons.js'

let draft='',draftKind='闲聊'
const replies=new Map()
const topics=['全部','闲聊','吐槽','脑洞','求助','公告','系统']
export async function mountForum({api,esc,ask,toast,time,state,byline,requireLogin,signedIn},root,signal) {
  let posts=await api('channel')
  if(signal.aborted) return
  let topic='全部', pending, version=0
  const open=new Set()
  const $=s=>root.querySelector(s)
  const filter=kind=>`<button type="button" data-filter="${kind}" aria-pressed="${topic===kind}">${kind==='系统'?'系统提示':kind}</button>`
  root.className='world-channel'
  root.innerHTML=`<div class="page-title"><h1>世界频道</h1><span>公会论坛</span>
    <button type="button" class="soft" id="refresh-feed">${icon('refresh')}刷新</button></div>
    <div class="forum-grid">
      ${signedIn()?`<form id="broadcast" class="surface">
        <div>${avatar(state.me.avatar)}
          <textarea name="body" rows="2" maxlength="1500" required aria-label="频道发言" placeholder="跨世界喊话，今天想吐槽点什么？">${esc(draft)}</textarea>
        </div>
        <div class="broadcast-actions">
          <select name="kind" aria-label="话题类型">${topics.slice(1,5).map(t=>`<option ${t===draftKind?'selected':''}>${t}</option>`).join('')}</select>
          <small></small>
          <button class="primary">${icon('send')}发到频道</button>
        </div>
      </form>`:'<div id="broadcast" class="surface"><button type="button" data-login class="primary">登录后发言</button></div>'}
      <aside class="news">
        <section class="surface">
          <div class="aside-cover"><span>${icon('speaker')}公会公告</span></div>
          <div id="notices"></div>
        </section>
        <section class="surface prompts"><h3>${icon('info')}系统提示</h3><div id="tips"></div></section>
      </aside>
      <div class="feed-main">
        <div class="channel-types">${topics.map(filter).join('')}</div>
        <button id="incoming" type="button" hidden class="soft">查看频道更新</button>
        <div id="feed"></div>
      </div>
    </div>`
  const form=$('#broadcast')
  function updateDraft() {
    draft=form.elements.body.value
    draftKind=form.elements.kind.value
    $('#broadcast small').textContent=`${draft.length} / 1500`
  }
  if(signedIn()) {
    form.oninput=updateDraft
    form.onchange=updateDraft
    updateDraft()
  }
  function sidebar(kind,sel) {
    $(sel).innerHTML=posts.filter(p=>p.kind===kind).slice(0,2).map(p=>
      `<button type="button" data-notice="${p.id}">${esc(p.body)}${time(p.createdAt)}</button>`
    ).join('')||'<p class="muted">暂无新内容</p>'
  }
  function replyLine(r) {
    return `<div class="channel-reply">
      ${byline(r)}
      ${r.mine?`<button type="button" class="del" data-del-reply="${r.id}">删除</button>`:''}
      <p>${esc(r.body)}</p></div>`
  }
  function postHtml(p) {
    const k=topics.indexOf(p.kind)
    return `<article class="post surface" data-post="${p.id}">
      <div class="post-header">
        ${p.kind==='系统'||p.kind==='公告'?`<span class="official">${icon(p.kind==='系统'?'info':'speaker')}</span>`:avatar(p.avatar)}
        <strong>${esc(p.author)}</strong><span class="tag tag-${k}">${esc(p.kind)}</span>
        ${time(p.createdAt)}
      </div>
      <p>${esc(p.body)}</p>
      <div class="post-controls">
        <button type="button" data-like aria-pressed="${p.liked}">${icon('heart')} ${p.likes||'点赞'}</button>
        <button type="button" data-respond aria-expanded="${open.has(p.id)}">${icon('message')} ${p.replies.length||'回复'}</button>
        ${p.mine?`<button type="button" class="del" data-del-post>${icon('trash')}删除</button>`:''}
      </div>
      <div class="responses" ${open.has(p.id)?'':'hidden'}>
        ${p.replies.map(replyLine).join('')}
        ${signedIn()?`<form class="reply-to"><textarea aria-label="频道回复" rows="1" name="body" maxlength="600" required placeholder="接个话…">${esc(replies.get(p.id))}</textarea><button class="primary">回复</button></form>`:'<button type="button" data-login class="secondary">登录后回复</button>'}
      </div>
    </article>`
  }
  function render() {
    sidebar('公告','#notices')
    sidebar('系统','#tips')
    root.querySelectorAll('[data-filter]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.filter===topic))
    $('#feed').innerHTML=posts.filter(p=>topic==='全部'||p.kind===topic).map(postHtml).join('')||
      '<div class="empty surface">这个话题还没有发言</div>'
  }
  render()
  function replace(p) {
    version++
    posts=posts.map(x=>x.id===p.id?p:x)
    const old=$(`[data-post="${p.id}"]`)
    if(old) old.outerHTML=postHtml(p)
  }
  async function refresh(auto) {
    const v=version
    const next=await api('channel')
    if(v!==version||signal.aborted) return
    if(auto) {
      pending=next
      $('#incoming').hidden=JSON.stringify(next)===JSON.stringify(posts)
    } else {
      posts=next
      $('#incoming').hidden=true
      render()
      toast('频道已刷新')
    }
  }
  const timer=setInterval(()=>{if(!document.hidden)refresh(true).catch(()=>{})},12000)
  signal.addEventListener('abort',()=>clearInterval(timer),{once:true})
  window.addEventListener('profile-updated',()=>{
    $('#broadcast .avatar').outerHTML=avatar(state.me.avatar)
    refresh(false).catch(err=>toast(err.message))
  },{signal})
  root.addEventListener('input',e=>{
    const box=e.target.closest('[data-post]')
    if(box) replies.set(Number(box.dataset.post),e.target.value)
  })
  root.onsubmit=async event=>{
    event.preventDefault()
    const el=event.target
    const data=Object.fromEntries(new FormData(el))
    if(!data.body.trim()) return toast('先写点内容吧')
    el.querySelector('button').disabled=true
    try {
      if(el===form) {
        const post=await api('channel','POST',data)
        version++
        posts=[post,...posts]
        topic='全部'
        if(draft===data.body) form.elements.body.value=''
        updateDraft()
        render()
        toast('已发到世界频道')
      } else {
        const id=Number(el.closest('[data-post]').dataset.post)
        const post=await api(`channel/${id}/replies`,'POST',data)
        if(replies.get(id)===data.body) replies.delete(id)
        replace(post)
        toast('已回复')
      }
    } catch(e) {toast(e.message)}
    finally {el.querySelector('button').disabled=false}
  }
  root.onclick=async event=>{
    const btn=event.target.closest('button[type=button]')
    if(!btn || btn.disabled) return
    const a=btn.dataset
    if(('login' in a || 'like' in a) && !requireLogin('#forum')) return
    const box=btn.closest('[data-post]')
    const id=Number(box?.dataset.post)
    const post=posts.find(p=>p.id===id)
    btn.disabled=true
    try {
      if(a.filter) {topic=a.filter;render()}
      else if(btn.id==='refresh-feed') await refresh(false)
      else if(btn.id==='incoming') {
        if(pending) await refresh(false)
      } else if(a.notice) {
        topic=posts.find(p=>p.id===Number(a.notice)).kind
        render()
        const target=$(`[data-post="${a.notice}"]`)
        target.scrollIntoView({block:'center'})
        target.animate([{background:'#dfeaff'},{background:'white'}],800)
      } else if('respond' in a) {
        if(open.has(id)) open.delete(id)
        else open.add(id)
        box.querySelector('.responses').hidden=!open.has(id)
        btn.setAttribute('aria-expanded',String(open.has(id)))
        if(open.has(id)) box.querySelector('textarea')?.focus()
      } else if('like' in a) {
        replace(await api(`channel/${id}/like`,'PUT',{active:!post.liked}))
      } else if('delPost' in a && await ask('删除发言？','这条发言下的所有回复也会被删除。','删除')) {
        await api('channel/'+id,'DELETE')
        version++
        posts=posts.filter(p=>p.id!==id)
        replies.delete(id)
        render()
      } else if(a.delReply && await ask('删除回复？','这条回复将从世界频道移除。','删除')) {
        await api('channel/replies/'+a.delReply,'DELETE')
        post.replies=post.replies.filter(r=>r.id!==Number(a.delReply))
        replace(post)
      }
    } catch(err){toast(err.message)}
    finally {btn.disabled=false}
  }
}
