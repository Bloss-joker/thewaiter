export function createAuth({api,state,ask,toast}) {
  const $=s=>document.querySelector(s)
  const dialog=$('#auth'), form=$('#auth-form')
  const {email,code,nickname}=form.elements
  const request=$('#request-code'), submit=$('#verify-code'), help=$('#mail-help')
  const tabs=[...dialog.querySelectorAll('[data-purpose]')]
  const rate=new Map()
  let purpose='login', current, timer, busy=false, returnHash='#home'
  const address=()=>email.value.trim().toLowerCase()
  function notice(message='',error=false) {
    const line=$('#auth-notice')
    line.hidden=!message
    line.classList.toggle('warning',error)
    line.textContent=message
  }
  function tick() {
    const sec=Math.max(0,Math.ceil(((rate.get(address())||0)-Date.now())/1000))
    request.disabled=busy||sec>0
    request.textContent=sec?`${sec} 秒后重发`:rate.has(address())?'重新获取':'获取验证码'
  }
  function pending(active) {
    busy=active
    tabs.forEach(t=>t.disabled=active)
    submit.disabled=active
    if(!active) submit.textContent=purpose==='login'?'登录':'注册并登录'
    $('#auth-close').disabled=active
    for(const el of [email,code,nickname]) el.readOnly=active
    tick()
  }
  function mode(value) {
    purpose=value
    const reg=value==='register'
    code.value=''
    tabs.forEach(t=>t.setAttribute('aria-pressed',String(t.dataset.purpose===purpose)))
    $('#auth-title').textContent=reg?'加入失业者公会':'欢迎回到公会'
    $('#nick-field').hidden=!reg
    nickname.disabled=!reg
    $('#auth-note').textContent=reg?'通过邮箱验证即可加入公会，发布岗位、收藏和联系招聘者。':'使用邮箱验证码登录，即可发布岗位、收藏和联系招聘者。'
    help.hidden=current.configured
    help.open=false
    notice()
    pending(false)
  }
  function open(value='login',destination=location.hash) {
    if(!current)return
    if(current.authenticated) return toast('当前已经登录')
    if(busy)return
    returnHash=['#login','#register',''].includes(destination)?'#home':destination
    nickname.value=state.me.nickname
    mode(value)
    if(!dialog.open) dialog.showModal()
    clearInterval(timer)
    timer=setInterval(tick,500)
    email.focus()
  }
  function close() {
    if(!busy) dialog.close()
  }
  dialog.oncancel=e=>{e.preventDefault();close()}
  dialog.onclose=()=>{
    clearInterval(timer)
    form.reset()
    if(['#login','#register'].includes(location.hash)) history.replaceState(null,'','#home')
  }
  dialog.onclick=e=>{
    if(e.target!==dialog)return
    const rect=dialog.getBoundingClientRect()
    if(e.clientX<rect.left||e.clientX>rect.right||e.clientY<rect.top||e.clientY>rect.bottom) close()
  }
  $('#auth-close').onclick=close
  tabs.forEach(t=>t.onclick=()=>{if(purpose!==t.dataset.purpose)mode(t.dataset.purpose)})
  email.oninput=()=>{tick();notice();code.value=''}
  code.oninput=()=>{code.value=code.value.replace(/[^0-9]/g,'').slice(0,6)}
  request.onclick=async()=>{
    if(!email.reportValidity()||busy)return
    pending(true)
    request.textContent='发送中…'
    notice()
    try {
      const data=await api('auth/code','POST',{email:address(),purpose})
      rate.set(address(),Date.now()+data.retryAfter*1000)
      help.hidden=true
      code.value=''
      notice(`验证码已发送，${Math.floor(data.expiresIn/60)} 分钟内有效。请检查收件箱或垃圾邮件。`)
      code.focus()
    } catch(err) {
      if(err.status===429){
        const seconds=/(\d+) 秒/.exec(err.message)
        if(seconds)rate.set(address(),Date.now()+Number(seconds[1])*1000)
      }
      if(err.status===503&&!current.configured) help.open=true
      notice(err.message,true)
    } finally {pending(false)}
  }
  // Discard every account-bound in-memory view and draft before changing identities.
  function resetViews(destination='#home') {
    history.replaceState(null,'',destination)
    location.reload()
  }
  function complete(message,destination) {
    sessionStorage.setItem('guild-auth-result',message)
    localStorage.setItem('guild-session-change',String(Date.now()))
    resetViews(destination)
  }
  form.onsubmit=async e=>{
    e.preventDefault()
    if(busy)return
    pending(true)
    submit.textContent='验证中…'
    notice()
    try {
      await api('auth/'+purpose,'POST',{email:address(),code:code.value,nickname:purpose==='register'?nickname.value.trim():undefined})
      complete(purpose==='login'?'登录成功，欢迎回来！':'注册成功，欢迎加入公会！',returnHash)
    } catch(err) {
      if(err.status===409)rate.delete(address())
      notice(err.message,true)
      pending(false)
      code.select()
    }
  }
  $('#auth-open').onclick=()=>open()
  $('#account-access').onclick=()=>open()
  $('#account-exit').onclick=async()=>{
    if(!await ask('退出当前账号？','此设备会恢复为访客。下次使用邮箱验证码即可重新登录。','退出登录'))return
    try {
      await api('auth/logout','POST',{})
      complete('已退出登录')
    } catch(err) {toast(err.message)}
  }
  window.addEventListener('storage',e=>{if(e.key==='guild-session-change')resetViews()})
  window.addEventListener('pageshow',e=>{if(e.persisted)location.reload()})
  async function load() {
    current=await api('auth/status')
    $('#auth-open').hidden=current.authenticated
    $('#account-access').hidden=current.authenticated
    $('#account-exit').hidden=!current.authenticated
    $('#account-email').hidden=!current.authenticated
    $('#account-email').textContent=current.email||''
    $('.profile-toggle').classList.toggle('signed-in',current.authenticated)
    const result=sessionStorage.getItem('guild-auth-result')
    if(result) {
      sessionStorage.removeItem('guild-auth-result')
      toast(result)
    }
  }
  return {open,load,signedIn:()=>!!current?.authenticated}
}
