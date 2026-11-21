<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'

const props = defineProps({
  product: { type: Object, required: true },
})
const emit = defineEmits(['close', 'buy', 'added'])

const skus = ref([])
const loading = ref(true)
const skuId = ref(null)
const qty = ref(1)
const submitting = ref(false)
const error = ref('')
const cartDone = ref(false)

const selected = computed(() => skus.value.find((s) => s.id === skuId.value) || null)
const total = computed(() => (selected.value ? (selected.value.price * qty.value).toFixed(2) : '0.00'))

onMounted(async () => {
  try {
    const res = await apiFetch(`/api/products/${props.product.id}/skus`)
    skus.value = await res.json()
    const first = skus.value.find((s) => s.stock > 0)
    skuId.value = first ? first.id : null
  } catch {
    error.value = '规格加载失败'
  } finally {
    loading.value = false
  }
})

async function addToCart() {
  if (!selected.value || selected.value.stock < qty.value) return
  if (!authStore.token) {
    error.value = '请先登录后再加购'
    return
  }
  submitting.value = true
  error.value = ''
  try {
    const res = await apiFetch('/api/cart', {
      method: 'POST',
      body: JSON.stringify({ skuId: selected.value.id, qty: qty.value }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '加入购物车失败')
    cartDone.value = true
    emit('added')
  } catch (e) {
    error.value = e.message
  } finally {
    submitting.value = false
  }
}

/** 去收银台 */
function goCheckout() {
  if (!selected.value) return
  if (!authStore.token) {
    error.value = '请先登录后再购买'
    return
  }
  emit('buy', {
    product: props.product,
    skuId: selected.value.id,
    qty: qty.value,
    spec: selected.value.spec,
    price: selected.value.price,
  })
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>选择规格</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div v-if="loading" class="body center">规格加载中…</div>

      <div v-else class="body">
        <div class="product-name">{{ product.name }}</div>

        <div class="label">选择规格</div>
        <div class="specs">
          <button
            v-for="s in skus"
            :key="s.id"
            class="spec"
            :class="{ active: s.id === skuId, disabled: s.stock <= 0 }"
            :disabled="s.stock <= 0"
            @click="skuId = s.id"
          >
            <span>{{ s.spec }}</span>
            <small v-if="s.stock > 0">剩 {{ s.stock }}</small>
            <small v-else>缺货</small>
          </button>
        </div>

        <div class="label">数量</div>
        <div class="qty">
          <button :disabled="qty <= 1" @click="qty--">−</button>
          <span>{{ qty }}</span>
          <button :disabled="!selected || qty >= selected.stock" @click="qty++">+</button>
        </div>

        <div class="summary">
          <span>合计</span>
          <strong>¥{{ total }}</strong>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>

      <div v-if="cartDone" class="foot">
        <button class="pay" @click="emit('close')">已加入购物车，继续逛</button>
      </div>
      <div v-else-if="!loading" class="foot">
        <button class="cancel" :disabled="!selected || submitting" @click="addToCart">加入购物车</button>
        <button class="pay" :disabled="!selected" @click="goCheckout">立即购买</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2000; }
.dialog { width: 400px; max-width: calc(100vw - 32px); max-height: 88vh; background:#fff; border-radius:16px; overflow:hidden; display:flex; flex-direction:column; box-shadow:0 24px 64px rgba(0,0,0,.25); }
.head { display:flex; justify-content:space-between; align-items:center; padding:16px 20px; font-size:15px; font-weight:600; border-bottom:1px solid #f0f0f3; }
.x { background:none;border:none;font-size:15px;color:#999;cursor:pointer; }
.body { padding:20px; overflow-y:auto; }
.body.center { text-align:center; padding:40px 20px; color:#8a8f99; }
.product-name { font-size:15px;font-weight:600;margin-bottom:16px; }
.label { font-size:12px;color:#8a8f99;margin:16px 0 8px; }
.specs { display:flex;flex-wrap:wrap;gap:8px; }
.spec { display:flex;flex-direction:column;align-items:flex-start;gap:2px;padding:8px 12px;border:1px solid #e3e6eb;border-radius:8px;background:#fff;cursor:pointer;font-size:13px; }
.spec small { color:#a0a5ae;font-size:11px; }
.spec.active { border-color:#ff5a3c;background:#fff6f2;color:#ff5a3c; }
.spec.disabled { opacity:.45;cursor:not-allowed; }
.qty { display:flex;align-items:center;gap:14px; }
.qty button { width:30px;height:30px;border:1px solid #e3e6eb;background:#fff;border-radius:8px;cursor:pointer;font-size:15px; }
.qty span { min-width:24px;text-align:center; }
.summary { display:flex;justify-content:space-between;align-items:baseline;margin-top:20px;padding-top:16px;border-top:1px dashed #eee;font-size:14px;color:#666; }
.summary strong { color:#ff5a3c;font-size:22px; }
.err { margin-top:12px;color:#d9483b;font-size:13px; }
.foot { display:flex;gap:10px;padding:16px 20px;border-top:1px solid #f0f0f3; }
.cancel,.pay { flex:1;padding:11px 0;border-radius:10px;font-size:14px;cursor:pointer; }
.cancel { background:#fff;border:1px solid #e3e6eb;color:#666; }
.pay { background:#ff5a3c;border:none;color:#fff; }
.pay:disabled { background:#ffc6b5;cursor:not-allowed; }
</style>
