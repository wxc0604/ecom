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
const summary = ref(null)
const reviews = ref([])

/** 把「【产品亮点】…【核心参数】…」格式的详情拆成分段 */
const descSections = computed(() => {
  const d = props.product.description || ''
  if (!d.trim()) return []
  return d
    .split(/\n\s*\n/)
    .map((block) => {
      const m = block.match(/^【(.+?)】\s*\n?([\s\S]*)$/)
      return m ? { title: m[1].trim(), body: m[2].trim() } : { title: '', body: block.trim() }
    })
    .filter((s) => s.body)
})

const selected = computed(() => skus.value.find((s) => s.id === skuId.value) || null)
const totalStock = computed(() => skus.value.reduce((s, x) => s + (x.stock || 0), 0))

onMounted(async () => {
  try {
    const [skuRes, sumRes, revRes] = await Promise.all([
      apiFetch(`/api/products/${props.product.id}/skus`),
      apiFetch(`/api/reviews/product/${props.product.id}/summary`),
      apiFetch(`/api/reviews/product/${props.product.id}`),
    ])
    skus.value = await skuRes.json()
    summary.value = sumRes.ok ? await sumRes.json() : null
    reviews.value = revRes.ok ? await revRes.json() : []
    const first = skus.value.find((s) => s.stock > 0)
    skuId.value = first ? first.id : null
  } catch {
    error.value = '规格加载失败'
  } finally {
    loading.value = false
  }
})

/** 星级分布条宽度 */
function barPct(star) {
  if (!summary.value || !summary.value.count) return 0
  const n = (summary.value.distribution && summary.value.distribution[star]) || 0
  return Math.round((n * 100) / summary.value.count)
}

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
          <div class="rating" v-if="summary && summary.count > 0">
            <span class="stars">★★★★★</span>
            <b>{{ summary.avg }}</b>
            <span class="count">好评率 {{ summary.goodRate }}% · {{ summary.count }} 条评价</span>
          </div>
          <div class="stock">{{ totalStock > 0 ? `库存 ${totalStock} 件` : '暂时缺货' }}</div>
        </div>
      </div>

      <div v-if="descSections.length" class="desc">
        <div class="label">商品详情</div>
        <div v-for="(s, i) in descSections" :key="i" class="desc-sec">
          <div v-if="s.title" class="desc-title">{{ s.title }}</div>
          <p>{{ s.body }}</p>
        </div>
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

      <!-- 评价 -->
      <div class="reviews">
        <div class="label">买家评价（{{ reviews.length }}）</div>

        <!-- 评分概览 -->
        <div v-if="summary && summary.count > 0" class="rating-panel">
          <div class="rp-left">
            <div class="rp-avg">{{ summary.avg }}</div>
            <div class="rp-stars">★★★★★</div>
            <div class="rp-count">{{ summary.count }} 条评价</div>
          </div>
          <div class="rp-right">
            <div class="rp-good">好评率 <b>{{ summary.goodRate }}%</b></div>
            <div v-for="s in [5, 4, 3, 2, 1]" :key="s" class="bar-row">
              <span class="bar-label">{{ s }} 星</span>
              <div class="bar"><i :style="{ width: barPct(s) + '%' }"></i></div>
              <span class="bar-num">{{ (summary.distribution && summary.distribution[s]) || 0 }}</span>
            </div>
          </div>
        </div>
        <div v-if="!reviews.length" class="no-review">还没有评价，购买后可以来评价哦～</div>
        <div v-for="r in reviews" :key="r.id" class="review">
          <div class="review-top">
            <span class="r-user">{{ r.userNickname }}</span>
            <span class="r-stars">{{ '★'.repeat(r.score) }}{{ '☆'.repeat(5 - r.score) }}</span>
            <span class="r-spec">{{ r.spec }}</span>
          </div>
          <div v-if="r.content" class="r-content">{{ r.content }}</div>
          <div v-if="r.images && r.images.length" class="r-images">
            <img v-for="(u, i) in r.images" :key="i" :src="u" />
          </div>
          <div v-if="r.merchantReply" class="r-reply">
            <b>商家回复：</b>{{ r.merchantReply }}
          </div>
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
.rating { display: flex; align-items: center; gap: 6px; margin-top: 10px; font-size: 13px; }
.rating .stars { color: #ffb800; letter-spacing: 1px; }
.rating b { color: #ff9f1c; }
.rating .count { color: #8a8f99; font-size: 12px; }
.reviews { margin-top: 18px; border-top: 1px dashed #f0f0f3; padding-top: 14px; }
.rating-panel { display: flex; gap: 24px; background: #fafbfc; border-radius: 10px; padding: 14px 16px; margin-bottom: 12px; }
.rp-left { text-align: center; width: 96px; flex-shrink: 0; }
.rp-avg { font-size: 30px; font-weight: 700; color: #ff9f1c; line-height: 1.1; }
.rp-stars { color: #ffb800; letter-spacing: 1px; font-size: 12px; }
.rp-count { font-size: 11px; color: #8a8f99; margin-top: 4px; }
.rp-right { flex: 1; }
.rp-good { font-size: 13px; color: #555; margin-bottom: 8px; }
.rp-good b { color: #ff5a3c; }
.bar-row { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.bar-label { width: 34px; font-size: 11px; color: #8a8f99; }
.bar { flex: 1; height: 6px; background: #eceef2; border-radius: 999px; overflow: hidden; }
.bar i { display: block; height: 100%; background: #ffb800; border-radius: 999px; }
.bar-num { width: 26px; text-align: right; font-size: 11px; color: #8a8f99; }
.no-review { font-size: 12px; color: #a8adb6; padding: 10px 0; }
.review { padding: 10px 0; border-bottom: 1px solid #f7f8fa; }
.review:last-child { border-bottom: none; }
.review-top { display: flex; align-items: center; gap: 10px; font-size: 12px; }
.r-user { font-weight: 600; color: #333; }
.r-stars { color: #ffb800; letter-spacing: 1px; }
.r-spec { color: #a8adb6; }
.r-content { font-size: 13px; color: #444; line-height: 1.7; margin-top: 6px; }
.r-images { display: flex; gap: 6px; margin-top: 8px; }
.r-images img { width: 64px; height: 64px; object-fit: cover; border-radius: 6px; }
.r-reply { margin-top: 8px; background: #fafbfc; border-radius: 6px; padding: 8px 10px; font-size: 12px; color: #666; line-height: 1.6; }
.r-reply b { color: #ff5a3c; }
.desc { margin-top: 20px; border-top: 1px dashed #f0f0f3; padding-top: 14px; }
.desc-sec { margin-bottom: 14px; }
.desc-sec:last-child { margin-bottom: 0; }
.desc-title {
  font-size: 13px;
  font-weight: 600;
  color: #333;
  padding-left: 8px;
  border-left: 3px solid #ff5a3c;
  margin-bottom: 6px;
}
.desc p { font-size: 13px; color: #555; line-height: 1.9; margin: 0; white-space: pre-wrap; }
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
