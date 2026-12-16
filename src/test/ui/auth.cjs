// Run only with a disposable MySQL test schema and the packaged JAR.
const {chromium}=require('playwright')
const {spawn}=require('node:child_process')
const {once}=require('node:events')
const net=require('node:net')
const assert=require('node:assert/strict')
const {randomUUID}=require('node:crypto')
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms))
const email='test-'+randomUUID()+'@example.test'
const mails=[]
// In-memory loopback SMTP sink. Never forwards messages or prints codes.
function session(socket){
  let buffer='',body=null
  socket.on('error',()=>{})
  socket.write('220 localhost ready\r\n')
  socket.setEncoding('utf8')
  socket.on('data',part=>{
    buffer+=part
    while(buffer.includes('\r\n')){
      const next=buffer.indexOf('\r\n')
      const line=buffer.slice(0,next)
      buffer=buffer.slice(next+2)
      if(body!==null){
        if(line!=='.'){ body.push(line);continue }
        mails.push(body.join('\r\n'))
        body=null
      } else if(/^DATA$/i.test(line)){
        body=[]
        socket.write('354 Continue\r\n')
        continue
      } else if(/^QUIT$/i.test(line)){
        socket.end('221 Bye\r\n')
        return
      }
      socket.write('250 OK\r\n')
    }
  })
}
function code(index){
  assert.equal(mails.length,index+1)
  const [headers,...parts]=mails[index].split('\r\n\r\n')
  assert.ok(headers.includes(email),'SMTP recipient')
  let message=parts.join('\r\n\r\n')
  if(/transfer-encoding: base64/i.test(headers))message=Buffer.from(message,'base64').toString('utf8')
  if(/transfer-encoding: quoted-printable/i.test(headers)){
    message=Buffer.from(message.replace(/=\r\n/g,'').replace(/=([A-F0-9]{2})/gi,(_,s)=>String.fromCharCode(parseInt(s,16))),'latin1').toString('utf8')
  }
  assert.ok(message.includes(index?'登录':'注册'),'email purpose')
  const result=message.match(/(?:^|\n)([0-9]{6})\r?\n/)
  assert.ok(result,'code missing from MIME body')
  return result[1]
}
async function run(){
  const url='http://127.0.0.1:8187/'
  assert.match(process.env.DB_URL||'',/^jdbc:mysql:\/\/127\.0\.0\.1:\d+\/[a-zA-Z_0-9]+_test\?/,'Disposable test database required')
  const smtp=net.createServer(session).listen(0,'127.0.0.1')
  await once(smtp,'listening')
  const service=spawn('java',['-jar','target/guild-board.jar'],{windowsHide:true,stdio:'ignore',env:{
    ...process.env,SERVER_PORT:'8187',SERVER_ADDRESS:'127.0.0.1',SMTP_HOST:'127.0.0.1',
    SMTP_PORT:String(smtp.address().port),SMTP_FROM:'guild@localhost.test',SMTP_SECURITY:'local',
    SMTP_USERNAME:'',SMTP_PASSWORD:'',GUILD_SEED:'true'
  }})
  let browser
  try {
    const until=Date.now()+30000
    while(Date.now()<until&&service.exitCode===null) {
      if(await fetch(url).then(r=>r.ok).catch(()=>false))break
      await wait(300)
    }
    assert.equal(service.exitCode,null,'unable to start isolated app')
    const status=await fetch(url+'api/auth/status').then(r=>r.json())
    assert.equal(status.configured,true)
    browser=await chromium.launch({headless:true,channel:'chrome'})
    const guest=await browser.newPage({viewport:{width:1366,height:880}})
    const other=await browser.newPage({viewport:{width:390,height:844}})
    const errors=[]
    for(const page of [guest,other]){
      page.setDefaultTimeout(7000)
      page.on('pageerror',e=>errors.push(e.message))
      await page.goto(url)
      await page.waitForSelector('.card')
    }
    async function submit(page,index){
      await page.fill('[name=email]',email)
      await page.click('#request-code')
      await page.waitForSelector('#auth-notice:not(.warning):visible')
      assert.equal(await page.isDisabled('#request-code'),true)
      await page.fill('#otp',code(index))
      await Promise.all([page.waitForEvent('load'),page.click('#verify-code')])
      await page.waitForSelector('.profile-toggle.signed-in')
    }
    await guest.locator('.card [data-action=save]').first().click()
    await guest.waitForSelector('.card [data-action=save][aria-pressed=true]')
    await guest.click('#auth-open')
    await guest.waitForTimeout(300)
    if(process.env.GUILD_PREVIEW)await guest.screenshot({path:'.local/login.png'})
    await guest.click('[data-purpose=register]')
    await guest.fill('#nick-field input','云端冒险家')
    if(process.env.GUILD_PREVIEW)await guest.screenshot({path:'.local/register.png'})
    await submit(guest,0)
    await guest.waitForSelector('.card [data-action=save][aria-pressed=true]')
    assert.equal(await guest.textContent('#my-name'),'云端冒险家')
    await guest.click('.profile-toggle')
    assert.ok((await guest.textContent('#account-email')).includes('***'))
    console.log('PASS guest upgrade, SMTP registration and session rotation')
    await other.click('#auth-open')
    await other.waitForTimeout(300)
    if(process.env.GUILD_PREVIEW)await other.screenshot({path:'.local/login-mobile.png'})
    await submit(other,1)
    await other.waitForSelector('.card [data-action=save][aria-pressed=true]')
    assert.equal(await other.textContent('#my-name'),'云端冒险家')
    await other.click('.profile-toggle')
    await other.click('#account-exit')
    await Promise.all([other.waitForEvent('load'),other.click('#confirm .danger')])
    await other.waitForSelector('#auth-open')
    assert.equal(await other.textContent('#my-name'),'无业游民')
    assert.equal(await other.locator('.card [data-action=save][aria-pressed=true]').count(),0)
    await guest.reload()
    await guest.waitForSelector('.profile-toggle.signed-in')
    assert.deepEqual(errors,[])
    console.log('PASS independent device login, logout, original account and session isolation')
  } finally {
    if(browser)await browser.close()
    if(service.exitCode===null){ service.kill();await once(service,'exit') }
    smtp.close()
  }
}
run().catch(e=>{console.error(e);process.exitCode=1})
