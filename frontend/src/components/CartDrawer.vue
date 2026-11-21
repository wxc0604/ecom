<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch } from '../store'

const emit = defineEmits(['close', 'checkout'])

const items = ref([])
const loading = ref(true)
const error = ref('')

const selectedItems = computed(() => items.value.filter((i) => i.selected === 1))
const total = computed(() =>
  selectedItems.value.reduce((s, i) => s + Number(i.subtotal), 0).toFixed(2)
)
const count = computed(() => selectedItems.value.length)

onMounted(loadCart)

async function loadCart() {
  loading.value = true
  try {
    const res = await apiFetch('/api/cart')
    items.value = await res.json()
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function updateItem(item, patch) {
  try {
    const res = await apiFetch(`/api/cart/${item.id}`, {
      method: 'PUT',
      body: JSON.stringify(patch),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '更新失败')
    Object.assign(item, patch)
    item.subtotal = (Number(item.price) * item.qty).toFixed(2)
  } catch (e) {
    error.value = e.message
  }
}

async function removeItem(item) {
  try {
    await apiFetch(`/api/cart/${item.id}`, { method: 'DELETE' })
    items.value = items.value.filter((i) => i.id !== item.id)
  } catch (e) {
    error.value = e.message
  }
}

function checkout() {
  if (!count.value) {
    error.value = '请先选择要结算的商品'
    return
  }
  emit('checkout', selectedItems.value.map((i) => ({
    productName: i.productName,
    spec: i.spec,
    qty: i.qty,
    price: i.price,
    coverUrl: i.coverUrl,
  })))
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="drawer">
      <div class="head">
        <span>购物车</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="body">
        <div v-if="loading" class="empty">加载中…</div>
        <div v-else-if="!items.length" class="empty">
          购物车还是空的<br /><small>点商品卡片上的「立即购买 / 加入购物车」</small>
        </div>

        <div v-for="i in items" :key="i.id" class="row">
          <input
            type="checkbox"
            :checked="i.selected === 1"
            @change="updateItem(i, { selected: i.selected === 1 ? 0 : 1 })"
          />
          <img :src="i.coverUrl" />
          <div class="info">
            <div class="name">{{ i.productName }}</div>
            <div class="spec">{{ i.spec }}</div>
            <div class="price">¥{{ i.price }}</div>
          </div>
          <div class="ops">
            <div class="qty">
              <button :disabled="i.qty <= 1" @click="updateItem(i, { qty: i.qty - 1 })">−</button>
              <span>{{ i.qty }}</span>
              <button :disabled="i.qty >= i.stock" @click="updateItem(i, { qty: i.qty + 1 })">+</button>
            </div>
            <button class="del" @click="removeItem(i)">删除</button>
          </div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>

      <div v-if="items.length" class="foot">
        <div class="sum">已选 {{ count }} 件，合计 <b>¥{{ total }}</b></div>
        <button class="green" :disabled="count === 0" @click="checkout">去结算</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; justify-content: flex-end; z-index: 2000; }
.drawer { width: 440px; max-width: 100vw; height: 100%; background: #fff; display: flex; flex-direction: column; }
.head { display:flex; justify-content:space-between; align-items:center; padding:16px 20px; border-bottom:1px solid #f0f0f3; font-weight:600; }
.x { background:none;border:none;font-size:15px;color:#999;cursor:pointer; }
.body { flex:1; overflow-y:auto; padding:16px 20px; }
.empty { text-align:center; color:#8a8f99; padding:60px 0; font-size:14px; line-height:1.9; }
.row { display:flex; align-items:center; gap:10px; padding:12px 0; border-bottom:1px solid #f5f6f8; }
.row img { width:56px;height:56px;border-radius:8px;object-fit:cover; }
.info { flex:1; min-width:0; }
.name { font-size:13px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis; }
.spec { font-size:12px;color:#8a8f99;margin:2px 0; }
.price { color:#ff5a3c;font-size:14px;font-weight:700; }
.ops { display:flex;flex-direction:column;align-items:flex-end;gap:6px; }
.qty { display:flex;align-items:center;gap:8px; }
.qty button { width:24px;height:24px;border:1px solid #e3e6eb;background:#fff;border-radius:6px;cursor:pointer; }
.del { background:none;border:none;color:#a0a5ae;font-size:12px;cursor:pointer; }
.foot { display:flex; align-items:center; gap:12px; padding:14px 20px; border-top:1px solid #f0f0f3; }
.sum { flex:1; font-size:13px;color:#666; }
.sum b { color:#ff5a3c;font-size:18px; }
.green { background:#ff5a3c;border:none;color:#fff;border-radius:10px;padding:11px 24px;font-size:14px;cursor:pointer; }
.green:disabled { background:#ffc6b5;cursor:not-allowed; }
.err { margin-top:12px;color:#d9483b;font-size:13px; }
</style>
