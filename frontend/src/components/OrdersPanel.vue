<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch } from '../store'
import ReviewModal from './ReviewModal.vue'

const orders = ref([])
const loading = ref(true)
const error = ref('')
const filter = ref('')
const traces = ref({})
const details = ref({})
const reviewOrder = ref(null)

const emit = defineEmits(['open-product'])

function openProduct(it) {
  if (!it.productId) return
  emit('open-product', {
    id: it.productId,
    name: it.productName,
    price: it.price,
    coverUrl: it.coverUrl,
    sellingPoints: '',
    category: '',
  })
}

const tabs = [
  { key: '', label: '全部' },
  { key: 'PENDING', label: '待支付' },
  { key: 'PAID', label: '待发货' },
  { key: 'SHIPPED', label: '待收货' },
  { key: 'DELIVERED', label: '已完成' },
]

const shown = computed(() =>
  filter.value ? orders.value.filter((o) => o.status === filter.value) : orders.value
)

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await apiFetch('/api/orders')
    if (!res.ok) throw new Error('加载失败')
    orders.value = await res.json()
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function act(order, action) {
  error.value = ''
  try {
    const res = await apiFetch(`/api/orders/${order.orderNo}/${action}`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')
    await load()
  } catch (e) {
    error.value = e.message
  }
}

async function cancelOrder(o) {
  if (!confirm(`确定取消订单 ${o.orderNo} 吗？库存与优惠券会退回。`)) return
  try {
    const res = await apiFetch(`/api/orders/${o.orderNo}/cancel-pending`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '取消失败')
    await load()
  } catch (e) {
    error.value = e.message
  }
}

function toggleDetail(o) {
  details.value[o.orderNo] = !details.value[o.orderNo]
}

async function toggleLogistics(order) {
  if (traces.value[order.orderNo]) {
    delete traces.value[order.orderNo]
    return
  }
  try {
    const res = await apiFetch(`/api/orders/${order.orderNo}/logistics`)
    const list = await res.json()
    traces.value[order.orderNo] = Array.isArray(list) ? list : []
  } catch (e) {
    error.value = e.message
  }
}

function actionLabel(status) {
  return { PENDING: '立即支付', PAID: '模拟发货', SHIPPED: '确认收货' }[status]
}
function actionName(status) {
  return { PENDING: 'pay', PAID: 'ship', SHIPPED: 'receive' }[status]
}
function payText(ch) {
  return { WECHAT: '微信支付', ALIPAY: '支付宝', BALANCE: '余额支付' }[ch] || '未选择'
}
function invoiceText(o) {
  if (!o.invoiceType || o.invoiceType === 'NONE') return '不开发票'
  return o.invoiceType === 'COMPANY'
    ? `企业 · ${o.invoiceTitle || ''}（${o.invoiceTaxNo || '无税号'}）`
    : `个人 · ${o.invoiceTitle || ''}`
}
</script>

<template>
  <div class="wrap">
    <div class="tabs">
      <button
        v-for="t in tabs"
        :key="t.key"
        :class="{ active: filter === t.key }"
        @click="filter = t.key"
      >
        {{ t.label }}
      </button>
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="!shown.length" class="empty">暂无订单</div>

    <div v-for="o in shown" :key="o.orderNo" class="order">
      <div class="order-top">
        <div class="ot-left">
          <span class="mono">{{ o.orderNo }}</span>
          <span class="ot-time">{{ (o.createdAt || '').replace('T', ' ').slice(5, 16) }}</span>
        </div>
        <span class="pill" :class="o.status.toLowerCase()">{{ o.statusText }}</span>
      </div>

      <div class="items">
        <div v-for="(it, i) in o.items" :key="i" class="item" @click="openProduct(it)">
          <img v-if="it.coverUrl" :src="it.coverUrl" class="it-img" />
          <div v-else class="it-img placeholder">📦</div>
          <div class="it-info">
            <div class="it-name">{{ it.productName }}</div>
            <div class="it-spec">{{ it.spec }}</div>
          </div>
          <div class="it-right">
            <div class="it-price">¥{{ it.price }}</div>
            <div class="it-qty">×{{ it.qty }}</div>
          </div>
        </div>
      </div>
      <div class="order-bottom">
        <span class="addr">{{ o.receiver }} · {{ o.address }}</span>
        <div class="right">
          <span class="amount">¥{{ o.totalAmount }}</span>
          <button
            v-if="['SHIPPED', 'DELIVERED'].includes(o.status)"
            class="ghost-act"
            @click="toggleLogistics(o)"
          >
            物流
          </button>
          <button v-if="o.status === 'DELIVERED'" class="ghost-act" @click="reviewOrder = o">
            评价
          </button>
          <button v-if="o.status === 'PENDING'" class="ghost-act" @click="cancelOrder(o)">
            取消
          </button>
          <button class="ghost-act" @click="toggleDetail(o)">详情</button>
          <button v-if="actionLabel(o.status)" class="act" @click="act(o, actionName(o.status))">
            {{ actionLabel(o.status) }}
          </button>
        </div>
      </div>

      <div v-if="details[o.orderNo]" class="detail">
        <div class="dl"><span>下单时间</span><b>{{ (o.createdAt || '').replace('T',' ').slice(0,16) }}</b></div>
        <div class="dl"><span>收货信息</span><b>{{ o.receiver }} {{ o.receiverPhone }}</b></div>
        <div class="dl"><span>收货地址</span><b>{{ o.address }}</b></div>
        <div class="dl"><span>支付方式</span><b>{{ payText(o.payChannel) }}</b></div>
        <div class="dl"><span>发票</span><b>{{ invoiceText(o) }}</b></div>
        <div class="dl" v-if="o.discountAmount > 0"><span>优惠券</span><b class="minus">-¥{{ o.discountAmount }}</b></div>
        <div class="dl" v-if="o.pointsDiscount > 0"><span>积分抵扣</span><b class="minus">-¥{{ o.pointsDiscount }}</b></div>
        <div class="dl" v-if="o.remark"><span>备注</span><b>{{ o.remark }}</b></div>
        <div v-if="o.status === 'PENDING'" class="timeout-hint">⏳ 15 分钟内未支付将自动关闭，库存与优惠券自动退回</div>
      </div>

      <div v-if="traces[o.orderNo]" class="traces">
        <div v-if="!traces[o.orderNo].length" class="trace-empty">暂无物流信息</div>
        <div v-for="(t, ti) in traces[o.orderNo]" :key="ti" class="trace">
          <span class="node">{{ t.node }}</span>
          <span class="desc">{{ t.description }}</span>
          <span class="time">{{ (t.happenedAt || '').replace('T',' ').slice(5,16) }}</span>
        </div>
      </div>
    </div>

    <div v-if="error" class="err">{{ error }}</div>

    <ReviewModal v-if="reviewOrder" :order="reviewOrder" @close="reviewOrder = null; load()" />
  </div>
</template>

<style scoped>
.wrap { padding-top: 4px; }
.tabs { display: flex; gap: 14px; border-bottom: 1px solid #f0f0f3; margin-bottom: 12px; flex-wrap: wrap; }
.tabs button { background: none; border: none; padding: 8px 0; font-size: 13px; color: #8a8f99; cursor: pointer; border-bottom: 2px solid transparent; }
.tabs button.active { color: #ff5a3c; border-bottom-color: #ff5a3c; font-weight: 600; }
.empty { text-align: center; color: #a8adb6; padding: 40px 0; font-size: 13px; }
.order { border: 1px solid #ececf0; border-radius: 12px; padding: 12px 14px; margin-bottom: 10px; }
.order-top { display: flex; justify-content: space-between; font-size: 12px; color: #8a8f99; margin-bottom: 8px; }
.mono { font-family: ui-monospace, Consolas, monospace; }
.pill { font-size: 11px; padding: 2px 9px; border-radius: 999px; }
.pill.pending { background: #fff4e5; color: #ff9f1c; }
.pill.paid { background: #e9f8f0; color: #22b573; }
.pill.shipped { background: #e8f1fd; color: #2f80ed; }
.pill.delivered { background: #e9f8f0; color: #22b573; }
.pill.refunding { background: #fff0ef; color: #d9483b; }
.pill.closed { background: #f2f3f5; color: #9aa0a9; }
.order-top { align-items: center; }
.ot-left { display: flex; align-items: center; gap: 10px; }
.ot-time { color: #b0b5bd; }
.items { border-top: 1px dashed #f0f0f3; margin-top: 4px; padding-top: 10px; display: flex; flex-direction: column; gap: 10px; }
.item { display: flex; align-items: center; gap: 12px; cursor: pointer; border-radius: 10px; padding: 6px; margin: -6px; transition: background .15s; }
.item:hover { background: #fafbfc; }
.it-img { width: 64px; height: 64px; border-radius: 10px; object-fit: cover; flex-shrink: 0; background: #f4f5f7; }
.it-img.placeholder { display: flex; align-items: center; justify-content: center; font-size: 22px; }
.it-info { flex: 1; min-width: 0; }
.it-name { font-size: 14px; font-weight: 600; color: #333; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.it-spec { font-size: 12px; color: #9aa0a9; margin-top: 4px; }
.it-right { text-align: right; flex-shrink: 0; }
.it-price { font-size: 14px; color: #ff5a3c; font-weight: 600; }
.it-qty { font-size: 12px; color: #a8adb6; margin-top: 3px; }
.order-bottom { display: flex; justify-content: space-between; align-items: center; gap: 10px; margin-top: 10px; padding-top: 10px; border-top: 1px dashed #f0f0f3; flex-wrap: wrap; }
.addr { font-size: 12px; color: #9aa0a9; max-width: 46%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.amount { color: #ff5a3c; font-weight: 700; font-size: 13px; }
.act { border: none; background: #ff5a3c; color: #fff; border-radius: 8px; padding: 5px 11px; font-size: 12px; cursor: pointer; }
.ghost-act { border: 1px solid #e3e6eb; background: #fff; color: #666; border-radius: 8px; padding: 5px 10px; font-size: 12px; cursor: pointer; }
.detail { margin-top: 10px; border-top: 1px dashed #f0f0f3; padding-top: 10px; display: flex; flex-direction: column; gap: 6px; }
.dl { display: flex; justify-content: space-between; gap: 16px; font-size: 12px; }
.dl span { color: #8a8f99; flex-shrink: 0; }
.dl b { font-weight: 500; color: #444; text-align: right; }
.dl b.minus { color: #22b573; }
.timeout-hint { font-size: 12px; color: #ff9f1c; background: #fff8ea; border-radius: 6px; padding: 6px 10px; }
.traces { margin-top: 10px; border-top: 1px dashed #f0f0f3; padding-top: 10px; }
.trace { display: flex; gap: 8px; font-size: 12px; color: #666; padding: 3px 0; }
.trace .node { color: #ff5a3c; font-weight: 600; flex-shrink: 0; }
.trace .desc { flex: 1; }
.trace .time { color: #a8adb6; flex-shrink: 0; }
.trace-empty { font-size: 12px; color: #a8adb6; }
.err { color: #d9483b; font-size: 13px; text-align: center; margin-top: 8px; }
</style>
