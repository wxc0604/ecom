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
const reviews = ref([])
const shopCoupons = ref([])
const couponForm = ref({ name: '', type: 'AMOUNT', threshold: 100, amount: 20, discount: 0.9, total: 100 })
const replyDraft = ref({}) // reviewId -> text
const error = ref('')
const toast = ref('')

const menu = [
  { key: 'dashboard', label: '工作台', icon: '📊' },
  { key: 'products', label: '商品管理', icon: '📦' },
  { key: 'orders', label: '订单管理', icon: '🧾' },
  { key: 'refunds', label: '售后管理', icon: '↩️' },
  { key: 'reviews', label: '评价管理', icon: '⭐' },
  { key: 'coupons', label: '优惠券', icon: '🎫' },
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

onMounted(loadShop)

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
  const [s, p, o, r, rv, cp] = await Promise.all([
    apiFetch('/api/merchant/stats').then((x) => (x.ok ? x.json() : null)),
    apiFetch('/api/merchant/products').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/orders').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/refunds').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/reviews').then((x) => (x.ok ? x.json() : [])),
    apiFetch('/api/merchant/coupons').then((x) => (x.ok ? x.json() : [])),
  ])
  stats.value = s
  products.value = p
  orders.value = o
  refunds.value = r
  reviews.value = rv
  shopCoupons.value = cp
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
    flash('商品已发布，记得重建知识库让 AI 认识它')
  } catch (e) {
    error.value = e.message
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
        <div class="who">{{ authStore.user?.nickname }}</div>
        <button class="exit" @click="emit('close')">← 返回商城</button>
      </div>
    </aside>

    <!-- 主区域 -->
    <main class="main">
      <div v-if="loading" class="empty">加载中…</div>

      <!-- 未开店 -->
      <div v-else-if="!shop" class="apply">
        <h2>开通你的店铺</h2>
        <p>开店后可发布商品、管理订单、处理售后、查看经营数据</p>
        <input v-model.trim="shopForm.name" placeholder="店铺名称，如：小美优选旗舰店" />
        <input v-model.trim="shopForm.description" placeholder="店铺简介（可选）" />
        <button class="primary" @click="openShop">立即开店</button>
        <div v-if="error" class="err">{{ error }}</div>
      </div>

      <template v-else>
        <!-- 工作台 -->
        <section v-if="active === 'dashboard'">
          <h1>工作台</h1>
          <div class="cards">
            <div class="card"><div class="k">销售额</div><div class="v">¥{{ stats?.销售额 ?? 0 }}</div></div>
            <div class="card"><div class="k">订单总数</div><div class="v">{{ stats?.订单总数 ?? 0 }}</div></div>
            <div class="card"><div class="k">待发货</div><div class="v warn">{{ stats?.待发货 ?? 0 }}</div></div>
            <div class="card"><div class="k">待处理退款</div><div class="v warn">{{ stats?.['待处理退款'] ?? 0 }}</div></div>
            <div class="card"><div class="k">在售商品</div><div class="v">{{ stats?.在售商品 ?? 0 }}</div></div>
          </div>

          <h2>待办</h2>
          <div class="todo">
            <div class="todo-item" v-if="stats?.待发货">
              有 <b>{{ stats['待发货'] }}</b> 笔订单待发货
              <button class="link" @click="active = 'orders'">去处理 →</button>
            </div>
            <div class="todo-item" v-if="stats?.['待处理退款']">
              有 <b>{{ stats['待处理退款'] }}</b> 笔退款申请待审核
              <button class="link" @click="active = 'refunds'">去处理 →</button>
            </div>
            <div class="todo-item" v-if="!stats?.待发货 && !stats?.['待处理退款']">
              🎉 暂无待办，店铺运营正常
            </div>
          </div>

          <h2>最近订单</h2>
          <div class="table">
            <div class="tr th"><span>订单号</span><span>状态</span><span>金额</span><span>买家</span></div>
            <div v-for="o in orders.slice(0, 5)" :key="o.orderNo" class="tr">
              <span class="mono">{{ o.orderNo }}</span>
              <span>{{ statusText(o.status) }}</span>
              <span>¥{{ o.totalAmount }}</span>
              <span>{{ o.receiver }}</span>
            </div>
            <div v-if="!orders.length" class="empty">暂无订单</div>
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
            <div class="row2">
              <input v-model.trim="createForm.name" placeholder="商品名称" />
              <select v-model="createForm.category">
                <option>数码</option><option>家居</option><option>厨房</option>
                <option>鞋靴</option><option>箱包</option><option>服饰</option>
                <option>食品</option><option>美妆</option><option>其他</option>
              </select>
            </div>
            <div class="row2">
              <input v-model.trim="createForm.brand" placeholder="品牌" />
              <input v-model.trim="createForm.price" placeholder="售价（元）" />
            </div>
            <input v-model.trim="createForm.sellingPoints" placeholder="卖点，逗号分隔" />
            <textarea v-model.trim="createForm.description" rows="3"
              placeholder="商品详情 —— 会进入 AI 知识库，请写清参数（尺寸/续航/材质等）"></textarea>
            <input v-model.trim="createForm.coverUrl" placeholder="图片 URL（留空用默认图）" />
            <div class="row2">
              <input v-model.trim="createForm.spec" placeholder="规格名，如 白色 / 42码" />
              <input v-model.number="createForm.stock" type="number" placeholder="初始库存" />
            </div>
            <button class="primary" @click="createProduct">发布商品</button>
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
                <i class="dot" :class="p.status === 1 ? 'on' : 'off'"></i>
                {{ p.status === 1 ? '在售' : '已下架' }}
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
          <div v-for="r in reviews" :key="r.id" class="order">
            <div class="order-top">
              <span>{{ r.userNickname }} · {{ r.productName }} {{ r.spec }}</span>
              <span class="stars">{{ '★'.repeat(r.score) }}{{ '☆'.repeat(5 - r.score) }}</span>
            </div>
            <div class="review-content">{{ r.content || '（未填写评价内容）' }}</div>
            <div v-if="r.images && r.images.length" class="r-imgs">
              <img v-for="(u, i) in r.images" :key="i" :src="u" />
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
        <div v-for="s in editing.skus" :key="s.id" class="sku-row">
          <span class="sku-spec">{{ s.spec }}</span>
          <span class="sku-price">¥{{ s.price }}</span>
          <input v-model.number="s.stock" type="number" class="sku-stock" />
          <button class="ghost sm" @click="saveStock(s)">保存</button>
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
.exit { background: none; border: 1px solid rgba(255,255,255,.15); color: #c9cedb; border-radius: 8px; padding: 7px 12px; font-size: 12px; cursor: pointer; width: 100%; }
.exit:hover { background: rgba(255,255,255,.06); }

/* 主区域 */
.main { flex: 1; padding: 26px 32px; overflow-x: auto; }
h1 { font-size: 20px; margin: 0 0 18px; color: #1a1a1a; }
h2 { font-size: 15px; margin: 26px 0 12px; color: #333; }

.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 14px; }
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

.form { background: #fff; border: 1px solid #eef0f3; border-radius: 12px; padding: 16px; margin-bottom: 18px; display: flex; flex-direction: column; gap: 10px; }
.form input, .form select, .form textarea { padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; font-family: inherit; outline: none; }
.row2 { display: flex; gap: 10px; }
.row2 input, .row2 select { flex: 1; }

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
.sku-row { display: flex; align-items: center; gap: 10px; padding: 8px 0; border-bottom: 1px solid #f5f6f8; font-size: 13px; }
.sku-spec { flex: 1; }
.sku-price { color: #ff5a3c; }
.sku-stock { width: 80px; padding: 5px 8px; border: 1px solid #e3e6eb; border-radius: 6px; font-size: 13px; }

.toast { position: fixed; left: 50%; bottom: 40px; transform: translateX(-50%); background: rgba(31,36,48,.92); color: #fff; padding: 10px 20px; border-radius: 999px; font-size: 13px; z-index: 3000; }
.fade-enter-active, .fade-leave-active { transition: opacity .2s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
