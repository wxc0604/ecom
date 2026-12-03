<script setup>
import { ref, nextTick, watch } from 'vue'
import { chatStore, authStore, apiFetch } from '../store'

const open = ref(false)
const input = ref('')
const sending = ref(false)
const messages = ref([])
const bodyEl = ref(null)
const inputEl = ref(null)
const showScroll = ref(false)
const sessionId = ref(localStorage.getItem('ecom_chat_session') || '')

let es = null

/** 首屏快捷问题 */
const quickPrompts = [
  { icon: '🎧', text: '有什么降噪耳机推荐？' },
  { icon: '📦', text: '帮我查一下我的订单到哪了' },
  { icon: '↩️', text: '收到的商品有问题，怎么退货？' },
  { icon: '🎁', text: '送女朋友的礼物有什么推荐？' },
]

function toggle() {
  open.value = !open.value
  if (open.value) scrollToBottom()
}

function scrollToBottom(smooth = false) {
  nextTick(() => {
    if (bodyEl.value) {
      bodyEl.value.scrollTo({
        top: bodyEl.value.scrollHeight,
        behavior: smooth ? 'smooth' : 'auto',
      })
      showScroll.value = false
    }
  })
}

function onBodyScroll() {
  const el = bodyEl.value
  if (!el) return
  showScroll.value = el.scrollHeight - el.scrollTop - el.clientHeight > 80
}

/** 输入框随内容长高，最多 96px */
function autoResize() {
  const el = inputEl.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 96) + 'px'
}

function resetTextarea() {
  nextTick(() => {
    if (inputEl.value) inputEl.value.style.height = 'auto'
  })
}

function pickPrompt(text) {
  ensureOpen()
  send(text)
}

/** 极简 markdown：转义 HTML → **粗体** → 换行。够用且不会引入 XSS。 */
function format(text) {
  if (!text) return ''
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\n/g, '<br>')
}

function finish(reply) {
  sending.value = false
  if (es) {
    es.close()
    es = null
  }
  if (reply && !reply.content && !reply.error) {
    reply.error = '抱歉，没有收到回复，请重试'
  }
  scrollToBottom()
}

function send(textOverride) {
  const text = (typeof textOverride === 'string' ? textOverride : input.value).trim()
  if (!text || sending.value) return

  input.value = ''
  resetTextarea()
  messages.value.push({ role: 'user', content: text, tools: [] })

  const reply = { role: 'assistant', content: '', tools: [], error: '' }
  messages.value.push(reply)
  sending.value = true
  scrollToBottom()

  const params = new URLSearchParams({ message: text })
  if (sessionId.value) params.set('sessionId', sessionId.value)
  // EventSource 不支持自定义请求头，token 只能走查询参数
  if (authStore.token) params.set('token', authStore.token)

  es = new EventSource(`/api/agent/stream?${params}`)

  // 后端生成/返回的会话ID，存下来，下次复用才能记住上下文
  es.addEventListener('session', (e) => {
    sessionId.value = e.data
    localStorage.setItem('ecom_chat_session', e.data)
  })

  // 工具开始执行：显示「正在查询订单…」
  es.addEventListener('tool', (e) => {
    const info = JSON.parse(e.data)
    reply.tools.push({ name: info.name, label: info.label, done: false, failed: false })
    scrollToBottom()
  })

  // 工具执行完：打勾；如果是生成订单，顺便把待确认订单拉回来渲染卡片
  es.addEventListener('tool_end', (e) => {
    const info = JSON.parse(e.data)
    const t = reply.tools.find((x) => x.name === info.name && !x.done)
    if (t) {
      t.done = true
      t.failed = info.failed
    }
    if (info.name === 'prepareOrder') {
      loadDraft(reply)
    }
    scrollToBottom()
  })

  // 搜到商品后推来的结构化卡片数据
  es.addEventListener('products', (e) => {
    try {
      reply.products = JSON.parse(e.data)
    } catch {
      reply.products = []
    }
    scrollToBottom()
  })

  // 正文片段
  es.addEventListener('token', (e) => {
    reply.content += e.data
    scrollToBottom()
  })

  es.addEventListener('done', () => finish(reply))

  // 连接异常 / 后端 error 事件都会走到这里
  es.onerror = (e) => {
    if (!sending.value) return
    reply.error = e && e.data ? e.data : '连接中断，请检查后端是否在运行'
    finish(reply)
  }
}

/** 拉取当前会话的待确认订单 */
async function loadDraft(reply) {
  if (!sessionId.value) return
  try {
    const res = await apiFetch(`/api/orders/draft?sessionId=${encodeURIComponent(sessionId.value)}`)
    if (!res.ok) return
    const d = await res.json()
    if (d && d.orderNo) {
      reply.draft = { ...d, state: 'pending' }
      scrollToBottom()
    }
  } catch {
    /* 忽略：卡片只是锦上添花，失败不影响对话 */
  }
}

async function confirmOrder(reply) {
  const d = reply.draft
  d.state = 'loading'
  try {
    const res = await apiFetch(`/api/orders/confirm?orderNo=${encodeURIComponent(d.orderNo)}`, {
      method: 'POST',
    })
    const body = await res.json()
    if (res.ok) {
      d.state = 'paid'
    } else {
      d.state = 'failed'
      d.error = body.error || '下单失败'
    }
  } catch {
    d.state = 'failed'
    d.error = '网络异常，请重试'
  }
  scrollToBottom()
}

async function cancelOrder(reply) {
  const d = reply.draft
  try {
    await apiFetch(`/api/orders/cancel?orderNo=${encodeURIComponent(d.orderNo)}`, {
      method: 'POST',
    })
  } catch {
    /* 忽略 */
  }
  d.state = 'cancelled'
}

/** 聊天卡片 → 交给 App 打开商品详情 */
function openProduct(p) {
  chatStore.openProduct = {
    id: p.id,
    shopId: p.shopId,
    name: p.name,
    category: p.category,
    price: p.price,
    coverUrl: p.coverUrl,
    sellingPoints: p.sellingPoints,
  }
}

function onEnter(e) {
  // Shift+Enter 换行，Enter 发送
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    send()
  }
}

/** 打开聊天窗（供商品卡片的「问问小星」调用） */
function ensureOpen() {
  open.value = true
  scrollToBottom()
}

watch(
  () => chatStore.open,
  (v) => {
    if (v) ensureOpen()
  }
)

watch(
  () => chatStore.pending,
  (msg) => {
    if (!msg) return
    const text = msg
    chatStore.pending = ''
    ensureOpen()
    input.value = text
    send()
  }
)

/**
 * 换账号必须重置会话。
 * 否则同一个 sessionId 的模型记忆里还留着上一个用户的订单信息，
 * 换了人也会从记忆里照抄答案，既不准确也是数据泄露。
 */
let lastUserId = authStore.user?.id ?? null
watch(
  () => authStore.user?.id ?? null,
  (newId) => {
    if (newId !== lastUserId) {
      lastUserId = newId
      reset()
    }
  }
)

function reset() {
  if (es) {
    es.close()
    es = null
  }
  sending.value = false
  messages.value = []
  sessionId.value = ''
  localStorage.removeItem('ecom_chat_session')
}
</script>

<template>
  <!-- 悬浮球 -->
  <button class="fab" :class="{ hidden: open }" @click="toggle" aria-label="打开 AI 客服">
    <span class="fab-ring"></span>
    <span class="fab-icon">💬</span>
    <span class="fab-badge">AI</span>
  </button>

  <!-- 聊天窗口 -->
  <transition name="slide">
    <div v-if="open" class="panel">
      <header class="head">
        <div class="avatar">
          星
          <i class="online-dot"></i>
        </div>
        <div class="head-info">
          <div class="name">小星 AI 客服 <span class="ai-tag">AI</span></div>
          <div class="status"><i class="dot"></i>在线 · 秒回 · 会查订单</div>
        </div>
        <button class="icon-btn" title="清空对话" @click="reset">⟲</button>
        <button class="icon-btn" title="收起" @click="toggle">✕</button>
      </header>

      <div ref="bodyEl" class="body" @scroll="onBodyScroll">
        <!-- 首屏欢迎 / 快捷问题 -->
        <div v-if="!messages.length" class="hero">
          <div class="hero-orb">星</div>
          <h2>你好，我是小星 👋</h2>
          <p>可以帮你找商品、查订单、处理退换货。试试直接问我：</p>
          <div class="prompts">
            <button
              v-for="p in quickPrompts"
              :key="p.text"
              class="prompt"
              @click="pickPrompt(p.text)"
            >
              <span class="prompt-ic">{{ p.icon }}</span>
              <span class="prompt-text">{{ p.text }}</span>
              <span class="prompt-arrow">›</span>
            </button>
          </div>
          <div class="hero-hint">AI 生成内容仅供参考 · 售后问题可随时转人工</div>
        </div>

        <div v-for="(m, i) in messages" :key="i" class="row" :class="m.role">
          <div v-if="m.role === 'assistant'" class="mini-avatar">星</div>

          <div class="bubble-wrap">
            <!-- 工具调用过程 -->
            <div v-for="(t, ti) in m.tools" :key="ti" class="tool-chip">
              <span v-if="!t.done" class="spinner"></span>
              <span v-else class="ok">✓</span>
              <span class="tool-label">{{ t.done ? t.label.replace('正在', '已').replace('…', '') : t.label }}</span>
            </div>

            <div v-if="m.content" class="bubble" v-html="format(m.content)"></div>

            <!-- 商品卡片列表 -->
            <div v-if="m.products && m.products.length" class="prod-list">
              <div v-for="p in m.products" :key="p.id" class="prod-card">
                <img :src="p.coverUrl" :alt="p.name" />
                <div class="prod-info">
                  <div class="prod-name">{{ p.name }}</div>
                  <div class="prod-points">{{ p.sellingPoints }}</div>
                  <div class="prod-bottom">
                    <span class="prod-price">¥{{ p.price }}</span>
                    <span class="prod-stock" :class="{ out: p.stock <= 0 }">
                      {{ p.stock > 0 ? '有货' : '缺货' }}
                    </span>
                  </div>
                </div>
                <button
                  class="prod-buy"
                  :disabled="p.stock <= 0"
                  @click="openProduct(p)"
                >
                  查看
                </button>
              </div>
            </div>

            <!-- 订单确认卡片 -->
            <div v-if="m.draft" class="order-card">
              <div class="order-head">
                <span>🧾 订单确认</span>
                <span class="order-tag">AI 生成</span>
              </div>
              <div class="order-body">
                <div class="order-name">{{ m.draft.productName }}</div>
                <div class="order-meta">{{ m.draft.spec }} · ×{{ m.draft.qty }}</div>
                <div class="order-total">
                  <span>合计</span>
                  <strong>¥{{ m.draft.totalAmount }}</strong>
                </div>
              </div>

              <div v-if="m.draft.state === 'pending'" class="order-actions">
                <button class="btn-primary" @click="confirmOrder(m)">确认下单</button>
                <button class="btn-ghost" @click="cancelOrder(m)">取消</button>
              </div>
              <div v-else-if="m.draft.state === 'loading'" class="order-state">处理中…</div>
              <div v-else-if="m.draft.state === 'paid'" class="order-state ok">
                ✅ 下单成功，正在为你安排发货
              </div>
              <div v-else-if="m.draft.state === 'failed'" class="order-state bad">
                {{ m.draft.error }}
              </div>
              <div v-else class="order-state">已取消</div>
            </div>

            <!-- 等待首个 token 时的打字指示 -->
            <div v-if="m.role === 'assistant' && !m.content && !m.error && sending && i === messages.length - 1" class="bubble typing">
              <i></i><i></i><i></i>
            </div>

            <div v-if="m.error" class="error">{{ m.error }}</div>
          </div>
        </div>
      </div>

      <button v-if="showScroll" class="scroll-down" @click="scrollToBottom(true)" aria-label="回到底部">
        ↓
      </button>

      <footer class="foot">
        <div class="composer">
          <textarea
            ref="inputEl"
            v-model="input"
            rows="1"
            placeholder="问问小星：查商品 / 查订单 / 退换货…"
            :disabled="sending"
            @input="autoResize"
            @keydown="onEnter"
          ></textarea>
          <button class="send" :disabled="sending || !input.trim()" @click="send()" aria-label="发送">
            <span v-if="sending" class="send-loading"></span>
            <span v-else>➤</span>
          </button>
        </div>
        <div class="foot-hint">Enter 发送 · Shift + Enter 换行</div>
      </footer>
    </div>
  </transition>

</template>

<style scoped>
/* ---------- 悬浮球 ---------- */
.fab {
  position: fixed;
  right: 28px;
  bottom: 28px;
  width: 60px;
  height: 60px;
  border: none;
  border-radius: 50%;
  background: linear-gradient(135deg, #ff8a5c, #ff5a3c 60%, #f0442a);
  color: #fff;
  font-size: 26px;
  cursor: pointer;
  box-shadow: 0 12px 30px rgba(255, 90, 60, 0.38), 0 2px 6px rgba(0, 0, 0, 0.08);
  transition: transform 0.2s, opacity 0.2s;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
}
.fab:hover {
  transform: translateY(-3px) scale(1.05);
}
.fab.hidden {
  opacity: 0;
  pointer-events: none;
  transform: scale(0.6);
}
.fab-icon {
  position: relative;
  z-index: 1;
}
.fab-ring {
  position: absolute;
  inset: -6px;
  border-radius: 50%;
  border: 2px solid rgba(255, 90, 60, 0.28);
  animation: fabPulse 2.4s ease-out infinite;
}
@keyframes fabPulse {
  0% {
    transform: scale(0.9);
    opacity: 0.8;
  }
  70% {
    transform: scale(1.25);
    opacity: 0;
  }
  100% {
    opacity: 0;
  }
}
.fab-badge {
  position: absolute;
  top: -4px;
  right: -4px;
  background: #1f2430;
  color: #fff;
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.5px;
  padding: 2px 5px;
  border-radius: 999px;
  border: 2px solid #fff;
}

/* ---------- 面板 ---------- */
.panel {
  position: fixed;
  right: 28px;
  bottom: 28px;
  width: 400px;
  height: 660px;
  max-height: calc(100vh - 48px);
  display: flex;
  flex-direction: column;
  background: #f7f8fb;
  border-radius: 22px;
  border: 1px solid rgba(255, 255, 255, 0.7);
  box-shadow: 0 28px 80px rgba(17, 24, 39, 0.26);
  overflow: hidden;
  z-index: 1001;
}
.slide-enter-active,
.slide-leave-active {
  transition: all 0.24s cubic-bezier(0.22, 0.8, 0.3, 1);
}
.slide-enter-from,
.slide-leave-to {
  opacity: 0;
  transform: translateY(18px) scale(0.96);
}

/* ---------- 头部 ---------- */
.head {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 18px;
  color: #fff;
  background: radial-gradient(circle at 85% -20%, rgba(255, 255, 255, 0.28), transparent 45%),
    linear-gradient(135deg, #ff8a5c, #ff5a3c 55%, #ef4a2c);
  box-shadow: 0 6px 20px rgba(255, 90, 60, 0.22);
}
.avatar {
  position: relative;
  width: 44px;
  height: 44px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.22);
  border: 1px solid rgba(255, 255, 255, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  font-weight: 700;
  backdrop-filter: blur(4px);
}
.online-dot {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 11px;
  height: 11px;
  border-radius: 50%;
  background: #34d399;
  border: 2px solid #ff6a48;
}
.head-info {
  flex: 1;
  min-width: 0;
  line-height: 1.35;
}
.name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 700;
}
.ai-tag {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.8px;
  background: rgba(255, 255, 255, 0.24);
  border: 1px solid rgba(255, 255, 255, 0.35);
  padding: 1px 5px;
  border-radius: 5px;
}
.status {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  opacity: 0.92;
}
.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #7dffb0;
}
.icon-btn {
  border: none;
  background: rgba(255, 255, 255, 0.12);
  color: #fff;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  font-size: 14px;
  cursor: pointer;
  opacity: 0.9;
  transition: background 0.15s, opacity 0.15s;
  display: flex;
  align-items: center;
  justify-content: center;
}
.icon-btn:hover {
  background: rgba(255, 255, 255, 0.24);
  opacity: 1;
}

/* ---------- 消息区 ---------- */
.body {
  flex: 1;
  overflow-y: auto;
  padding: 18px 16px 8px;
  background: radial-gradient(circle at 100% 0, rgba(255, 138, 92, 0.07), transparent 34%),
    linear-gradient(180deg, #f8f9fc, #f4f6fa);
  scroll-behavior: smooth;
}
.body::-webkit-scrollbar {
  width: 5px;
}
.body::-webkit-scrollbar-thumb {
  background: #d9dde5;
  border-radius: 999px;
}

/* 首屏 */
.hero {
  padding: 26px 6px 10px;
  text-align: center;
  animation: fadeUp 0.35s ease both;
}
.hero-orb {
  width: 74px;
  height: 74px;
  margin: 0 auto 16px;
  border-radius: 24px;
  background: linear-gradient(135deg, #ff9a72, #ff5a3c);
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 16px 36px rgba(255, 90, 60, 0.32);
  transform: rotate(-4deg);
}
.hero h2 {
  margin: 0 0 8px;
  font-size: 20px;
  color: #1f2430;
}
.hero p {
  margin: 0 auto 18px;
  max-width: 280px;
  font-size: 13px;
  line-height: 1.7;
  color: #7b8397;
}
.prompts {
  display: flex;
  flex-direction: column;
  gap: 8px;
  text-align: left;
}
.prompt {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 11px 12px;
  background: #fff;
  border: 1px solid #eceef3;
  border-radius: 12px;
  color: #3a4050;
  font-size: 13px;
  cursor: pointer;
  transition: transform 0.15s, box-shadow 0.15s, border-color 0.15s;
}
.prompt:hover {
  transform: translateY(-1px);
  border-color: #ffc7b5;
  box-shadow: 0 6px 16px rgba(255, 90, 60, 0.1);
}
.prompt-ic {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: #fff3ee;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  flex-shrink: 0;
}
.prompt-text {
  flex: 1;
  text-align: left;
}
.prompt-arrow {
  color: #c3c8d2;
  font-size: 16px;
}
.hero-hint {
  margin-top: 18px;
  font-size: 10.5px;
  color: #a8adb6;
  line-height: 1.6;
}

/* 消息行 */
.row {
  display: flex;
  gap: 9px;
  margin-bottom: 16px;
  align-items: flex-start;
  animation: fadeUp 0.25s ease both;
}
.row.user {
  justify-content: flex-end;
}
.mini-avatar {
  width: 30px;
  height: 30px;
  border-radius: 10px;
  flex-shrink: 0;
  background: linear-gradient(135deg, #ffe2d7, #ffd1c1);
  color: #ff5a3c;
  font-size: 12px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 6px rgba(255, 90, 60, 0.12);
}
.bubble-wrap {
  max-width: 78%;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.row.user .bubble-wrap {
  align-items: flex-end;
}
.bubble {
  padding: 11px 14px;
  border-radius: 14px;
  font-size: 14px;
  line-height: 1.7;
  word-break: break-word;
  background: #fff;
  color: #333a48;
  border: 1px solid #edeff4;
  border-top-left-radius: 5px;
  box-shadow: 0 2px 8px rgba(17, 24, 39, 0.04);
}
.bubble :deep(strong) {
  color: #1f2430;
}
.row.user .bubble {
  background: linear-gradient(135deg, #ff7b52, #ff5a3c);
  color: #fff;
  border: none;
  border-top-left-radius: 14px;
  border-top-right-radius: 5px;
  box-shadow: 0 6px 16px rgba(255, 90, 60, 0.22);
}

/* 工具状态 */
.tool-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  width: fit-content;
  padding: 5px 10px;
  font-size: 11.5px;
  color: #7b8397;
  background: rgba(255, 255, 255, 0.8);
  border: 1px solid #e8ebf1;
  border-radius: 999px;
}
.tool-chip.done {
  color: #5f8f78;
  background: #f2fbf6;
  border-color: #d9f2e5;
}
.tool-chip.failed {
  color: #b4534a;
  background: #fff4f2;
  border-color: #ffd9d3;
}
.ok {
  color: #22b573;
  font-weight: 700;
}
.spinner {
  width: 10px;
  height: 10px;
  border: 2px solid #ffd0c0;
  border-top-color: #ff5a3c;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 打字指示 */
.typing {
  display: flex;
  gap: 4px;
  padding: 15px 16px;
}
.typing i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #ffb39c;
  animation: bounce 1.2s infinite;
}
.typing i:nth-child(2) {
  animation-delay: 0.15s;
}
.typing i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes bounce {
  0%,
  60%,
  100% {
    transform: translateY(0);
    opacity: 0.45;
  }
  30% {
    transform: translateY(-4px);
    opacity: 1;
  }
}

.error {
  font-size: 12px;
  color: #c24136;
  background: #fff3f1;
  border: 1px solid #ffd9d3;
  border-radius: 10px;
  padding: 8px 11px;
}

/* ---------- 商品卡片 ---------- */
.prod-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.prod-card {
  display: flex;
  gap: 10px;
  align-items: center;
  background: #fff;
  border: 1px solid #eceef3;
  border-radius: 12px;
  padding: 8px;
  transition: box-shadow 0.15s, transform 0.15s;
}
.prod-card:hover {
  transform: translateY(-1px);
  box-shadow: 0 8px 20px rgba(17, 24, 39, 0.07);
}
.prod-card img {
  width: 58px;
  height: 58px;
  border-radius: 9px;
  object-fit: cover;
  flex-shrink: 0;
  background: #f4f5f8;
}
.prod-info {
  flex: 1;
  min-width: 0;
}
.prod-name {
  font-size: 13px;
  font-weight: 600;
  color: #2b3140;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.prod-points {
  font-size: 11px;
  color: #9aa0a9;
  margin: 2px 0 5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.prod-bottom {
  display: flex;
  align-items: center;
  gap: 8px;
}
.prod-price {
  color: #ff5a3c;
  font-size: 14px;
  font-weight: 700;
}
.prod-stock {
  font-size: 10.5px;
  color: #1f9d6b;
  background: #e9f8f0;
  border-radius: 5px;
  padding: 1px 6px;
}
.prod-stock.out {
  color: #9aa0a9;
  background: #f2f3f5;
}
.prod-buy {
  flex-shrink: 0;
  border: 1px solid #ffd0c0;
  border-radius: 8px;
  padding: 7px 11px;
  background: #fff6f2;
  color: #ff5a3c;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.15s;
}
.prod-buy:hover:not(:disabled) {
  background: #ffebe3;
}
.prod-buy:disabled {
  color: #b9bec7;
  background: #f4f5f8;
  border-color: #e8ebf1;
  cursor: not-allowed;
}

/* ---------- 订单卡片 ---------- */
.order-card {
  background: #fff;
  border: 1px solid #ffd9cc;
  border-radius: 14px;
  overflow: hidden;
  width: 100%;
  box-shadow: 0 6px 18px rgba(255, 90, 60, 0.08);
}
.order-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: linear-gradient(135deg, #fff6f2, #ffefe8);
  color: #ff5a3c;
  font-size: 12px;
  font-weight: 600;
  padding: 9px 13px;
  border-bottom: 1px solid #ffe4da;
}
.order-tag {
  font-size: 9px;
  font-weight: 600;
  color: #ff8a6a;
  background: rgba(255, 255, 255, 0.7);
  border: 1px solid #ffddcf;
  border-radius: 5px;
  padding: 1px 5px;
}
.order-body {
  padding: 13px;
}
.order-name {
  font-size: 14px;
  font-weight: 600;
  color: #2b3140;
  margin-bottom: 4px;
}
.order-meta {
  font-size: 12px;
  color: #8a8f99;
}
.order-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #f0f0f3;
  font-size: 13px;
  color: #666;
}
.order-total strong {
  color: #ff5a3c;
  font-size: 18px;
}
.order-actions {
  display: flex;
  gap: 8px;
  padding: 0 13px 13px;
}
.btn-primary {
  flex: 1;
  border: none;
  border-radius: 9px;
  padding: 10px 0;
  background: linear-gradient(135deg, #ff7b52, #ff5a3c);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}
.btn-primary:hover {
  filter: brightness(1.03);
}
.btn-ghost {
  border: 1px solid #e3e6eb;
  border-radius: 9px;
  padding: 10px 16px;
  background: #fff;
  color: #666;
  font-size: 14px;
  cursor: pointer;
}
.order-state {
  padding: 0 13px 13px;
  font-size: 13px;
  color: #8a8f99;
}
.order-state.ok {
  color: #1f9d6b;
}
.order-state.bad {
  color: #c24136;
}

/* 回到底部 */
.scroll-down {
  position: absolute;
  right: 18px;
  bottom: 96px;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 1px solid #eceef3;
  background: #fff;
  color: #7b8397;
  font-size: 15px;
  cursor: pointer;
  box-shadow: 0 6px 16px rgba(17, 24, 39, 0.12);
  z-index: 5;
  animation: fadeUp 0.2s ease both;
}

/* ---------- 输入区 ---------- */
.foot {
  padding: 10px 14px 8px;
  background: rgba(255, 255, 255, 0.92);
  border-top: 1px solid #eef0f4;
  backdrop-filter: blur(8px);
}
.composer {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  background: #fff;
  border: 1px solid #e6e9f0;
  border-radius: 16px;
  padding: 6px 6px 6px 12px;
  box-shadow: 0 2px 8px rgba(17, 24, 39, 0.04);
  transition: border-color 0.15s, box-shadow 0.15s;
}
.composer:focus-within {
  border-color: #ffb39c;
  box-shadow: 0 0 0 3px rgba(255, 90, 60, 0.1);
}
textarea {
  flex: 1;
  resize: none;
  border: none;
  outline: none;
  background: transparent;
  padding: 7px 0;
  font-size: 14px;
  font-family: inherit;
  line-height: 1.5;
  max-height: 96px;
  color: #2b3140;
}
textarea::placeholder {
  color: #a8adb6;
}
.send {
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border: none;
  border-radius: 12px;
  background: linear-gradient(135deg, #ff7b52, #ff5a3c);
  color: #fff;
  font-size: 16px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.15s, filter 0.15s;
}
.send:hover:not(:disabled) {
  transform: translateY(-1px);
  filter: brightness(1.04);
}
.send:disabled {
  background: #e3e6eb;
  color: #b9bec7;
  cursor: not-allowed;
}
.send-loading {
  width: 14px;
  height: 14px;
  border: 2px solid rgba(255, 255, 255, 0.45);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}
.foot-hint {
  text-align: center;
  font-size: 10px;
  color: #b3b8c2;
  margin-top: 6px;
}

@keyframes fadeUp {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (max-width: 480px) {
  .panel {
    right: 0;
    bottom: 0;
    width: 100%;
    height: 100%;
    max-height: 100vh;
    border-radius: 0;
  }
  .fab {
    right: 18px;
    bottom: 18px;
  }
  .body {
    padding: 14px 12px 6px;
  }
  .bubble-wrap {
    max-width: 84%;
  }
}

</style>
