const {chromium}=require('playwright')
const assert=require('node:assert/strict')

async function hire(base,owner,member) {
  async function send(page,path,data,method='POST') {
    const response=await page.request.fetch(base+'api/'+path,{
      method,headers:{Origin:new URL(base).origin},data
    })
    assert.ok(response.ok(),method+' '+path+' returned '+response.status())
    return response.json()
  }
  await send(owner,'me',{nickname:'晚风局长',avatar:1},'PUT')
  await send(member,'me',{nickname:'月兔',avatar:5},'PUT')
  const job=await send(owner,'jobs',{
    title:'月光投递员',world:'星际邮局',category:'原创',location:'月球',
    amount:'十枚',currency:'星币',period:'天',description:'送达今晚的月光。',icon:3
  })
  const chat=await send(member,'chats',{jobId:job.id})
  const path='chats/'+chat.id
  await send(member,path+'/messages',{body:'我想应聘这份工作。'})
  const offer=await send(owner,path+'/offer',{})
  const accepted=await send(member,path+'/offer',{offerId:offer.id,accept:true},'PUT')
  assert.equal(accepted.status,'JOINED')
  return job.id
}

async function checkWidth(page,width) {
  await page.setViewportSize({width,height:844})
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),
    'Unexpected horizontal scroll at '+width+'px')
}

async function main(base,register) {
  const browser=await chromium.launch({headless:true,channel:'chrome'})
  const errors=[]
  try {
    const owner=await browser.newPage({viewport:{width:1366,height:844}})
    const member=await browser.newPage({viewport:{width:390,height:844}})
    const guest=await browser.newPage()
    for(const page of [owner,member,guest]){
      page.setDefaultTimeout(8500)
      page.on('pageerror',e=>errors.push(e.message))
    }
    await register(owner)
    await register(member)
    const jobId=await hire(base,owner,member)
    const name='星际邮局', updated='星际邮局月光分局'
    const notice='月光信箱开张了，欢迎来信。'
    const hello='第一封月光信已送到，请查收！'
    const jobSelector='#company-editor [name=jobIds][value="'+jobId+'"]'

    await owner.goto(base+'#companies')
    await owner.click('#company-new')
    await owner.fill('#company-editor [name=name]',name)
    await owner.fill('#company-editor [name=description]','收集来自银河各处的信件，把月光寄给远方的人。')
    await owner.fill('#company-editor [name=culture]','想来就来，想走就走。')
    await owner.check(jobSelector)
    await owner.check('#company-editor [name=assets][value="8"]')
    await owner.check('#company-editor [name=assets][value="10"]')
    await owner.click('#company-editor .primary')
    await owner.waitForURL(/#companies\/\d+$/)
    const url=owner.url()
    await owner.locator('#company-page h1').filter({hasText:name}).waitFor()
    await owner.click('#company-edit')
    await owner.waitForSelector('#company-editor')
    assert.ok(await owner.isChecked(jobSelector))
    assert.ok(await owner.isChecked('#company-editor [name=assets][value="8"]'))
    await owner.fill('#company-editor [name=name]',updated)
    await owner.click('#company-editor .primary')
    await owner.locator('#company-page h1').filter({hasText:updated}).waitFor()
    assert.equal(owner.url(),url)
    await owner.fill('#notice-form textarea',notice)
    await owner.click('#notice-form .primary')
    await owner.locator('#company-notices').filter({hasText:notice}).waitFor()
    console.log('company creation, linked job, edit and announcement passed')

    await guest.goto(base+'#companies')
    await guest.getByText(updated,{exact:true}).first().waitFor()
    for(const width of [320,375,831,930,1001,1070,1171,1250,1366])await checkWidth(guest,width)
    await guest.goto(base+'#job/'+jobId)
    await guest.locator('.job-company a').filter({hasText:updated}).click()
    await guest.locator('.co-shelf').filter({hasText:'首席橘猫'}).waitFor()
    await guest.click('.co-back')
    await guest.click('#company-new')
    await guest.waitForSelector('#auth[open]')
    assert.equal(await guest.locator('#company-editor').count(),0)
    await guest.close()

    await member.goto(url)
    await member.waitForSelector('#company-join')
    assert.equal(await member.isVisible('#company-edit'),false)
    assert.equal(await member.isVisible('#company-talk'),false)
    await member.click('#company-join')
    await member.locator('#company-notices').filter({hasText:notice}).waitFor()
    assert.equal(await member.isVisible('#notice-form'),false)
    await member.fill('#company-talk textarea',hello)
    await member.click('#company-talk .primary')
    await member.locator('#company-stream').filter({hasText:hello}).waitFor()
    await owner.reload()
    await owner.locator('#company-stream').filter({hasText:hello}).waitFor()
    await owner.locator('#company-members').filter({hasText:'月兔'}).waitFor()
    for(const width of [831,931,1001,1100,1190,1250,1366])await checkWidth(owner,width)
    for(const width of [320,390])await checkWidth(member,width)
    if(process.env.GUILD_PREVIEW){
      await owner.screenshot({path:'.local/company-desktop.png',fullPage:true})
      await member.screenshot({path:'.local/company-mobile.png',fullPage:true})
    }
    await member.click('#company-leave')
    await member.click('#confirm [value=yes]')
    await member.waitForSelector('#company-join')
    await member.reload()
    await member.waitForSelector('#company-join')
    assert.equal(await member.isVisible('#company-talk'),false)
    assert.equal(await member.isVisible('#company-stream'),false)
    assert.deepEqual(errors,[])
    console.log('guest gate, opt-in membership, private chat, responsive layouts and leaving passed')
  } finally {
    await browser.close()
  }
}
module.exports=main
if(require.main===module)require('./auth.cjs').run(main).catch(e=>{console.error(e);process.exitCode=1})
