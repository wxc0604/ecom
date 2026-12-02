<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch, authStore, rankStore } from '../store'

const favorited = ref(false)
const shop = ref(null)
const reviewTab = ref('comments') // comments | rating

/** 该商品上过的榜单（首页聚合的榜单数据） */
const badges = computed(() => {
  const list = []
  const at = (arr) => arr.findIndex((p) => p.id === props.product.id)
  const h = at(rankStore.hot)
  const g = at(rankStore.good)
  const n = at(rankStore.newest)
  if (h >= 0) list.push({ text: `🔥 热销 TOP${h + 1}`, cls: 'hot' })
  if (g >= 0) list.push({ text: `⭐ 好评 TOP${g + 1}`, cls: 'good' })
  if (n >= 0) list.push({ text: `🆕 新品 TOP${n + 1}`, cls: 'new' })
  return list
})

const props = defineProps({
  product: { type: Object, required: true },
})
const emit = defineEmits(['close', 'buy', 'added', 'need-login', 'open-product'])

const similar = ref([])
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

  // 店铺信息（含粉丝数 / 是否已关注）
  if (props.product.shopId) {
    try {
      const r = await apiFetch(`/api/shops/${props.product.shopId}`)
      if (r.ok) shop.value = await r.json()
    } catch {
      /* 忽略 */
    }
  }

  // 看了又看：向量相似 + 同品类兜底
  try {
    const r = await apiFetch(`/api/recommendations/similar/${props.product.id}?limit=6`)
    if (r.ok) similar.value = await r.json()
  } catch {
    /* 忽略 */
  }

  // 登录用户：记录浏览足迹 + 查询收藏状态
  if (authStore.token) {
    apiFetch(`/api/user/history/${props.product.id}`, { method: 'POST' }).catch(() => {})
    try {
      const r = await apiFetch(`/api/user/favorites/${props.product.id}`)
      if (r.ok) favorited.value = (await r.json()).favorited
    } catch {
      /* 忽略 */
    }
  }
})

async function toggleFollow() {
  if (!authStore.token) {
    emit('need-login')
    return
  }
  try {
    const res = await apiFetch(`/api/shops/${shop.value.id}/follow`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')
    shop.value.followed = body.followed
    shop.value.followers = body.followers
  } catch (e) {
    error.value = e.message
  }
}

async function toggleFavorite() {
  if (!authStore.token) {
    emit('need-login')
    return
  }
  try {
    const res = await apiFetch(`/api/user/favorites/${props.product.id}`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')
    favorited.value = body.favorited
  } catch (e) {
    error.value = e.message
  }
}

/** 星级分布条宽度 */
function barPct(star) {
  if (!summary.value || !summary.value.count) return 0
  const n = (summary.value.distribution && summary.value.distribution[star]) || 0
  return Math.round((n * 100) / summary.value.count)
}

/** 立即购买：带着已选规格直接进收银台 */
function goBuy() {
  if (!selected.value) return
  if (!authStore.token) {
    emit('need-login')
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

async function addToCart() {
  if (!authStore.token) {
    emit('need-login')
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

      <!-- 上半部分：左图 + 右信息 -->
      <div class="hero">
        <div class="gallery">
          <img :src="product.coverUrl" :alt="product.name" class="main-img" />
        </div>

        <div class="buy-box">
          <div v-if="badges.length" class="badges">
            <span v-for="b in badges" :key="b.text" class="rbadge" :class="b.cls">{{ b.text }}</span>
          </div>
          <h1 class="name">{{ product.name }}</h1>
          <div class="tags">
            <span class="tag">{{ product.category }}</span>
            <span v-if="product.brand" class="tag">{{ product.brand }}</span>
          </div>

          <div class="price-box">
            <span class="price">¥{{ product.price }}</span>
            <span class="sold">已售 {{ product.soldCount || 0 }} 件</span>
          </div>

          <div class="meta-line">
            <span class="m-score">★ {{ summary?.avg ?? '-' }}</span>
            <span>好评率 {{ summary?.goodRate ?? 0 }}%</span>
            <span>{{ reviews.length }} 条评价</span>
            <span>{{ totalStock > 0 ? `库存 ${totalStock} 件` : '暂时缺货' }}</span>
          </div>

          <div class="points">{{ product.sellingPoints }}</div>

          <div class="field">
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
          </div>

          <div class="field">
            <div class="label">数量</div>
            <div class="qty">
              <button :disabled="qty <= 1" @click="qty--">−</button>
              <span>{{ qty }}</span>
              <button :disabled="!selected || qty >= selected.stock" @click="qty++">+</button>
            </div>
          </div>

          <div v-if="shop" class="shop-row">
            <div class="shop-avatar">{{ shop.name?.slice(0, 1) }}</div>
            <div class="shop-info">
              <div class="shop-name">{{ shop.name }}</div>
              <div class="shop-sub">{{ shop.followers }} 粉丝 · {{ shop.productCount }} 件在售</div>
            </div>
            <button class="follow-btn" :class="{ on: shop.followed }" @click="toggleFollow">
              {{ shop.followed ? '已关注' : '+ 关注' }}
            </button>
          </div>

          <div class="actions">
            <button class="fav-btn" :class="{ on: favorited }" @click="toggleFavorite">
              {{ favorited ? '♥ 已收藏' : '♡ 收藏' }}
            </button>
            <button class="cart-btn" @click="addToCart">加入购物车</button>
            <button class="buy-btn" @click="goBuy">立即购买</button>
          </div>

          <div v-if="error" class="err">{{ error }}</div>
        </div>
      </div>

      <!-- 下半部分：详情 + 评价 -->
      <div v-if="descSections.length" class="desc">
        <div class="label">商品详情</div>
        <div v-for="(s, i) in descSections" :key="i" class="desc-sec">
          <div v-if="s.title" class="desc-title">{{ s.title }}</div>
          <p>{{ s.body }}</p>
        </div>
      </div>

      <!-- 评价 -->
      <div class="reviews">
        <div class="review-head">
          <div class="review-tabs">
            <button :class="{ on: reviewTab === 'comments' }" @click="reviewTab = 'comments'">
              买家评论（{{ reviews.length }}）
            </button>
            <button :class="{ on: reviewTab === 'rating' }" @click="reviewTab = 'rating'">
              评分统计
            </button>
          </div>
          <div v-if="summary && summary.count > 0" class="head-score">
            <span class="hs-stars">★★★★★</span>
            <b>{{ summary.avg }}</b>
            <span class="hs-good">好评率 {{ summary.goodRate }}%</span>
          </div>
        </div>

        <!-- 评分统计 -->
        <div v-if="reviewTab === 'rating'">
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
          <div v-else class="no-review">还没有评分数据</div>
        </div>

        <!-- 评论列表 -->
        <div v-else>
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
      </div>

      <!-- 看了又看 -->
      <div v-if="similar.length" class="similar">
        <div class="label">看了又看</div>
        <div class="similar-row">
          <button v-for="p in similar" :key="p.id" class="sim-card" @click="emit('open-product', p)">
            <img :src="p.coverUrl" :alt="p.name" loading="lazy" />
            <div class="sim-name">{{ p.name }}</div>
            <div class="sim-meta">
              <span class="sim-price">¥{{ p.price }}</span>
              <span v-if="p.recommendReason" class="sim-reason">{{ p.recommendReason }}</span>
            </div>
          </button>
        </div>
      </div>

    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2000; }
.dialog {
  position: relative;
  width: 96vw;
  max-width: 1440px;
  height: 92vh;
  overflow-y: auto;
  background: #fff;
  border-radius: 20px;
  padding: 34px 48px 0;
  box-shadow: 0 30px 80px rgba(0,0,0,.3);
}
.x { position: absolute; right: 14px; top: 12px; background: none; border: none; font-size: 16px; color: #b0b5bd; cursor: pointer; }
/* ---------- 上半部分：左图右信息 ---------- */
.hero { display: flex; gap: 48px; align-items: flex-start; }
/* 标题自带 margin 会让右侧整体下移，去掉后与左图顶边对齐 */
.gallery { flex-shrink: 0; }
.main-img {
  width: 480px;
  height: 480px;
  object-fit: cover;
  border-radius: 18px;
  background: #f7f8fa;
  display: block;
}
.buy-box { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.badges { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 10px; }
.rbadge { font-size: 12px; font-weight: 600; color: #fff; border-radius: 6px; padding: 4px 10px; }
.rbadge.hot { background: #ff5a3c; }
.rbadge.good { background: #ff9f1c; }
.rbadge.new { background: #4c6ef5; }
.buy-box .name { margin: 0; font-size: 26px; font-weight: 700; line-height: 1.4; padding-right: 40px; }
.buy-box .tags { margin: 12px 0 0; }
.price-box {
  display: flex;
  align-items: baseline;
  gap: 18px;
  background: linear-gradient(135deg, #fff6f2, #fff);
  border: 1px solid #ffe0d5;
  border-radius: 14px;
  padding: 18px 22px;
  margin: 18px 0 14px;
}
.price-box .price { color: #ff5a3c; font-size: 38px; font-weight: 700; }
.price-box .sold { color: #8a8f99; font-size: 13px; }
.meta-line { display: flex; gap: 22px; font-size: 13px; color: #8a8f99; flex-wrap: wrap; }
.meta-line .m-score { color: #ff9f1c; font-weight: 600; }
.field { margin-top: 18px; }
.actions { display: flex; gap: 12px; margin-top: 24px; }
.fav-btn, .cart-btn, .buy-btn {
  border-radius: 12px;
  padding: 15px 0;
  font-size: 15px;
  cursor: pointer;
  transition: all .15s;
}
.fav-btn {
  flex: 0 0 130px;
  background: #fff;
  border: 1px solid #e3e6eb;
  color: #666;
}
.fav-btn:hover { border-color: #ffb39c; color: #ff5a3c; }
.fav-btn.on { border-color: #ff5a3c; color: #ff5a3c; background: #fff6f2; }
.cart-btn {
  flex: 1;
  background: #fff;
  border: 1px solid #ff5a3c;
  color: #ff5a3c;
  font-weight: 600;
}
.cart-btn:hover { background: #fff6f2; }
.buy-btn {
  flex: 1;
  background: #ff5a3c;
  border: 1px solid #ff5a3c;
  color: #fff;
  font-weight: 600;
}
.buy-btn:hover { background: #f04a2c; }
.top { display: flex; gap: 30px; }
.top img { width: 420px; height: 420px; object-fit: cover; border-radius: 18px; flex-shrink: 0; background: #f7f8fa; }
.meta { flex: 1; display: flex; flex-direction: column; padding-top: 4px; }
.name { font-size: 24px; font-weight: 700; line-height: 1.4; padding-right: 90px; }
.tags { display: flex; gap: 8px; margin: 14px 0; }
.tag { font-size: 12px; color: #8a8f99; background: #f4f5f7; border-radius: 6px; padding: 4px 10px; }
.price { color: #ff5a3c; font-size: 32px; font-weight: 700; }
.points { font-size: 14px; color: #666; margin-top: 12px; line-height: 1.8; }
.stock { font-size: 12px; color: #22b573; margin-top: auto; }
.rating { display: flex; align-items: center; gap: 6px; margin-top: 10px; font-size: 13px; }
.rating .stars { color: #ffb800; letter-spacing: 1px; }
.rating b { color: #ff9f1c; }
.rating .count { color: #8a8f99; font-size: 12px; }
.reviews { margin-top: 22px; border-top: 1px dashed #f0f0f3; padding-top: 18px; }
.review-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; flex-wrap: wrap; gap: 12px; }
.review-tabs { display: flex; gap: 10px; }
.review-tabs button {
  border: 1px solid #e3e6eb;
  background: #fff;
  color: #666;
  border-radius: 999px;
  padding: 9px 20px;
  font-size: 14px;
  cursor: pointer;
  transition: all .15s;
}
.review-tabs button:hover { border-color: #ffb39c; color: #ff5a3c; }
.review-tabs button.on { background: #ff5a3c; border-color: #ff5a3c; color: #fff; font-weight: 600; }
.head-score { display: flex; align-items: center; gap: 8px; font-size: 13px; }
.head-score .hs-stars { color: #ffb800; letter-spacing: 1px; }
.head-score b { color: #ff9f1c; font-size: 16px; }
.head-score .hs-good { color: #8a8f99; }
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
.shop-row { display: flex; align-items: center; gap: 12px; margin-top: 18px; padding: 12px 14px; background: #fafbfc; border-radius: 10px; }
.shop-avatar { width: 40px; height: 40px; border-radius: 10px; background: linear-gradient(135deg,#ff8a6a,#ff5a3c); color: #fff; display: flex; align-items: center; justify-content: center; font-weight: 600; }
.shop-info { flex: 1; }
.shop-name { font-size: 14px; font-weight: 600; }
.shop-sub { font-size: 11px; color: #8a8f99; margin-top: 3px; }
.follow-btn { border: 1px solid #ff5a3c; background: #fff; color: #ff5a3c; border-radius: 999px; padding: 11px 26px; font-size: 14px; font-weight: 600; cursor: pointer; transition: all .15s; }
.follow-btn:hover { background: #fff6f2; }
.follow-btn.on { background: #fff6f2; }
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
.desc p { font-size: 14px; color: #555; line-height: 2; margin: 0; white-space: pre-wrap; }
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
.foot {
  display: flex;
  gap: 14px;
  margin: 24px -48px 0;
  padding: 16px 48px;
  border-top: 1px solid #f0f0f3;
  background: #fff;
  position: sticky;
  bottom: 0;
  z-index: 5;
}
.ghost, .primary { flex: 1; padding: 14px 0; border-radius: 12px; font-size: 15px; cursor: pointer; }
.ghost { background: #fff; border: 1px solid #ffd0c0; color: #ff5a3c; }
.primary { background: #ff5a3c; border: none; color: #fff; }
.primary:disabled, .ghost:disabled { opacity: .55; cursor: not-allowed; }
/* ---------- 看了又看 ---------- */
.similar { margin-top: 22px; border-top: 1px dashed #f0f0f3; padding: 4px 0 34px; }
.similar-row { display: flex; gap: 14px; overflow-x: auto; padding-bottom: 6px; }
.sim-card {
  flex: 0 0 150px;
  border: 1px solid #f0f1f3;
  background: #fff;
  border-radius: 12px;
  padding: 0 0 10px;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  transition: box-shadow .15s, transform .15s;
}
.sim-card:hover { box-shadow: 0 8px 24px rgba(0,0,0,.08); transform: translateY(-2px); }
.sim-card img { width: 100%; height: 110px; object-fit: cover; display: block; background: #f7f8fa; }
.sim-name {
  font-size: 13px;
  color: #333;
  line-height: 1.4;
  height: 36px;
  padding: 8px 10px 0;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.sim-meta { display: flex; align-items: center; justify-content: space-between; gap: 6px; padding: 6px 10px 0; }
.sim-price { color: #ff5a3c; font-weight: 700; font-size: 13px; }
.sim-reason { font-size: 10px; color: #6a7fd6; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
</style>
