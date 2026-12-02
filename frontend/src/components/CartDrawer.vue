<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch } from '../store'

const emit = defineEmits(['close', 'checkout'])

const items = ref([])
const loading = ref(true)
const error = ref('')
const updating = ref(null)

const selectedItems = computed(() => items.value.filter((i) => i.selected === 1))
const total = computed(() =>
  selectedItems.value.reduce((s, i) => s + Number(i.subtotal), 0).toFixed(2)
)
const count = computed(() => selectedItems.value.length)
const allSelected = computed(
  () => items.value.length > 0 && items.value.every((i) => i.selected === 1)
)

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
  if (updating.value) return
  updating.value = item.id
  try {
    const res = await apiFetch(`/api/cart/${item.id}`, {
      method: 'PUT',
      body: JSON.stringify(patch),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '更新失败')
    Object.assign(item, patch)
    item.subtotal = (Number(item.price) * item.qty).toFixed(2)
    error.value = ''
  } catch (e) {
    error.value = e.message
  } finally {
    updating.value = null
  }
}

async function toggleAll() {
  const target = allSelected.value ? 0 : 1
  for (const i of items.value) {
    if (i.selected !== target) {
      await updateItem(i, { selected: target })
    }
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
    <div class="dialog">
      <div class="head">
        <div class="head-left">
          <h2>购物车</h2>
          <span class="cnt">共 {{ items.length }} 件商品</span>
        </div>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div v-if="loading" class="empty">加载中…</div>

      <div v-else-if="!items.length" class="empty-state">
        <div class="empty-icon">🛒</div>
        <div class="empty-title">购物车还是空的</div>
        <div class="empty-sub">去首页逛逛，把喜欢的商品加进来吧</div>
        <button class="primary" @click="emit('close')">去逛逛</button>
      </div>

      <div v-else class="body">
        <!-- 左侧：商品列表 -->
        <div class="list">
          <div class="list-head">
            <label class="check-all">
              <input type="checkbox" :checked="allSelected" @change="toggleAll" />
              全选
            </label>
            <span class="list-tip">单价 / 数量 / 小计</span>
          </div>

          <div v-for="i in items" :key="i.id" class="row">
            <input
              class="ck"
              type="checkbox"
              :checked="i.selected === 1"
              @change="updateItem(i, { selected: i.selected === 1 ? 0 : 1 })"
            />
            <img :src="i.coverUrl" :alt="i.productName" />
            <div class="info">
              <div class="name">{{ i.productName }}</div>
              <div class="spec">{{ i.spec }}</div>
              <div class="stock">库存 {{ i.stock }} 件</div>
            </div>
            <div class="price">¥{{ i.price }}</div>
            <div class="qty">
              <button :disabled="i.qty <= 1" @click="updateItem(i, { qty: i.qty - 1 })">−</button>
              <span>{{ i.qty }}</span>
              <button :disabled="i.qty >= i.stock" @click="updateItem(i, { qty: i.qty + 1 })">+</button>
            </div>
            <div class="subtotal">¥{{ i.subtotal }}</div>
            <button class="del" @click="removeItem(i)">删除</button>
          </div>
        </div>

        <!-- 右侧：结算栏 -->
        <aside class="summary">
          <h3>订单摘要</h3>

          <div class="s-row"><span>已选商品</span><b>{{ count }} 件</b></div>
          <div class="s-row"><span>商品合计</span><b>¥{{ total }}</b></div>
          <div class="s-row"><span>运费</span><b>¥0.00</b></div>
          <div class="s-row"><span>优惠券 / 积分</span><span class="muted">结算时可抵扣</span></div>

          <div class="divider"></div>

          <div class="s-total">
            <span>应付金额</span>
            <b>¥{{ total }}</b>
          </div>

          <button class="checkout" :disabled="count === 0" @click="checkout">
            去结算（{{ count }}）
          </button>

          <div class="tips">
            <div>· 支持微信 / 支付宝 / 余额支付</div>
            <div>· 下单后 15 分钟内未支付将自动关闭</div>
            <div>· 满 99 元包邮（本店全场包邮）</div>
          </div>
        </aside>
      </div>

      <div v-if="error" class="err">{{ error }}</div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.5); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog {
  width: 96vw;
  max-width: 1440px;
  height: 92vh;
  background: #fff;
  border-radius: 20px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-shadow: 0 30px 80px rgba(0,0,0,.3);
}

.head { display: flex; justify-content: space-between; align-items: center; padding: 20px 28px; border-bottom: 1px solid #f0f0f3; }
.head-left { display: flex; align-items: baseline; gap: 12px; }
.head h2 { margin: 0; font-size: 19px; }
.cnt { font-size: 12px; color: #8a8f99; }
.x { background: none; border: none; font-size: 17px; color: #b0b5bd; cursor: pointer; }

.body { flex: 1; display: flex; min-height: 0; }
.list { flex: 1; overflow-y: auto; padding: 16px 24px 24px; }
.list-head { display: flex; justify-content: space-between; align-items: center; padding-bottom: 12px; border-bottom: 1px solid #f5f6f8; font-size: 12px; color: #8a8f99; }
.check-all { display: flex; align-items: center; gap: 8px; cursor: pointer; font-size: 13px; color: #555; }
.list-tip { color: #b0b5bd; }

.row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 0;
  border-bottom: 1px solid #f7f8fa;
}
.ck { width: 16px; height: 16px; accent-color: #ff5a3c; cursor: pointer; }
.row img { width: 76px; height: 76px; border-radius: 12px; object-fit: cover; flex-shrink: 0; background: #f4f5f7; }
.info { flex: 1; min-width: 0; }
.name { font-size: 15px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.spec { font-size: 12px; color: #8a8f99; margin-top: 4px; }
.stock { font-size: 11px; color: #a8adb6; margin-top: 4px; }
.price { width: 90px; text-align: right; font-size: 14px; color: #666; }
.qty { display: flex; align-items: center; gap: 10px; }
.qty button { width: 28px; height: 28px; border: 1px solid #e3e6eb; background: #fff; border-radius: 8px; cursor: pointer; font-size: 14px; }
.qty button:disabled { opacity: .4; cursor: not-allowed; }
.qty span { min-width: 24px; text-align: center; font-size: 14px; }
.subtotal { width: 100px; text-align: right; font-size: 15px; font-weight: 700; color: #ff5a3c; }
.del { background: none; border: none; color: #a0a5ae; font-size: 12px; cursor: pointer; }
.del:hover { color: #d9483b; }

.summary { width: 330px; flex-shrink: 0; border-left: 1px solid #f0f0f3; background: #fafbfc; padding: 22px 24px; display: flex; flex-direction: column; }
.summary h3 { margin: 0 0 18px; font-size: 16px; }
.s-row { display: flex; justify-content: space-between; font-size: 13px; color: #666; padding: 9px 0; }
.s-row b { color: #333; }
.muted { color: #a8adb6; font-size: 12px; }
.divider { height: 1px; background: #eceef2; margin: 14px 0; }
.s-total { display: flex; justify-content: space-between; align-items: baseline; }
.s-total span { font-size: 14px; color: #333; }
.s-total b { color: #ff5a3c; font-size: 28px; font-weight: 700; }
.checkout { margin-top: 18px; padding: 14px 0; border: none; border-radius: 12px; background: #ff5a3c; color: #fff; font-size: 16px; font-weight: 600; cursor: pointer; }
.checkout:disabled { background: #ffc6b5; cursor: not-allowed; }
.tips { margin-top: auto; padding-top: 20px; font-size: 11px; color: #a8adb6; line-height: 2; }

.empty { text-align: center; color: #a8adb6; padding: 60px 0; font-size: 14px; }
.empty-state { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 8px; }
.empty-icon { font-size: 56px; }
.empty-title { font-size: 17px; font-weight: 600; color: #333; margin-top: 8px; }
.empty-sub { font-size: 13px; color: #8a8f99; margin-bottom: 16px; }
.primary { background: #ff5a3c; color: #fff; border: none; border-radius: 10px; padding: 11px 30px; font-size: 14px; cursor: pointer; }
.err { color: #d9483b; font-size: 13px; padding: 10px 28px; }
</style>
