// 流式 Agent 测试：打印完整 SSE 事件流
const q = '我的订单到哪了';
const url = `http://127.0.0.1:8080/api/agent/stream?message=${encodeURIComponent(q)}`;

console.log('问题：' + q + '\n');

const res = await fetch(url);
const reader = res.body.getReader();
const decoder = new TextDecoder('utf-8');

let buf = '';
let sessionId = null;
const t0 = Date.now();
let text = '';

while (true) {
  const { done, value } = await reader.read();
  if (done) break;
  buf += decoder.decode(value, { stream: true });

  const blocks = buf.split('\n\n');
  buf = blocks.pop();

  for (const block of blocks) {
    const lines = block.split('\n');
    const event = lines.find(l => l.startsWith('event:'))?.slice(6).trim();
    const data = lines.filter(l => l.startsWith('data:'))
      .map(l => l.slice(5).trim()).join('\n');
    if (!event) continue;

    const t = ((Date.now() - t0) / 1000).toFixed(2);

    if (event === 'token') {
      text += data;
    } else if (event === 'session') {
      sessionId = data;
      console.log(`[${t}s] ${event.padEnd(8)} ${data}`);
    } else if (event === 'tool') {
      const info = JSON.parse(data);
      console.log(`[${t}s] ${event.padEnd(8)} 🔍 ${info.label}`);
    } else if (event === 'tool_end') {
      const info = JSON.parse(data);
      console.log(`[${t}s] ${event.padEnd(8)} ✅ ${info.name} 完成`);
    } else if (event === 'done') {
      console.log(`[${t}s] ${event.padEnd(8)} ${data}`);
    } else {
      console.log(`[${t}s] ${event.padEnd(8)} ${data}`);
    }
  }
}

console.log('\n--- 拼起来的完整回答 ---');
console.log(text);
console.log('\nsessionId =', sessionId);
