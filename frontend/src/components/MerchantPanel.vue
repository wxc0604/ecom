<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'

const emit = defineEmits(['close'])

const active = ref('dashboard')
const loading = ref(true)
const shop = ref(null)
const stats = ref(null)
const products = ref([])
const orders = ref([])
const refunds = ref([])
const lowStock = ref([])
const trend = ref([])
const topProducts = ref([])
const followers = ref([])
const trendDays = ref(7)
const trendLoading = ref(false)
const trendTotal = computed(() =>
  trend.value.reduce((s, t) => s + Number(t.amount || 0), 0).toFixed(2)
)
const reviews = ref([])
const shopCoupons = ref([])
const couponForm = ref({ name: '', type: 'AMOUNT', threshold: 100, amount: 20, discount: 0.9, total: 100 })
const replyDraft = ref({}) // reviewId -> text
const error = ref('')
const toast = ref('')
const analyzingReviews = ref(false)

// 秒杀
const seckillActivities = ref([])
const seckillSkus = ref([])
const seckillForm = ref({
  productId: '', skuId: '', title: '', seckillPrice: '', totalStock: 10, startAt: '', endAt: '',
})

const menu = [
  { key: 'dashboard', label: '工作台', icon: '📊' },
  { key: 'products', label: '商品管理', icon: '📦' },
  { key: 'orders', label: '订单管理', icon: '🧾' },
  { key: 'refunds', label: '售后管理', icon: '↩️' },
  { key: 'reviews', label: '评价管理', icon: '⭐' },
  { key: 'coupons', label: '优惠券', icon: '🎫' },
  { key: 'seckill', label: '秒杀活动', icon: '⚡' },
  { key: 'settings', label: '店铺设置', icon: '⚙️' },
]

// 开店
const shopForm = ref({ name: '', description: '' })
// 设置
const settings = ref({ name: '', description: '' })

// 商品
const productKeyword = ref('')
const showCreate = ref(false)
const createForm = ref({
  name: '', category: '数码', brand: '', price: '', sellingPoints: '',
  description: '', coverUrl: '', spec: '默认规格', stock: 0,
})
const editing = ref(null)
const aiBusy = ref({ desc: false, img: false, all: false })
const aiStatus = ref('')

/** 一键生成：名称 + 品牌 + 数量 → 类目/价格/规格/卖点/详情/图片 */
async function aiGenerateAll() {
  const f = createForm.value
  if (!f.name.trim()) {
    error.value = '请先填写商品名称'
    return
  }
  aiBusy.value.all = true
  error.value = ''
  try {
    aiStatus.value = 'AI 正在撰写商品信息…'
    const res = await apiFetch('/api/merchant/ai/product-draft', {
      method: 'POST',
      body: JSON.stringify({
        name: f.name,
        brand: f.brand,
        stock: Number(f.stock) || 0,
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '生成失败')

    createForm.value.category = body.category || '其他'
    createForm.value.price = body.price
    createForm.value.spec = body.spec || '标准款'
    createForm.value.sellingPoints = body.sellingPoints || ''
    createForm.value.description = body.description || ''

    aiStatus.value = 'AI 正在生成商品图…约 20 秒'
    await aiImage()

    flash('AI 已生成完整商品信息')
  } catch (e) {
    error.value = e.message
  } finally {
    aiBusy.value.all = false
    aiStatus.value = ''
  }
}

// 订单筛选
const orderFilter = ref('')

const filteredProducts = computed(() => {
  const k = productKeyword.value.trim()
  if (!k) return products.value
  return products.value.filter(
    (p) => p.name.includes(k) || (p.category || '').includes(k) || (p.brand || '').includes(k)
  )
})

const filteredOrders = computed(() =>
  orderFilter.value ? orders.value.filter((o) => o.status === orderFilter.value) : orders.value
)

const pendingRefunds = computed(() => refunds.value.filter((r) => r.status === 'PENDING'))

onMounted(() => {
  initSeckillForm()
  loadShop()
})

function flash(msg) {
  toast.value = msg
  setTimeout(() => (toast.value = ''), 2000)
}

async function loadShop() {
  loading.value = true
  try {
    const res = await apiFetch('/api/merchant/shop')
    if (res.status === 204) {
      shop.value = null
    } else if (res.ok) {
      shop.value = await res.json()
      settings.value = { name: shop.value.name, description: shop.value.description || '' }
      await loadAll()
    }
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  const [s, p, o, r, rv, cp, ls, tr, sk] = await Promise.all([
    apiFetch('/api/merchant/stats').then((x) => (x.ok ? x.json() : null)),
    apiFetch('/api/merchant/products').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/orders').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/refunds').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/reviews').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/coupons').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/low-stock?threshold=10').then((x) => (x.ok ? x.json() : [])),
    apiFetch(`/api/merchant/sales-trend?days=${trendDays.value}`).then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/seckill').then((x) => (x.ok ? x.json() : [])),
  ])
  const tops = await apiFetch('/api/merchant/top-products?limit=5')
    .then((x) => (x.ok ? x.json() : []))
  topProducts.value = tops

  followers.value = await apiFetch('/api/merchant/followers')
    .then((x) => (x.ok ? x.json() : []))
  stats.value = s
  products.value = p
  orders.value = o
  refunds.value = r
  reviews.value = rv
  shopCoupons.value = cp
  lowStock.value = ls
  trend.value = tr
  seckillActivities.value = sk
}

// ---------- 秒杀 ----------

function toLocalInput(d) {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`
}

function initSeckillForm() {
  const f = seckillForm.value
  if (!f.startAt) f.startAt = toLocalInput(new Date(Date.now() + 5 * 60000))
  if (!f.endAt) f.endAt = toLocalInput(new Date(Date.now() + 2 * 3600000))
}

const seckillStateText = (s) =>
  ({ UPCOMING: '即将开始', ACTIVE: '抢购中', SOLD_OUT: '已抢光', ENDED: '已结束', OFFLINE: '已下线' }[s] || s)

const fmtTime = (v) => (v || '').replace('T', ' ').slice(0, 16)

async function onSeckillProductChange() {
  const f = seckillForm.value
  f.skuId = ''
  seckillSkus.value = []
  const p = products.value.find((x) => String(x.id) === String(f.productId))
  if (p && !f.title) f.title = p.name + ' 秒杀'
  if (!f.productId) return
  try {
    const res = await apiFetch(`/api/merchant/products/${f.productId}/skus`)
    if (!res.ok) throw new Error('规格加载失败')
    seckillSkus.value = await res.json()
    const first = seckillSkus.value.find((s) => s.stock > 0) || seckillSkus.value[0]
    if (first) {
      f.skuId = first.id
      f.seckillPrice = (Number(first.price) * 0.7).toFixed(2)
      f.totalStock = Math.min(10, first.stock)
    }
  } catch (e) {
    error.value = e.message
  }
}

function onSeckillSkuChange() {
  const s = seckillSkus.value.find((x) => String(x.id) === String(seckillForm.value.skuId))
  if (!s) return
  seckillForm.value.seckillPrice = (Number(s.price) * 0.7).toFixed(2)
  seckillForm.value.totalStock = Math.min(seckillForm.value.totalStock || 10, s.stock)
}

async function createSeckill() {
  const f = seckillForm.value
  error.value = ''
  if (!f.productId || !f.skuId) {
    error.value = '请选择商品和规格'
    return
  }
  if (!f.title.trim()) {
    error.value = '请填写活动标题'
    return
  }
  if (!(Number(f.seckillPrice) > 0) || !(Number(f.totalStock) > 0)) {
    error.value = '秒杀价和活动库存必须大于 0'
    return
  }
  if (!f.startAt || !f.endAt || f.startAt >= f.endAt) {
    error.value = '结束时间必须晚于开始时间'
    return
  }
  const iso = (v) => (v.length === 16 ? v + ':00' : v)
  try {
    const res = await apiFetch('/api/merchant/seckill', {
      method: 'POST',
      body: JSON.stringify({
        productId: Number(f.productId),
        skuId: Number(f.skuId),
        title: f.title.trim(),
        seckillPrice: Number(f.seckillPrice),
        totalStock: Number(f.totalStock),
        startAt: iso(f.startAt),
        endAt: iso(f.endAt),
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '创建失败')
    flash('秒杀活动已创建，库存已预热到 Redis')
    seckillForm.value = { productId: '', skuId: '', title: '', seckillPrice: '', totalStock: 10, startAt: '', endAt: '' }
    seckillSkus.value = []
    initSeckillForm()
    await loadAll()
  } catch (e) {
    error.value = e.message
  }
}

async function createCoupon() {
  const f = couponForm.value
  if (!f.name.trim()) {
    error.value = '请填写券名称'
    return
  }
  try {
    const res = await apiFetch('/api/merchant/coupons', {
      method: 'POST',
      body: JSON.stringify({
        name: f.name,
        type: f.type,
        threshold: Number(f.threshold) || 0,
        amount: f.type === 'AMOUNT' ? Number(f.amount) : null,
        discount: f.type === 'DISCOUNT' ? Number(f.discount) : null,
        total: Number(f.total) || 100,
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '创建失败')
    couponForm.value.name = ''
    await loadAll()
    flash('优惠券已创建')
  } catch (e) {
    error.value = e.message
  }
}

async function replyReview(r) {
  const text = (replyDraft.value[r.id] || '').trim()
  if (!text) {
    error.value = '请输入回复内容'
    return
  }
  try {
    const res = await apiFetch(
      `/api/merchant/reviews/${r.id}/reply?reply=${encodeURIComponent(text)}`,
      { method: 'POST' }
    )
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '回复失败')
    r.merchantReply = text
    replyDraft.value[r.id] = ''
    flash('已回复')
  } catch (e) {
    error.value = e.message
  }
}

const riskText = (lvl) => ({ HIGH: '高风险', MEDIUM: '中风险', LOW: '低风险' }[lvl] || lvl)

async function analyzeReviews() {
  analyzingReviews.value = true
  error.value = ''
  try {
    const res = await apiFetch('/api/merchant/reviews/analyze-pending?limit=5', { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || 'AI 分析失败')
    await loadAll()
    flash(`AI 分析完成：成功 ${body['分析成功'] ?? 0}，失败 ${body['分析失败'] ?? 0}`)
  } catch (e) {
    error.value = e.message
  } finally {
    analyzingReviews.value = false
  }
}

async function openShop() {
  if (!shopForm.value.name.trim()) {
    error.value = '请填写店铺名称'
    return
  }
  try {
    const res = await apiFetch('/api/merchant/shop', {
      method: 'POST',
      body: JSON.stringify(shopForm.value),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '开店失败')
    shop.value = body
    settings.value = { name: body.name, description: body.description || '' }
    await loadAll()
    flash('店铺开通成功')
  } catch (e) {
    error.value = e.message
  }
}

async function saveSettings() {
  try {
    const res = await apiFetch('/api/merchant/shop', {
      method: 'PUT',
      body: JSON.stringify(settings.value),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '保存失败')
    shop.value = body
    flash('店铺信息已保存')
  } catch (e) {
    error.value = e.message
  }
}

async function createProduct() {
  const f = createForm.value
  if (!f.name.trim() || !Number(f.price)) {
    error.value = '请填写商品名称和售价'
    return
  }
  try {
    const res = await apiFetch('/api/merchant/products', {
      method: 'POST',
      body: JSON.stringify({
        name: f.name, category: f.category, brand: f.brand,
        description: f.description, sellingPoints: f.sellingPoints,
        price: Number(f.price), coverUrl: f.coverUrl,
        skus: [{ spec: f.spec || '默认规格', price: Number(f.price), stock: Number(f.stock) || 0 }],
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '发布失败')
    showCreate.value = false
    createForm.value = {
      name: '', category: '数码', brand: '', price: '', sellingPoints: '',
      description: '', coverUrl: '', spec: '默认规格', stock: 0,
    }
    await loadAll()
    if (body.auditStatus === 'APPROVED') {
      flash('审核通过，商品已自动上架')
    } else {
      flash(`已提交，等待平台审核：${body.auditRemark || '信息待确认'}`)
    }
  } catch (e) {
    error.value = e.message
  }
}

/** AI 生成商品介绍 */
async function aiDescription() {
  const f = createForm.value
  if (!f.name.trim()) {
    error.value = '请先填写商品名称'
    return
  }
  aiBusy.value.desc = true
  error.value = ''
  try {
    const res = await apiFetch('/api/merchant/ai/description', {
      method: 'POST',
      body: JSON.stringify({
        name: f.name,
        category: f.category,
        brand: f.brand,
        sellingPoints: f.sellingPoints,
        extra: f.description,
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '生成失败')
    createForm.value.description = body.description
    flash('AI 已生成商品介绍')
  } catch (e) {
    error.value = e.message
  } finally {
    aiBusy.value.desc = false
  }
}

/** AI 生成商品主图 */
async function aiImage() {
  const f = createForm.value
  if (!f.name.trim()) {
    error.value = '请先填写商品名称'
    return
  }
  aiBusy.value.img = true
  error.value = ''
  try {
    const res = await apiFetch('/api/merchant/ai/image', {
      method: 'POST',
      body: JSON.stringify({
        name: f.name,
        category: f.category,
        sellingPoints: f.sellingPoints,
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '生成失败')
    createForm.value.coverUrl = body.coverUrl
    flash('AI 已生成商品图')
  } catch (e) {
    error.value = e.message
  } finally {
    aiBusy.value.img = false
  }
}

async function toggleShelf(p) {
  try {
    const on = p.status !== 1
    const res = await apiFetch(`/api/merchant/products/${p.id}/shelf?on=${on}`, { method: 'POST' })
    if (!res.ok) throw new Error('操作失败')
    p.status = on ? 1 : 0
    flash(on ? '已上架' : '已下架')
  } catch (e) {
    error.value = e.message
  }
}

async function openSkus(p) {
  try {
    const res = await apiFetch(`/api/merchant/products/${p.id}/skus`)
    editing.value = { product: p, skus: await res.json() }
  } catch (e) {
    error.value = e.message
  }
}

async function saveStock(sku) {
  try {
    const res = await apiFetch(`/api/merchant/skus/${sku.id}/stock?stock=${sku.stock}`, { method: 'PUT' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '保存失败')
    flash('库存已更新')
  } catch (e) {
    error.value = e.message
  }
}

async function saveSkuCover(sku) {
  sku.savingCover = true
  try {
    const res = await apiFetch(`/api/merchant/skus/${sku.id}/cover`, {
      method: 'PUT',
      body: JSON.stringify({ coverUrl: sku.coverUrl || null }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '规格图片保存失败')
    flash('规格图片已更新')
  } catch (e) {
    flash(e.message)
  } finally {
    sku.savingCover = false
  }
}

async function ship(order) {
  try {
    const res = await apiFetch(`/api/merchant/orders/${order.orderNo}/ship`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '发货失败')
    await loadAll()
    flash('已发货')
  } catch (e) {
    error.value = e.message
  }
}

async function handleRefund(r, approve) {
  try {
    const url = `/api/merchant/refunds/${r.id}/${approve ? 'approve' : 'reject'}`
    const res = await apiFetch(url, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')
    await loadAll()
    flash(approve ? '已同意退款' : '已驳回')
  } catch (e) {
    error.value = e.message
  }
}

/** 切换趋势时间范围 */
async function changeTrendDays(d) {
  if (trendDays.value === d) return
  trendDays.value = d
  trendLoading.value = true
  try {
    const res = await apiFetch(`/api/merchant/sales-trend?days=${d}`)
    trend.value = res.ok ? await res.json() : []
  } catch (e) {
    error.value = e.message
  } finally {
    trendLoading.value = false
  }
}

/** 日期标签间隔：7 天全显示，30 天每 3 个，90 天每 7 个 */
function labelStep(len) {
  if (len <= 14) return 1
  if (len <= 31) return 3
  return 7
}

/** 趋势图柱子高度（按最大值归一化） */
function barHeight(amount) {
  const max = Math.max(...trend.value.map((t) => Number(t.amount)), 1)
  return Math.max(4, Math.round((Number(amount) / max) * 120))
}

function statusText(s) {
  return {
    PENDING: '待支付', PAID: '待发货', SHIPPED: '已发货',
    DELIVERED: '已完成', REFUNDING: '退款中', CLOSED: '已关闭',
  }[s] || s
}

function refundStatusText(s) {
  return { PENDING: '待处理', APPROVED: '已同意', REJECTED: '已驳回' }[s] || s
}
</script>

<template>
  <div class="admin">
    <!-- 侧边栏 -->
    <aside class="side">
      <div class="brand">
        <div class="brand-name">{{ shop?.name || '商家中心' }}</div>
        <div class="brand-sub">Merchant Console</div>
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
          <em v-if="m.key === 'orders' && stats?.待发货">{{ stats['待发货'] }}</em>
          <em v-if="m.key === 'refunds' && stats?.['待处理退款']">{{ stats['待处理退款'] }}</em>
        </button>
      </nav>

      <div class="side-foot">
        <div class="who">当前账号：{{ authStore.user?.nickname }}</div>
      </div>
    </aside>

    <!-- 主区域 -->
    <main class="main">
      <div v-if="loading" class="empty">加载中…</div>

      <!-- 未开店 -->
      <div v-else-if="!shop" class="apply">
        <h2>开通你的店铺</h2>
        <p>开店后可发布商品、管理订单、处理售后、查看经营数据</p>
        <input v-model.trim="shopForm.name" placeholder="店铺名称，如：星选优选旗舰店" />
        <input v-model.trim="shopForm.description" placeholder="店铺简介（可选）" />
        <button class="primary" @click="openShop">立即开店</button>
        <div v-if="error" class="err">{{ error }}</div>
      </div>

      <template v-else>
        <!-- 工作台 -->
        <section v-if="active === 'dashboard'">
          <h1>工作台</h1>

          <div class="kpi-row">
            <div class="kpi">
              <span class="kpi-ic">💰</span>
              <div><div class="k">累计销售额</div><div class="v">¥{{ stats?.销售额 ?? 0 }}</div></div>
            </div>
            <div class="kpi">
              <span class="kpi-ic">🧾</span>
              <div><div class="k">订单总数</div><div class="v">{{ stats?.订单总数 ?? 0 }}</div></div>
            </div>
            <div class="kpi warn">
              <span class="kpi-ic">🚚</span>
              <div><div class="k">待发货</div><div class="v">{{ stats?.待发货 ?? 0 }}</div></div>
            </div>
            <div class="kpi warn">
              <span class="kpi-ic">↩️</span>
              <div><div class="k">待处理退款</div><div class="v">{{ stats?.['待处理退款'] ?? 0 }}</div></div>
            </div>
            <div class="kpi">
              <span class="kpi-ic">🏷️</span>
              <div><div class="k">在售商品</div><div class="v">{{ stats?.在售商品 ?? 0 }}</div></div>
            </div>
            <div class="kpi">
              <span class="kpi-ic">⭐</span>
              <div><div class="k">店铺粉丝</div><div class="v">{{ stats?.粉丝数 ?? 0 }}</div></div>
            </div>
          </div>

          <div class="dash-grid">
            <div class="panel span2">
              <div class="panel-head">
                <div class="ph-left">
                  <span>销售趋势</span>
                  <div class="seg">
                    <button
                      v-for="d in [7, 30, 90]"
                      :key="d"
                      :class="{ on: trendDays === d }"
                      @click="changeTrendDays(d)"
                    >
                      {{ d === 7 ? '近 7 天' : d === 30 ? '近 1 个月' : '近 3 个月' }}
                    </button>
                  </div>
                </div>
                <span class="panel-sub">
                  合计 ¥{{ trendTotal }}<template v-if="trendLoading"> · 加载中…</template>
                </span>
              </div>
              <div class="chart" :class="{ dense: trend.length > 14 }">
                <div
                  v-for="(t, i) in trend"
                  :key="t.date"
                  class="bar-col"
                  :style="{ flex: trend.length > 14 ? '0 0 26px' : '1 1 0' }"
                  :title="`${t.date}　¥${t.amount}　${t.orders} 单`"
                >
                  <div class="bar-val">{{ Number(t.amount) > 0 ? '¥' + t.amount : '' }}</div>
                  <div class="bar" :style="{ height: barHeight(t.amount) + 'px' }"></div>
                  <div class="bar-label">
                    {{ i % labelStep(trend.length) === 0 ? t.date : '' }}
                  </div>
                </div>
              </div>
            </div>

            <div class="panel">
              <div class="panel-head"><span>热销商品 Top 5</span></div>
              <div v-for="(p, i) in topProducts" :key="p.name" class="rank-item">
                <span class="rank-no" :class="'r' + (i + 1)">{{ i + 1 }}</span>
                <span class="rank-name">{{ p.name }}</span>
                <span class="rank-qty">×{{ p.qty }}</span>
                <span class="rank-amt">¥{{ p.amount }}</span>
              </div>
              <div v-if="!topProducts.length" class="empty small">暂无成交记录</div>
            </div>

            <div class="panel">
              <div class="panel-head"><span>待办</span></div>
              <div class="todo-list">
                <div class="todo-row" v-if="stats?.待发货" @click="active = 'orders'">
                  <span>🚚 <b>{{ stats['待发货'] }}</b> 笔订单待发货</span>
                  <span class="go">去处理 →</span>
                </div>
                <div class="todo-row" v-if="stats?.['待处理退款']" @click="active = 'refunds'">
                  <span>↩️ <b>{{ stats['待处理退款'] }}</b> 笔退款待审核</span>
                  <span class="go">去处理 →</span>
                </div>
                <div class="todo-row" v-if="stats?.['待审核商品']" @click="active = 'products'">
                  <span>📦 <b>{{ stats['待审核商品'] }}</b> 件商品待审核</span>
                  <span class="go">去处理 →</span>
                </div>
                <div class="todo-empty" v-if="!stats?.待发货 && !stats?.['待处理退款'] && !stats?.['待审核商品']">
                  🎉 暂无待办，店铺运营正常
                </div>
              </div>
            </div>

            <div class="panel span2">
              <div class="panel-head">
                <span>库存预警</span>
                <span class="panel-sub">{{ lowStock.length }} 项低于 10 件</span>
              </div>
              <div v-if="lowStock.length" class="warn-list plain">
                <div v-for="s in lowStock" :key="s.skuId" class="warn-item">
                  <span class="wname">{{ s.productName }} <small>{{ s.spec }}</small></span>
                  <span class="wstock" :class="{ zero: s.stock === 0 }">
                    {{ s.stock === 0 ? '已售罄' : '仅剩 ' + s.stock + ' 件' }}
                  </span>
                </div>
              </div>
              <div v-else class="empty small">库存充足，暂无预警</div>
            </div>
          </div>

          <div class="panel full">
            <div class="panel-head">
              <span>最近订单</span>
              <button class="link" @click="active = 'orders'">查看全部 →</button>
            </div>
            <div class="table flat">
              <div class="tr th"><span>订单号</span><span>状态</span><span>金额</span><span>买家</span></div>
              <div v-for="o in orders.slice(0, 5)" :key="o.orderNo" class="tr">
                <span class="mono">{{ o.orderNo }}</span>
                <span>{{ statusText(o.status) }}</span>
                <span>¥{{ o.totalAmount }}</span>
                <span>{{ o.receiver }}</span>
              </div>
              <div v-if="!orders.length" class="empty small">暂无订单</div>
            </div>
          </div>
        </section>

        <!-- 商品管理 -->
        <section v-else-if="active === 'products'">
          <h1>商品管理</h1>
          <div class="toolbar">
            <input v-model="productKeyword" class="search" placeholder="搜索商品名称/类目/品牌" />
            <button class="primary" @click="showCreate = !showCreate">
              {{ showCreate ? '收起' : '+ 发布商品' }}
            </button>
          </div>

          <div v-if="showCreate" class="form">
            <div class="ai-hint">只需填写商品名称、品牌和数量，其余信息由 AI 自动生成</div>

            <div class="row3">
              <input v-model.trim="createForm.name" placeholder="商品名称，如 轻羽蓝牙耳机 Pro" />
              <input v-model.trim="createForm.brand" placeholder="品牌，如 声悦" />
              <input v-model.number="createForm.stock" type="number" placeholder="数量" />
            </div>

            <button
              class="ai-generate"
              :disabled="aiBusy.all || !createForm.name.trim()"
              @click="aiGenerateAll"
            >
              {{ aiBusy.all ? aiStatus : '✨ 一键生成商品信息（含图片，约 30 秒）' }}
            </button>
            <div class="ai-note">
              若出图失败（如账户余额不足），可跳过后手动填写图片地址；图片会按类目自动兜底，不会所有商品都用同一张。
            </div>

            <!-- 生成结果 -->
            <template v-if="createForm.description">
              <div class="gen-title">AI 生成结果（可修改后发布）</div>

              <div class="row3">
                <select v-model="createForm.category">
                  <option>数码</option><option>家居</option><option>厨房</option>
                  <option>鞋靴</option><option>箱包</option><option>服饰</option>
                  <option>食品</option><option>美妆</option><option>其他</option>
                </select>
                <input v-model.trim="createForm.price" placeholder="售价（元）" />
                <input v-model.trim="createForm.spec" placeholder="规格，如 标准款" />
              </div>

              <input v-model.trim="createForm.sellingPoints" placeholder="卖点" />

              <textarea v-model.trim="createForm.description" rows="8"></textarea>

              <div class="img-row">
                <img v-if="createForm.coverUrl" :src="createForm.coverUrl" class="preview big" />
                <div class="img-actions">
                  <input v-model.trim="createForm.coverUrl" placeholder="商品图地址" />
                  <button class="ai-btn" :disabled="aiBusy.img" @click="aiImage">
                    {{ aiBusy.img ? '重新出图中…' : '🎨 重新生成图片' }}
                  </button>
                </div>
              </div>

              <button class="primary" :disabled="aiBusy.all" @click="createProduct">发布商品</button>
            </template>
          </div>

          <div class="table">
            <div class="tr th"><span>商品</span><span>类目</span><span>价格</span><span>状态</span><span>操作</span></div>
            <div v-for="p in filteredProducts" :key="p.id" class="tr">
              <span class="with-img">
                <img :src="p.coverUrl" /><span class="nm">{{ p.name }}</span>
              </span>
              <span>{{ p.category }}</span>
              <span>¥{{ p.price }}</span>
              <span>
                <template v-if="p.auditStatus === 'PENDING'">
                  <i class="dot pending"></i>待审核
                </template>
                <template v-else-if="p.auditStatus === 'REJECTED'">
                  <i class="dot off"></i>已驳回
                </template>
                <template v-else>
                  <i class="dot" :class="p.status === 1 ? 'on' : 'off'"></i>
                  {{ p.status === 1 ? '在售' : '已下架' }}
                </template>
              </span>
              <span class="ops">
                <button class="ghost" @click="openSkus(p)">规格/库存</button>
                <button class="ghost" @click="toggleShelf(p)">{{ p.status === 1 ? '下架' : '上架' }}</button>
              </span>
            </div>
            <div v-if="!filteredProducts.length" class="empty">没有匹配的商品</div>
          </div>
        </section>

        <!-- 订单管理 -->
        <section v-else-if="active === 'orders'">
          <h1>订单管理</h1>
          <div class="filters">
            <button :class="{ on: !orderFilter }" @click="orderFilter = ''">全部</button>
            <button :class="{ on: orderFilter === 'PAID' }" @click="orderFilter = 'PAID'">待发货</button>
            <button :class="{ on: orderFilter === 'SHIPPED' }" @click="orderFilter = 'SHIPPED'">已发货</button>
            <button :class="{ on: orderFilter === 'DELIVERED' }" @click="orderFilter = 'DELIVERED'">已完成</button>
            <button :class="{ on: orderFilter === 'PENDING' }" @click="orderFilter = 'PENDING'">待支付</button>
          </div>

          <div v-for="o in filteredOrders" :key="o.orderNo" class="order">
            <div class="order-top">
              <span class="mono">{{ o.orderNo }}</span>
              <span class="pill" :class="o.status.toLowerCase()">{{ statusText(o.status) }}</span>
            </div>
            <div class="items">
              <div v-for="(it, i) in o.items" :key="i" class="item">
                <span>{{ it.productName }} <small>{{ it.spec }}</small> ×{{ it.qty }}</span>
                <span>¥{{ it.price }}</span>
              </div>
            </div>
            <div class="order-bottom">
              <span class="addr">{{ o.receiver }} · {{ o.address }}</span>
              <div class="right">
                <b>¥{{ o.totalAmount }}</b>
                <button v-if="o.status === 'PAID'" class="primary sm" @click="ship(o)">发货</button>
              </div>
            </div>
          </div>
          <div v-if="!filteredOrders.length" class="empty">暂无订单</div>
        </section>

        <!-- 售后管理 -->
        <section v-else-if="active === 'refunds'">
          <h1>售后管理</h1>
          <div class="filters">
            <button :class="{ on: true }" @click="loadAll">刷新</button>
            <span class="hint">待处理 {{ pendingRefunds.length }} 笔</span>
          </div>

          <div v-for="r in refunds" :key="r.id" class="order">
            <div class="order-top">
              <span class="mono">退款单 #{{ r.id }} · 订单 {{ r.orderNo }}</span>
              <span class="pill" :class="r.status.toLowerCase()">{{ refundStatusText(r.status) }}</span>
            </div>
            <div class="refund-body">
              <div>退款金额：<b>¥{{ r.amount }}</b></div>
              <div>申请原因：{{ r.reason }}</div>
              <div>买家：{{ r.receiver }}</div>
            </div>
            <div class="order-bottom" v-if="r.status === 'PENDING'">
              <span></span>
              <div class="right">
                <button class="ghost" @click="handleRefund(r, false)">驳回</button>
                <button class="primary sm" @click="handleRefund(r, true)">同意退款</button>
              </div>
            </div>
          </div>
          <div v-if="!refunds.length" class="empty">暂无退款申请</div>
        </section>

        <!-- 评价管理 -->
        <section v-else-if="active === 'reviews'">
          <h1>评价管理</h1>
          <div class="review-toolbar">
            <span>
              共 {{ reviews.length }} 条评价 · AI 已分析 {{ reviews.filter((r) => r.riskLevel).length }} 条
            </span>
            <button class="primary sm" :disabled="analyzingReviews" @click="analyzeReviews">
              {{ analyzingReviews ? 'AI 分析中…' : 'AI 分析未处理评价' }}
            </button>
          </div>

          <div v-for="r in reviews" :key="r.id" class="order">
            <div class="order-top">
              <span>{{ r.userNickname }} · {{ r.productName }} {{ r.spec }}</span>
              <span class="stars">
                {{ '★'.repeat(r.score) }}{{ '☆'.repeat(5 - r.score) }}
                <em
                  v-if="r.riskLevel && r.riskLevel !== 'LOW'"
                  class="risk-badge"
                  :class="r.riskLevel.toLowerCase()"
                >{{ riskText(r.riskLevel) }}</em>
              </span>
            </div>
            <div class="review-content">{{ r.content || '（未填写评价内容）' }}</div>
            <div v-if="r.images && r.images.length" class="r-imgs">
              <img v-for="(u, i) in r.images" :key="i" :src="u" />
            </div>
            <div v-if="r.riskSummary || (r.riskTags && r.riskTags.length)" class="review-ai">
              <div v-if="r.riskSummary"><b>AI 分析：</b>{{ r.riskSummary }}</div>
              <div v-if="r.riskTags && r.riskTags.length" class="ai-tags">
                <span v-for="t in r.riskTags" :key="t">{{ t }}</span>
              </div>
              <div v-if="r.suggestedReply" class="ai-suggest">
                <b>建议回复：</b>{{ r.suggestedReply }}
              </div>
            </div>
            <div v-if="r.merchantReply" class="reply-done">
              <b>已回复：</b>{{ r.merchantReply }}
            </div>
            <div v-else class="reply-box">
              <input v-model.trim="replyDraft[r.id]" placeholder="回复这条评价…" />
              <button class="primary sm" @click="replyReview(r)">回复</button>
            </div>
          </div>
          <div v-if="!reviews.length" class="empty">还没有评价</div>
        </section>

        <!-- 优惠券 -->
        <section v-else-if="active === 'coupons'">
          <h1>优惠券</h1>
          <div class="form">
            <div class="row2">
              <input v-model.trim="couponForm.name" placeholder="券名称，如 满200减30" />
              <select v-model="couponForm.type">
                <option value="AMOUNT">满减券</option>
                <option value="DISCOUNT">折扣券</option>
              </select>
            </div>
            <div class="row3">
              <input v-model.number="couponForm.threshold" type="number" placeholder="满多少元可用" />
              <input v-if="couponForm.type === 'AMOUNT'" v-model.number="couponForm.amount" type="number" placeholder="减多少元" />
              <input v-else v-model.number="couponForm.discount" type="number" step="0.05" placeholder="折扣率，如 0.9" />
              <input v-model.number="couponForm.total" type="number" placeholder="发行量" />
            </div>
            <button class="primary" @click="createCoupon">创建优惠券</button>
          </div>

          <div class="table">
            <div class="tr th"><span>名称</span><span>类型</span><span>门槛</span><span>优惠</span><span>已领/总量</span></div>
            <div v-for="c in shopCoupons" :key="c.id" class="tr">
              <span>{{ c.name }}</span>
              <span>{{ c.type === 'AMOUNT' ? '满减' : '折扣' }}</span>
              <span>满 {{ c.threshold }}</span>
              <span>{{ c.type === 'AMOUNT' ? '减 ' + c.amount : (Number(c.discount) * 10).toFixed(1) + ' 折' }}</span>
              <span>{{ c.received }} / {{ c.total }}</span>
            </div>
            <div v-if="!shopCoupons.length" class="empty">还没有店铺券</div>
          </div>
        </section>

        <!-- 秒杀活动 -->
        <section v-else-if="active === 'seckill'">
          <h1>秒杀活动</h1>

          <div class="form">
            <div class="row2">
              <select v-model="seckillForm.productId" @change="onSeckillProductChange">
                <option value="">选择商品</option>
                <option v-for="p in products" :key="p.id" :value="p.id">{{ p.name }}</option>
              </select>
              <select v-model="seckillForm.skuId" @change="onSeckillSkuChange">
                <option value="">选择规格</option>
                <option v-for="s in seckillSkus" :key="s.id" :value="s.id">
                  {{ s.spec }} · ¥{{ s.price }} · 库存 {{ s.stock }}
                </option>
              </select>
            </div>
            <input v-model.trim="seckillForm.title" placeholder="活动标题，如：轻羽耳机限时秒杀" />
            <div class="row3">
              <input v-model.number="seckillForm.seckillPrice" type="number" step="0.01" placeholder="秒杀价" />
              <input v-model.number="seckillForm.totalStock" type="number" placeholder="活动库存" />
            </div>
            <div class="row2">
              <label class="time-field">
                开始时间
                <input v-model="seckillForm.startAt" type="datetime-local" />
              </label>
              <label class="time-field">
                结束时间
                <input v-model="seckillForm.endAt" type="datetime-local" />
              </label>
            </div>
            <button class="primary" @click="createSeckill">创建秒杀活动</button>
            <div class="hint">创建后库存立即写入 Redis；抢购时由 Lua 原子扣减，一人一单。</div>
          </div>

          <div class="table">
            <div class="tr th" style="grid-template-columns: 1.6fr 0.9fr 0.9fr 0.9fr 1.7fr;">
              <span>活动</span><span>秒杀价</span><span>已抢/库存</span><span>状态</span><span>时间</span>
            </div>
            <div
              v-for="a in seckillActivities"
              :key="a.id"
              class="tr"
              style="grid-template-columns: 1.6fr 0.9fr 0.9fr 0.9fr 1.7fr;"
            >
              <span class="sk-activity">{{ a.title }}</span>
              <span>¥{{ a.seckillPrice }}<s class="sk-original">¥{{ a.originalPrice }}</s></span>
              <span>{{ a.sold }} / {{ a.totalStock }}</span>
              <span>
                <em class="sk-pill" :class="String(a.state).toLowerCase()">{{ seckillStateText(a.state) }}</em>
              </span>
              <span>{{ fmtTime(a.startAt) }} ~ {{ fmtTime(a.endAt) }}</span>
            </div>
            <div v-if="!seckillActivities.length" class="empty">还没有秒杀活动</div>
          </div>
        </section>

        <!-- 店铺设置 -->
        <section v-else>
          <h1>店铺设置</h1>
          <div class="settings">
            <label>店铺名称</label>
            <input v-model.trim="settings.name" />
            <label>店铺简介</label>
            <textarea v-model.trim="settings.description" rows="3"></textarea>
            <button class="primary" @click="saveSettings">保存</button>
          </div>

          <h2>店铺粉丝（{{ followers.length }}）</h2>
          <div class="table">
            <div class="tr th" style="grid-template-columns: 1.4fr 1.4fr 1.4fr;">
              <span>昵称</span><span>手机号</span><span>关注时间</span>
            </div>
            <div
              v-for="(f, i) in followers"
              :key="i"
              class="tr"
              style="grid-template-columns: 1.4fr 1.4fr 1.4fr;"
            >
              <span>{{ f.nickname }}</span>
              <span>{{ f.phone }}</span>
              <span>{{ (f.createdAt || '').replace('T', ' ').slice(0, 16) }}</span>
            </div>
            <div v-if="!followers.length" class="empty">还没有粉丝，多做点好商品吧～</div>
          </div>

          <h2>经营数据</h2>
          <div class="cards">
            <div class="card"><div class="k">累计销售额</div><div class="v">¥{{ stats?.销售额 ?? 0 }}</div></div>
            <div class="card"><div class="k">商品总数</div><div class="v">{{ stats?.['全部商品'] ?? 0 }}</div></div>
            <div class="card"><div class="k">订单总数</div><div class="v">{{ stats?.订单总数 ?? 0 }}</div></div>
          </div>
        </section>

        <div v-if="error" class="err">{{ error }}</div>
      </template>
    </main>

    <!-- 规格抽屉 -->
    <div v-if="editing" class="mask" @click.self="editing = null">
      <div class="drawer">
        <div class="drawer-head">
          <span>{{ editing.product.name }}</span>
          <button @click="editing = null">✕</button>
        </div>
        <div v-for="s in editing.skus" :key="s.id" class="sku-entry">
          <div class="sku-row">
            <span class="sku-spec">{{ s.spec }}</span>
            <span class="sku-price">¥{{ s.price }}</span>
            <input v-model.number="s.stock" type="number" class="sku-stock" aria-label="库存" />
            <button class="ghost sm" @click="saveStock(s)">保存库存</button>
          </div>
          <label class="sku-cover-label" :for="`sku-cover-${s.id}`">规格图片</label>
          <div class="sku-cover-row">
            <input :id="`sku-cover-${s.id}`" v-model.trim="s.coverUrl" maxlength="500" placeholder="填写图片地址，留空用商品主图" />
            <button class="ghost sm" :disabled="s.savingCover" @click="saveSkuCover(s)">{{ s.savingCover ? '保存中…' : '保存图片' }}</button>
          </div>
        </div>
      </div>
    </div>

    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>
  </div>
</template>

<style scoped>
.admin { display: flex; min-height: 100vh; background: #f4f5f7; }

/* 侧边栏 */
.side { width: 220px; background: #1f2430; color: #c9cedb; display: flex; flex-direction: column; flex-shrink: 0; }
.brand { padding: 22px 20px 18px; border-bottom: 1px solid rgba(255,255,255,.07); }
.brand-name { font-size: 16px; font-weight: 700; color: #fff; }
.brand-sub { font-size: 11px; color: #7b8397; margin-top: 4px; letter-spacing: .5px; }
.side nav { padding: 12px 10px; display: flex; flex-direction: column; gap: 2px; flex: 1; }
.side nav button { display: flex; align-items: center; gap: 10px; background: none; border: none; color: #a8b0c2; text-align: left; padding: 10px 12px; border-radius: 8px; font-size: 14px; cursor: pointer; }
.side nav button:hover { background: rgba(255,255,255,.05); color: #fff; }
.side nav button.active { background: #ff5a3c; color: #fff; }
.side nav em { margin-left: auto; background: rgba(255,255,255,.2); color: #fff; font-style: normal; font-size: 11px; padding: 1px 6px; border-radius: 999px; }
.ic { font-size: 15px; }
.side-foot { padding: 16px 20px; border-top: 1px solid rgba(255,255,255,.07); }
.who { font-size: 12px; color: #7b8397; margin-bottom: 8px; }
.exit { background: none; border: 1px solid rgba(255,255,255,.15); color: #c9cedb; border-radius: 8px; padding: 9px 12px; font-size: 13px; cursor: pointer; width: 100%; }
.exit:hover { background: rgba(255,255,255,.08); color: #fff; }
.exit.top { width: auto; margin: 14px 14px 4px; text-align: left; }

/* 主区域 */
.main { flex: 1; padding: 26px 32px; overflow-x: auto; }
h1 { font-size: 20px; margin: 0 0 18px; color: #1a1a1a; }
h2 { font-size: 15px; margin: 26px 0 12px; color: #333; }

.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 14px; }
.kpi-row { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 14px; margin-bottom: 18px; }
.kpi { display: flex; align-items: center; gap: 12px; background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px 18px; }
.kpi.warn .v { color: #ff9f1c; }
.kpi-ic { font-size: 22px; }
.kpi .k { font-size: 12px; color: #8a8f99; }
.kpi .v { font-size: 22px; font-weight: 700; margin-top: 2px; }
.dash-grid { display: grid; grid-template-columns: 1.6fr 1fr; gap: 14px; margin-bottom: 18px; }
.panel { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px 18px; }
.panel.span2 { grid-column: 1 / -1; }
.panel.full { margin-top: 4px; }
.panel-head { display: flex; justify-content: space-between; align-items: center; font-size: 14px; font-weight: 600; margin-bottom: 12px; }
.ph-left { display: flex; align-items: center; gap: 14px; }
.seg { display: flex; background: #f4f5f7; border-radius: 999px; padding: 3px; }
.seg button { border: none; background: none; padding: 5px 12px; border-radius: 999px; font-size: 12px; color: #666; cursor: pointer; }
.seg button.on { background: #fff; color: #ff5a3c; font-weight: 600; box-shadow: 0 1px 4px rgba(0,0,0,.08); }
.panel-sub { font-size: 12px; color: #8a8f99; font-weight: 400; }
.rank-item { display: flex; align-items: center; gap: 10px; padding: 8px 0; border-bottom: 1px solid #f7f8fa; font-size: 13px; }
.rank-item:last-child { border-bottom: none; }
.rank-no { width: 20px; height: 20px; border-radius: 6px; background: #f2f3f5; color: #8a8f99; font-size: 11px; display: flex; align-items: center; justify-content: center; }
.rank-no.r1 { background: #ff5a3c; color: #fff; }
.rank-no.r2 { background: #ffb39c; color: #fff; }
.rank-no.r3 { background: #ffd9cc; color: #ff5a3c; }
.rank-name { flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.rank-qty { color: #8a8f99; font-size: 12px; }
.rank-amt { color: #ff5a3c; font-weight: 600; }
.todo-list { display: flex; flex-direction: column; gap: 8px; }
.todo-row { display: flex; justify-content: space-between; align-items: center; font-size: 13px; padding: 10px 12px; background: #fafbfc; border-radius: 8px; cursor: pointer; }
.todo-row:hover { background: #f4f6f9; }
.todo-row b { color: #ff5a3c; }
.go { color: #ff5a3c; font-size: 12px; }
.todo-empty { font-size: 13px; color: #8a8f99; padding: 14px 0; text-align: center; }
.empty.small { padding: 18px 0; font-size: 13px; }
.table.flat { border: none; border-radius: 0; }
.warn-list.plain { border: none; border-radius: 0; }
.card { background: #fff; border-radius: 12px; padding: 18px; border: 1px solid #eef0f3; }
.k { font-size: 12px; color: #8a8f99; margin-bottom: 8px; }
.v { font-size: 24px; font-weight: 700; }
.v.warn { color: #ff9f1c; }

.todo { display: flex; flex-direction: column; gap: 8px; }
.todo-item { background: #fff; border: 1px solid #eef0f3; border-radius: 10px; padding: 12px 16px; font-size: 14px; color: #444; display: flex; align-items: center; gap: 8px; }
.todo-item b { color: #ff5a3c; }
.link { background: none; border: none; color: #ff5a3c; font-size: 13px; cursor: pointer; margin-left: auto; }

.toolbar { display: flex; gap: 12px; margin-bottom: 16px; }
.search { flex: 1; max-width: 320px; padding: 9px 14px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; }
.primary { background: #ff5a3c; color: #fff; border: none; border-radius: 10px; padding: 9px 18px; font-size: 14px; cursor: pointer; white-space: nowrap; }
.primary.sm { padding: 6px 14px; font-size: 12px; }
.ghost { background: #fff; border: 1px solid #e3e6eb; color: #555; border-radius: 8px; padding: 5px 10px; font-size: 12px; cursor: pointer; }
.ghost.sm { padding: 4px 10px; }

.table { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; overflow: hidden; }
.tr { display: grid; grid-template-columns: 2.4fr 1fr 1fr 1fr 1.6fr; gap: 10px; padding: 12px 16px; border-bottom: 1px solid #f5f6f8; font-size: 13px; align-items: center; }
.tr:last-child { border-bottom: none; }
.tr.th { background: #fafbfc; color: #8a8f99; font-size: 12px; }
.with-img { display: flex; align-items: center; gap: 10px; min-width: 0; }
.with-img img { width: 40px; height: 40px; border-radius: 6px; object-fit: cover; }
.nm { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ops { display: flex; gap: 6px; }
.dot { width: 6px; height: 6px; border-radius: 50%; display: inline-block; margin-right: 4px; }
.dot.on { background: #22b573; }
.dot.off { background: #c7cbd3; }
.dot.pending { background: #ff9f1c; }
.chart { display: flex; align-items: flex-end; gap: 14px; background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 18px 20px 12px; }
.chart.dense { overflow-x: auto; gap: 6px; padding-bottom: 8px; }
.bar-col { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 6px; }
.bar { width: 100%; max-width: 48px; background: linear-gradient(180deg, #ff8a6a, #ff5a3c); border-radius: 6px 6px 0 0; transition: height .3s; }
.bar-val { font-size: 11px; color: #ff5a3c; height: 14px; }
.bar-label { font-size: 11px; color: #8a8f99; }
.warn-list { background: #fff; border: 1px solid #ffe0d5; border-radius: 12px; overflow: hidden; }
.warn-item { display: flex; justify-content: space-between; padding: 10px 16px; border-bottom: 1px solid #fdf1ec; font-size: 13px; }
.warn-item:last-child { border-bottom: none; }
.wname small { color: #a8adb6; }
.wstock { color: #ff9f1c; }
.wstock.zero { color: #d9483b; font-weight: 600; }
.mono { font-family: ui-monospace, Consolas, monospace; font-size: 12px; }

.filters { display: flex; gap: 8px; margin-bottom: 16px; align-items: center; }
.filters button { background: #fff; border: 1px solid #e3e6eb; border-radius: 999px; padding: 6px 14px; font-size: 13px; color: #555; cursor: pointer; }
.filters button.on { background: #ff5a3c; border-color: #ff5a3c; color: #fff; }
.hint { color: #8a8f99; font-size: 12px; margin-left: 6px; }

.order { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 14px 16px; margin-bottom: 12px; }
.order-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.pill { font-size: 11px; padding: 2px 9px; border-radius: 999px; }
.pill.pending { background: #fff4e5; color: #ff9f1c; }
.pill.paid { background: #e9f8f0; color: #22b573; }
.pill.shipped { background: #e8f1fd; color: #2f80ed; }
.pill.delivered { background: #e9f8f0; color: #22b573; }
.pill.refunding { background: #fff0ef; color: #d9483b; }
.pill.closed { background: #f2f3f5; color: #9aa0a9; }
.pill.approved { background: #e9f8f0; color: #22b573; }
.pill.rejected { background: #f2f3f5; color: #9aa0a9; }
.items { border-top: 1px dashed #f0f0f3; padding-top: 8px; }
.item { display: flex; justify-content: space-between; font-size: 13px; padding: 3px 0; }
.item small { color: #9aa0a9; }
.order-bottom { display: flex; justify-content: space-between; align-items: center; margin-top: 10px; padding-top: 10px; border-top: 1px dashed #f0f0f3; }
.addr { font-size: 12px; color: #9aa0a9; }
.right { display: flex; align-items: center; gap: 10px; }
.right b { color: #ff5a3c; }
.refund-body { font-size: 13px; color: #555; line-height: 1.9; border-top: 1px dashed #f0f0f3; padding-top: 8px; }
.stars { color: #ffb800; letter-spacing: 1px; font-size: 12px; }
.review-content { font-size: 13px; color: #444; line-height: 1.7; border-top: 1px dashed #f0f0f3; padding-top: 8px; }
.r-imgs { display: flex; gap: 6px; margin-top: 8px; }
.r-imgs img { width: 56px; height: 56px; object-fit: cover; border-radius: 6px; }
.reply-done { margin-top: 10px; background: #fafbfc; border-radius: 6px; padding: 8px 10px; font-size: 12px; color: #666; }
.reply-done b { color: #ff5a3c; }
.reply-box { display: flex; gap: 8px; margin-top: 10px; }
.reply-box input { flex: 1; padding: 8px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.review-toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; font-size: 12px; color: #8a8f99; }
.risk-badge { font-style: normal; margin-left: 8px; font-size: 10px; padding: 2px 7px; border-radius: 999px; color: #fff; background: #ff9f1c; }
.risk-badge.high { background: #d9483b; }
.review-ai { margin-top: 10px; background: #f7f9ff; border: 1px solid #e6edff; border-radius: 8px; padding: 9px 11px; font-size: 12px; color: #555; line-height: 1.7; }
.review-ai b { color: #4c6ef5; }
.ai-tags { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 5px; }
.ai-tags span { background: #fff; border: 1px solid #e3e6eb; color: #8a8f99; border-radius: 999px; padding: 1px 8px; font-size: 11px; }
.ai-suggest { margin-top: 5px; color: #2f80ed; }

.form { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px; margin-bottom: 18px; display: flex; flex-direction: column; gap: 10px; }
.form input, .form select, .form textarea { padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; font-family: inherit; outline: none; }
.row2 { display: flex; gap: 10px; }
.row2 input, .row2 select { flex: 1; }
.row3 { display: flex; gap: 10px; }
.row3 input { flex: 1; }
.time-field { flex: 1; display: flex; flex-direction: column; gap: 4px; font-size: 12px; color: #8a8f99; }
.time-field input { width: 100%; }
.hint { font-size: 12px; color: #8a8f99; }
.sk-activity { font-weight: 600; color: #333; }
.sk-original { color: #a8adb6; font-size: 11px; margin-left: 4px; }
.sk-pill { font-style: normal; font-size: 11px; padding: 2px 9px; border-radius: 999px; background: #f2f3f5; color: #9aa0a9; }
.sk-pill.active { background: #fff0ef; color: #ff5a3c; }
.sk-pill.upcoming { background: #e8f1fd; color: #2f80ed; }
.sk-pill.sold_out { background: #f2f3f5; color: #9aa0a9; }
.sk-pill.ended, .sk-pill.offline { background: #f2f3f5; color: #9aa0a9; }
.ai-hint { font-size: 12px; color: #8a8f99; background: #f7f9ff; border: 1px dashed #c9d6ff; border-radius: 8px; padding: 8px 12px; }
.ai-note { font-size: 11px; color: #a8adb6; line-height: 1.6; }
.ai-generate {
  width: 100%;
  padding: 12px 0;
  border: none;
  border-radius: 10px;
  background: linear-gradient(135deg, #4c6ef5, #6b8cff);
  color: #fff;
  font-size: 14px;
  cursor: pointer;
}
.ai-generate:disabled { opacity: .6; cursor: not-allowed; }
.gen-title { font-size: 12px; color: #4c6ef5; font-weight: 600; padding-top: 4px; }
.preview.big { width: 120px; height: 120px; border-radius: 10px; }
.img-actions { flex: 1; display: flex; flex-direction: column; gap: 8px; }
.img-actions input { width: 100%; padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.field-head { display: flex; justify-content: space-between; align-items: center; font-size: 12px; color: #8a8f99; margin-top: 4px; }
.ai-btn { background: #f0f4ff; border: 1px solid #c9d6ff; color: #4c6ef5; border-radius: 8px; padding: 5px 12px; font-size: 12px; cursor: pointer; }
.ai-btn:hover:not(:disabled) { background: #e6edff; }
.ai-btn:disabled { opacity: .6; cursor: not-allowed; }
.img-row { display: flex; gap: 10px; align-items: center; }
.img-row input { flex: 1; padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.preview { width: 64px; height: 64px; object-fit: cover; border-radius: 8px; border: 1px solid #eef0f3; }

.settings { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 20px; display: flex; flex-direction: column; gap: 8px; max-width: 480px; }
.settings label { font-size: 12px; color: #8a8f99; margin-top: 6px; }
.settings input, .settings textarea { padding: 10px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 14px; font-family: inherit; outline: none; }

.empty { text-align: center; color: #a8adb6; padding: 40px 0; font-size: 14px; }
.apply { max-width: 420px; margin: 80px auto; background: #fff; border-radius: 16px; padding: 32px; text-align: center; border: 1px solid #eef0f3; display: flex; flex-direction: column; gap: 12px; }
.apply h2 { margin: 0; font-size: 20px; }
.apply p { margin: 0 0 8px; color: #8a8f99; font-size: 13px; }
.apply input { padding: 10px 12px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; }
.err { color: #d9483b; font-size: 13px; margin-top: 12px; }

.mask { position: fixed; inset: 0; background: rgba(0,0,0,.35); display: flex; justify-content: flex-end; z-index: 2000; }
.drawer { width: 380px; background: #fff; height: 100%; padding: 20px; overflow-y: auto; }
.drawer-head { display: flex; justify-content: space-between; align-items: center; font-weight: 600; margin-bottom: 16px; }
.drawer-head button { background: none; border: none; font-size: 15px; color: #999; cursor: pointer; }
.sku-entry { padding: 8px 0 13px; border-bottom: 1px solid #f5f6f8; }
.sku-row { display: flex; align-items: center; gap: 10px; padding: 4px 0 10px; font-size: 13px; }
.sku-cover-label { display: block; margin-bottom: 4px; font-size: 12px; color: #555; }
.sku-cover-row { display: flex; align-items: center; gap: 8px; }
.sku-cover-row input { flex: 1; min-width: 0; padding: 6px 8px; border: 1px solid #e3e6eb; border-radius: 6px; font-size: 13px; }
.sku-cover-row button { white-space: nowrap; }
.sku-spec { flex: 1; }
.sku-price { color: #ff5a3c; }
.sku-stock { width: 80px; padding: 5px 8px; border: 1px solid #e3e6eb; border-radius: 6px; font-size: 13px; }

.toast { position: fixed; left: 50%; bottom: 40px; transform: translateX(-50%); background: rgba(31,36,48,.92); color: #fff; padding: 10px 20px; border-radius: 999px; font-size: 13px; z-index: 3000; }
.fade-enter-active, .fade-leave-active { transition: opacity .2s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
