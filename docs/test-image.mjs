// 诊断：不同商品提示词是否生成不同图片
import fs from 'node:fs'
import crypto from 'node:crypto'

const yml = fs.readFileSync('D:/ecom-ai/backend/src/main/resources/application-local.yml', 'utf8')
const key = yml.match(/embedding:[\s\S]*?api-key:\s*(\S+)/)[1].trim()

async function gen(prompt, seed) {
  const res = await fetch('https://api.siliconflow.cn/v1/images/generations', {
    method: 'POST',
    headers: { Authorization: `Bearer ${key}`, 'Content-Type': 'application/json; charset=utf-8' },
    body: JSON.stringify({
      model: 'Qwen/Qwen-Image',
      prompt,
      image_size: '1024x1024',
      batch_size: 1,
      num_inference_steps: 25,
      guidance_scale: 7.5,
      seed,
    }),
  })
  const body = await res.json()
  if (!body.images) {
    console.log('  失败:', JSON.stringify(body).slice(0, 160))
    return null
  }
  const url = body.images[0].url
  const buf = Buffer.from(await (await fetch(url)).arrayBuffer())
  return crypto.createHash('sha256').update(buf).digest('hex').slice(0, 16)
}

const cases = [
  ['乳胶枕', '电商商品主图，纯白背景，一个白色记忆棉乳胶枕头，家居类商品，护颈透气。专业产品摄影棚拍，柔和布光，居中构图，无文字无logo', 111],
  ['蓝牙耳机', '电商商品主图，纯白背景，一副入耳式白色蓝牙耳机与充电仓，数码类商品，主动降噪。专业产品摄影棚拍，柔和布光，居中构图，无文字无logo', 222],
  ['保温杯', '电商商品主图，纯白背景，一个黑色不锈钢保温杯，厨房类商品，316不锈钢。专业产品摄影棚拍，柔和布光，居中构图，无文字无logo', 333],
]

for (const [name, prompt, seed] of cases) {
  const h = await gen(prompt, seed)
  console.log(`${name}: ${h}`)
}
