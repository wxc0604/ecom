/**
 * 商品语义搜索冒烟测试。
 *
 * 用法：
 *   node docs/test-semantic-search.mjs
 *   BASE_URL=http://localhost:8081 node docs/test-semantic-search.mjs
 *
 * 重点看两件事：
 *   1. 自然语言 query 能不能召回语义相关的商品（而不是字面匹配）
 *   2. 响应里有没有 matchScore（没有说明降级成了关键词搜索，通常是 embedding 余额/网络问题）
 */
const BASE = process.env.BASE_URL || 'http://localhost:8080';

const QUERIES = [
  '能降噪的耳机',
  '适合通勤的降噪耳机',
  '保温杯',
  '露营用的便携照明',
  '送女朋友的礼物',
];

for (const q of QUERIES) {
  const started = Date.now();
  const res = await fetch(`${BASE}/api/products/search?q=${encodeURIComponent(q)}&size=8`);
  const ms = Date.now() - started;

  if (!res.ok) {
    console.log(`\n== ${q} ==\nHTTP ${res.status}`);
    continue;
  }

  const list = await res.json();
  const semantic = list.some((p) => p.matchScore != null);

  console.log(`\n== ${q} ==  ${list.length} 件 / ${ms}ms / ${semantic ? '语义检索' : '⚠️ 关键词降级'}`);
  if (!list.length) {
    console.log('   （没有达到相关度阈值的商品）');
    continue;
  }
  for (const p of list.slice(0, 5)) {
    const score = p.matchScore != null ? `  ${p.matchScore}%` : '';
    console.log(`   ${p.name}  ¥${p.price}${score}`);
  }
}
