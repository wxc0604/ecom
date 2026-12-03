<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { apiFetch, authStore, rankStore } from '../store'

const favorited = ref(false)
const shop = ref(null)
const reviewTab = ref('comments') // comments | rating
const dialog = ref(null)
const introSection = ref(null)
const reviewSection = ref(null)
const similarSection = ref(null)

/** 该商品上过的榜单（首页聚合的榜单数据） */
const badges = computed(() => {
  const list = []
  const at = (arr) => arr.findIndex((p) => p.id === props.product.id)
  const h = at(rankStore.hot)
  const g = at(rankStore.good)
  const n = at(rankStore.newest)
  if (h >= 0) list.push(`热销第 ${h + 1} 名`)
  if (g >= 0) list.push(`好评第 ${g + 1} 名`)
  if (n >= 0) list.push(`新品第 ${n + 1} 名`)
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
const skuCover = computed(() => selected.value?.coverUrl?.trim())
const failedCover = ref('')
const mainImage = computed(() => skuCover.value && skuCover.value !== failedCover.value ? skuCover.value : props.product.coverUrl)

function useProductCover() {
  if (mainImage.value === skuCover.value) failedCover.value = skuCover.value
}
const sellingPoints = computed(() => [...new Set((props.product.sellingPoints || '').split(/[,，]/).map(text => text.trim()).filter(Boolean))])

function selectSku(sku) {
  skuId.value = sku.id
  qty.value = Math.min(qty.value, sku.stock)
}

onBeforeUnmount(() => dialog.value.close())

onMounted(async () => {
  dialog.value.showModal()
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
    product: { ...props.product, coverUrl: mainImage.value },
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
  <dialog ref="dialog" class="product-detail-dialog dialog" aria-labelledby="detail-name" @cancel.prevent="emit('close')" @keydown.esc.prevent.stop="emit('close')" @click.self="emit('close')">
    <header class="detail-bar">
      <nav aria-label="商品详情导航">
        <button type="button" class="overview-link" @click="dialog?.scrollTo({ top: 0 })">商品概览</button>
        <button v-if="descSections.length" type="button" @click="introSection?.scrollIntoView({ block: 'start' })">商品介绍</button>
        <button type="button" @click="reviewSection?.scrollIntoView({ block: 'start' })">买家评价</button>
        <button v-if="similar.length" type="button" @click="similarSection?.scrollIntoView({ block: 'start' })">看了又看</button>
      </nav>
      <button class="x" type="button" aria-label="关闭商品详情" @click="emit('close')">×</button>
    </header>

    <div class="detail-body">
      <div class="hero">
        <div class="gallery">
          <img :key="mainImage" :src="mainImage" :alt="product.name" class="main-img" decoding="async" @error="useProductCover" />
          <div v-if="shop" class="shop-row">
            <span class="shop-avatar" aria-hidden="true">{{ shop.name?.slice(0, 1) }}</span>
            <div class="shop-info">
              <div class="shop-name">{{ shop.name }}</div>
              <div class="shop-sub">{{ shop.followers }} 粉丝 · {{ shop.productCount }} 件在售</div>
            </div>
            <button class="follow-btn" type="button" :aria-pressed="!!shop.followed" @click="toggleFollow">
              {{ shop.followed ? '已关注' : '+ 关注' }}
            </button>
          </div>
        </div>

        <section class="buy-box" aria-labelledby="detail-name">
          <div class="product-meta">
            <span v-if="product.category">{{ product.category }}</span>
            <span v-if="product.brand">{{ product.brand }}</span>
            <span v-for="badge in badges" :key="badge" class="rank-badge">{{ badge }}</span>
          </div>
          <h1 id="detail-name" class="name" tabindex="-1" autofocus>{{ product.name }}</h1>

          <div v-if="summary?.count" class="meta-line">
            <span class="m-score"><span aria-hidden="true">★</span> {{ summary.avg }} 分</span>
            <span>好评率 {{ summary.goodRate }}%</span>
            <button type="button" @click="reviewSection?.scrollIntoView({ block: 'start' })">{{ summary.count }} 条评价</button>
          </div>

          <div class="price-box">
            <span class="price" aria-live="polite"><span>¥</span>{{ selected?.price ?? product.price }}</span>
            <span class="sold">已售 {{ product.soldCount || 0 }} 件</span>
          </div>

          <ul v-if="sellingPoints.length" class="points" aria-label="商品卖点">
            <li v-for="point in sellingPoints" :key="point">{{ point }}</li>
          </ul>

          <fieldset class="field">
            <legend>选择规格</legend>
            <div v-if="loading" class="field-note" role="status">正在加载规格…</div>
            <div v-else-if="skus.length" class="spec-list">
              <button
                v-for="sku in skus"
                :key="sku.id"
                type="button"
                class="spec"
                :aria-pressed="sku.id === skuId"
                :disabled="sku.stock <= 0"
                @click="selectSku(sku)"
              >
                <span>{{ sku.spec }}</span>
                <small>{{ sku.stock > 0 ? `剩 ${sku.stock} 件` : '缺货' }}</small>
              </button>
            </div>
            <div v-else-if="!error" class="field-note">暂无可选规格</div>
          </fieldset>

          <div class="quantity-row">
            <span class="quantity-label">数量</span>
            <div class="qty" role="group" aria-label="购买数量">
              <button type="button" aria-label="减少数量" :disabled="qty <= 1" @click="qty--">−</button>
              <span>{{ qty }}</span>
              <button type="button" aria-label="增加数量" :disabled="!selected || qty >= selected.stock" @click="qty++">+</button>
            </div>
          </div>

          <div class="actions">
            <button class="fav-btn" type="button" :aria-pressed="favorited" @click="toggleFavorite">
              <span aria-hidden="true">{{ favorited ? '♥' : '♡' }}</span> {{ favorited ? '已收藏' : '收藏' }}
            </button>
            <button class="cart-btn" type="button" :disabled="!selected" @click="addToCart">加入购物车</button>
            <button class="buy-btn" type="button" :disabled="!selected" @click="goBuy">立即购买</button>
          </div>
          <div v-if="error" class="err" role="alert">{{ error }}</div>
        </section>
      </div>

      <section v-if="descSections.length" ref="introSection" class="detail-section desc" aria-labelledby="intro-title">
        <h2 id="intro-title">商品介绍</h2>
        <div class="desc-grid">
          <article v-for="(section, i) in descSections" :key="i" class="desc-sec">
            <h3 v-if="section.title" class="desc-title">{{ section.title }}</h3>
            <p>{{ section.body }}</p>
          </article>
        </div>
      </section>

      <section ref="reviewSection" class="detail-section reviews" aria-labelledby="reviews-title">
        <div class="review-head">
          <h2 id="reviews-title">买家评价</h2>
          <div class="review-tabs" role="group" aria-label="评价展示方式">
            <button type="button" :aria-pressed="reviewTab === 'comments'" @click="reviewTab = 'comments'">
              评论（{{ summary?.count ?? reviews.length }}）
            </button>
            <button type="button" :aria-pressed="reviewTab === 'rating'" @click="reviewTab = 'rating'">评分统计</button>
          </div>
        </div>

        <div v-if="reviewTab === 'rating'">
          <div v-if="summary?.count" class="rating-panel">
            <div class="rp-left">
              <div class="rp-avg">{{ summary.avg }}<small> / 5</small></div>
              <div class="rp-count">{{ summary.count }} 条评价</div>
            </div>
            <div class="rp-right">
              <div class="rp-good">好评率 <b>{{ summary.goodRate }}%</b></div>
              <div v-for="star in [5, 4, 3, 2, 1]" :key="star" class="bar-row">
                <span>{{ star }} 星</span>
                <div class="bar" aria-hidden="true"><i :style="{ width: barPct(star) + '%' }"></i></div>
                <span>{{ summary.distribution?.[star] ?? 0 }} 条</span>
              </div>
            </div>
          </div>
          <p v-else class="no-review">暂无评分</p>
        </div>

        <div v-else>
          <p v-if="!reviews.length" class="no-review">暂无买家评价</p>
          <article v-for="review in reviews" :key="review.id" class="review">
            <div class="review-top">
              <span class="r-user">{{ review.userNickname }}</span>
              <span class="r-stars"><span aria-hidden="true">★</span> {{ review.score }} 分</span>
              <span v-if="review.spec" class="r-spec">{{ review.spec }}</span>
            </div>
            <p v-if="review.content" class="r-content">{{ review.content }}</p>
            <div v-if="review.images?.length" class="r-images">
              <img v-for="(url, i) in review.images" :key="i" :src="url" alt="买家晒单" loading="lazy" />
            </div>
            <div v-if="review.merchantReply" class="r-reply"><b>商家回复：</b>{{ review.merchantReply }}</div>
          </article>
        </div>
      </section>

      <section v-if="similar.length" ref="similarSection" class="detail-section similar" aria-labelledby="similar-title">
        <h2 id="similar-title">看了又看</h2>
        <div class="similar-row">
          <button v-for="item in similar" :key="item.id" class="sim-card" type="button" @click="emit('open-product', item)">
            <img :src="item.coverUrl" alt="" loading="lazy" />
            <span class="sim-name" :title="item.name">{{ item.name }}</span>
            <span class="sim-meta">
              <span class="sim-price">¥{{ item.price }}</span>
              <span v-if="item.recommendReason" class="sim-reason" :title="item.recommendReason">{{ item.recommendReason }}</span>
            </span>
          </button>
        </div>
      </section>
    </div>
  </dialog>
</template>

<style scoped>
.dialog {
  --ink: #172a47;
  --muted: #50637d;
  --accent: #244e87;
  --border: #d8e3ef;
  --tint: #edf4fb;
  width: min(1160px, calc(100% - 48px));
  max-width: none;
  min-width: 0;
  max-height: calc(100dvh - 48px);
  padding: 0;
  overflow: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: #a4b6cb transparent;
  border: 1px solid #d4e1ef;
  border-radius: 22px;
  background: #fff;
  color: var(--ink);
  box-shadow: 0 24px 80px #0d1c3d50;
}

.dialog::backdrop { background: #172a45a6; backdrop-filter: blur(4px); }

.detail-bar {
  position: sticky;
  top: 0;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 63px;
  padding: 8px clamp(16px, 3.2vw, 40px);
  border-bottom: 1px solid var(--border);
  background: #f1f6fc;
}

.detail-bar nav { display: flex; flex-wrap: wrap; gap: 2px 8px; }
.detail-bar nav button, .meta-line button {
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--muted);
  font: inherit;
  font-size: 14px;
  cursor: pointer;
}

.detail-bar nav button { min-height: 36px; padding: 0 10px; }
.detail-bar nav button:hover { background: #e2edf9; color: var(--accent); }
.detail-bar nav .overview-link { padding-left: 0; color: var(--ink); font-weight: 730; }
.x {
  flex: 0 0 36px;
  height: 36px;
  padding: 0;
  border: 1px solid var(--border);
  border-radius: 50%;
  background: #fff;
  color: var(--ink);
  font: inherit;
  font-size: 22px;
  line-height: 1;
  cursor: pointer;
}

.x:hover { background: #e2edf9; }
.detail-body { padding: 28px clamp(16px, 3.2vw, 40px) 38px; }
.hero { display: grid; grid-template-columns: minmax(0, .88fr) minmax(0, 1fr); gap: clamp(24px, 4vw, 46px); }
.gallery, .buy-box { min-width: 0; }
.main-img {
  display: block;
  width: 100%;
  aspect-ratio: 1;
  max-height: min(460px, 57vh);
  object-fit: contain;
  border: 1px solid var(--border);
  border-radius: 16px;
  background: #f1f5fa;
}

.product-meta, .meta-line, .points, .spec-list, .quantity-row, .actions, .shop-row, .review-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}

.product-meta { gap: 8px; min-height: 24px; color: var(--muted); font-size: 13px; }
.rank-badge { padding: 3px 8px; border-radius: 6px; background: #e6effa; color: #244b7e; font-size: 12px; }
.name { margin: 9px 0 0; font-size: clamp(26px, 3vw, 36px); font-weight: 760; line-height: 1.25; overflow-wrap: anywhere; }
.meta-line { gap: 6px 14px; margin-top: 9px; color: var(--muted); font-size: 13px; }
.m-score { color: #254b82; font-weight: 700; }
.meta-line button { padding: 0; color: var(--accent); text-decoration: underline; text-underline-offset: 3px; font-size: inherit; }

.price-box { display: flex; align-items: baseline; justify-content: space-between; flex-wrap: wrap; gap: 8px 14px; margin: 17px 0 13px; padding: 12px 16px; border-radius: 12px; background: var(--tint); }
.price { color: #183e75; font-size: 36px; font-weight: 780; line-height: 1.2; font-variant-numeric: tabular-nums; }
.price span { margin-right: 3px; font-size: 21px; }
.sold { color: var(--muted); font-size: 13px; }
.points { gap: 6px; margin: 0 0 17px; padding: 0; list-style: none; }
.points li { padding: 4px 9px; border: 1px solid var(--border); border-radius: 100px; background: #f8faff; color: #405a7b; font-size: 12px; }

.field { min-width: 0; margin: 15px 0 12px; padding: 0; border: 0; }
.field legend, .quantity-label { margin-bottom: 8px; padding: 0; font-size: 14px; font-weight: 730; }
.field-note { color: var(--muted); font-size: 14px; }
.spec-list { gap: 8px; }
.spec {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-height: 48px;
  max-width: 100%;
  padding: 6px 11px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: #fff;
  color: var(--ink);
  font: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.spec small { color: var(--muted); font-size: 11px; }
.spec[aria-pressed='true'] { border-color: #4775ae; background: var(--tint); color: #16437d; }
.spec:disabled { background: #f5f7fa; color: #69768a; cursor: not-allowed; }
.quantity-row { gap: 12px; margin-top: 16px; }
.quantity-label { margin: 0; }
.qty { display: inline-grid; grid-template-columns: 36px minmax(34px, auto) 36px; align-items: center; overflow: hidden; border: 1px solid var(--border); border-radius: 9px; text-align: center; font-size: 14px; }
.qty button { height: 35px; padding: 0; border: 0; background: #f0f5fb; color: var(--ink); font: inherit; font-size: 17px; cursor: pointer; }
.qty button:disabled { color: #66788e; cursor: not-allowed; }
.qty button:focus-visible { outline-offset: -3px; }

.actions { gap: 8px; margin-top: 20px; }
.actions button, .follow-btn, .review-tabs button {
  min-height: 42px;
  padding: 0 12px;
  border: 1px solid #b9cde3;
  border-radius: 10px;
  background: #fff;
  color: var(--accent);
  font: inherit;
  font-size: 14px;
  font-weight: 680;
  cursor: pointer;
}

.actions button { min-height: 46px; }
.actions .cart-btn, .actions .buy-btn { flex: 1 0 auto; }
.actions .buy-btn { border-color: var(--accent); background: var(--accent); color: #fff; }
.actions .buy-btn:not(:disabled):hover { background: #173a6c; }
.actions button:not(.buy-btn):not(:disabled):hover, .follow-btn:hover, .review-tabs button:hover { background: #f0f6fd; }
.actions [aria-pressed='true'], .follow-btn[aria-pressed='true'], .review-tabs [aria-pressed='true'] { border-color: #7699c5; background: var(--tint); }
.actions button:disabled { border-color: var(--border); background: #e9eef5; color: #596b82; cursor: not-allowed; }
.err { margin-top: 10px; color: #9a2827; font-size: 14px; }

.shop-row { gap: 10px; margin-top: 12px; padding: 10px 12px; border: 1px solid var(--border); border-radius: 11px; background: #f7faff; }
.shop-avatar { display: grid; place-items: center; width: 38px; height: 38px; border-radius: 9px; background: #dceafa; color: #254b7c; font-weight: 750; }
.shop-info { flex: 1; min-width: 0; }
.shop-name { font-size: 14px; font-weight: 710; overflow-wrap: anywhere; }
.shop-sub { margin-top: 3px; color: var(--muted); font-size: 12px; }
.follow-btn { min-height: 34px; padding: 0 10px; font-size: 12px; }

.detail-section { margin-top: 28px; padding-top: 23px; border-top: 1px solid var(--border); scroll-margin-top: 63px; }
.detail-section h2 { margin: 0 0 13px; font-size: 22px; font-weight: 760; }
.desc-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.desc-sec { min-width: 0; padding: 14px 16px; border: 1px solid var(--border); border-radius: 12px; background: #f7faff; }
.desc-sec:only-child { grid-column: 1 / -1; }
.desc-title { margin: 0 0 5px; color: #204678; font-size: 15px; }
.desc-sec p { margin: 0; color: #405570; font-size: 14px; line-height: 1.75; overflow-wrap: anywhere; white-space: pre-wrap; }

.review-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 12px; }
.review-head h2 { margin: 0; }
.review-tabs { display: flex; flex-wrap: wrap; gap: 6px; }
.review-tabs button { min-height: 34px; border-radius: 8px; font-size: 13px; }
.no-review { margin: 0; padding: 14px 15px; border-radius: 10px; background: #f4f8fd; color: var(--muted); font-size: 14px; }
.review { padding: 13px 0; border-bottom: 1px solid #e8eef5; }
.review:last-child { border-bottom: 0; }
.review-top { gap: 8px 12px; font-size: 13px; }
.r-user, .r-stars { font-weight: 700; }
.r-stars { color: var(--accent); }
.r-spec { color: var(--muted); }
.r-content { margin: 8px 0 0; color: #344964; font-size: 14px; line-height: 1.65; overflow-wrap: anywhere; }
.r-images { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 9px; }
.r-images img { width: 64px; height: 64px; border-radius: 7px; object-fit: cover; }
.r-reply { margin-top: 9px; padding: 8px 10px; border-radius: 7px; background: var(--tint); color: #3b5575; font-size: 13px; line-height: 1.55; overflow-wrap: anywhere; }
.rating-panel { display: grid; grid-template-columns: minmax(90px, .25fr) minmax(0, 1fr); gap: 20px; padding: 16px; border: 1px solid var(--border); border-radius: 12px; background: #f7faff; }
.rp-left { text-align: center; }
.rp-avg { color: var(--accent); font-size: 30px; font-weight: 760; }
.rp-avg small, .rp-count, .rp-good { color: var(--muted); font-size: 13px; }
.rp-good b { color: var(--accent); }
.bar-row { display: grid; grid-template-columns: 30px minmax(0, 1fr) 34px; align-items: center; gap: 8px; margin-top: 5px; color: var(--muted); font-size: 12px; }
.bar { height: 6px; overflow: hidden; border-radius: 100px; background: #e1ebf7; }
.bar i { display: block; height: 100%; border-radius: inherit; background: #537fb4; }

.similar-row { display: grid; grid-auto-flow: column; grid-auto-columns: minmax(145px, 1fr); gap: 10px; overflow-x: auto; padding: 3px 3px 8px; }
.sim-card { display: grid; gap: 6px; min-width: 0; padding: 0 0 9px; overflow: hidden; border: 1px solid var(--border); border-radius: 11px; background: #fff; color: var(--ink); font: inherit; text-align: left; cursor: pointer; }
.sim-card:hover { border-color: #7799c3; }
.sim-card img { display: block; width: 100%; height: 118px; object-fit: contain; background: #f0f5fa; }
.sim-name { margin: 0 9px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.sim-meta { display: flex; align-items: baseline; gap: 6px; padding: 0 9px; }
.sim-price { color: var(--accent); font-size: 13px; font-weight: 720; }
.sim-reason { min-width: 0; margin-left: auto; overflow: hidden; color: var(--muted); text-overflow: ellipsis; white-space: nowrap; font-size: 11px; }
button:focus-visible { outline: 2px solid #2c5f9b; outline-offset: 2px; }

@media (max-width: 720px) {
  .dialog { width: calc(100% - 16px); max-height: calc(100dvh - 16px); }
  .hero, .desc-grid { grid-template-columns: 1fr; }
  .main-img { max-height: 45dvh; }
  .detail-bar nav { gap: 0; }
  .detail-bar nav button { padding-inline: 5px; font-size: 12px; }
}
</style>
