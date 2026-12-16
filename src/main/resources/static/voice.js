import {avatar,icon} from './icons.js'

// Local/WebRTC host candidates only. No microphone before dial or accept.
export function createVoice({api,toast,esc}) {
  const win=document.querySelector('#voice')
  const audio=document.querySelector('#voice-audio')
  let call
  function signal(c,type,payload='') {
    return api(`chats/${c.chatId}/signals`,'POST',{type,callId:c.callId,payload})
  }
  function stop(c,reason,message) {
    if(!c||c!==call) return
    call=null
    clearTimeout(c.deadline)
    clearInterval(c.ticker)
    if(reason) signal(c,reason).catch(()=>{})
    c.pc?.close()
    c.stream?.getTracks().forEach(t=>t.stop())
    audio.srcObject=null
    win.close()
    if(message)toast(message)
  }
  function status(c,txt) {
    if(call===c) win.querySelector('.call-state').textContent=txt
  }
  function present(c,incoming) {
    call=c
    c.waiting=incoming
    win.innerHTML=`<p>公会语音</p>
      ${avatar(c.avatar)}<h2>${esc(c.peer)}</h2>
      <p class="call-state" role="status">${incoming?'邀请你语音通话':'正在准备麦克风…'}</p>
      <button id="play-audio" hidden>播放对方声音</button>
      <div class="call-buttons">
        <button id="mic-toggle" aria-pressed="false" hidden>${icon('mic')}静音</button>
        <button id="end-call">${icon('phone')}${incoming?'拒接':'挂断'}</button>
        <button id="answer-call" ${incoming?'':'hidden'}>${icon('phone')}接听</button>
      </div>`
    const mic=win.querySelector('#mic-toggle')
    win.querySelector('#end-call').onclick=()=>stop(c,c.waiting?'decline':'hangup','通话已结束')
    win.querySelector('#answer-call').onclick=()=>connect(c,true)
    win.querySelector('#play-audio').onclick=async e=>{
      const button=e.currentTarget
      try {await audio.play();button.hidden=true} catch {toast('请允许浏览器播放声音')}
    }
    mic.onclick=()=>{
      const track=c.stream.getAudioTracks()[0]
      track.enabled=!track.enabled
      mic.setAttribute('aria-pressed',String(!track.enabled))
      mic.innerHTML=track.enabled?`${icon('mic')}静音`:`${icon('mute')}取消静音`
    }
    win.showModal()
    c.deadline=setTimeout(()=>stop(c,'hangup','通话等待超时'),38000)
  }
  win.oncancel=e=>{
    e.preventDefault()
    stop(call,call?.waiting?'decline':'hangup','通话已结束')
  }
  async function connect(c,answer) {
    c.waiting=false
    win.querySelector('#answer-call').hidden=true
    win.querySelector('#end-call').innerHTML=`${icon('phone')}挂断`
    status(c,'正在准备麦克风…')
    try {
      if(!navigator.mediaDevices?.getUserMedia||!window.RTCPeerConnection) {
        stop(c,answer?'decline':null,'请使用支持语音的浏览器并通过本机地址或 HTTPS 访问')
        return
      }
      const stream=await navigator.mediaDevices.getUserMedia({audio:true,video:false})
      if(call!==c) {stream.getTracks().forEach(t=>t.stop());return}
      c.stream=stream
      win.querySelector('#mic-toggle').hidden=false
      const pc=c.pc=new RTCPeerConnection({iceServers:[]})
      pc.ontrack=e=>{
        if(call!==c) return
        audio.srcObject=e.streams[0]||new MediaStream([e.track])
        audio.play().catch(()=>{if(call===c)win.querySelector('#play-audio').hidden=false})
      }
      pc.onconnectionstatechange=()=>{
        if(call!==c)return
        if(pc.connectionState==='connected') {
          clearTimeout(c.deadline)
          c.since??=Date.now()
          clearInterval(c.ticker)
          const tick=()=>{
            const seconds=Math.floor((Date.now()-c.since)/1000)
            const pad=n=>String(n).padStart(2,'0')
            status(c,`通话中 · ${pad(Math.floor(seconds/60))}:${pad(seconds%60)}`)
          }
          tick()
          c.ticker=setInterval(tick,1000)
        } else if(pc.connectionState==='failed'||pc.connectionState==='disconnected') {
          stop(c,'hangup','语音连接中断，请重新拨打')
        }
      }
      pc.addTrack(stream.getAudioTracks()[0],stream)
      if(answer) await pc.setRemoteDescription({type:'offer',sdp:c.payload})
      status(c,answer?'正在接通…':'正在呼叫…')
      await pc.setLocalDescription(answer?await pc.createAnswer():await pc.createOffer())
      // Gather host candidates before submitting a single SDP, with a bounded wait.
      if(pc.iceGatheringState!=='complete') await new Promise(resolve=>{
        const timeout=setTimeout(resolve,3000)
        pc.onicegatheringstatechange=()=>{
          if(pc.iceGatheringState==='complete'){clearTimeout(timeout);resolve()}
        }
      })
      if(call!==c)return
      await signal(c,answer?'answer':'offer',pc.localDescription.sdp)
      if(!answer) status(c,'正在等待对方接听…')
    } catch(e) {
      const warning=c.stream?'无法连接，请稍后重试':'无法使用麦克风，请检查设备和浏览器权限'
      stop(c,answer?'decline':null,warning)
    }
  }
  async function receive(s) {
    if(s.type==='offer') {
      if(call) return signal(s,'busy')
      present(s,true)
      return
    }
    const c=call
    if(!c||s.callId!==c.callId||s.chatId!==c.chatId)return
    if(s.type==='answer' && c.pc?.signalingState==='have-local-offer') {
      status(c,'正在接通…')
      try {await c.pc.setRemoteDescription({type:'answer',sdp:s.payload})}
      catch {stop(c,'hangup','对方的音频连接失败')}
    } else if(s.type!=='answer') {
      stop(c,null,s.type==='decline'?'对方已拒接':s.type==='busy'?'对方正在通话':'对方已挂断')
    }
  }
  function dial(chat) {
    if(call) return
    if(!crypto.randomUUID)return toast('语音通话需要本机地址或 HTTPS')
    const c={peer:chat.peer,avatar:chat.avatar,chatId:chat.id,callId:crypto.randomUUID()}
    present(c,false)
    connect(c,false)
  }
  window.addEventListener('pagehide',()=>stop(call,'hangup'))
  return {dial,receive}
}
