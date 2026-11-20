// Agent 测试脚本：验证模型会不会自己调工具、能不能多轮对话
// 用法：node test-agent.mjs
const BASE = 'http://127.0.0.1:8080';

/** 发请求，连不上时给出人话提示而不是抛栈 */
async function chat(sessionId, message) {
  let res;
  try {
    res = await fetch(`${BASE}/api/agent/chat`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify({ sessionId, message }),
    });
  } catch (e) {
    if (e.cause?.code === 'ECONNREFUSED') {
      throw new Error(
        `连不上 ${BASE} —— 后端没启动。\n` +
        `请先在 IDEA 里运行 EcomAiApplication，看到 "Started EcomAiApplication" 再跑本脚本。`
      );
    }
    throw e;
  }
  if (!res.ok) {
    throw new Error(`HTTP ${res.status}: ${await res.text()}`);
  }
  return res.json();
}

/** 跑之前先确认端口活着 */
async function preflight() {
  try {
    const r = await fetch(`${BASE}/api/chat/test?msg=ping`, { signal: AbortSignal.timeout(5000) });
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    console.log('后端在线，开始测试\n');
  } catch {
    console.error(`❌ 后端未启动：${BASE} 无响应`);
    console.error('   在 IDEA 里运行 EcomAiApplication，等控制台出现 "Started EcomAiApplication" 再执行本脚本。');
    process.exit(1);
  }
}

async function main() {
  await preflight();

  // ---------- 单轮：每题独立会话 ----------
  const singleTurn = [
    '我的订单到哪了',
    'SO20251113001 这个订单什么状态',
    '耳机还有货吗，都有什么颜色',
    '退货运费谁出啊',
    '你们有什么降噪耳机推荐',
  ];

  console.log('========== 单轮测试 ==========');
  for (const q of singleTurn) {
    const j = await chat(null, q);
    console.log(`\nQ: ${q}`);
    console.log(`A(${j['耗时毫秒']}ms): ${j['answer'].replace(/\n/g, ' ')}`);
  }

  // ---------- 多轮：同一个 sessionId ----------
  console.log('\n\n========== 多轮对话测试 ==========');
  const sid = 'session-' + Date.now();
  const convo = [
    '我想买个耳机',
    '白色的有货吗',
    '那能便宜点吗',
    '我上周买的那个能退吗',
  ];
  for (const q of convo) {
    const j = await chat(sid, q);
    console.log(`\nQ: ${q}`);
    console.log(`A: ${j['answer'].replace(/\n/g, ' ')}`);
  }
}

main().catch(e => {
  console.error('\n❌ 测试中断：' + e.message);
  process.exit(1);
});
