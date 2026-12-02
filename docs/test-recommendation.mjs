/**
 * 推荐冒烟测试。
 *
 * 用法：
 *   node docs/test-recommendation.mjs
 *   TOKEN=<登录 token> node docs/test-recommendation.mjs   # 顺便验证个性化推荐
 *
 * 关注点：
 *   1. 首页猜你喜欢：游客是热销，登录后带「和你看过的 X 相似 / 你常逛 X 类」理由
 *   2. 看了又看：应该以同品类为主，语义相似度只负责排序
 */
const BASE = process.env.BASE_URL || 'http://localhost:8080';
const TOKEN = process.env.TOKEN;
const headers = TOKEN ? { Authorization: `Bearer ${TOKEN}` } : {};

async function get(path) {
  const res = await fetch(`${BASE}${path}`, { headers });
  if (!res.ok) throw new Error(`${path} → HTTP ${res.status}`);
  return res.json();
}

function show(title, list) {
  console.log(`\n== ${title} ==`);
  if (!list.length) {
    console.log('   （空）');
    return;
  }
  for (const p of list) {
    console.log(`   ${p.name}  ¥${p.price}  ${p.recommendReason || ''}`);
  }
}

show(TOKEN ? '猜你喜欢（登录用户）' : '猜你喜欢（游客）',
  await get('/api/recommendations/home?limit=8'));
show('看了又看（商品 1）',
  await get('/api/recommendations/similar/1?limit=6'));
