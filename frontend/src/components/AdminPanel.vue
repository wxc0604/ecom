<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'

const emit = defineEmits(['close'])

const active = ref('dashboard')
const loading = ref(true)
const error = ref('')
const stats = ref(null)
const overview = ref(null)
const shops = ref([])
const products = ref([])
const auditTab = ref('PENDING')
const auditList = ref([])
const auditTabs = [
  { key: 'PENDING', label: '待审核' },
  { key: 'APPROVED', label: '审核通过' },
  { key: 'REJECTED', label: '未通过' },
]
const tickets = ref([])
const keyword = ref('')
const toast = ref('')
const riskReviews = ref([])
const analyzingRisks = ref(false)
const chatQualities = ref([])
const qualityAnalyzing = ref(false)

const menu = [
  { key: 'dashboard', label: '平台看板', icon: '📈' },
  { key: 'shops', label: '商户管理', icon: '🏪' },
  { key: 'audit', label: '商品审核', icon: '✅' },
  { key: 'products', label: '商品监管', icon: '🔍' },
  { key: 'risks', label: '差评预警', icon: '⚠️' },
  { key: 'quality', label: 'AI 质检', icon: '🧪' },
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
  error.value = ''
  try {
    const statsRes = await apiFetch('/api/admin/stats')
    if (statsRes.status === 403) {
      error.value = `无权限：当前账号「${authStore.user?.nickname || '未登录'}」不是平台管理员。`
        + '请用演示管理员账号 13800138000 / 123456 登录后再进入平台管理。'
      loading.value = false
      return
    }
    if (statsRes.status === 401) {
      error.value = '请先登录管理员账号'
      loading.value = false
      return
    }
    stats.value = statsRes.ok ? await statsRes.json() : null

    const ov = await apiFetch('/api/admin/overview')
    overview.value = ov.ok ? await ov.json() : null

    const [sh, p, t, pd, rr, cq] = await Promise.all([
      apiFetch('/api/admin/shops').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/products').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/tickets').then((r) => (r.ok ? r.json() : [])),
      apiFetch(`/api/admin/products/audit?status=${auditTab.value}`).then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/review-risks?limit=20').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/admin/chat-quality?limit=20').then((r) => (r.ok ? r.json() : [])),
    ])
    shops.value = sh
    products.value = p
    tickets.value = t
    auditList.value = pd
    riskReviews.value = rr
    chatQualities.value = cq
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

/** AI 一键审核：AI 判通过/驳回并直接生效 */
async function aiAudit(p) {
  try {
    const res = await apiFetch(`/api/admin/products/${p.id}/ai-audit?auto=true`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || 'AI 审核失败')
    await loadAll()
    flash(`AI 审核：${body.pass ? '通过' : '驳回'} · ${body.reason || ''}`)
  } catch (e) {
    error.value = e.message
  }
}

async function analyzePendingReviews() {
  analyzingRisks.value = true
  try {
    const res = await apiFetch('/api/admin/reviews/analyze-pending?limit=5', { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || 'AI 分析失败')
    await loadAll()
    flash(`AI 分析完成：成功 ${body['分析成功'] ?? 0}，失败 ${body['分析失败'] ?? 0}`)
  } catch (e) {
    error.value = e.message
  } finally {
    analyzingRisks.value = false
  }
}

const qualityDims = (q) => [
  { label: '准确性', value: q.accuracy ?? 0 },
  { label: '解决率', value: q.resolution ?? 0 },
  { label: '服务态度', value: q.attitude ?? 0 },
  { label: '效率', value: q.efficiency ?? 0 },
]
const scoreClass = (s) => (s >= 85 ? 'good' : s >= 60 ? 'mid' : 'bad')
const dimColor = (v) => (v >= 85 ? '#22b573' : v >= 60 ? '#ff9f1c' : '#d9483b')
const fmtTime = (v) => (v || '').replace('T', ' ').slice(0, 16)

async function analyzeChatQuality() {
  qualityAnalyzing.value = true
  try {
    const res = await apiFetch('/api/admin/chat-quality/analyze?limit=5', { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || 'AI 质检失败')
    await loadAll()
    flash(`AI 质检完成：成功 ${body['质检成功'] ?? 0}，失败 ${body['质检失败'] ?? 0}`)
  } catch (e) {
    error.value = e.message
  } finally {
    qualityAnalyzing.value = false
  }
}

async function changeAuditTab(key) {
  auditTab.value = key
  try {
    const res = await apiFetch(`/api/admin/products/audit?status=${key}`)
    auditList.value = res.ok ? await res.json() : []
  } catch (e) {
    error.value = e.message
  }
}

async function audit(p, pass) {
  try {
    const res = await apiFetch(`/api/admin/products/${p.id}/audit?pass=${pass}`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')
    await loadAll()
    flash(pass ? '已通过审核并上架' : '已驳回')
  } catch (e) {
    error.value = e.message
  }
}

const statusLabel = {
  PENDING: '待支付', PAID: '待发货', SHIPPED: '待收货',
  DELIVERED: '已完成', REFUNDING: '退款中', CLOSED: '已关闭',
}

function trendBar(amount) {
  const list = overview.value?.trend || []
  const max = Math.max(...list.map((t) => Number(t.amount)), 1)
  return Math.max(4, Math.round((Number(amount) / max) * 110))
}

function statusPct(count) {
  const total = Object.values(overview.value?.statusDistribution || {}).reduce((s, v) => s + Number(v), 0) || 1
  return Math.round((Number(count) * 100) / total)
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

      <button class="exit top" @click="emit('close')">← 返回商城</button>

      <nav>
        <button
          v-for="m in menu"
          :key="m.key"
          :class="{ active: active === m.key }"
          @click="active = m.key"
        >
          <span class="ic">{{ m.icon }}</span>{{ m.label }}
          <em v-if="m.key === 'tickets' && stats?.['待处理工单']">{{ stats['待处理工单'] }}</em>
          <em v-if="m.key === 'audit' && stats?.['待审核商品']">{{ stats['待审核商品'] }}</em>
        </button>
      </nav>
      <div class="side-foot">
        <div class="who">当前账号：{{ authStore.user?.nickname }} · 管理员</div>
      </div>
    </aside>

    <main class="main">
      <div v-if="loading" class="empty">加载中…</div>

      <div v-else-if="error && !stats" class="denied">
        <div class="denied-icon">🔒</div>
        <div class="denied-text">{{ error }}</div>
        <button class="primary" @click="emit('close')">返回商城</button>
      </div>

      <template v-else>
        <section v-if="active === 'dashboard'">
          <h1>平台看板</h1>

          <div class="kpi-row">
            <div class="kpi"><span class="ic2">👥</span><div><div class="k">用户数</div><div class="v">{{ stats?.['用户数'] ?? 0 }}</div></div></div>
            <div class="kpi"><span class="ic2">🏪</span><div><div class="k">商户数</div><div class="v">{{ stats?.['商户数'] ?? 0 }}</div></div></div>
            <div class="kpi"><span class="ic2">📦</span><div><div class="k">商品数</div><div class="v">{{ stats?.['商品数'] ?? 0 }}</div></div></div>
            <div class="kpi"><span class="ic2">🧾</span><div><div class="k">订单数</div><div class="v">{{ stats?.['订单数'] ?? 0 }}</div></div></div>
            <div class="kpi"><span class="ic2">💰</span><div><div class="k">GMV</div><div class="v">¥{{ stats?.GMV ?? 0 }}</div></div></div>
            <div class="kpi warn"><span class="ic2">⚠️</span><div><div class="k">待办</div><div class="v">{{ (stats?.['待处理工单'] ?? 0) + (stats?.['待审核商品'] ?? 0) }}</div></div></div>
            <div class="kpi danger"><span class="ic2">🚨</span><div><div class="k">高风险差评</div><div class="v">{{ stats?.['高风险差评'] ?? 0 }}</div></div></div>
            <div class="kpi"><span class="ic2">🧪</span><div><div class="k">质检平均分</div><div class="v">{{ stats?.['质检平均分'] ?? 0 }}</div></div></div>
          </div>

          <div class="dash-grid">
            <div class="panel span2">
              <div class="panel-head">
                <span>近 7 天 GMV 趋势</span>
                <span class="panel-sub">合计 ¥{{ (overview?.trend || []).reduce((s, t) => s + Number(t.amount || 0), 0).toFixed(2) }}</span>
              </div>
              <div class="chart">
                <div
                  v-for="t in overview?.trend || []"
                  :key="t.date"
                  class="bar-col"
                  :title="`${t.date}　¥${t.amount}　${t.orders} 单`"
                >
                  <div class="bar-val">{{ Number(t.amount) > 0 ? '¥' + t.amount : '' }}</div>
                  <div class="bar" :style="{ height: trendBar(t.amount) + 'px' }"></div>
                  <div class="bar-label">{{ t.date }}</div>
                </div>
              </div>
            </div>

            <div class="panel">
              <div class="panel-head"><span>订单状态分布</span></div>
              <div v-for="(count, st) in overview?.statusDistribution || {}" :key="st" class="dist-row">
                <span class="dist-label">{{ statusLabel[st] || st }}</span>
                <div class="dist-bar"><i :style="{ width: statusPct(count) + '%' }"></i></div>
                <span class="dist-num">{{ count }}</span>
              </div>
            </div>

            <div class="panel">
              <div class="panel-head"><span>商户销售排行</span></div>
              <div v-for="(s, i) in overview?.topShops || []" :key="s.shopId" class="rank-item">
                <span class="rank-no" :class="'r' + (i + 1)">{{ i + 1 }}</span>
                <span class="rank-name">{{ s.name }}</span>
                <span class="rank-amt">¥{{ s.amount }}</span>
              </div>
              <div v-if="!(overview?.topShops || []).length" class="empty">暂无成交</div>
            </div>

            <div class="panel span2">
              <div class="panel-head"><span>最近注册用户</span></div>
              <div class="table flat">
                <div class="tr th"><span>昵称</span><span>手机号</span><span>角色</span><span>注册时间</span></div>
                <div v-for="u in overview?.recentUsers || []" :key="u.id" class="tr">
                  <span>{{ u.nickname }}</span>
                  <span>{{ u.phone }}</span>
                  <span>{{ { USER: '普通用户', MERCHANT: '商户', ADMIN: '管理员' }[u.role] || u.role }}</span>
                  <span>{{ (u.createdAt || '').replace('T', ' ').slice(0, 16) }}</span>
                </div>
              </div>
            </div>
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

        <section v-else-if="active === 'audit'">
          <h1>商品审核</h1>

          <div class="audit-tabs">
            <button
              v-for="t in auditTabs"
              :key="t.key"
              :class="{ on: auditTab === t.key }"
              @click="changeAuditTab(t.key)"
            >
              {{ t.label }}
            </button>
            <span class="audit-count">共 {{ auditList.length }} 件</span>
          </div>

          <div v-for="p in auditList" :key="p.id" class="audit-card">
            <img :src="p.coverUrl" />
            <div class="audit-info">
              <div class="audit-name">
                {{ p.name }}
                <span class="astatus" :class="(p.auditStatus || '').toLowerCase()">
                  {{ p.auditStatus === 'APPROVED' ? '已通过' : p.auditStatus === 'REJECTED' ? '未通过' : '待审核' }}
                </span>
              </div>
              <div class="audit-meta">
                {{ p.shopName }} · {{ p.category }} · ¥{{ p.price }}
                <span v-if="p.brand"> · {{ p.brand }}</span>
              </div>
              <div class="audit-desc">{{ (p.description || '').replace(/\n/g, ' ').slice(0, 120) }}…</div>
              <div v-if="p.auditRemark" class="audit-remark">审核意见：{{ p.auditRemark }}</div>
            </div>
            <div v-if="auditTab === 'PENDING'" class="audit-ops">
              <button class="ai-audit-btn" @click="aiAudit(p)">AI 审核</button>
              <button class="primary sm" @click="audit(p, true)">通过</button>
              <button class="ghost" @click="audit(p, false)">驳回</button>
            </div>
            <div v-else class="audit-ops">
              <button v-if="auditTab === 'APPROVED'" class="ghost" @click="audit(p, false)">下架/驳回</button>
              <button v-else class="primary sm" @click="audit(p, true)">重新通过</button>
            </div>
          </div>
          <div v-if="!auditList.length" class="empty">
            {{ auditTab === 'PENDING' ? '没有待审核的商品' : auditTab === 'APPROVED' ? '还没有审核通过的商品' : '没有未通过的商品' }}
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

        <!-- 差评预警 -->
        <section v-else-if="active === 'risks'">
          <h1>差评预警 <span class="h1-sub">AI 情感分析 · 高风险自动通知商户</span></h1>
          <div class="risk-toolbar">
            <span>当前列出 {{ riskReviews.length }} 条中/高风险评价</span>
            <button class="primary sm" :disabled="analyzingRisks" @click="analyzePendingReviews">
              {{ analyzingRisks ? 'AI 分析中…' : 'AI 分析未处理评价' }}
            </button>
          </div>

          <div
            v-for="r in riskReviews"
            :key="r.reviewId"
            class="risk-card"
            :class="String(r.riskLevel).toLowerCase()"
          >
            <div class="risk-top">
              <span class="risk-pill" :class="String(r.riskLevel).toLowerCase()">
                {{ r.riskLevel === 'HIGH' ? '高风险' : '中风险' }}
              </span>
              <b>{{ r.productName }}</b>
              <span class="risk-shop">{{ r.shopName }}</span>
              <span class="risk-score">{{ '★'.repeat(r.score || 0) }}</span>
            </div>
            <div class="risk-content">{{ r.content || '（无文字评价）' }}</div>
            <div v-if="r.tags && r.tags.length" class="risk-tags">
              <span v-for="t in r.tags" :key="t">{{ t }}</span>
            </div>
            <div class="risk-ai">
              <b>AI 摘要：</b>{{ r.summary || '-' }}
            </div>
            <div v-if="r.suggestedReply" class="risk-reply">
              <b>建议回复：</b>{{ r.suggestedReply }}
            </div>
          </div>
          <div v-if="!riskReviews.length" class="empty">
            暂无风险评价。点上方按钮让 AI 分析最近未处理的评价。
          </div>
        </section>

        <!-- AI 客服质检 -->
        <section v-else-if="active === 'quality'">
          <h1>AI 客服质检 <span class="h1-sub">准确性 · 解决率 · 服务态度 · 效率</span></h1>
          <div class="risk-toolbar">
            <span>
              已质检 {{ chatQualities.length }} 个会话 · 平均 {{ stats?.['质检平均分'] ?? 0 }} 分
            </span>
            <button class="primary sm" :disabled="qualityAnalyzing" @click="analyzeChatQuality">
              {{ qualityAnalyzing ? 'AI 质检中…' : '质检最近会话' }}
            </button>
          </div>

          <div v-for="q in chatQualities" :key="q.sessionId" class="quality-card">
            <div class="quality-top">
              <span class="quality-score" :class="scoreClass(q.score)">
                {{ q.score }}<small>分</small>
              </span>
              <div class="quality-head">
                <b>{{ q.title }}</b>
                <span class="quality-sub">
                  会话 {{ (q.sessionId || '').slice(0, 8) }} · {{ q.messageCount }} 条消息 · {{ fmtTime(q.createdAt) }}
                </span>
              </div>
              <div class="quality-tags">
                <span v-for="t in q.tags" :key="t">{{ t }}</span>
              </div>
            </div>

            <div class="quality-dims">
              <div v-for="d in qualityDims(q)" :key="d.label" class="qd">
                <span class="qd-label">{{ d.label }}</span>
                <div class="qd-bar">
                  <i :style="{ width: d.value + '%', background: dimColor(d.value) }"></i>
                </div>
                <span class="qd-num">{{ d.value }}</span>
              </div>
            </div>

            <div class="quality-summary"><b>总结：</b>{{ q.summary }}</div>
            <div v-if="q.suggestion" class="quality-suggest"><b>建议：</b>{{ q.suggestion }}</div>
          </div>

          <div v-if="!chatQualities.length" class="empty">
            还没有质检数据。先在用户端和 AI 客服聊几句，再点上方按钮。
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
.exit { background: none; border: 1px solid rgba(255,255,255,.15); color: #c9d2e3; border-radius: 8px; padding: 9px 12px; font-size: 13px; cursor: pointer; width: 100%; }
.exit:hover { background: rgba(255,255,255,.08); color: #fff; }
.exit.top { width: auto; margin: 14px 14px 4px; text-align: left; }

.main { flex: 1; padding: 26px 32px; }
h1 { font-size: 20px; margin: 0 0 18px; }
h2 { font-size: 15px; margin: 26px 0 12px; }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 14px; }
.card { background: #fff; border-radius: 12px; padding: 18px; border: 1px solid #eef0f3; }
.k { font-size: 12px; color: #8a8f99; margin-bottom: 8px; }
.v { font-size: 22px; font-weight: 700; }
.v.warn { color: #ff9f1c; }
.panel { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px 18px; font-size: 14px; color: #444; }
.kpi-row { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 14px; margin-bottom: 18px; }
.kpi { display: flex; align-items: center; gap: 12px; background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px 18px; }
.kpi-ic, .ic2 { font-size: 22px; }
.kpi .k { font-size: 12px; color: #8a8f99; }
.kpi .v { font-size: 22px; font-weight: 700; margin-top: 2px; }
.kpi.warn .v { color: #ff9f1c; }
.kpi.danger .v { color: #d9483b; }
.dash-grid { display: grid; grid-template-columns: 1.4fr 1fr; gap: 14px; }
.panel.span2 { grid-column: 1 / -1; }
.panel-head { display: flex; justify-content: space-between; align-items: center; font-size: 14px; font-weight: 600; margin-bottom: 12px; }
.panel-sub { font-size: 12px; color: #8a8f99; font-weight: 400; }
.chart { display: flex; align-items: flex-end; gap: 14px; padding: 8px 4px 0; }
.bar-col { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 6px; }
.bar { width: 100%; max-width: 48px; background: linear-gradient(180deg, #7d97ff, #4c6ef5); border-radius: 6px 6px 0 0; transition: height .3s; }
.bar-val { font-size: 11px; color: #4c6ef5; height: 14px; }
.bar-label { font-size: 11px; color: #8a8f99; }
.dist-row { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; font-size: 12px; }
.dist-label { width: 52px; color: #666; flex-shrink: 0; }
.dist-bar { flex: 1; height: 8px; background: #f0f2f6; border-radius: 999px; overflow: hidden; }
.dist-bar i { display: block; height: 100%; background: #4c6ef5; border-radius: 999px; }
.dist-num { width: 26px; text-align: right; color: #8a8f99; }
.rank-item { display: flex; align-items: center; gap: 10px; padding: 8px 0; border-bottom: 1px solid #f7f8fa; font-size: 13px; }
.rank-item:last-child { border-bottom: none; }
.rank-no { width: 20px; height: 20px; border-radius: 6px; background: #f2f3f5; color: #8a8f99; font-size: 11px; display: flex; align-items: center; justify-content: center; }
.rank-no.r1 { background: #4c6ef5; color: #fff; }
.rank-no.r2 { background: #8fa6ff; color: #fff; }
.rank-no.r3 { background: #c9d6ff; color: #4c6ef5; }
.rank-name { flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.rank-amt { color: #4c6ef5; font-weight: 600; }
.table.flat { border: none; border-radius: 0; }
.table.flat .tr { grid-template-columns: 1.4fr 1.2fr 1fr 1.4fr; }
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

.audit-tabs { display: flex; align-items: center; gap: 10px; margin-bottom: 16px; }
.audit-tabs button { border: 1px solid #e3e6eb; background: #fff; border-radius: 999px; padding: 8px 18px; font-size: 13px; color: #555; cursor: pointer; }
.audit-tabs button.on { background: #4c6ef5; border-color: #4c6ef5; color: #fff; font-weight: 600; }
.audit-count { font-size: 12px; color: #8a8f99; margin-left: 6px; }
.astatus { font-size: 11px; font-weight: 500; border-radius: 6px; padding: 2px 8px; margin-left: 8px; }
.astatus.pending { background: #fff4e5; color: #ff9f1c; }
.astatus.approved { background: #e9f8f0; color: #22b573; }
.astatus.rejected { background: #fff0ef; color: #d9483b; }
.audit-remark { font-size: 12px; color: #8a8f99; margin-top: 6px; }
.audit-card { display: flex; gap: 16px; background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 14px; margin-bottom: 12px; }
.audit-card img { width: 92px; height: 92px; border-radius: 10px; object-fit: cover; flex-shrink: 0; }
.audit-info { flex: 1; min-width: 0; }
.audit-name { font-size: 15px; font-weight: 600; }
.audit-meta { font-size: 12px; color: #8a8f99; margin: 6px 0; }
.audit-desc { font-size: 12px; color: #666; line-height: 1.7; }
.audit-ops { display: flex; flex-direction: column; gap: 8px; justify-content: center; }
.ai-audit-btn {
  background: #f0f4ff;
  border: 1px solid #c9d6ff;
  color: #4c6ef5;
  border-radius: 8px;
  padding: 6px 12px;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}
.ai-audit-btn:hover { background: #e6edff; }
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
.denied { max-width: 460px; margin: 100px auto; text-align: center; background: #fff; border: 1px solid #eef0f3; border-radius: 16px; padding: 40px 32px; }
.denied-icon { font-size: 40px; margin-bottom: 14px; }
.denied-text { font-size: 14px; color: #555; line-height: 1.9; margin-bottom: 22px; }
.err { color: #d9483b; font-size: 13px; margin-top: 12px; }
.toast { position: fixed; left: 50%; bottom: 40px; transform: translateX(-50%); background: rgba(26,34,51,.92); color: #fff; padding: 10px 20px; border-radius: 999px; font-size: 13px; z-index: 3000; }
/* ---------- 差评预警 ---------- */
.h1-sub { font-size: 12px; color: #8a8f99; font-weight: 400; margin-left: 8px; }
.risk-toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; font-size: 12px; color: #8a8f99; }
.risk-card { background: #fff; border: 1px solid #eef0f3; border-left: 4px solid #ff9f1c; border-radius: 12px; padding: 14px 16px; margin-bottom: 12px; }
.risk-card.high { border-left-color: #d9483b; }
.risk-top { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; font-size: 13px; }
.risk-pill { font-size: 11px; color: #fff; background: #ff9f1c; border-radius: 999px; padding: 2px 9px; }
.risk-pill.high { background: #d9483b; }
.risk-shop { color: #8a8f99; font-size: 12px; }
.risk-score { margin-left: auto; color: #ffb800; letter-spacing: 1px; font-size: 12px; }
.risk-content { font-size: 13px; color: #444; line-height: 1.7; }
.risk-tags { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 8px; }
.risk-tags span { font-size: 11px; color: #8a8f99; background: #f4f5f7; border-radius: 999px; padding: 2px 8px; }
.risk-ai { margin-top: 8px; font-size: 12px; color: #555; background: #f7f9ff; border-radius: 8px; padding: 8px 10px; }
.risk-reply { margin-top: 6px; font-size: 12px; color: #2f80ed; background: #eef5ff; border-radius: 8px; padding: 8px 10px; }

/* ---------- AI 客服质检 ---------- */
.quality-card { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 14px 16px; margin-bottom: 12px; }
.quality-top { display: flex; align-items: center; gap: 12px; }
.quality-score {
  width: 56px;
  height: 56px;
  flex-shrink: 0;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  font-weight: 700;
  color: #fff;
  background: #ff9f1c;
}
.quality-score small { font-size: 10px; margin-left: 1px; }
.quality-score.good { background: #22b573; }
.quality-score.mid { background: #ff9f1c; }
.quality-score.bad { background: #d9483b; }
.quality-head { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; }
.quality-head b { font-size: 14px; color: #333; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.quality-sub { font-size: 11px; color: #8a8f99; }
.quality-tags { display: flex; gap: 6px; flex-wrap: wrap; justify-content: flex-end; }
.quality-tags span { font-size: 11px; background: #f4f5f7; color: #8a8f99; border-radius: 999px; padding: 2px 8px; }
.quality-dims { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin: 12px 0 8px; }
.qd { display: flex; align-items: center; gap: 6px; font-size: 11px; color: #8a8f99; }
.qd-label { width: 48px; flex-shrink: 0; }
.qd-bar { flex: 1; height: 6px; background: #f0f1f3; border-radius: 999px; overflow: hidden; }
.qd-bar i { display: block; height: 100%; border-radius: 999px; }
.qd-num { width: 22px; text-align: right; color: #555; }
.quality-summary, .quality-suggest { font-size: 12px; color: #555; margin-top: 6px; background: #fafbfc; border-radius: 8px; padding: 7px 10px; }
.quality-suggest { color: #2f80ed; background: #eef5ff; }
.fade-enter-active, .fade-leave-active { transition: opacity .2s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
