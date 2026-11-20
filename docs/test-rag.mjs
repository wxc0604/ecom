// RAG 检索/问答测试脚本。用法：node test-rag.mjs
// 文件本身是 UTF-8，避免 Git Bash 把中文转成 GBK 的问题。
const BASE = 'http://localhost:8080';

const questions = [
  '耳机能退吗',
  '保温杯能保温多久',
  '什么时候发货',
  '退款的多久到账',
  '跑鞋尺码偏大还是偏小',
  '今天天气怎么样',
];

async function search(q, topK = 3) {
  const url = `${BASE}/api/rag/search?q=${encodeURIComponent(q)}&topK=${topK}`;
  const res = await fetch(url);
  return res.json();
}

async function ask(q) {
  const url = `${BASE}/api/rag/ask?q=${encodeURIComponent(q)}`;
  const res = await fetch(url);
  return res.json();
}

for (const q of questions) {
  console.log('\n' + '='.repeat(60));
  console.log('问题：' + q);

  const s = await search(q, 3);
  console.log('--- 检索结果 ---');
  for (const r of s['结果']) {
    console.log(`  ${r.score.toFixed(3)} | ${r['来源']} | ${r['内容'].slice(0, 45).replace(/\n/g, ' ')}`);
  }

  const a = await ask(q);
  console.log(`--- 回答（topScore=${a['最高相似度']}, 兜底=${a['是否兜底']}）---`);
  console.log('  ' + a['回答'].replace(/\n/g, ' '));
}
