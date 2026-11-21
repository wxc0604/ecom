<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore } from '../store'

const props = defineProps({
  product: { type: Object, required: true },
})
const emit = defineEmits(['close', 'buy', 'added'])

const skus = ref([])
const skuId = ref(null)
const qty = ref(1)
const loading = ref(true)
const error = ref('')

const selected = computed(() => skus.value.find((s) => s.id === skuId.value) || null)
const totalStock = computed(() => skus.value.reduce((s, x) => s + (x.stock || 0), 0))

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
  if (!authStore.token) {
    error.value = '请先登录后再加购'
    return
  }
  if (!selected.value) {
    error.value = '请选择规格'
    return
  }
  try {
    const res = await apiFetch('/api/cart', {
      method: 'POST',
      body: JSON.stringify({ skuId: selected.value.id, qty: qty.value }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '加购失败')
    emit('added')
    emit('close')
  } catch (e) {
    error.value = e.message
  }
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <button class="x" @click="emit('close')">✕</button>

      <div class="top">
        <img :src="product.coverUrl" :alt="product.name" />
        <div class="meta">
          <div class="name">{{ product.name }}</div>
          <div class="tags">
            <span class="tag">{{ product.category }}</span>
            <span v-if="product.brand" class="tag">{{ product.brand }}</span>
          </div>
          <div class="price">¥{{ product.price }}</div>
          <div class="points">{{ product.sellingPoints }}</div>
          <div class="stock">{{ totalStock > 0 ? `库存 ${totalStock} 件` : '暂时缺货' }}</div>
        </div>
      </div>

      <div v-if="product.description" class="desc">
        <div class="label">商品详情</div>
        <p>{{ product.description }}</p>
      </div>

      <div v-if="!loading" class="specs">
        <div class="label">选择规格</div>
        <div class="spec-list">
          <button
            v-for="s in skus"
            :key="s.id"
            class="spec"
            :class="{ active: s.id === skuId, disabled: s.stock <= 0 }"
            :disabled="s.stock <= 0"
            @click="skuId = s.id"
          >
            {{ s.spec }}
            <small>{{ s.stock > 0 ? `剩 ${s.stock}` : '缺货' }}</small>
          </button>
        </div>

        <div class="label">数量</div>
        <div class="qty">
          <button :disabled="qty <= 1" @click="qty--">−</button>
          <span>{{ qty }}</span>
          <button :disabled="!selected || qty >= selected.stock" @click="qty++">+</button>
        </div>
      </div>

      <div v-if="error" class="err">{{ error }}</div>

      <div class="foot">
        <button class="ghost" :disabled="!selected" @click="addToCart">加入购物车</button>
        <button class="primary" :disabled="!selected" @click="emit('buy', product)">立即购买</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2000; }
.dialog { position: relative; width: 640px; max-width: calc(100vw - 32px); max-height: 88vh; overflow-y: auto; background: #fff; border-radius: 16px; padding: 24px; }
.x { position: absolute; right: 14px; top: 12px; background: none; border: none; font-size: 16px; color: #b0b5bd; cursor: pointer; }
.top { display: flex; gap: 20px; }
.top img { width: 220px; height: 220px; object-fit: cover; border-radius: 12px; flex-shrink: 0; }
.meta { flex: 1; display: flex; flex-direction: column; }
.name { font-size: 19px; font-weight: 700; padding-right: 24px; }
.tags { display: flex; gap: 6px; margin: 10px 0; }
.tag { font-size: 11px; color: #8a8f99; background: #f4f5f7; border-radius: 4px; padding: 2px 8px; }
.price { color: #ff5a3c; font-size: 26px; font-weight: 700; }
.points { font-size: 13px; color: #666; margin-top: 8px; line-height: 1.6; }
.stock { font-size: 12px; color: #22b573; margin-top: auto; }
.desc { margin-top: 20px; border-top: 1px dashed #f0f0f3; padding-top: 14px; }
.desc p { font-size: 13px; color: #555; line-height: 1.9; margin: 6px 0 0; white-space: pre-wrap; }
.label { font-size: 12px; color: #8a8f99; margin: 14px 0 8px; }
.spec-list { display: flex; flex-wrap: wrap; gap: 8px; }
.spec { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; padding: 8px 14px; border: 1px solid #e3e6eb; border-radius: 8px; background: #fff; font-size: 13px; cursor: pointer; }
.spec small { font-size: 11px; color: #a0a5ae; }
.spec.active { border-color: #ff5a3c; background: #fff6f2; color: #ff5a3c; }
.spec.disabled { opacity: .45; cursor: not-allowed; }
.qty { display: flex; align-items: center; gap: 14px; }
.qty button { width: 30px; height: 30px; border: 1px solid #e3e6eb; background: #fff; border-radius: 8px; cursor: pointer; }
.qty span { min-width: 24px; text-align: center; }
.err { color: #d9483b; font-size: 13px; margin-top: 12px; }
.foot { display: flex; gap: 10px; margin-top: 22px; }
.ghost, .primary { flex: 1; padding: 11px 0; border-radius: 10px; font-size: 14px; cursor: pointer; }
.ghost { background: #fff; border: 1px solid #ffd0c0; color: #ff5a3c; }
.primary { background: #ff5a3c; border: none; color: #fff; }
.primary:disabled, .ghost:disabled { opacity: .55; cursor: not-allowed; }
</style>
