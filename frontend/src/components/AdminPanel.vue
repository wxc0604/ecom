<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'

const emit = defineEmits(['close'])

const active = ref('dashboard')
const loading = ref(true)
const error = ref('')
const stats = ref(null)
const shops = ref([])
const products = ref([])
const tickets = ref([])
const keyword = ref('')
const toast = ref('')

const menu = [
  { key: 'dashboard', label: '平台看板', icon: '📈' },
  { key: 'shops', label: '商户管理', icon: '🏪' },
  { key: 'products', label: '商品监管', icon: '🔍' },
  { key: 'tickets', label: '工单处理', icon: '🎫' },
]

const shownProducts = computed(() => {
  const k = keyword.value.trim()
  if (!k) return products.value
  return products.value.filter((p) => p.name.includes(k))
})

onMounted(loadAll)

function flash(msg) {
  toast.value = msg
  setTimeout(() => (toast.value = ''), 1800)
}

async function loadAll() {
  loading.value = true
  try {
    const [s, sh, p, t] = await Promise.all([
      apiFetch('/api/admin/stats').then((r) => (r.ok ? r.json() : null)),
      apiFetch('/api/admin/shops').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/products').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/tickets').then((r) => (r.ok ? r.json() : [])),
    ])
    stats.value = s
    shops.value = sh
    products.value = p
    tickets.value = t
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function toggleShop(s) {
  try {
    const next = s.status === 'OPEN' ? 'FROZEN' : 'OPEN'
    const res = await apiFetch(`/api/admin/shops/${s.id}/status?status=${next}`, { method: 'POST' })
    if (!res.ok) throw new Error('操作失败')
    s.status = next
    flash(next === 'OPEN' ? '已解冻' : '已冻结')
  } catch (e) {
    error.value = e.message
  }
}

async function toggleShelf(p) {
  try {
    const on = p.status !== 1
    const res = await apiFetch(`/api/admin/products/${p.id}/shelf?on=${on}`, { method: 'POST' })
    if (!res.ok) throw new Error('操作失败')
    p.status = on ? 1 : 0
    flash(on ? '已上架' : '已强制下架')
  } catch (e) {
    error.value = e.message
  }
}

async function closeTicket(t) {
  try {
    const res = await apiFetch(`/api/admin/tickets/${t.id}/close`, { method: 'POST' })
    if (!res.ok) throw new Error('操作失败')
    t.status = 'CLOSED'
    flash('工单已关闭')
  } catch (e) {
    error.value = e.message
  }
}
</script>

<template>
  <div class="admin">
    <aside class="side">
      <div class="brand">
        <div class="brand-name">平台管理</div>
        <div class="brand-sub">Platform Console</div>
      </div>
      <nav>
        <button
          v-for="m in menu"
          :key="m.key"
          :class="{ active: active === m.key }"
          @click="active = m.key"
        >
          <span class="ic">{{ m.icon }}</span>{{ m.label }}
          <em v-if="m.key === 'tickets' && stats?.['待处理工单']">{{ stats['待处理工单'] }}</em>
        </button>
      </nav>
      <div class="side-foot">
        <div class="who">{{ authStore.user?.nickname }} · 管理员</div>
        <button class="exit" @click="emit('close')">← 返回商城</button>
      </div>
    </aside>

    <main class="main">
      <div v-if="loading" class="empty">加载中…</div>

      <template v-else>
        <section v-if="active === 'dashboard'">
          <h1>平台看板</h1>
          <div class="cards">
            <div class="card"><div class="k">用户数</div><div class="v">{{ stats?.['用户数'] ?? 0 }}</div></div>
            <div class="card"><div class="k">商户数</div><div class="v">{{ stats?.['商户数'] ?? 0 }}</div></div>
            <div class="card"><div class="k">商品数</div><div class="v">{{ stats?.['商品数'] ?? 0 }}</div></div>
            <div class="card"><div class="k">订单数</div><div class="v">{{ stats?.['订单数'] ?? 0 }}</div></div>
            <div class="card"><div class="k">GMV</div><div class="v">¥{{ stats?.GMV ?? 0 }}</div></div>
            <div class="card"><div class="k">待处理工单</div><div class="v warn">{{ stats?.['待处理工单'] ?? 0 }}</div></div>
          </div>

          <h2>平台概况</h2>
          <div class="panel">
            <p>本平台当前有 <b>{{ stats?.['商户数'] ?? 0 }}</b> 家商户在运营，
              共 <b>{{ stats?.['商品数'] ?? 0 }}</b> 件商品，
              累计成交 <b>¥{{ stats?.GMV ?? 0 }}</b>。</p>
            <p class="sub">管理员可在此冻结违规商户、强制下架问题商品、处理 AI 客服转来的人工工单。</p>
          </div>
        </section>

        <section v-else-if="active === 'shops'">
          <h1>商户管理</h1>
          <div class="table">
            <div class="tr th"><span>店铺</span><span>店主</span><span>商品数</span><span>状态</span><span>操作</span></div>
            <div v-for="s in shops" :key="s.id" class="tr">
              <span>{{ s.name }}</span>
              <span>{{ s.ownerNickname }}<small class="phone">{{ s.ownerPhone }}</small></span>
              <span>{{ s.productCount }}</span>
              <span>
                <i class="dot" :class="s.status === 'OPEN' ? 'on' : 'off'"></i>
                {{ s.status === 'OPEN' ? '正常' : '已冻结' }}
              </span>
              <span>
                <button class="ghost" @click="toggleShop(s)">
                  {{ s.status === 'OPEN' ? '冻结' : '解冻' }}
                </button>
              </span>
            </div>
            <div v-if="!shops.length" class="empty">暂无商户</div>
          </div>
        </section>

        <section v-else-if="active === 'products'">
          <h1>商品监管</h1>
          <div class="toolbar">
            <input v-model="keyword" class="search" placeholder="搜索商品名称" />
            <span class="hint">共 {{ shownProducts.length }} 件</span>
          </div>
          <div class="table">
            <div class="tr th"><span>商品</span><span>类目</span><span>价格</span><span>状态</span><span>操作</span></div>
            <div v-for="p in shownProducts" :key="p.id" class="tr">
              <span class="with-img"><img :src="p.coverUrl" /><span class="nm">{{ p.name }}</span></span>
              <span>{{ p.category }}</span>
              <span>¥{{ p.price }}</span>
              <span>
                <i class="dot" :class="p.status === 1 ? 'on' : 'off'"></i>
                {{ p.status === 1 ? '在售' : '已下架' }}
              </span>
              <span>
                <button class="ghost" @click="toggleShelf(p)">
                  {{ p.status === 1 ? '强制下架' : '恢复上架' }}
                </button>
              </span>
            </div>
            <div v-if="!shownProducts.length" class="empty">没有匹配的商品</div>
          </div>
        </section>

        <section v-else>
          <h1>工单处理</h1>
          <div v-for="t in tickets" :key="t.id" class="ticket">
            <div class="ticket-top">
              <span class="mono">工单 #{{ t.id }}</span>
              <span class="pill" :class="t.status.toLowerCase()">
                {{ t.status === 'OPEN' ? '待处理' : t.status === 'CLOSED' ? '已关闭' : t.status }}
              </span>
            </div>
            <div class="ticket-body">{{ t.summary }}</div>
            <div class="ticket-foot">
              <span class="sub">会话 {{ t.sessionId || '-' }} · 用户 {{ t.userId || '-' }}</span>
              <button v-if="t.status === 'OPEN'" class="primary sm" @click="closeTicket(t)">关闭工单</button>
            </div>
          </div>
          <div v-if="!tickets.length" class="empty">暂无工单</div>
        </section>

        <div v-if="error" class="err">{{ error }}</div>
      </template>
    </main>

    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>
  </div>
</template>

<style scoped>
.admin { display: flex; min-height: 100vh; background: #f4f5f8; }
.side { width: 220px; background: #1a2233; color: #c9d2e3; display: flex; flex-direction: column; flex-shrink: 0; }
.brand { padding: 22px 20px 18px; border-bottom: 1px solid rgba(255,255,255,.07); }
.brand-name { font-size: 16px; font-weight: 700; color: #fff; }
.brand-sub { font-size: 11px; color: #6f7c96; margin-top: 4px; letter-spacing: .5px; }
.side nav { padding: 12px 10px; display: flex; flex-direction: column; gap: 2px; flex: 1; }
.side nav button { display: flex; align-items: center; gap: 10px; background: none; border: none; color: #a3aec4; text-align: left; padding: 10px 12px; border-radius: 8px; font-size: 14px; cursor: pointer; }
.side nav button:hover { background: rgba(255,255,255,.05); color: #fff; }
.side nav button.active { background: #4c6ef5; color: #fff; }
.side nav em { margin-left: auto; background: rgba(255,255,255,.2); color: #fff; font-style: normal; font-size: 11px; padding: 1px 6px; border-radius: 999px; }
.ic { font-size: 15px; }
.side-foot { padding: 16px 20px; border-top: 1px solid rgba(255,255,255,.07); }
.who { font-size: 12px; color: #6f7c96; margin-bottom: 8px; }
.exit { background: none; border: 1px solid rgba(255,255,255,.15); color: #c9d2e3; border-radius: 8px; padding: 7px 12px; font-size: 12px; cursor: pointer; width: 100%; }
.exit:hover { background: rgba(255,255,255,.06); }

.main { flex: 1; padding: 26px 32px; }
h1 { font-size: 20px; margin: 0 0 18px; }
h2 { font-size: 15px; margin: 26px 0 12px; }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 14px; }
.card { background: #fff; border-radius: 12px; padding: 18px; border: 1px solid #eef0f3; }
.k { font-size: 12px; color: #8a8f99; margin-bottom: 8px; }
.v { font-size: 22px; font-weight: 700; }
.v.warn { color: #ff9f1c; }
.panel { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 18px 20px; line-height: 1.9; font-size: 14px; color: #444; }
.panel b { color: #4c6ef5; }
.panel .sub { color: #8a8f99; font-size: 13px; margin: 6px 0 0; }

.toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 14px; }
.search { width: 300px; padding: 9px 14px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; }
.hint { font-size: 12px; color: #8a8f99; }

.table { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; overflow: hidden; }
.tr { display: grid; grid-template-columns: 2.2fr 1.6fr 1fr 1fr 1fr; gap: 10px; padding: 12px 16px; border-bottom: 1px solid #f5f6f8; font-size: 13px; align-items: center; }
.tr:last-child { border-bottom: none; }
.tr.th { background: #fafbfc; color: #8a8f99; font-size: 12px; }
.with-img { display: flex; align-items: center; gap: 10px; min-width: 0; }
.with-img img { width: 38px; height: 38px; border-radius: 6px; object-fit: cover; }
.nm { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.phone { display: block; color: #a8adb6; font-size: 11px; }
.dot { width: 6px; height: 6px; border-radius: 50%; display: inline-block; margin-right: 4px; }
.dot.on { background: #22b573; }
.dot.off { background: #c7cbd3; }
.ghost { background: #fff; border: 1px solid #e3e6eb; color: #555; border-radius: 8px; padding: 5px 10px; font-size: 12px; cursor: pointer; }
.primary { background: #4c6ef5; color: #fff; border: none; border-radius: 8px; padding: 9px 18px; font-size: 14px; cursor: pointer; }
.primary.sm { padding: 6px 14px; font-size: 12px; }

.ticket { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 14px 16px; margin-bottom: 12px; }
.ticket-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.mono { font-family: ui-monospace, Consolas, monospace; font-size: 12px; }
.pill { font-size: 11px; padding: 2px 9px; border-radius: 999px; }
.pill.open { background: #fff4e5; color: #ff9f1c; }
.pill.closed { background: #f2f3f5; color: #9aa0a9; }
.ticket-body { font-size: 13px; color: #444; line-height: 1.7; border-top: 1px dashed #f0f0f3; padding-top: 8px; }
.ticket-foot { display: flex; justify-content: space-between; align-items: center; margin-top: 10px; }
.sub { font-size: 12px; color: #a8adb6; }
.empty { text-align: center; color: #a8adb6; padding: 40px 0; font-size: 14px; }
.err { color: #d9483b; font-size: 13px; margin-top: 12px; }
.toast { position: fixed; left: 50%; bottom: 40px; transform: translateX(-50%); background: rgba(26,34,51,.92); color: #fff; padding: 10px 20px; border-radius: 999px; font-size: 13px; z-index: 3000; }
.fade-enter-active, .fade-leave-active { transition: opacity .2s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
