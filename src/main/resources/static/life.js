import {icon,item} from './icons.js'
import {appendExperience} from './resume.js'

const examples=['睡到下午两点，顺便取了快递','给猫铲屎','为阳台的薄荷浇水','看云发呆半小时']
const samples={title:'微型生态降水管理员',unit:'阳台气象局',duration:'五分钟',description:'为窗台上的绿色居民调度一场局部降雨。薄荷说，这次的天气预报很准。',review:'拯救了一小片森林',achievement:'一盆之主'}

function lines(card){
  return [['所属单位',card.unit],['工龄',card.duration],['工作内容',card.description],
          ['公会评语',card.review],['获得成就',card.achievement]]
}

export async function mountLife({api,esc,toast},root,signal){
  const {aiAvailable}=await api('life/config')
  if(signal.aborted)return
  root.className='life-page'
  root.innerHTML=`<div class="page-title"><h1>万物皆可算工龄</h1><a href="#resume">我的伪简历 ${icon('paper')}</a></div>
    <div class="life-grid">
      <form id="life-form" class="surface">
        <h2>今天，发生了什么小事？</h2>
        <p>哪怕只是发了一会儿呆，也值得盖个章。</p>
        <label><textarea aria-label="生活小事" name="body" placeholder="比如，给阳台上快渴死的薄荷浇了点水……" rows="5" maxlength="200" required></textarea></label>
        <div class="life-samples">${examples.map(s=>`<button type="button">${s}</button>`).join('')}</div>
        ${aiAvailable?'<label class="life-ai"><input type="checkbox" name="ai"> 使用 AI 改写，会把上面的文字发送给配置的模型服务</label>':''}
        <button class="primary">${icon('magic')} 生成异世界工龄卡</button>
        <small>公会不会自动保存输入。分享前请检查卡片中是否有私人信息。</small>
      </form>
      <div id="life-result" aria-live="polite"></div>
    </div>`
  const form=root.querySelector('form'),output=root.querySelector('#life-result')
  const field=form.elements.body
  let variant=0,previous='',busy=false
  for(const button of form.querySelectorAll('.life-samples button')){
    button.onclick=()=>{field.value=button.textContent;field.focus()}
  }
  function draw(card,sample=false){
    output.innerHTML=`<article class="life-ticket">
      <div class="life-sky"><b>失业者公会 · 工龄卡</b></div>
      <div class="life-content">
        <div class="life-seal">${item(7)}</div>
        <span>${sample?'示例卡片':card.ai?'AI 改写':'公会签发'}</span>
        <h2>${esc(card.title)}</h2>
        <dl>${lines(card).map(([label,value])=>`<div><dt>${label}</dt><dd>${esc(value)}</dd></div>`).join('')}</dl>
      </div>
      <div class="life-stub">虚构经历 · 仅供娱乐 <b>thewaiter.xyz</b></div>
    </article>
    ${sample?'':`<div class="life-actions">
      <button id="life-again" class="secondary">换一份</button>
      <button id="life-download" class="secondary">下载卡片</button>
      <button id="life-resume" class="primary">加入伪简历</button>
    </div>`}`
    if(sample)return
    output.querySelector('#life-again').onclick=()=>generate(true)
    output.querySelector('#life-download').onclick=async()=>{
      try{await poster(card)}catch{toast('图片生成失败，请重试')}
    }
    output.querySelector('#life-resume').onclick=async e=>{
      const btn=e.currentTarget
      btn.disabled=true
      try{
        const text=`【${card.unit} · ${card.title}】工龄 ${card.duration}\n${card.description}\n${card.review} · 获得成就「${card.achievement}」`
        await appendExperience(api,text,signal)
        if(signal.aborted)return
        location.hash='#resume'
        toast('已加入脑补栏，检查后记得保存伪简历')
      }catch(err){toast(err.message)}
      finally{btn.disabled=false}
    }
  }
  draw(samples,true)
  form.onsubmit=e=>{e.preventDefault();generate(false)}
  async function generate(again){
    if(busy)return
    const body=field.value.trim()
    if(!body){field.focus();return toast('先写下一件小事吧')}
    const next=again&&previous===body?(variant+1)%10:0
    const ai=!!form.elements.ai?.checked
    busy=true
    root.querySelectorAll('button,textarea,input').forEach(b=>b.disabled=true)
    form.querySelector('.primary').textContent='正在盖章…'
    try{
      const card=await api('life/generate','POST',{body,variant:next,ai})
      if(signal.aborted)return
      previous=body
      variant=next
      draw(card)
      if(ai&&!card.ai)toast('AI 暂不可用，已用公会词库生成')
      output.scrollIntoView({block:'nearest'})
    }catch(e){toast(e.message)}
    finally{
      busy=false
      root.querySelectorAll('button,textarea,input').forEach(b=>b.disabled=false)
      form.querySelector('.primary').innerHTML=icon('magic')+' 生成异世界工龄卡'
    }
  }
}

// Only the rendered card is exported. No profile, original prompt or remote assets.
async function poster(card){
  const sky=new Image()
  sky.src='/assets/sky.png'
  await sky.decode()
  const canvas=document.createElement('canvas')
  canvas.width=960
  canvas.height=2000
  const g=canvas.getContext('2d')
  g.fillStyle='#edf4ff'
  g.fillRect(0,0,960,2000)
  g.fillStyle='#fff'
  g.fillRect(40,40,880,1960)
  g.drawImage(sky,40,40,880,293)
  function text(s,x,y,size,color='#192a49',width=756){
    g.fillStyle=color
    g.font='bold '+size+'px system-ui,sans-serif'
    g.fillText(s,x,y,width)
  }
  text('失业者公会',84,131,47)
  text('异世界工龄卡',84,185,27)
  text(card.title,100,440,58)
  let y=548
  for(const [label,value] of lines(card)){
    text(label,100,y,31,'#637798')
    let row=''
    for(const ch of value){
      if(g.measureText(row+ch).width>565){
        text(row,283,y,32)
        y+=50
        row=''
      }
      row+=ch
    }
    text(row,283,y,32,label==='获得成就'?'#245ae2':'#192a49')
    y+=94
  }
  g.fillStyle='#cfdff1'
  g.fillRect(100,y-16,760,3)
  text('虚构经历 · 仅供娱乐',100,y+61,26,'#637798')
  text('thewaiter.xyz',617,y+61,31,'#245ae2')
  const result=document.createElement('canvas')
  result.width=960
  result.height=y+153
  const out=result.getContext('2d')
  out.drawImage(canvas,0,0)
  out.fillStyle='#edf4ff'
  out.fillRect(0,y+113,960,40)
  const link=document.createElement('a')
  link.download='失业者公会-工龄卡.png'
  link.href=result.toDataURL('image/png')
  link.click()
}
