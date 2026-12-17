import {avatar,coin,icon,item} from './icons.js'
import {createMessages} from './messages.js'
import {mountForum} from './channel.js'
import {mountResume} from './resume.js'
import {mountLife} from './life.js'
import {mountCompanies} from './companies.js'
import {createAuth} from './auth.js'

const $ = selector => document.querySelector(selector)
const $$ = selector => [...document.querySelectorAll(selector)]
const modal = $('#modal'), dialogCheck = $('#confirm'), query = $('#q')
const categories = ['全部', '游戏', '动漫', '影视', '小说', '原创', '其他']
const symbols = ['grid','game','tv','film','book','magic','dots']
const sorts = ['最新发布','最多点赞','最多讨论','最早发布']
const itemLabels = ['魔法帽','史莱姆','灯笼','星球','草方块','宝箱','药水','书本','猫咪','咖啡','信封','向日葵']
const sections = {home:'岗位广场', worlds:'世界图鉴', saved:'我的收藏', mine:'我的发布'}
const state = {
  page:'home', world:'', category:0, sort:0, layout:localStorage.getItem('layout')==='list'?'list':'grid',
  jobs:[], me:null, detail:null, count:12, ready:false
}

function esc(text) {
  return String(text??'').replace(/[&<>"']/g, s => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[s]))
}
function time(date) {
  const m = Math.floor((Date.now()-Date.parse(date))/60000)
  const label = m<1?'刚刚':m<60?`${m} 分钟前`:m<1440?`${Math.floor(m/60)} 小时前`:
    m<10080?`${Math.floor(m/1440)} 天前`:new Date(date).toLocaleDateString()
  return `<time title="${new Date(date).toLocaleString()}">${label}</time>`
}
function toast(text) {
  const el = $('#toast')
  el.textContent = text
  el.showPopover()
  clearTimeout(toast.timer)
  toast.timer = setTimeout(()=>el.hidePopover(),2500)
}
async function api(path,method='GET',body) {
  const res = await fetch(`/api/${path}`, {
    method, headers:body ? {'Content-Type':'application/json'} : {}, body:JSON.stringify(body)
  }).catch(()=>{ throw new Error('暂时连不上公会，请检查网络后重试') })
  if (res.status===204) return
  const data = await res.json().catch(()=>null)
  if (!res.ok || !data) {
    const error=new Error(data?.message || '操作失败，请稍后再试')
    error.status=res.status
    if (res.status===401 && auth.signedIn()) {
      history.replaceState(null,'','#login')
      location.reload()
    }
    throw error
  }
  return data
}

function updateMe(me) {
  state.me = me
  $('#me').innerHTML = avatar(me.avatar)
  $('#my-name').textContent = me.nickname
}
function updateJob(job) {
  const index = state.jobs.findIndex(j=>j.id===job.id)
  if (index<0) state.jobs.unshift(job)
  else state.jobs[index] = job
  if (state.detail?.id===job.id) state.detail=job
  render()
}
function tile(j) {
  return `<span class="tile tile-${j.icon}">${item(j.icon)}</span>`
}
function summary(j,detail=false) {
  const i = categories.indexOf(j.category)
  return `<div class="job-top">
    ${tile(j)}
    <div class="job-heading">
      ${detail?`<h2 id="modal-title">${esc(j.title)}</h2>`:`<h2><a href="#job/${j.id}" data-action="detail">${esc(j.title)}</a></h2>`}
      <div class="world-name"><span class="tag tag-${i}">${esc(j.category)}</span><span>${esc(j.world)}</span></div>
    </div>
    ${detail?'':saveButton(j)}
  </div>`
}
function saveButton(j) {
  return `<button type="button" data-action="save" aria-label="${j.saved?'取消收藏':'收藏'}" title="${j.saved?'取消收藏':'收藏'}" aria-pressed="${j.saved}">${icon('bookmark')}</button>`
}
function facts(j) {
  return `<div class="facts">
    <span class="location">${icon('pin')}<span>${esc(j.location)}</span></span>
    <span class="pay">${coin}<span><strong>${esc(j.amount)}</strong> ${esc(j.currency)} <small>/ ${esc(j.period)}</small></span></span>
  </div>`
}
function byline(j) {
  return `<div class="author">${avatar(j.avatar)}<span>${esc(j.author)}</span>${time(j.createdAt)}</div>`
}
function likeButton(j) {
  return `<button type="button" data-action="like" aria-label="${j.liked?'取消点赞':'点赞'} ${j.likes}" aria-pressed="${j.liked}">${icon('heart')} ${j.likes}</button>`
}
function card(j) {
  return `<article class="card" data-id="${j.id}">
    ${summary(j)}
    <div class="job-body">
      ${facts(j)}
      <p>${esc(j.description)}</p>
    </div>
    <div class="card-bottom">${byline(j)}
      <div class="reactions">${likeButton(j)}
        <button type="button" data-action="discuss" aria-label="讨论 ${j.commentCount}">${icon('message')} ${j.commentCount}</button>
      </div>
    </div>
    ${state.page==='mine'&&j.mine?`<div class="job-management">
      <button type="button" class="soft" data-action="employees">${icon('team')}员工列表</button>
      <button type="button" class="secondary" data-action="inquiries">${icon('message')}查看消息</button>
    </div>`:''}
  </article>`
}
function getResults() {
  const terms = query.value.toLowerCase().trim().split(/\s+/)
  const rows = state.jobs.filter(j=>{
    if (state.page==='saved'&&!j.saved || state.page==='mine'&&!j.mine) return false
    if (state.world && j.world!==state.world) return false
    if (state.category && j.category!==categories[state.category]) return false
    const fields=[j.world,j.title,j.category,j.location,j.author,j.contact,j.amount,j.currency,j.description,j.duties,j.requirements,j.bonus].join(' ').toLowerCase()
    return terms.every(t=>fields.includes(t))
  })
  if (state.sort===1) return rows.sort((a,b)=>b.likes-a.likes)
  if (state.sort===2) return rows.sort((a,b)=>b.commentCount-a.commentCount)
  if (state.sort===3) return rows.reverse()
  return rows
}
function directory(rows) {
  const worlds = new Map()
  for (const row of rows) {
    if (!worlds.has(row.world)) worlds.set(row.world,[])
    worlds.get(row.world).push(row)
  }
  return Array.from(worlds.values(),group=>`<a class="world-link" href="#worlds/${encodeURIComponent(group[0].world)}">
    ${tile(group[0])}<div><h2>${esc(group[0].world)}</h2><span>${group.length} 个岗位 · ${esc(group[0].title)}</span></div>
    ${icon('right')}</a>`).join('')
}
function blank() {
  let message='没有找到匹配的岗位', action='reset', label='清空筛选'
  if (!state.category&&!query.value.trim()) {
    if (state.page==='saved') {
      message='还没有收藏，点岗位右上角的书签就能留住它'
      action='home'; label='逛逛岗位广场'
    } else {
      message=state.page==='mine'?'你还没有发布过岗位':'这个世界还没有岗位'
      action='publish'; label='发布第一个岗位'
    }
  }
  return `<div class="empty">${item(5)}<p>${message}</p><button data-action="${action}" class="secondary">${label}</button></div>`
}
function render() {
  if (!state.ready) return
  $$('nav a').forEach(a=>a.classList.toggle('active',a.hash==='#'+state.page))
  const custom=Object.hasOwn(pages,state.page)
  $('#board').hidden=custom
  $('#community').hidden=!custom
  if (custom) return
  const rows = getResults()
  const isDirectory = state.page==='worlds'&&!state.world
  const home = state.page==='home'&&!query.value.trim()
  $('#hero').hidden = !home
  $('#section-title').hidden = home
  const heading = state.world || (state.page==='home'?'搜索结果':sections[state.page])
  $('#section-title').innerHTML = `${state.world?`<a href="#worlds">${icon('left')}世界图鉴</a>`:''}
    <h1>${esc(heading)}</h1><span>${isDirectory?new Set(rows.map(x=>x.world)).size+' 个世界':rows.length+' 个岗位'}</span>`
  $$('#categories button').forEach((btn,i)=>btn.setAttribute('aria-pressed',String(i===state.category)))
  $('#sort-text').textContent=sorts[state.sort]
  $$('#sorting button').forEach((btn,i)=>btn.setAttribute('aria-pressed',String(i===state.sort)))
  $$('#layout button').forEach(btn=>btn.setAttribute('aria-pressed',String(btn.dataset.value===state.layout)))
  $('#layout').hidden=isDirectory
  const out=$('#results')
  out.className='jobs '+state.layout+(isDirectory?' directory':'')
  out.innerHTML = !rows.length ? blank() : isDirectory ? directory(rows) : rows.slice(0,state.count).map(card).join('')
  $('#more').hidden=rows.length<=state.count||isDirectory
}
function resetFilters() {
  query.value=''
  state.category=0
  state.count=12
  state.sort=0
}
function requireLogin(destination) {
  if (auth.signedIn()) return true
  auth.open('login',destination)
  return false
}
const context={api,esc,ask,toast,time,show,heading,byline,state,tile,openJob,modal,requireLogin,signedIn:()=>auth.signedIn()}
const messages=createMessages(context)
const auth=createAuth(context)
const pages={forum:mountForum,resume:mountResume,messages:messages.mount,life:mountLife,companies:mountCompanies}
const privateRoute=/^#(?:messages|resume|life|saved|mine|publish|companies\/(?:new|mine|\d+\/edit))(?:\/|$)/
let controller
function navigate() {
  if (state.ready && privateRoute.test(location.hash) && !auth.signedIn()) {
    const destination=location.hash
    history.replaceState(null,'','#home')
    navigate()
    requireLogin(destination)
    return
  }
  const [,page,world]=location.hash.match(/^#(worlds|saved|mine|home|forum|resume|messages|life|companies)(?:\/(.+))?$/)||[]
  team.close()
  controller?.abort()
  controller=new AbortController()
  const {signal}=controller
  const panel=$('#community')
  panel.replaceChildren()
  if (modal.open && !modal.classList.contains('publish')) modal.close()
  state.page=page||'home'
  state.world=''
  if (page==='worlds'&&world) {
    try {state.world=decodeURIComponent(world)} catch {state.world=''}
  }
  resetFilters()
  render()
  if (state.ready && Object.hasOwn(pages,state.page)) {
    const root=document.createElement('div')
    panel.append(root)
    root.innerHTML='<div class="empty">正在连接公会…</div>'
    pages[state.page](context,root,signal,world).catch(err=>{
      if(!signal.aborted) root.innerHTML=`<div class="empty"><p>${esc(err.message)}</p><a href="#${state.page}">重新加载</a></div>`
    })
  }
  window.scrollTo(0,0)
  if(state.ready && location.hash==='#publish') {
    history.replaceState(null,'','#home')
    editor()
  }
  if(state.ready && ['#login','#register'].includes(location.hash)) auth.open(location.hash.slice(1))
  const linked=location.hash.match(/^#job\/(\d+)$/)
  if (linked && state.ready) openJob(Number(linked[1])).catch(e=>toast(e.message))
}

const closeButton = `<button type="button" class="close" data-action="close" aria-label="关闭">${icon('close')}</button>`
function show(html,mode) {
  modal.className=mode
  modal.innerHTML=html
  if (!modal.open) modal.showModal()
  modal.scrollTop=0
}
function ask(title,message,confirmText) {
  dialogCheck.innerHTML=`<h2 id="check-title">${esc(title)}</h2><p>${esc(message)}</p>
    <form method="dialog" class="actions">
      <button class="secondary" value="cancel" autofocus>取消</button>
      <button class="${/^(发送|确认入职|去填写)/.test(confirmText)?'primary':'danger'}" value="yes">${esc(confirmText)}</button>
    </form>`
  dialogCheck.returnValue=''
  dialogCheck.showModal()
  return new Promise(resolve=>dialogCheck.onclose=()=>resolve(dialogCheck.returnValue==='yes'))
}
async function closeModal() {
  const form=modal.querySelector('form')
  if (form?.dataset.dirty && !(await ask('离开编辑？','这次输入的内容还没有提交。','放弃内容'))) return
  if (modal.classList.contains('edit') && state.detail) return showJob(state.detail)
  modal.close()
}
function heading(text) {
  return `<div class="dialog-heading"><h2 id="modal-title">${text}</h2>${closeButton}</div>`
}
function commentHtml(c) {
  return `<div class="comment">
    <div>${byline(c)}${c.mine?`<button data-action="remove-reply" data-value="${c.id}">删除</button>`:''}</div>
    <p>${esc(c.body)}</p>
  </div>`
}
function reactions(j) {
  return `<div class="detail-actions">${likeButton(j)}
    <button type="button" data-action="share" title="复制链接" aria-label="复制链接">${icon('share')}</button>
    ${j.mine?`<button data-action="edit">${icon('pencil')}编辑</button>
    <button data-action="remove">${icon('trash')}删除</button>`:''}</div>`
}
async function openJob(id,discuss=false) {
  const job=await api('jobs/'+id)
  updateJob(job)
  showJob(job,discuss)
}
function details(j) {
  return [['duties','岗位职责'],['requirements','任职要求'],['bonus','加分项']].map(([key,label])=>{
    const lines=(j[key]||'').split('\n').map(s=>s.trim()).filter(Boolean)
    return lines.length?`<section class="detail-part"><h4>${label}</h4><ol>${lines.map(line=>`<li>${esc(line)}</li>`).join('')}</ol></section>`:''
  }).join('')
}
function contact(j) {
  return `<div class="contact-strip">
    ${avatar(j.avatar)}
    <div><strong>${esc(j.contact||j.author)}</strong><span>${j.mine?'我的岗位':'岗位联系人'}</span></div>
    <div class="contact-buttons">${j.mine?saveButton(j):saveButton(j).replace('</button>',`${j.saved?'已收藏':'收藏'}</button>`)}
      ${j.mine?`<button type="button" class="secondary" data-action="employees">${icon('team')}员工列表</button>`:''}
      ${j.mine?'':'<button type="button" class="secondary" data-action="interview">反向面试</button>'}
      <button class="primary" data-action="${j.mine?'inquiries':'chat'}">${icon('message')}${j.mine?'查看消息':'立即沟通'}</button></div>
  </div>`
}
const team = $('#team')
const joinedDate = new Intl.DateTimeFormat('zh-CN',{year:'numeric',month:'long',day:'numeric'})
function teamMember(chatId,name,face,description,unread=0) {
  return `<li><a href="#messages/${chatId}" class="member-row">
    ${avatar(face)}
    <div><strong>${esc(name)}</strong><span>${esc(description)}</span></div>
    ${unread?`<b class="badge">${unread}</b>`:''}
    <span class="soft">${icon('message')}发消息</span>
  </a></li>`
}

function showTeam(job,initialTab) {
  const tabs={employees:'员工列表',inquiries:'岗位沟通'}
  team.innerHTML=`<div class="dialog-heading">
      ${tile(job)}
      <div><h2 id="team-title">${esc(job.title)}</h2><p>${esc(job.world)}</p></div>
      <button class="close" aria-label="关闭">${icon('close')}</button>
    </div>
    <div class="team-tabs">${Object.entries(tabs).map(([key,label])=>
      `<button type="button" data-team-tab="${key}" aria-controls="team-list">${label}</button>`).join('')}
      <button class="team-refresh" aria-label="刷新列表">${icon('refresh')}</button>
    </div>
    <section id="team-list" aria-live="polite"></section>`
  const panel=team.querySelector('#team-list')
  const buttons=team.querySelectorAll('[data-team-tab]')
  let tab=initialTab, version=0
  async function load(next) {
    tab=next
    const request=++version
    buttons.forEach(btn=>btn.setAttribute('aria-pressed',String(btn.dataset.teamTab===tab)))
    panel.innerHTML='<p class="muted">正在加载…</p>'
    try {
      const employees=tab==='employees'
      const rows=employees?await api(`jobs/${job.id}/employees`):
        (await api('chats')).filter(c=>c.recruiter && c.jobId===job.id)
      if(request!==version||!panel.isConnected||!team.open) return
      if(!rows.length) {
        panel.innerHTML=employees?`<div class="team-empty">${item(11)}<strong>还没有员工入职</strong>
          <p>从岗位私信发出邀请，对方确认入职后就会出现在这里。</p>
          <button type="button" class="soft">查看岗位沟通${icon('right')}</button></div>`:
          `<div class="team-empty">${item(10)}<strong>还没有人来信</strong>
          <p>收到求职者的消息后，就可以在聊天里邀请对方入职。</p></div>`
        if(employees) panel.querySelector('button').onclick=()=>load('inquiries')
        return
      }
      const labels={PENDING:'等待确认',DECLINED:'已拒绝',JOINED:'已入职'}
      const list=rows.map(row=>{
        if(employees) return teamMember(row.chatId,row.nickname,row.avatar,joinedDate.format(new Date(row.joinedAt))+' 入职')
        return teamMember(row.id,row.peer,row.avatar,labels[row.offer?.status]||'沟通中',row.unread)
      })
      panel.innerHTML=`<p class="team-count">${employees?'已入职':'已沟通'} ${list.length} 人</p><ul>${list.join('')}</ul>`
    } catch(error) {
      if(request===version) panel.innerHTML=`<p class="muted">${esc(error.message)}</p>`
    }
  }
  buttons.forEach(btn=>btn.onclick=()=>load(btn.dataset.teamTab))
  team.querySelector('.team-refresh').onclick=()=>load(tab)
  team.querySelector('.close').onclick=()=>team.close()
  team.onclick=async event=>{
    const chatLink=event.target.closest('a[href]')
    if(!chatLink || event.ctrlKey || event.metaKey) return
    event.preventDefault()
    if($('#reply')?.dataset.dirty && !await ask('离开讨论？','你还没有发出这条回复。','放弃回复')) return
    team.close()
    modal.close()
    location.hash=chatLink.hash
  }
  team.showModal()
  load(initialTab)
}
team.onclose=()=>{if(!team.open)team.replaceChildren()}

function showJob(j,discuss=false) {
  state.detail=j
  show(`<div class="detail-header">${summary(j,true)}
    <div class="pay"><strong>${esc(j.amount)}</strong> ${esc(j.currency)} <small>/ ${esc(j.period)}</small></div>
    ${closeButton}</div>
    <div class="job-conditions">
      <span>${icon('pin')}${esc(j.location)}</span>
      <span>${icon('case')}${esc(j.experience||'经验不限')}</span>
      <span>${icon('school')}${esc(j.education||'学历不限')}</span>
    </div>
    ${contact(j)}
    <div class="job-company" hidden></div>
    <h3 class="jd-title">职位描述</h3>
    <p class="description">${esc(j.description)}</p>
    ${details(j)}
    <div class="detail-footer">${byline(j)}${reactions(j)}</div>
    <div class="thread">
      <h3>讨论 <span>${j.commentCount}</span></h3>
      <div id="comments">${j.comments.map(commentHtml).join('')||'<p class="muted">还没有人发言，来抢个前排吧。</p>'}</div>
    </div>
    ${auth.signedIn()?`<form id="reply">${avatar(state.me.avatar)}
      <textarea name="body" aria-label="回复内容" maxlength="1000" placeholder="说说你的想法…" required rows="1"></textarea>
      <button class="primary">回复</button>
    </form>`:'<button class="secondary" data-action="login">登录后回复</button>'}`,'detail')
  const link=modal.querySelector('.job-company')
  api('jobs/'+j.id+'/company').then(company=>{
    if(!company||!link.isConnected)return
    link.hidden=false
    link.innerHTML=`<a href="#companies/${company.id}">${item(company.icon)}${esc(company.name)} · 进入公司</a>`
  }).catch(()=>{}) // A company lookup must not block the job or its replies.
  if (discuss) {
    $('#reply textarea')?.focus({preventScroll:true})
    $('.thread').scrollIntoView({block:'start'})
  }
}
function field(name,label,max,placeholder,value='',options=[],optional=false) {
  const list=options.length?` list="choose-${name}"`:''
  return `<label>${label}
    <input type="text" name="${name}"${list} value="${esc(value)}" placeholder="${placeholder}" maxlength="${max}" ${optional?'':'required'} autocomplete="off">
    ${options.length?`<datalist id="choose-${name}">${[...new Set(options)].map(o=>`<option value="${esc(o)}"></option>`).join('')}</datalist>`:''}
  </label>`
}
const ideas = [
  {title:'调休追讨员',world:'遗失的星期六',location:'日历第八列',amount:'2',currency:'个完整周末',period:'月',icon:10,
    description:'负责把被调走的周六一张张找回来，塞回大家的日历。遇到「连休八天」的海报，麻烦把欠的那两天用大字补在旁边。'},
  {title:'无效周会中止官',world:'工位博物馆',location:'三楼玻璃会议室',amount:'60',currency:'分钟自由',period:'场',icon:6,
    description:'只要有人说「我简单讲两句」，就把沙漏倒过来。沙子漏完，所有人原地传送回家。主持人也一样。'},
  {title:'空窗期守门员',world:'白日梦协会',location:'旧车站的候车厅',amount:'一张',currency:'无限次车票',period:'周',icon:8,
    description:'把前来盘问「这几个月你都干什么了」的人拦在门外。屋里有人在睡觉，有人在重新学画画。请让他们慢慢来。'},
  {title:'已读不回体验官',world:'平行星期八',location:'全宇宙远程',amount:'八小时',currency:'深睡眠',period:'晚',icon:0,
    description:'下班后收到「在吗」，看一眼，合上手机。第二天睡醒记录世界有没有因此毁灭。如果没有，照常领薪。'},
  {title:'画饼兑奖员',world:'承诺兑换局',location:'面包房后门',amount:'三枚',currency:'真金币',period:'张饼',icon:5,
    description:'接受离职员工带来的旧聊天记录，把「年底一定给你涨」兑成现钱。柜台旁有一台烤箱，专门处理过期的饼。'}
]
let lastIdea=-1
async function inspire() {
  const form=$('#editor')
  if (form.dataset.dirty && !await ask('要换一份草稿吗？','新草稿会替换你刚才填写的内容。','替换草稿')) return
  lastIdea=lastIdea<0?Math.floor(Math.random()*ideas.length):(lastIdea+1)%ideas.length
  for (const [key,value] of Object.entries({...ideas[lastIdea],category:'原创'})) form.elements.namedItem(key).value=value
  delete form.dataset.dirty
  form.elements.title.focus()
  form.elements.title.select()
}
function editor(j) {
  if (!requireLogin('#publish')) return
  const existing=state.world && state.jobs.find(x=>x.world===state.world)
  const draft=j||{icon:existing?.icon??0,period:'月',category:existing?.category||(state.category?categories[state.category]:'原创'),world:state.world}
  show(`${j?heading('编辑岗位'):`<div class="dialog-heading"><h2 id="modal-title">发布虚拟岗位</h2>
    <button type="button" data-action="idea">${icon('magic')}来点灵感</button>${closeButton}</div>`}
    <form id="editor">
      <fieldset><legend>岗位图标</legend>
        <div class="choices">${itemLabels.map((name,i)=>`<label title="${name}">
          <input type="radio" name="icon" aria-label="${name}" value="${i}" ${draft.icon===i?'checked':''}>
          ${tile({icon:i})}</label>`).join('')}</div>
      </fieldset>
      ${field('title','岗位名称',60,'例如，云朵试睡员',draft.title)}
      <div class="pair">
        <label>世界类型<select name="category">${categories.slice(1).map(c=>`<option ${c===draft.category?'selected':''}>${c}</option>`).join('')}</select></label>
        ${field('world','所属世界',48,'选择作品或自创世界',draft.world,state.jobs.map(x=>x.world))}
      </div>
      ${field('location','工作地点',80,'例如，天空之城 · 第三片云',draft.location,['全宇宙远程','家里蹲','随处办公',...state.jobs.map(x=>x.location)])}
      <div class="salary">
        ${field('amount','薪酬',24,'如 3,000 或一袋',draft.amount)}
        ${field('currency','货币或报酬',24,'金币、快乐…',draft.currency,['金币','星尘','瓶盖','小时睡眠',...state.jobs.map(x=>x.currency)])}
        ${field('period','结算周期',16,'次',draft.period,['月','天','小时','周','年','次','趟','晚','任务'])}
      </div>
      <div class="hiring-fields">
        ${field('contact','联系人姓名',30,state.me.nickname,draft.contact,[],true)}
        ${field('experience','经验',40,'经验不限',draft.experience,['经验不限','接受新手','1 年以上','有过一次冒险经历'],true)}
        ${field('education','学历',40,'学历不限',draft.education,['学历不限','初级魔法师','自学成才','本科'],true)}
      </div>
      <label>职位描述<textarea name="description" rows="3" maxlength="4000" required placeholder="在这个世界里，工作内容、福利和不合理的规定都由你来写。">${esc(draft.description)}</textarea></label>
      <details class="extras" ${j?'open':''}><summary>岗位职责、任职要求和加分项 <small>选填</small></summary>
        ${[['duties','岗位职责','每晚给移动的楼梯排班'],['requirements','任职要求','能接受偶尔迷路'],['bonus','加分项','听得懂猫头鹰说话']].map(([k,name,hint])=>
          `<label>${name}<textarea name="${k}" rows="2" maxlength="${k==='bonus'?1000:2000}" placeholder="每行一项，例如${hint}">${esc(draft[k])}</textarea></label>`).join('')}
      </details>
      <div class="actions"><span class="author">${avatar(state.me.avatar)}<span>${esc(state.me.nickname)}</span></span>
        <button type="button" class="secondary" data-action="close">取消</button>
        <button class="primary">${j?'保存修改':'发布岗位'}</button>
      </div>
    </form>`,j?'edit':'publish')
}
function profile() {
  show(`${heading('编辑资料')}
    <form id="profile-form">
      <fieldset><legend>头像</legend><div class="choices">${Array.from({length:8},(_,i)=>`
        <label><input type="radio" name="avatar" value="${i}" aria-label="头像 ${i+1}" ${state.me.avatar===i?'checked':''}>
        ${avatar(i)}</label>`).join('')}</div></fieldset>
      ${field('nickname','公会昵称',20,'取个新名字',state.me.nickname)}
      <p class="muted">昵称与头像会同步到你的公会账号。</p>
      <div class="actions"><button class="primary">保存资料</button></div>
    </form>`,'profile')
}
function about() {
  show(`${heading('公会守则')}
    <p>这里是给失业者和所有想象另一种生活的人留的一张桌子。空窗期不需要解释，简历也不必带。</p>
    <h3>现实的气，尽管写进岗位里</h3>
    <p>捏造一个世界，或去喜欢的作品里发一条招聘。可以拿星期一当工资，也可以让老板自己写周报。</p>
    <h3>所有岗位均为虚构</h3>
    <p>这里不进行真实招聘或交易。伪简历只写虚构内容，请勿索取真实简历、联系方式、证件或转账。保护彼此的隐私，别把怒气撒向同伴。</p>
    <h3>保管好你的公会身份</h3>
    <p>游客可以逛岗位广场、世界图鉴和论坛。使用邮箱登录后，就能发布岗位、收藏、私聊和参与讨论。</p>`,'about')
}
async function submit(form) {
  const data=Object.fromEntries(new FormData(form))
  if (form.id==='profile-form') {
    data.avatar=Number(data.avatar)
    updateMe(await api('me','PUT',data))
    modal.close()
    toast('个人资料已保存')
    window.dispatchEvent(new Event('profile-updated'))
    state.jobs=await api('jobs')
    render()
  } else if (form.id==='editor') {
    const editing=modal.classList.contains('edit')
    data.icon=Number(data.icon)
    const job=await api(editing?'jobs/'+state.detail.id:'jobs',editing?'PUT':'POST',data)
    if (!editing) {
      history.replaceState(null,'','#home')
      navigate()
    }
    updateJob(job)
    showJob(job)
    toast(editing?'岗位已更新':'你的岗位已发布到广场')
  } else if (form.id==='reply') {
    const id=state.detail.id
    const comment=await api(`jobs/${id}/comments`,'POST',data)
    const job=state.jobs.find(j=>j.id===id)
    if (job && !job.comments.some(x=>x.id===comment.id)) {
      job.comments.push(comment)
      job.commentCount++
      updateJob(job)
    }
    if (form.isConnected) {
      showJob(job,true)
      modal.scrollTop=modal.scrollHeight
    }
    toast('已回复')
  }
}

function closeMenus() {
  $$('.dropdown').forEach(el=>el.hidden=true)
  $$('button[aria-controls][aria-expanded]').forEach(el=>el.setAttribute('aria-expanded','false'))
}
async function act(btn) {
  const action=btn.dataset.action
  const value=btn.dataset.value
  const cardId=Number(btn.closest('.card')?.dataset.id)
  const j=cardId?state.jobs.find(x=>x.id===cardId):state.detail
  if (action==='close') return closeModal()
  if (action==='about') return about()
  if (action==='retry') return boot()
  if (!state.ready) return toast('正在连接公会，请稍后再试')
  if (['chat','interview','inquiries','employees','save','like','edit','remove','remove-reply','profile','login'].includes(action)) {
    if (!requireLogin(j ? '#job/'+j.id : location.hash)) return
  }
  switch(action) {
    case 'layout':
      state.layout=value
      localStorage.setItem('layout',value)
      return render()
    case 'category': case 'sort':
      state[action]=Number(value)
      state.count=12
      return render()
    case 'more':
      state.count+=12
      return render()
    case 'reset':
      resetFilters()
      return render()
    case 'home':
      location.hash='home'
      return navigate()
    case 'search':
      $('.search').classList.add('expanded')
      return query.focus()
    case 'clear':
      query.value=''
      $('.search').classList.remove('expanded')
      return render()
    case 'publish': return editor()
    case 'idea': return inspire()
    case 'profile': return profile()
    case 'random': {
      if (!state.jobs.length) return editor()
      const id=state.jobs[Math.floor(Math.random()*state.jobs.length)].id
      return openJob(id)
    }
    case 'detail':
    case 'discuss': return openJob(j.id,action==='discuss')
    case 'interview':
    case 'chat': {
      if ($('#reply')?.dataset.dirty && !await ask('离开讨论？','你还没有发出这条回复。','放弃回复')) return
      const chat=await api('chats','POST',{jobId:j.id})
      if(!btn.isConnected) return
      modal.close()
      location.hash='messages/'+chat.id+(action==='interview'?'/interview':'')
      return
    }
    case 'employees':
    case 'inquiries': return showTeam(j,action)
    case 'edit': return editor(j)
    case 'share':
      await navigator.clipboard.writeText(`${location.origin}/#job/${j.id}`)
      return toast('岗位链接已复制')
    case 'remove':
      if (!await ask('删除这个岗位？','岗位和讨论将被删除，员工列表将关闭，待确认的邀请会失效。聊天记录会保留。','确认删除')) return
      await api(`jobs/${j.id}`,'DELETE')
      state.jobs=state.jobs.filter(x=>x.id!==j.id)
      modal.close()
      render()
      return toast('岗位已删除')
    case 'remove-reply':
      if (!await ask('删除这条回复？','删除后将无法恢复。','确认删除')) return
      await api('comments/'+value,'DELETE')
      j.comments=j.comments.filter(x=>x.id!==Number(value))
      j.commentCount=j.comments.length
      updateJob(j)
      $('#comments').innerHTML=j.comments.map(commentHtml).join('')||'<p class="muted">还没有人发言，来抢个前排吧。</p>'
      $('.thread h3 span').textContent=j.commentCount
      return toast('回复已删除')
    case 'save':
    case 'like': {
      const job=await api(`jobs/${j.id}/${action}`,'PUT',{active:!(action==='like'?j.liked:j.saved)})
      updateJob(job)
      if (state.detail?.id===job.id && $('.detail-actions')) $('.detail-actions').outerHTML=reactions(job)
      if (state.detail?.id===job.id && $('.contact-strip')) $('.contact-strip').outerHTML=contact(job)
      if (action==='save') toast(job.saved?'已加入我的收藏':'已取消收藏')
      break
    }
  }
}
document.addEventListener('click',async event=>{
  const btn=event.target.closest('[data-action]')
  if (btn?.hasAttribute('aria-controls')) {
    const menu=document.getElementById(btn.getAttribute('aria-controls'))
    const opening=menu.hidden
    closeMenus()
    menu.hidden=!opening
    btn.setAttribute('aria-expanded',String(opening))
    return
  }
  closeMenus()
  if (!event.target.closest('.search')) $('.search').classList.remove('expanded')
  if (event.target===modal && !modal.querySelector(':disabled')) {
    const r=modal.getBoundingClientRect()
    if (event.clientX<r.left || event.clientX>r.right || event.clientY<r.top || event.clientY>r.bottom) return closeModal()
  }
  const nav=event.target.closest('a[href^="#"]')
  if (nav && state.ready && privateRoute.test(nav.hash) && !auth.signedIn()) {
    event.preventDefault()
    return auth.open('login',nav.hash)
  }
  if (nav && !btn && nav.hash===location.hash) {
    event.preventDefault()
    navigate()
  }
  if (!btn || event.ctrlKey || event.metaKey) return
  event.preventDefault()
  if (btn.dataset.busy) return
  btn.dataset.busy='1'
  try {await act(btn)} catch(e){toast(e.message)}
  finally {delete btn.dataset.busy}
})
modal.addEventListener('input',e=>{if(e.target.form)e.target.form.dataset.dirty='1'})
modal.addEventListener('cancel',event=>{
  event.preventDefault()
  if(!modal.querySelector(':disabled')) closeModal()
})
modal.addEventListener('close',()=>{
  if(modal.open) return
  state.detail=null
  modal.innerHTML=''
  if (location.hash.startsWith('#job/')) history.replaceState(null,'','#home')
})
modal.addEventListener('submit',async e=>{
  e.preventDefault()
  const form=e.target
  const buttons=$$('#modal button')
  buttons.forEach(btn=>btn.disabled=true)
  try {await submit(form)} catch(err){toast(err.message)}
  finally {buttons.forEach(btn=>btn.disabled=false)}
})
query.addEventListener('input',()=>{
  if(Object.hasOwn(pages,state.page)){
    const text=query.value
    history.pushState(null,'','#home')
    navigate()
    query.value=text
  }
  state.count=12
  render()
})
document.addEventListener('keydown',event=>{
  if($('dialog[open]') || (event.target!==query && event.target.matches('input,textarea,select,[contenteditable]'))) return
  if(event.key==='Escape') {
    closeMenus()
    if (document.activeElement===query) {
      query.value=''
      query.blur()
      $('.search').classList.remove('expanded')
      render()
    }
  }
  if(event.key==='/'&&document.activeElement!==query&&!event.ctrlKey&&!event.altKey&&!event.metaKey) {
    event.preventDefault()
    $('.search').classList.add('expanded')
    query.focus()
  }
})
window.addEventListener('hashchange',navigate)
$$('[data-icon]').forEach(el=>el.innerHTML=icon(el.dataset.icon))
$('#categories').innerHTML=categories.map((label,i)=>`<button data-action="category" data-value="${i}" aria-pressed="${i===0}">${icon(symbols[i])}${label}</button>`).join('')
$('#sorting').innerHTML=sorts.map((label,i)=>`<button data-action="sort" data-value="${i}">${label}${icon('check')}</button>`).join('')
async function boot() {
  try {
    updateMe(await api('me'))
    await auth.load()
    state.jobs=await api('jobs')
    state.ready=true
    navigate()
    if (auth.signedIn()) messages.start()
  } catch(e) {
    $('#results').innerHTML=`<div class="empty"><p>${esc(e.message)}</p><button data-action="retry" class="secondary">重试</button></div>`
  }
}
boot()
