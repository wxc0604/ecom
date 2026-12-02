/**
 * 秒杀链路冒烟测试（会真实创建一条订单，建议用测试账号）。
 *
 * 用法：
 *   TOKEN=<登录 token> node docs/test-seckill.mjs
 *   TOKEN=... ACTIVITY_ID=1 node docs/test-seckill.mjs
 *
 * 观察点：
 *   1. 抢购接口应很快返回 QUEUED（只走 Redis，不建订单）
 *   2. 轮询应变为 SUCCESS 并拿到 SK 开头的订单号
 *   3. 再抢一次应返回 DUPLICATE / SUCCESS（一人一单）
 */
const BASE = process.env.BASE_URL || 'http://localhost:8080';
const TOKEN = process.env.TOKEN;
if (!TOKEN) {
  console.error('请设置 TOKEN=<登录 token>');
  process.exit(1);
}

const headers = { Authorization: `Bearer ${TOKEN}` };

async function get(path) {
  const res = await fetch(`${BASE}${path}`, { headers });
  if (!res.ok) throw new Error(`${path} → HTTP ${res.status}`);
  return res.json();
}

const activities = await get('/api/seckill/activities');
let activity = process.env.ACTIVITY_ID
  ? activities.find((a) => String(a.id) === process.env.ACTIVITY_ID)
  : activities.find((a) => a.state === 'ACTIVE');

if (!activity) {
  console.error('没有可参与的活动（ACTIVE）。当前：', activities.map((a) => `${a.id}:${a.state}`));
  process.exit(1);
}

console.log(`活动：${activity.title}  剩余 ${activity.remaining}/${activity.totalStock}`);

const started = Date.now();
let res = await fetch(`${BASE}/api/seckill/${activity.id}/grab`, { method: 'POST', headers });
console.log(`抢购响应 ${Date.now() - started}ms：`, await res.json());

for (let i = 0; i < 15; i++) {
  await new Promise((r) => setTimeout(r, 700));
  const result = await get(`/api/seckill/result/${activity.id}`);
  console.log(`轮询 ${i + 1}：`, result.status, result.orderNo || result.message);
  if (result.status === 'SUCCESS' || result.status === 'FAILED') break;
}

res = await fetch(`${BASE}/api/seckill/${activity.id}/grab`, { method: 'POST', headers });
console.log('重复抢购：', await res.json());
