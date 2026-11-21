<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'
import ReviewModal from './ReviewModal.vue'

const emit = defineEmits(['close'])

const orders = ref([])
const loading = ref(true)
const error = ref('')
const filter = ref('')
const traces = ref({}) // orderNo -> list
const reviewOrder = ref(null)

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
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>我的订单</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="who">
        当前账号：{{ authStore.user?.nickname }}（ID {{ authStore.user?.id }}）
        · 共 {{ orders.length }} 笔订单
      </div>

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

      <div class="body">
        <div v-if="loading" class="empty">加载中…</div>
        <div v-else-if="!shown.length" class="empty">暂无订单</div>

        <div v-for="o in shown" :key="o.orderNo" class="order">
          <div class="order-top">
            <span class="no">{{ o.orderNo }}</span>
            <span class="status" :class="o.status.toLowerCase()">{{ o.statusText }}</span>
          </div>
          <div class="items">
            <div v-for="(it, idx) in o.items" :key="idx" class="item">
              <span>{{ it.productName }} <small>{{ it.spec }}</small> ×{{ it.qty }}</span>
              <span>¥{{ it.price }}</span>
            </div>
          </div>
          <div class="order-bottom">
            <span class="addr">{{ o.receiver }} {{ o.address }}</span>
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
              <button v-if="actionLabel(o.status)" class="act" @click="act(o, actionName(o.status))">
                {{ actionLabel(o.status) }}
              </button>
            </div>
          </div>

          <!-- 物流轨迹 -->
          <div v-if="traces[o.orderNo]" class="traces">
            <div v-if="!traces[o.orderNo].length" class="trace-empty">暂无物流信息</div>
            <div v-for="(t, ti) in traces[o.orderNo]" :key="ti" class="trace">
              <span class="node">{{ t.node }}</span>
              <span class="desc">{{ t.description }}</span>
              <span class="time">{{ (t.happenedAt || '').replace('T', ' ').slice(5, 16) }}</span>
            </div>
          </div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>
    </div>

    <ReviewModal
      v-if="reviewOrder"
      :order="reviewOrder"
      @close="reviewOrder = null"
      @done="reviewOrder = null"
    />
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2000; }
.dialog { width: 560px; max-width: calc(100vw - 32px); max-height: 80vh; background:#fff; border-radius:16px; display:flex; flex-direction:column; overflow:hidden; }
.head { display:flex; justify-content:space-between; align-items:center; padding:16px 20px; font-weight:600; border-bottom:1px solid #f0f0f3; }
.x { background:none;border:none;font-size:15px;color:#999;cursor:pointer; }
.who { padding: 0 20px 8px; font-size: 12px; color: #8a8f99; }
.tabs { display:flex; gap:18px; padding:0 20px; border-bottom:1px solid #f0f0f3; }
.tabs button { background:none;border:none;padding:10px 0;font-size:13px;color:#8a8f99;cursor:pointer;border-bottom:2px solid transparent; }
.tabs button.active { color:#ff5a3c;border-bottom-color:#ff5a3c;font-weight:600; }
.body { flex:1; overflow-y:auto; padding:16px 20px; }
.empty { text-align:center; color:#8a8f99; padding:50px 0; font-size:14px; }
.order { border:1px solid #ececf0; border-radius:12px; padding:12px 14px; margin-bottom:12px; }
.order-top { display:flex; justify-content:space-between; font-size:12px; color:#8a8f99; margin-bottom:8px; }
.status { font-weight:600; }
.status.pending { color:#ff9f1c; }
.status.paid { color:#ff5a3c; }
.status.shipped { color:#2f80ed; }
.status.delivered { color:#22b573; }
.items { border-top:1px dashed #f0f0f3; padding-top:8px; }
.item { display:flex; justify-content:space-between; font-size:13px; padding:4px 0; color:#333; }
.item small { color:#9aa0a9; }
.order-bottom { display:flex; justify-content:space-between; align-items:center; margin-top:10px; padding-top:10px; border-top:1px dashed #f0f0f3; }
.addr { font-size:12px; color:#9aa0a9; max-width:60%; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.right { display:flex; align-items:center; gap:12px; }
.amount { color:#ff5a3c; font-weight:700; }
.act { border:none; background:#ff5a3c; color:#fff; border-radius:8px; padding:6px 12px; font-size:12px; cursor:pointer; }
.err { color:#d9483b; font-size:13px; text-align:center; margin-top:10px; }
.ghost-act { border:1px solid #e3e6eb; background:#fff; color:#666; border-radius:8px; padding:5px 10px; font-size:12px; cursor:pointer; }
.traces { margin-top:10px; border-top:1px dashed #f0f0f3; padding-top:10px; }
.trace { display:flex; gap:8px; align-items:baseline; font-size:12px; color:#666; padding:3px 0; }
.trace .node { color:#ff5a3c; font-weight:600; flex-shrink:0; }
.trace .desc { flex:1; }
.trace .time { color:#a8adb6; flex-shrink:0; }
.trace-empty { font-size:12px; color:#a8adb6; }
</style>
