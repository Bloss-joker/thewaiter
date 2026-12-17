import {icon,avatar} from './icons.js'

const fields=[
  ['intro','自我介绍','怎么称呼你？最近在过什么样的生活？',1000],
  ['understanding','我眼中的公会','你怎么理解这个板块？想在这里遇到谁？',1000],
  ['ideas','我脑补过的世界','想过哪些离谱的工作、世界或新规则？',2000],
  ['wish','理想岗位','想在哪个世界做什么？拿什么当工资？',200]
]
const sample={
  intro:'空窗期第 77 天，兼职观察小区的猫。擅长在周日傍晚想出一百个让周一消失的办法。',
  understanding:'公会是给想象力留的工位。在这里，老板也得回答「你凭什么值得我来上班」。',
  ideas:'我脑补过一条开往平行星期八的地铁。每当有人被迫加班，它就多开一趟，把失去的晚上还给乘客。',
  wish:'末班车时间管理员，按趟结算，每次领回一个傍晚。'
}
let draft
export async function appendExperience(api,text,signal) {
  const values=draft||await api('resume')
  if(signal.aborted)return
  const ideas=[values.ideas,text].filter(Boolean).join('\n\n')
  if(ideas.length>fields.find(([key])=>key==='ideas')[3])
    throw new Error('伪简历的脑补栏空间不足，请先整理内容或下载卡片')
  draft={...values,ideas}
}
export async function mountResume({api,esc,toast,state},root,signal) {
  let saved=await api('resume')
  if(signal.aborted) return
  root.className='resume-page'
  root.innerHTML=`<div class="page-title"><h1>我的伪简历</h1><span>${icon('lock')} 仅自己可见</span></div>
    <div class="resume-grid">
      <form class="surface" id="resume-editor">
        <div class="space-between"><h2>写给异世界的我</h2>
          <button id="example" class="soft" type="button">${icon('magic')}填入示例</button></div>
        ${fields.map(([k,name,hint,max])=>`<label class="resume-field">
          <span class="space-between">${name}<small id="n-${k}"></small></span>
          <textarea name="${k}" rows="${k==='wish'?2:3}" placeholder="${hint}" maxlength="${max}">${esc((draft||saved)[k])}</textarea></label>`).join('')}
        <a class="resume-life" href="#life">${icon('magic')} 给一件小事算算工龄</a>
        <div class="actions"><small id="draft-status"></small><button type="button" class="secondary" id="revert">撤销修改</button>
        <button class="primary">保存伪简历</button></div>
      </form>
      <aside>
        <div class="surface paper-preview">
          <div class="paper-top"><span>伪简历预览</span></div>
          <div class="resume-id"></div>
          <div class="resume-body"></div>
        </div>
        <p class="hint">${icon('info')}<span>伪简历只写虚构内容。保存后，可在私聊中选择发送当前版本。后续修改不会更新已发出的副本。</span></p>
      </aside>
    </div>`
  const form=root.querySelector('form')
  function profile() {
    root.querySelector('.resume-id').innerHTML=`${avatar(state.me.avatar)}<h2>${esc(state.me.nickname)}</h2>
      <button type="button" data-action="profile" title="编辑昵称和头像">${icon('pencil')}编辑资料</button>`
  }
  profile()
  window.addEventListener('profile-updated',profile,{signal})
  function update() {
    const values=Object.fromEntries(new FormData(form))
    const dirty=fields.some(([k])=>values[k]!==saved[k])
    draft=dirty?values:undefined
    root.querySelector('.resume-body').innerHTML=fields.map(([k,name,,max])=>{
      root.querySelector('#n-'+k).textContent=values[k].length+' / '+max
      return `<h3>${name}</h3><p>${esc(values[k].trim())||'<span>还没填写</span>'}</p>`
    }).join('')
    root.querySelector('#draft-status').textContent=dirty?'尚未保存':''
    root.querySelector('#revert').disabled=!dirty
    root.querySelector('#example').hidden=Object.values(values).some(Boolean)
  }
  function populate(data) {
    for(const [k] of fields) form.elements[k].value=data[k]
    update()
  }
  root.querySelector('#example').onclick=()=>populate(sample)
  root.querySelector('#revert').onclick=()=>populate(saved)
  form.oninput=update
  update()
  form.onsubmit=async e=>{
    e.preventDefault()
    if(!draft) return toast('内容已是最新版本')
    const submitted=draft
    form.querySelector('.primary').disabled=true
    try {
      saved=await api('resume','PUT',submitted)
      if(submitted===draft) populate(saved)
      else update()
      toast('伪简历已保存')
    } catch(e){toast(e.message)}
    finally {form.querySelector('.primary').disabled=false}
  }
}
