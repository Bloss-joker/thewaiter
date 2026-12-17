const {chromium}=require('playwright')
const assert=require('node:assert/strict')

async function checkWidth(page,width) {
  await page.setViewportSize({width,height:844})
  assert.ok(await page.locator('#interview').evaluate(dialog=>{
    const box=dialog.getBoundingClientRect()
    return document.documentElement.scrollWidth<=innerWidth && box.left>=0 &&
      box.right<=innerWidth && dialog.scrollWidth<=dialog.clientWidth
  }),'Interview overflow at '+width+'px')
}

async function open(page) {
  await page.click('#open-interview')
  await page.waitForSelector('#interview[open]')
}

async function question(page,text) {
  await page.locator('.interview-preset').first().click()
  const field=page.locator('#interview-question textarea')
  assert.ok((await field.inputValue()).trim())
  await field.fill(text)
  await page.click('#interview-question .primary')
  await page.locator('#interview-thread').filter({hasText:text}).waitFor()
}

async function decide(page,button,letter) {
  await page.click(button)
  await page.fill('#interview-letter textarea',letter)
  await page.click('#interview-letter .primary')
  await page.click('#confirm [value=yes]')
  await page.locator('#interview-verdict').filter({hasText:letter}).waitFor()
  await page.reload()
  await open(page)
  await page.locator('#interview-verdict').filter({hasText:letter}).waitFor()
  assert.equal(await page.isVisible('.offer-card'),false)
}

async function main(base,register) {
  async function post(page,path,data) {
    const response=await page.request.post(base+'api/'+path,{
      headers:{Origin:new URL(base).origin},data
    })
    assert.ok(response.ok(),path+' returned '+response.status())
    return response.json()
  }
  const browser=await chromium.launch({headless:true,channel:'chrome'})
  const errors=[]
  try {
    const owner=await browser.newPage({viewport:{width:1366,height:844}})
    const applicant=await browser.newPage({viewport:{width:390,height:844}})
    for(const page of [owner,applicant]){
      page.setDefaultTimeout(8500)
      page.on('pageerror',e=>errors.push(e.message))
      await register(page)
    }
    const job=await post(owner,'jobs',{
      title:'月光投递员',world:'星际邮局',category:'原创',location:'月球',
      amount:'十枚',currency:'星币',period:'天',description:'送达今晚的月光。',icon:3
    })
    const chat=await post(applicant,'chats',{jobId:job.id})
    const url=base+'#messages/'+chat.id
    const guest=await browser.newPage({viewport:{width:320,height:740}})
    await guest.goto(base+'#job/'+job.id)
    await guest.click('.contact-strip [data-action=interview]')
    await guest.waitForSelector('#auth[open]')
    assert.equal(await guest.isVisible('#interview'),false)
    await guest.close()
    const ask='遇上阴天，月光投递员能不能休息？'
    const answer='当然可以，今晚让云朵代班就好。'
    const letter='恭喜你通过反向面试！这份自由，正合我意。'
    await applicant.goto(base+'#job/'+job.id)
    await applicant.click('.contact-strip [data-action=interview]')
    await applicant.waitForSelector('#interview[open]')
    await applicant.waitForURL(url)
    await question(applicant,ask)
    await applicant.click('#interview-close')
    await owner.goto(url)
    await open(owner)
    await owner.locator('#interview-thread').filter({hasText:ask}).waitFor()
    assert.equal(await owner.isVisible('#interview-question'),false)
    await owner.fill('.interview-answer textarea',answer)
    await owner.click('.interview-answer .primary')
    await owner.locator('#interview-thread').filter({hasText:answer}).waitFor()
    assert.equal(await owner.isVisible('#interview-hire'),false)
    await open(applicant)
    await applicant.locator('#interview-thread').filter({hasText:answer}).waitFor()
    for(const width of [320,375,390])await checkWidth(applicant,width)
    for(const width of [831,1001,1366])await checkWidth(owner,width)
    if(process.env.GUILD_PREVIEW){
      await owner.screenshot({path:'.local/interview-desktop.png'})
      await applicant.screenshot({path:'.local/interview-mobile.png',animations:'disabled'})
    }
    await decide(applicant,'#interview-hire',letter)
    await owner.reload()
    await open(owner)
    await owner.locator('#interview-verdict').filter({hasText:letter}).waitFor()
    assert.ok(await owner.isVisible('#send-offer'))
    console.log('two-way interview, mobile layout, applicant decision and independent job offer passed')

    await applicant.click('#interview-close')
    const jobs=await (await applicant.request.get(base+'api/jobs')).json()
    const demo=jobs.find(job=>job.title==='周一取消委员会干事')
    assert.ok(demo,'Expected the seeded virtual contact')
    const virtual=await post(applicant,'chats',{jobId:demo.id})
    await applicant.goto(base+'#messages/'+virtual.id)
    await applicant.locator('.linked-job').filter({hasText:demo.title}).waitFor()
    await open(applicant)
    await question(applicant,'可以把<b data-probe>周二</b>也取消吗？')
    await applicant.waitForSelector('.interview-reply')
    assert.ok((await applicant.innerText('.interview-reply')).trim())
    assert.equal(await applicant.locator('[data-probe]').count(),0)
    await decide(applicant,'#interview-pass','谢谢回复，等<b data-probe>周二</b>也取消了再见！')
    assert.equal(await applicant.locator('[data-probe]').count(),0)
    const chats=await (await applicant.request.get(base+'api/chats')).json()
    for(const id of [chat.id,virtual.id]){
      const row=chats.find(c=>c.id===id)
      assert.ok(row && !row.offer,'An interview must not issue an offer')
    }
    await post(applicant,'chats/'+virtual.id+'/messages',{body:'现在再聊聊入职吧。'})
    const rows=await (await applicant.request.get(base+'api/chats/'+virtual.id+'/messages')).json()
    assert.ok(rows.at(-1).body.includes('第一次会议定在周二'))
    assert.deepEqual(errors,[])
    console.log('virtual reply, escaping, decline letter and no automatic employment offer passed')
  } finally {
    await browser.close()
  }
}
module.exports=main
if(require.main===module)require('./auth.cjs').run(main).catch(e=>{console.error(e);process.exitCode=1})
