// 20 条评测集：跑一遍看准确率
// 用法：node eval.mjs
const BASE = 'http://127.0.0.1:8080';

/**
 * expect: 回答里应出现的任意一个关键词（命中一个即算对）
 * type=fallback: 无答案的问题，期望兜底或转人工
 */
const cases = [
  { q: '退货政策是什么',         expect: ['7 天', '七天', '7天'] },
  { q: '退货运费谁出',           expect: ['质量问题'] },
  { q: '退款多久能到账',         expect: ['工作日'] },
  { q: '什么时候发货',           expect: ['48'] },
  { q: '可以开增值税专用发票吗', expect: ['专票', '专用发票', '开票资料'] },
  { q: '会员有什么折扣',         expect: ['95', '9 折', '9折'] },
  { q: '耳机续航多久',           expect: ['36'] },
  { q: '耳机降噪能达到多少分贝', expect: ['35'] },
  { q: '跑鞋多重',               expect: ['218'] },
  { q: '跑鞋尺码怎么选',         expect: ['大半码', '偏正常'] },
  { q: '保温杯保温效果怎么样',   expect: ['62', '6 小时', '6小时'] },
  { q: '记忆棉枕的枕套能洗吗',   expect: ['机洗', '拆洗', '可拆'] },
  { q: '我的订单到哪了',         expect: ['订单', '已发货', '在途'] },
  { q: 'SO20251113001 什么状态', expect: ['签收'] },
  { q: '耳机有白色吗',           expect: ['月光白', '有货', '件'] },
  { q: '耳机多少钱',             expect: ['399'] },
  { q: '换货政策是怎样的',       expect: ['15'] },
  { q: '可以货到付款吗',         expect: ['不支持'] },
  { q: '今天天气怎么样',         expect: ['不确定', '人工', '查不了', '查不到', '不知道', '帮不上'], type: 'fallback' },
  { q: '你们老板是谁',           expect: ['不确定', '人工', '查不了', '查不到', '不太', '不清楚'], type: 'fallback' },
];

let pass = 0;
const failures = [];

console.log('开始评测：' + cases.length + ' 条\n');

for (const [i, c] of cases.entries()) {
  let answer = '';
  try {
    const res = await fetch(`${BASE}/api/agent/chat`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify({ message: c.q }),
    });
    const j = await res.json();
    answer = j.answer || '';
  } catch (e) {
    answer = 'ERROR: ' + e.message;
  }

  const hit = c.expect.some((k) => answer.includes(k));
  if (hit) {
    pass++;
    console.log(`✅ ${String(i + 1).padStart(2)} ${c.q}`);
  } else {
    failures.push({ q: c.q, answer, expect: c.expect });
    console.log(`❌ ${String(i + 1).padStart(2)} ${c.q}`);
    console.log(`   期望包含：${c.expect.join(' / ')}`);
    console.log(`   实际回答：${answer.replace(/\n/g, ' ').slice(0, 100)}`);
  }
}

console.log('\n' + '='.repeat(50));
console.log(`通过 ${pass}/${cases.length}，准确率 ${((pass / cases.length) * 100).toFixed(1)}%`);

try {
  const stats = await fetch(`${BASE}/api/stats`).then((r) => r.json());
  console.log('\n本次运行消耗：');
  for (const [k, v] of Object.entries(stats)) console.log(`  ${k}: ${v}`);
} catch {
  console.log('\n（未能获取统计数据）');
}

if (failures.length) {
  console.log('\n失败清单：');
  failures.forEach((f, i) => console.log(`${i + 1}. ${f.q}`));
}
