<script setup>
import { ref, onMounted } from 'vue'
import { apiFetch } from '../store'

const emit = defineEmits(['close'])

const tab = ref('center') // center | mine
const available = ref([])
const mine = ref([])
const loading = ref(true)
const error = ref('')

onMounted(load)

async function load() {
  loading.value = true
  try {
    const [a, m] = await Promise.all([
      apiFetch('/api/coupons').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/coupons/mine').then((r) => (r.ok ? r.json() : [])),
    ])
    available.value = a
    mine.value = m
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function receive(c) {
  try {
    const res = await apiFetch(`/api/coupons/${c.templateId}/receive`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '领取失败')
    await load()
  } catch (e) {
    error.value = e.message
  }
}

function faceValue(c) {
  return c.type === 'AMOUNT' ? `¥${c.amount}` : `${(Number(c.discount) * 10).toFixed(1)}折`
}

function cond(c) {
  return c.threshold > 0 ? `满 ${c.threshold} 元可用` : '无门槛'
}

function statusText(s) {
  return { UNUSED: '未使用', USED: '已使用', EXPIRED: '已过期' }[s] || s
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>优惠券</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="tabs">
        <button :class="{ active: tab === 'center' }" @click="tab = 'center'">领券中心</button>
        <button :class="{ active: tab === 'mine' }" @click="tab = 'mine'">我的券（{{ mine.length }}）</button>
      </div>

      <div class="body">
        <div v-if="loading" class="empty">加载中…</div>

        <!-- 领券中心 -->
        <template v-else-if="tab === 'center'">
          <div v-for="c in available" :key="c.templateId" class="coupon">
            <div class="left">
              <div class="value">{{ faceValue(c) }}</div>
              <div class="cond">{{ cond(c) }}</div>
            </div>
            <div class="mid">
              <div class="cname">{{ c.name }}</div>
              <div class="left-count">剩余 {{ c.remaining }} 张</div>
            </div>
            <button class="get" :disabled="c.received" @click="receive(c)">
              {{ c.received ? '已领取' : '领取' }}
            </button>
          </div>
          <div v-if="!available.length" class="empty">暂无可领取的券</div>
        </template>

        <!-- 我的券 -->
        <template v-else>
          <div v-for="c in mine" :key="c.userCouponId" class="coupon" :class="{ used: c.status !== 'UNUSED' }">
            <div class="left">
              <div class="value">{{ faceValue(c) }}</div>
              <div class="cond">{{ cond(c) }}</div>
            </div>
            <div class="mid">
              <div class="cname">{{ c.name }}</div>
              <div class="left-count">{{ statusText(c.status) }}</div>
            </div>
          </div>
          <div v-if="!mine.length" class="empty">还没有优惠券，去领券中心看看</div>
        </template>

        <div v-if="error" class="err">{{ error }}</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog { width: 480px; max-width: calc(100vw - 32px); max-height: 84vh; background: #fff; border-radius: 16px; display: flex; flex-direction: column; overflow: hidden; }
.head { display: flex; justify-content: space-between; align-items: center; padding: 16px 20px; font-weight: 600; }
.x { background: none; border: none; font-size: 15px; color: #999; cursor: pointer; }
.tabs { display: flex; gap: 20px; padding: 0 20px; border-bottom: 1px solid #f0f0f3; }
.tabs button { background: none; border: none; padding: 10px 0; font-size: 14px; color: #8a8f99; cursor: pointer; border-bottom: 2px solid transparent; }
.tabs button.active { color: #ff5a3c; border-bottom-color: #ff5a3c; font-weight: 600; }
.body { flex: 1; overflow-y: auto; padding: 16px 20px; }
.coupon { display: flex; align-items: center; gap: 14px; border: 1px solid #ffe0d5; background: linear-gradient(90deg, #fff8f5, #fff); border-radius: 12px; padding: 12px 14px; margin-bottom: 10px; }
.coupon.used { opacity: .5; }
.left { width: 92px; text-align: center; border-right: 1px dashed #ffd9cc; padding-right: 12px; }
.value { color: #ff5a3c; font-size: 20px; font-weight: 700; }
.cond { font-size: 11px; color: #8a8f99; margin-top: 4px; }
.mid { flex: 1; min-width: 0; }
.cname { font-size: 14px; font-weight: 600; }
.left-count { font-size: 11px; color: #a8adb6; margin-top: 4px; }
.get { background: #ff5a3c; color: #fff; border: none; border-radius: 999px; padding: 6px 16px; font-size: 12px; cursor: pointer; }
.get:disabled { background: #ffd9cc; cursor: not-allowed; }
.empty { text-align: center; color: #a8adb6; padding: 40px 0; font-size: 14px; }
.err { color: #d9483b; font-size: 13px; text-align: center; margin-top: 8px; }
</style>
