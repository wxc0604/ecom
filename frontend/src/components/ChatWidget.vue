<script setup>
import { ref, nextTick, watch } from 'vue'
import { chatStore, authStore, apiFetch } from '../store'

const open = ref(false)
const input = ref('')
const sending = ref(false)
const messages = ref([])
const bodyEl = ref(null)
const sessionId = ref(localStorage.getItem('ecom_chat_session') || '')

let es = null

const WELCOME = '你好呀～我是小美，可以帮你查商品、查订单、处理退换货 😊'

function toggle() {
  open.value = !open.value
  if (open.value && messages.value.length === 0) {
    messages.value.push({ role: 'assistant', content: WELCOME, tools: [] })
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (bodyEl.value) bodyEl.value.scrollTop = bodyEl.value.scrollHeight
  })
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

function send() {
  const text = input.value.trim()
  if (!text || sending.value) return

  input.value = ''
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

/** 打开聊天窗（供商品卡片的「问问小美」调用） */
function ensureOpen() {
  open.value = true
  if (messages.value.length === 0) {
    messages.value.push({ role: 'assistant', content: WELCOME, tools: [] })
  }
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
  messages.value = [{ role: 'assistant', content: WELCOME, tools: [] }]
  sessionId.value = ''
  localStorage.removeItem('ecom_chat_session')
}
</script>

<template>
  <!-- 悬浮球 -->
  <button class="fab" :class="{ hidden: open }" @click="toggle" aria-label="打开客服">
    <span class="fab-icon">💬</span>
  </button>

  <!-- 聊天窗口 -->
  <transition name="slide">
    <div v-if="open" class="panel">
      <header class="head">
        <div class="avatar">美</div>
        <div class="head-info">
          <div class="name">小美客服</div>
          <div class="status"><i class="dot"></i>在线 · 秒回</div>
        </div>
        <button class="icon-btn" title="清空对话" @click="reset">⟲</button>
        <button class="icon-btn" title="收起" @click="toggle">✕</button>
      </header>

      <div ref="bodyEl" class="body">
        <div v-for="(m, i) in messages" :key="i" class="row" :class="m.role">
          <div v-if="m.role === 'assistant'" class="mini-avatar">美</div>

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
                  购买
                </button>
              </div>
            </div>

            <!-- 订单确认卡片 -->
            <div v-if="m.draft" class="order-card">
              <div class="order-head">订单确认</div>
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

      <footer class="foot">
        <textarea
          v-model="input"
          rows="1"
          placeholder="想问点什么…（Enter 发送，Shift+Enter 换行）"
          :disabled="sending"
          @keydown="onEnter"
        ></textarea>
        <button class="send" :disabled="sending || !input.trim()" @click="send">
          {{ sending ? '···' : '发送' }}
        </button>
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
  width: 58px;
  height: 58px;
  border: none;
  border-radius: 50%;
  background: linear-gradient(135deg, #ff7b4a, #ff5a3c);
  color: #fff;
  font-size: 26px;
  cursor: pointer;
  box-shadow: 0 8px 24px rgba(255, 90, 60, 0.35);
  transition: transform 0.2s, opacity 0.2s;
  z-index: 1000;
}
.fab:hover {
  transform: translateY(-2px) scale(1.04);
}
.fab.hidden {
  opacity: 0;
  pointer-events: none;
  transform: scale(0.6);
}

/* ---------- 面板 ---------- */
.panel {
  position: fixed;
  right: 28px;
  bottom: 28px;
  width: 390px;
  height: 620px;
  max-height: calc(100vh - 56px);
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.18);
  overflow: hidden;
  z-index: 1001;
}

.slide-enter-active,
.slide-leave-active {
  transition: all 0.22s ease;
}
.slide-enter-from,
.slide-leave-to {
  opacity: 0;
  transform: translateY(16px) scale(0.97);
}

/* ---------- 头部 ---------- */
.head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  background: linear-gradient(135deg, #ff7b4a, #ff5a3c);
  color: #fff;
}
.avatar {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.22);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
}
.head-info {
  flex: 1;
  line-height: 1.3;
}
.name {
  font-size: 15px;
  font-weight: 600;
}
.status {
  font-size: 12px;
  opacity: 0.9;
  display: flex;
  align-items: center;
  gap: 5px;
}
.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #7dffb0;
  display: inline-block;
}
.icon-btn {
  background: transparent;
  border: none;
  color: #fff;
  font-size: 16px;
  cursor: pointer;
  opacity: 0.85;
  padding: 4px 6px;
}
.icon-btn:hover {
  opacity: 1;
}

/* ---------- 消息区 ---------- */
.body {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  background: #f7f8fa;
}
.row {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  align-items: flex-start;
}
.row.user {
  justify-content: flex-end;
}
.mini-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #ffe3d8;
  color: #ff5a3c;
  font-size: 12px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.bubble-wrap {
  max-width: 76%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.row.user .bubble-wrap {
  align-items: flex-end;
}
.bubble {
  padding: 10px 13px;
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.65;
  word-break: break-word;
  background: #fff;
  border: 1px solid #ececf0;
  border-top-left-radius: 4px;
}
.row.user .bubble {
  background: #ff5a3c;
  color: #fff;
  border: none;
  border-top-left-radius: 12px;
  border-top-right-radius: 4px;
}

/* 工具状态 */
.tool-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #8a8f99;
  background: #fff;
  border: 1px solid #ececf0;
  border-radius: 999px;
  padding: 4px 10px;
  width: fit-content;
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
  padding: 14px 16px;
}
.typing i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #c7cbd3;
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
    opacity: 0.5;
  }
  30% {
    transform: translateY(-4px);
    opacity: 1;
  }
}

.error {
  font-size: 12px;
  color: #d9483b;
  background: #fff1ef;
  border-radius: 8px;
  padding: 8px 10px;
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
  border: 1px solid #ececf0;
  border-radius: 10px;
  padding: 8px;
}
.prod-card img {
  width: 56px;
  height: 56px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
}
.prod-info {
  flex: 1;
  min-width: 0;
}
.prod-name {
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.prod-points {
  font-size: 11px;
  color: #9aa0a9;
  margin: 2px 0 4px;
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
  font-size: 11px;
  color: #22b573;
  background: #e9f8f0;
  border-radius: 4px;
  padding: 1px 5px;
}
.prod-stock.out {
  color: #9aa0a9;
  background: #f2f3f5;
}
.prod-buy {
  flex-shrink: 0;
  border: none;
  border-radius: 8px;
  padding: 7px 12px;
  background: #ff5a3c;
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}
.prod-buy:disabled {
  background: #e3e6eb;
  cursor: not-allowed;
}

/* ---------- 订单卡片 ---------- */
.order-card {
  background: #fff;
  border: 1px solid #ffd9cc;
  border-radius: 12px;
  overflow: hidden;
  width: 100%;
  box-shadow: 0 2px 8px rgba(255, 90, 60, 0.08);
}
.order-head {
  background: #fff6f2;
  color: #ff5a3c;
  font-size: 12px;
  font-weight: 600;
  padding: 8px 12px;
  border-bottom: 1px solid #ffe7de;
}
.order-body {
  padding: 12px;
}
.order-name {
  font-size: 14px;
  font-weight: 600;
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
  padding: 0 12px 12px;
}
.btn-primary {
  flex: 1;
  border: none;
  border-radius: 8px;
  padding: 9px 0;
  background: #ff5a3c;
  color: #fff;
  font-size: 14px;
  cursor: pointer;
}
.btn-primary:hover {
  background: #f04a2c;
}
.btn-ghost {
  border: 1px solid #e3e6eb;
  border-radius: 8px;
  padding: 9px 16px;
  background: #fff;
  color: #666;
  font-size: 14px;
  cursor: pointer;
}
.order-state {
  padding: 0 12px 12px;
  font-size: 13px;
  color: #8a8f99;
}
.order-state.ok {
  color: #22b573;
}
.order-state.bad {
  color: #d9483b;
}

/* ---------- 输入区 ---------- */
.foot {
  display: flex;
  gap: 8px;
  padding: 12px;
  border-top: 1px solid #eef0f3;
  background: #fff;
}
textarea {
  flex: 1;
  resize: none;
  border: 1px solid #e3e6eb;
  border-radius: 10px;
  padding: 9px 12px;
  font-size: 14px;
  font-family: inherit;
  line-height: 1.5;
  outline: none;
  max-height: 96px;
}
textarea:focus {
  border-color: #ffb39c;
  box-shadow: 0 0 0 3px rgba(255, 90, 60, 0.1);
}
.send {
  border: none;
  border-radius: 10px;
  padding: 0 16px;
  background: #ff5a3c;
  color: #fff;
  font-size: 14px;
  cursor: pointer;
  transition: background 0.2s;
}
.send:disabled {
  background: #ffc6b5;
  cursor: not-allowed;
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
}
</style>
