import {icon,avatar,item} from './icons.js'

const treasures=['请假魔法帽','果冻前台','不灭夜灯','私人行星','屋顶草坪','点子宝箱','灵感药剂','秘密手册','首席橘猫','无限续杯','时光信箱','向阳花']
const role=c=>c.mine?'我创办的':c.joined?'已加入':c.eligible?'可加入':''
const back='<a class="co-back" href="#companies">'+icon('left')+' 公司街区</a>'

export async function mountCompanies(ctx,root,signal,path){
  const {api,esc,tile}=ctx
  root.className='companies'
  const match=path?.match(/^(\d+)(\/edit)?$/)
  if(match){
    const [company,jobs]=await Promise.all([api('companies/'+match[1]),api('jobs')])
    if(signal.aborted)return
    if(match[2]&&company.mine)return editor(ctx,root,jobs,company)
    return detail(ctx,root,company,jobs,signal)
  }
  const all=await api('companies')
  if(signal.aborted)return
  const personal=path==='mine'
  const list=personal?all.filter(role):all
  const mine=list.find(c=>c.mine)
  if(path==='new'){
    if(mine){location.replace('#companies/'+mine.id);return}
    const jobs=await api('jobs')
    if(!signal.aborted)editor(ctx,root,jobs)
    return
  }
  list.sort((a,b)=>Number(!!role(b))-Number(!!role(a)))
  root.innerHTML=`<section class="co-hero">
    <h1>${personal?'我的公司':'公司街区'}</h1>
    <p>${personal?'在这里找到你创办、加入或可以加入的公司。':'招一群同好，开一家只在想象里营业的公司。'}</p>
    ${mine?`<a class="soft" href="#companies/${mine.id}">${icon('team')} 回我的公司</a>`:
      `<a class="soft" id="company-new" href="#companies/new">${icon('plus')} 创办公司</a>`}
  </section>
  <div class="page-title"><h2>${personal?'与我有关':'街区名录'}</h2><span>${list.length} 家公司</span>
  ${personal?'<a class="soft" href="#companies">全部公司</a>':ctx.signedIn()?'<a class="soft" href="#companies/mine">我的公司</a>':''}</div>
  <div class="co-directory">${list.map(c=>`<a class="surface co-card" href="#companies/${c.id}">
    <div class="co-row">${tile(c)}<div><h3>${esc(c.name)}</h3>
    <small>${esc(c.ownerName)} 创办</small></div></div>
    <p>${esc(c.culture||c.description||'正在等第一个故事发生。')}</p>
    <div class="space-between"><small>${c.jobIds.length} 个岗位　${c.memberCount} 位成员</small><b>${role(c)||'逛逛 →'}</b></div>
  </a>`).join('')}</div>
  ${!list.length?`<div class="surface co-empty">${item(5)}<h2>第一间铺子，留给你</h2>
    <p>选个招牌，摆上喜欢的宝物。已经发布的岗位，也可以挂到公司名下。</p></div>`:''}`
}

function editor({api,esc,toast,tile,ask},root,jobs,c){
  const owned=jobs.filter(j=>j.mine)
  const choices=(label,name,multi,selected)=>`<fieldset><legend>${label}</legend><div class="co-picks">
    ${treasures.map((s,i)=>`<label title="${s}"><input name="${name}" type="${multi?'checkbox':'radio'}"
      aria-label="${s}" value="${i}" ${selected.includes(i)?'checked':''}>${tile({icon:i})}</label>`).join('')}
    </div></fieldset>`
  const cancel='#companies'+(c?'/'+c.id:'')
  root.innerHTML=`${back}<form id="company-editor" class="surface">
    <h1>${c?'打理公司':'创办公司'}</h1>
    <label>公司名称<input name="name" required maxlength="32" value="${esc(c?.name)}" placeholder="比如，月亮维修有限公司"></label>
    ${choices('公司标志','icon',false,[c?.icon??3])}
    <label>公司简介<textarea name="description" maxlength="500" rows="3" placeholder="这家公司因为什么而诞生？">${esc(c?.description)}</textarea></label>
    <label>企业文化<input name="culture" maxlength="120" placeholder="来去自由，灵感来了再开门" value="${esc(c?.culture)}"></label>
    ${choices('公司资产架 · 自选至多三件藏品','assets',true,c?.assets??[])}
    <fieldset class="co-bind"><legend>挂靠我发布的岗位</legend>
    <small>已入职的同事可以自己选择加入公司。取消挂靠会撤销相应的交流区资格，不影响原岗位。</small>
    ${owned.map(j=>`<label><input type="checkbox" name="jobIds" value="${j.id}" ${c?.jobIds.includes(j.id)?'checked':''}>
      ${esc(j.title)} · ${esc(j.world)}</label>`).join('')||'<p>还没有发布岗位，可以先开公司，稍后再来挂靠。</p>'}</fieldset>
    <div class="actions"><a href="${cancel}">取消</a><button class="primary">${c?'保存修改':'开张营业'}</button></div>
  </form>`
  const form=root.querySelector('form')
  form.onchange=e=>{
    if(e.target.name==='assets'&&form.querySelectorAll('[name=assets]:checked').length>3){
      e.target.checked=false
      toast('资产架只能摆三件，先收起一件吧')
    }
  }
  form.onsubmit=async e=>{
    e.preventDefault()
    const data=new FormData(form)
    const draft={name:data.get('name').trim(),icon:Number(data.get('icon')),culture:data.get('culture'),
      description:data.get('description'),jobIds:data.getAll('jobIds').map(Number),assets:data.getAll('assets').map(Number)}
    if(!draft.name)return toast('请填写公司名称')
    if(c?.jobIds.some(id=>!draft.jobIds.includes(id))&&
      !await ask('取消部分挂靠？','只通过这些岗位加入的成员将退出交流区。重新挂靠后，他们可以再次选择加入。','取消挂靠'))return
    await submit(form.querySelector('button'),toast,async()=>{
      const result=await api(c?'companies/'+c.id:'companies',c?'PUT':'POST',draft)
      if(form.isConnected)location.replace('#companies/'+result.id)
    })
  }
}

async function submit(btn,toast,fn){
  if(btn.disabled)return
  btn.disabled=true
  try{await fn()}catch(err){toast(err.message)}
  finally{btn.disabled=false}
}

function detail(ctx,root,c,jobs,signal){
  const {api,esc,toast,ask,time,tile,openJob}=ctx
  const path='companies/'+c.id
  const privateRoom=c.mine||c.joined
  const linked=jobs.filter(j=>c.jobIds.includes(j.id))
  const shelf=c.assets.map(i=>`<div>${item(i)}${treasures[i]}</div>`).join('')
  root.innerHTML=`${back}
  <article id="company-page">
    <div class="surface co-profile">
      <div class="co-row">${tile(c)}<div><h1>${esc(c.name)}</h1>
        <small>${esc(c.ownerName)} 创办 · ${new Date(c.createdAt).toLocaleDateString()} 开张</small></div>
        ${c.mine?`<a class="soft" id="company-edit" href="#${path}/edit">${icon('pencil')}打理公司</a>`:
          c.joined?'<button id="company-leave" class="secondary">退出公司</button>':
          c.eligible?'<button id="company-join" class="primary">加入公司</button>':''}
      </div>
      ${c.description?`<p>${esc(c.description)}</p>`:''}
      ${c.culture?`<blockquote>“ ${esc(c.culture)} ”</blockquote>`:''}
      ${c.eligible&&!c.joined?'<small>加入后，成员可见你的公会昵称、头像和关联岗位。随时可退出，不影响入职。</small>':''}
    </div>
    <div class="co-columns">
      <div>
        <section class="surface"><h2>公司公告</h2>
        ${c.mine?`<form id="notice-form"><textarea rows="2" aria-label="公告正文" maxlength="600" required placeholder="写一条所有访客都能看到的公告"></textarea><button class="primary">发布公告</button></form>`:''}
        <div id="company-notices"></div></section>
        ${privateRoom?`<section class="surface co-private">
          <h2>公司茶水间</h2><small>仅创办人和主动加入的成员可见 · 最近 80 条</small>
          <div id="company-stream"></div>
          <form id="company-talk"><textarea rows="2" aria-label="公司聊天" required maxlength="500" placeholder="给同事留句话……"></textarea><button class="primary">发送</button></form>
        </section>`:''}
        <section class="surface"><h2>在招岗位</h2>
        ${linked.map(j=>`<button class="co-row co-job" data-job="${j.id}">${tile(j)}<span>${esc(j.title)}<small>${esc(j.world)} · ${esc(j.amount)} ${esc(j.currency)} / ${esc(j.period)}</small></span></button>`).join('')||'<small>暂无挂靠岗位</small>'}
        ${c.mine?'<a href="#publish" class="co-back">发布岗位</a>':''}</section>
      </div>
      <aside>
        ${shelf?`<section class="surface"><h2>公司资产架</h2><div class="co-shelf">${shelf}</div></section>`:''}
        <section class="surface"><h2>公司成员 · ${c.memberCount}</h2>
        <p>创办人　${esc(c.ownerName)}</p>
        ${privateRoom?`<div id="company-members">${c.members.map(m=>`<div class="co-row">${avatar(m.avatar)}<div>${esc(m.nickname)}<small>${m.titles.map(esc).join(' / ')}</small></div></div>`).join('')||'<small>还没有同事加入。</small>'}</div>`:
          '<small>员工名单仅对公司内部开放。关联岗位入职后可以自由加入或退出。</small>'}</section>
        <section class="surface"><h2>公司小史</h2><div id="company-history"></div></section>
      </aside>
    </div>
  </article>`
  const q=s=>root.querySelector(s)
  for(const btn of root.querySelectorAll('[data-job]')){
    btn.onclick=()=>submit(btn,toast,()=>openJob(Number(btn.dataset.job)))
  }
  const join=q('#company-join'),leave=q('#company-leave')
  if(join||leave)(join||leave).onclick=async()=>{
    if(leave&&!await ask('退出公司？','原岗位和入职记录会保留。已发的聊天仍可见，有资格时可以再次加入。','退出公司'))return
    await submit(join||leave,toast,async()=>{
      await api(path+'/membership','PUT',{active:!!join})
      if(!signal.aborted)location.reload()
    })
  }

  function renderBoard(data){
    q('#company-notices').innerHTML=data.notices.map(n=>`<div class="co-notice"><p>${esc(n.body)}</p>
      ${time(n.createdAt)} ${c.mine?`<button data-notice="${n.id}">撤下</button>`:''}</div>`).join('')||'<small>暂时没有新公告。</small>'
    q('#company-history').innerHTML=data.history.map(h=>`<p>${esc(h.body)} ${time(h.createdAt)}</p>`).join('')
  }
  renderBoard(c)
  if(c.mine){
    const refresh=async()=>renderBoard(await api(path))
    const form=q('#notice-form')
    form.onsubmit=e=>{
      e.preventDefault()
      submit(form.querySelector('button'),toast,async()=>{
        const box=form.querySelector('textarea'),body=box.value
        await api(path+'/notices','POST',{body})
        if(box.value===body)form.reset()
        await refresh()
      })
    }
    q('#company-notices').onclick=async e=>{
      const btn=e.target.closest('[data-notice]')
      if(!btn||!await ask('撤下公告？','访客和其他成员将不再看到它。','撤下'))return
      await submit(btn,toast,async()=>{
        await api(path+'/notices/'+btn.dataset.notice,'DELETE')
        await refresh()
      })
    }
  }
  if(privateRoom)room(ctx,root,signal,path+'/messages')
}

function room({api,esc,toast,time},root,signal,path){
  const stream=root.querySelector('#company-stream'),form=root.querySelector('#company-talk')
  let lastId=null,serial=0
  async function load(force=false){
    const request=++serial
    try{
      const rows=await api(path)
      if(signal.aborted||request!==serial)return
      const id=rows.at(-1)?.id??0
      if(id===lastId&&!force)return
      const nearEnd=stream.scrollHeight-stream.scrollTop-stream.clientHeight<54
      stream.innerHTML=rows.map(m=>`<div class="co-row">${avatar(m.avatar)}<div><small>${m.mine?'我':esc(m.nickname)} · ${time(m.createdAt)}</small>
        <p>${esc(m.body)}</p></div></div>`).join('')||'<small>茶水刚沏好，来聊两句吧。</small>'
      if(nearEnd||force||lastId===null)stream.scrollTop=stream.scrollHeight
      lastId=id
    }catch(err){
      if(signal.aborted)return
      if([403,404].includes(err.status)){location.reload();return}
      if(force||lastId===null)toast(err.message)
    }
  }
  form.onsubmit=e=>{
    e.preventDefault()
    const box=form.querySelector('textarea'),body=box.value
    submit(form.querySelector('button'),toast,async()=>{
      await api(path,'POST',{body})
      if(box.value===body)form.reset()
      await load(true)
    })
  }
  load()
  const timer=setInterval(()=>{if(!document.hidden)load()},5000)
  signal.addEventListener('abort',()=>clearInterval(timer),{once:true})
}
