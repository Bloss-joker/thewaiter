const {chromium}=require('playwright')
const assert=require('node:assert/strict')
const {readFile}=require('node:fs/promises')

async function main(base,register) {
  const browser=await chromium.launch({headless:true,channel:'chrome'})
  const errors=[]
  try {
    const guest=await browser.newPage()
    const page=await browser.newPage({viewport:{width:1366,height:880}})
    for(const p of [guest,page]){
      p.setDefaultTimeout(8500)
      p.on('pageerror',e=>errors.push(e.message))
    }
    await guest.goto(base)
    await guest.waitForSelector('.card')
    await guest.click('#hero a[href="#life"]')
    await guest.waitForSelector('#auth[open]')
    assert.equal(await guest.locator('#life-form').count(),0)
    await guest.close()

    await register(page)
    await page.goto(base+'#resume')
    const ideas=page.locator('#resume-editor textarea[name=ideas]')
    const saved='开一间卖晚霞的小店', draft=saved+'\n周末卖星星'
    await ideas.fill(saved)
    await page.click('#resume-editor .primary')
    await page.waitForSelector('#revert:disabled')
    await ideas.fill(draft)
    await page.click('.profile-toggle')
    await page.click('#personal a[href="#life"]')

    const body=page.locator('#life-form textarea[name=body]')
    const title=page.locator('#life-result h2')
    await body.fill('给猫喂饭 <b data-life-probe>晚餐</b>')
    await page.click('#life-form .primary')
    await page.waitForSelector('#life-again')
    assert.equal(await page.locator('[data-life-probe]').count(),0)
    const first=(await title.innerText()).trim()
    assert.match(first,/联络员/)
    await page.click('#life-again')
    await page.waitForFunction(previous=>{
      const current=document.querySelector('#life-result h2')?.innerText.trim()
      return current && current!==previous
    },first)
    const selected=(await title.innerText()).trim()
    for(const width of [1366,320,390]){
      await page.setViewportSize({width,height:844})
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),
        'Unexpected horizontal scroll at '+width+'px')
    }
    if(process.env.GUILD_PREVIEW)await page.screenshot({path:'.local/life-mobile.png',fullPage:true})
    const [download]=await Promise.all([page.waitForEvent('download'),page.click('#life-download')])
    const image=await readFile(await download.path())
    assert.equal(image.subarray(0,8).toString('hex'),'89504e470d0a1a0a')
    assert.ok(image.readUInt32BE(16)>0 && image.readUInt32BE(20)>0)
    console.log('guest gate, generation, escaping, reroll, responsive layout and PNG export passed')

    await page.click('#life-resume')
    await page.waitForSelector('#resume-editor #revert:enabled')
    const combined=await ideas.inputValue()
    assert.ok(combined.startsWith(draft))
    assert.ok(combined.slice(draft.length).includes(selected))
    assert.equal((await (await page.request.get(base+'api/resume')).json()).ideas,saved)
    await page.click('#resume-editor .primary')
    await page.waitForSelector('#revert:disabled')
    await page.reload()
    assert.equal(await ideas.inputValue(),combined)
    assert.equal(await page.locator('[data-life-probe]').count(),0)
    assert.deepEqual(errors,[])
    console.log('resume draft appended without auto-saving, manual save and reload passed')
  } finally {
    await browser.close()
  }
}
module.exports=main
if(require.main===module)require('./auth.cjs').run(main).catch(e=>{console.error(e);process.exitCode=1})
