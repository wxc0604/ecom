<script setup>
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import ChatWidget from './components/ChatWidget.vue'
import LoginModal from './components/LoginModal.vue'
import CartDrawer from './components/CartDrawer.vue'
import MerchantPanel from './components/MerchantPanel.vue'
import ProfileModal from './components/ProfileModal.vue'
import ProductDetailModal from './components/ProductDetailModal.vue'
import CheckoutModal from './components/CheckoutModal.vue'
import CouponCenter from './components/CouponCenter.vue'
import MessagesModal from './components/MessagesModal.vue'
import ShopDirectory from './components/ShopDirectory.vue'
import NoticeModal from './components/NoticeModal.vue'
import AdminPanel from './components/AdminPanel.vue'
import { chatStore, authStore, rankStore, apiFetch } from './store'

// ---------- 首次访问欢迎卡 ----------
const WELCOME_KEY = 'ecom_welcome_seen_v1'
const welcomeOpen = ref(false)

/** 欢迎页风景大图（无人物）：固定尺寸 + auto=format，浏览器拿 WebP */
const welcomeLandscape =
  'https://images.unsplash.com/photo-1470252649378-9c29740c9fa8?w=1800&h=1200&fit=crop&q=75&auto=format'

function shouldShowWelcome() {
  if (location.hash === '#merchant' || location.hash === '#admin') return false
  if (new URLSearchParams(location.search).get('welcome') === '1') return true
  try {
    return !localStorage.getItem(WELCOME_KEY)
  } catch {
    return false
  }
}

function closeWelcome() {
  welcomeOpen.value = false
  try {
    localStorage.setItem(WELCOME_KEY, '1')
  } catch {
    /* 忽略隐私模式下的 localStorage 异常 */
  }
}

function welcomeLogin() {
  closeWelcome()
  showLogin.value = true
}

function welcomeMerchant() {
  closeWelcome()
  showMerchant.value = true
}

function welcomeAdmin() {
  closeWelcome()
  showAdmin.value = true
}

// 商品从后端加载，不再前端硬编码
const products = ref([])
const productsLoading = ref(true)

// 首页榜单数据（不受搜索/分类筛选影响）
const allProducts = ref([])
const recommend = ref([])
const bannerIdx = ref(0)
const hoverBanner = ref(false)
let bannerTimer = null

// ---------- 秒杀 ----------
const seckillActivities = ref([])
const seckillNow = ref(Date.now())
const seckillGrabbing = ref({})
const seckillToast = ref('')
let seckillTimer = null
let seckillRefreshTimer = null
let toastTimer = null

function showToast(msg) {
  seckillToast.value = msg
  if (toastTimer) clearTimeout(toastTimer)
  toastTimer = setTimeout(() => (seckillToast.value = ''), 4500)
}

const toTime = (v) => (v ? new Date(v).getTime() : 0)

function seckillState(a) {
  const now = seckillNow.value
  if (a.state === 'OFFLINE' || now > toTime(a.endAt)) return 'ENDED'
  if (now < toTime(a.startAt)) return 'UPCOMING'
  if ((a.remaining ?? 0) <= 0) return 'SOLD_OUT'
  return 'ACTIVE'
}

function seckillStateLabel(a) {
  return { UPCOMING: '即将开始', ACTIVE: '抢购中', SOLD_OUT: '已抢光', ENDED: '已结束' }[seckillState(a)]
}

function seckillSoldPct(a) {
  return a.totalStock ? Math.min(100, Math.round(((a.sold || 0) * 100) / a.totalStock)) : 0
}

function countdownText(a) {
  const target = seckillState(a) === 'UPCOMING' ? toTime(a.startAt) : toTime(a.endAt)
  const diff = Math.max(0, target - seckillNow.value)
  const pad = (n) => String(n).padStart(2, '0')
  return `${pad(Math.floor(diff / 3600000))}:${pad(Math.floor((diff % 3600000) / 60000))}:${pad(Math.floor((diff % 60000) / 1000))}`
}

function seckillButtonText(a) {
  if (seckillGrabbing.value[a.id]) return '排队中…'
  return { UPCOMING: '即将开始', ACTIVE: '立即抢', SOLD_OUT: '已抢光', ENDED: '已结束' }[seckillState(a)]
}

function canGrab(a) {
  return seckillState(a) === 'ACTIVE' && !seckillGrabbing.value[a.id]
}

async function loadSeckill() {
  try {
    const res = await fetch('/api/seckill/activities')
    if (res.ok) seckillActivities.value = await res.json()
  } catch {
    /* 忽略 */
  }
}

async function pollSeckillResult(a) {
  for (let i = 0; i < 20; i++) {
    await new Promise((r) => setTimeout(r, 700))
    try {
      const res = await apiFetch(`/api/seckill/result/${a.id}`)
      if (!res.ok) continue
      const body = await res.json()
      if (body.status === 'SUCCESS') {
        showToast(`抢购成功，订单 ${body.orderNo} 已生成`)
        loadSeckill()
        showProfile.value = true
        return
      }
      if (body.status === 'FAILED') {
        showToast(`抢购失败：${body.failReason || '名额已退回，可以重试'}`)
        loadSeckill()
        return
      }
    } catch {
      /* 继续轮询 */
    }
  }
  showToast('订单生成中，请稍后到「我的订单」查看')
}

async function grabSeckill(a) {
  if (!authStore.token) {
    requireLogin(() => grabSeckill(a), '登录后才能参与秒杀')
    return
  }
  if (!canGrab(a)) return
  seckillGrabbing.value = { ...seckillGrabbing.value, [a.id]: true }
  try {
    const res = await apiFetch(`/api/seckill/${a.id}/grab`, { method: 'POST' })
    const body = await res.json()
    if (!res.ok) {
      showToast(body.error || '抢购失败，请重试')
      return
    }
    if (body.status === 'SOLD_OUT') {
      a.remaining = 0
      showToast(body.message || '已经抢光啦')
      return
    }
    if (body.status === 'DUPLICATE') {
      showToast(body.message || '你已参与过本场秒杀')
      return
    }
    showToast(body.message || '抢到了！正在生成订单…')
    await pollSeckillResult(a)
  } catch (e) {
    showToast(e.message || '网络异常，请重试')
  } finally {
    seckillGrabbing.value = { ...seckillGrabbing.value, [a.id]: false }
  }
}

/** 按销量排序取前 N */
const topSelling = computed(() =>
  [...allProducts.value].sort((a, b) => (b.soldCount || 0) - (a.soldCount || 0)).slice(0, 8)
)
const hotRank = computed(() =>
  [...allProducts.value].sort((a, b) => (b.soldCount || 0) - (a.soldCount || 0)).slice(0, 10)
)

/** 好评榜：至少有 1 条评价，按好评率、均分排序 */
const goodRank = computed(() =>
  [...allProducts.value]
    .filter((p) => (p.reviewCount || 0) > 0)
    .sort((a, b) => (b.goodRate || 0) - (a.goodRate || 0) || (b.avgScore || 0) - (a.avgScore || 0))
    .slice(0, 10)
)

/** 新品榜：按上架先后 */
const newRank = computed(() =>
  [...allProducts.value].sort((a, b) => b.id - a.id).slice(0, 10)
)

/** 商品 → 它上过的榜单标签 */
const rankBadges = computed(() => {
  const map = {}
  const put = (list, text, cls) =>
    list.value.forEach((p, i) => {
      ;(map[p.id] = map[p.id] || []).push({ text: `${text} TOP${i + 1}`, cls })
    })
  put(hotRank, '热销', 'hot')
  put(goodRank, '好评', 'good')
  put(newRank, '新品', 'new')
  return map
})

function badgesOf(id) {
  return rankBadges.value[id] || []
}

function topBadge(id) {
  const list = badgesOf(id)
  return list.length ? list[0] : null
}

// 同步给详情页用
watch(allProducts, (list) => {
  rankStore.hot = [...list].sort((a, b) => (b.soldCount || 0) - (a.soldCount || 0)).slice(0, 10)
  rankStore.good = [...list]
    .filter((p) => (p.reviewCount || 0) > 0)
    .sort((a, b) => (b.goodRate || 0) - (a.goodRate || 0) || (b.avgScore || 0) - (a.avgScore || 0))
    .slice(0, 10)
  rankStore.newest = [...list].sort((a, b) => b.id - a.id).slice(0, 10)
})

async function loadAllProducts() {
  try {
    const res = await fetch('/api/products?size=100')
    if (res.ok) allProducts.value = await res.json()
  } catch {
    /* 忽略 */
  }
}

/** 猜你喜欢：登录后按浏览/收藏个性化，游客返回热销 */
async function loadRecommend() {
  try {
    const res = await apiFetch('/api/recommendations/home?limit=8')
    if (res.ok) recommend.value = await res.json()
  } catch {
    /* 忽略 */
  }
}

function nextBanner() {
  if (topSelling.value.length) bannerIdx.value = (bannerIdx.value + 1) % topSelling.value.length
}
function prevBanner() {
  const n = topSelling.value.length
  if (n) bannerIdx.value = (bannerIdx.value - 1 + n) % n
}
function gotoBanner(i) {
  bannerIdx.value = i
}

onUnmounted(() => {
  if (bannerTimer) clearInterval(bannerTimer)
  if (seckillTimer) clearInterval(seckillTimer)
  if (seckillRefreshTimer) clearInterval(seckillRefreshTimer)
  if (toastTimer) clearTimeout(toastTimer)
})
const categories = ref([])
const activeCategory = ref('')
const keyword = ref('')
const sort = ref('default')
const searchHistory = ref(JSON.parse(localStorage.getItem('ecom_search_history') || '[]'))
const showHistory = ref(false)

function rememberSearch(kw) {
  const k = kw.trim()
  if (!k) return
  const list = [k, ...searchHistory.value.filter((x) => x !== k)].slice(0, 8)
  searchHistory.value = list
  localStorage.setItem('ecom_search_history', JSON.stringify(list))
}

function clearSearchHistory() {
  searchHistory.value = []
  localStorage.removeItem('ecom_search_history')
  showHistory.value = false
}

function pickSearch(kw) {
  keyword.value = kw
  showHistory.value = false
  loadProducts()
}

function doSearch() {
  rememberSearch(keyword.value)
  showHistory.value = false
  loadProducts()
}

/** home | list */
const page = ref('home')

function pickCategory(name) {
  goList(name === '全部' ? '' : name)
}

/** 跳到独立的全商品页（无广告、无榜单） */
function goList(cat = '') {
  activeCategory.value = cat
  keyword.value = ''      // 切分类时清空搜索词，避免"分类+旧关键词"筛出空结果
  sort.value = 'default'
  page.value = 'list'
  // 写入地址栏，方便刷新/后退
  history.replaceState(null, '', cat ? `#/list?category=${encodeURIComponent(cat)}` : '#/list')
  loadProducts()
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function backHome() {
  page.value = 'home'
  history.replaceState(null, '', location.pathname + location.search)
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

const showLogin = ref(false)
const loginRole = ref('USER')
const loginHint = ref('')
const pendingAction = ref(null)

/** 需要登录的操作统一走这里：未登录则弹窗，登录成功后自动继续 */
function requireLogin(action, hint = '', role = 'USER') {
  if (authStore.token) {
    if (action) action()
    return
  }
  pendingAction.value = action
  loginHint.value = hint
  loginRole.value = role
  showLogin.value = true
}

function openLogin(role = 'USER', hint = '') {
  loginRole.value = role
  loginHint.value = hint
  pendingAction.value = null
  showLogin.value = true
}

function onLoginSuccess({ user, role }) {
  showLogin.value = false
  if (role === 'MERCHANT') showMerchant.value = true
  if (role === 'ADMIN') showAdmin.value = true

  const act = pendingAction.value
  pendingAction.value = null
  if (act) act()
}

function openCart() {
  requireLogin(() => (showCart.value = true), '登录后才能查看购物车')
}
function openOrders() {
  requireLogin(() => (showOrders.value = true), '登录后才能查看订单')
}
function openProfile() {
  requireLogin(() => (showProfile.value = true), '登录后才能进入个人中心')
}
function openCoupons() {
  requireLogin(() => (showCoupons.value = true), '登录后才能领券')
}
function openMessages() {
  requireLogin(() => (showMessages.value = true), '登录后才能查看消息')
}
const showCart = ref(false)
const showOrders = ref(false)
const showMerchant = ref(false)
const showAdmin = ref(false)
const showProfile = ref(false)
const showCoupons = ref(false)
const showMessages = ref(false)
const showShopDir = ref(false)
const showNotice = ref(false)
const showCatPanel = ref(false)
const unread = ref(0)

async function loadUnread() {
  if (!authStore.token) {
    unread.value = 0
    return
  }
  try {
    const res = await apiFetch('/api/messages/unread')
    if (res.ok) unread.value = (await res.json()).count || 0
  } catch {
    /* 忽略 */
  }
}
const detailProduct = ref(null)
const checkout = ref(null) // { source, items, skuId }
const cartCount = ref(0)

async function loadCartCount() {
  if (!authStore.token) {
    cartCount.value = 0
    return
  }
  try {
    const res = await apiFetch('/api/cart')
    if (res.ok) cartCount.value = (await res.json()).length
  } catch {
    /* 忽略 */
  }
}

watch(() => authStore.token, () => {
  loadCartCount()
  loadUnread()
  loadRecommend()
})

async function loadProducts() {
  productsLoading.value = true
  try {
    const q = keyword.value.trim()
    const params = new URLSearchParams()
    if (activeCategory.value) params.set('category', activeCategory.value)
    if (q) params.set('q', q)
    if (sort.value !== 'default') params.set('sort', sort.value)

    // 有关键词时走语义搜索；后端 embedding 不可用时会自动降级为关键词
    const url = q ? '/api/products/search' : '/api/products'
    const res = await fetch(`${url}?${params}`)
    if (res.ok) products.value = await res.json()
  } catch {
    /* 忽略 */
  } finally {
    productsLoading.value = false
  }
}

async function loadCategories() {
  try {
    const res = await fetch('/api/products/categories')
    if (res.ok) categories.value = await res.json()
  } catch {
    /* 忽略 */
  }
}

onMounted(() => {
  if (shouldShowWelcome()) {
    setTimeout(() => (welcomeOpen.value = true), 320)
  }

  loadCartCount()
  loadUnread()
  loadCategories()
  loadProducts()
  loadAllProducts()
  loadRecommend()
  loadSeckill()

  // 秒杀倒计时 + 库存定时刷新
  seckillTimer = setInterval(() => (seckillNow.value = Date.now()), 1000)
  seckillRefreshTimer = setInterval(loadSeckill, 30000)

  // 广告位每 8 秒自动切换（鼠标悬停时暂停）
  bannerTimer = setInterval(() => {
    if (!hoverBanner.value) nextBanner()
  }, 8000)
  // 商家/平台后台走独立入口，普通用户端不出现入口按钮
  if (location.hash === '#merchant') showMerchant.value = true
  if (location.hash === '#admin') showAdmin.value = true

  // 支持直接访问 #/list?category=数码 这类地址
  if (location.hash.startsWith('#/list')) {
    const m = location.hash.match(/category=([^&]+)/)
    const cat = m ? decodeURIComponent(m[1]) : ''
    activeCategory.value = cat
    page.value = 'list'
    loadProducts()
  }
})

/** 聊天里的商品卡片 → 打开详情 */
watch(() => chatStore.openProduct, (p) => {
  if (p) {
    detailProduct.value = p
    chatStore.openProduct = null
  }
})

watch([showMerchant, showAdmin], ([m, a]) => {
  const hash = a ? '#admin' : m ? '#merchant' : ''
  history.replaceState(null, '', location.pathname + location.search + hash)
})

function onDetailBuy(p) {
  detailProduct.value = null
  buyTarget.value = p
}

/** 从收藏/足迹里点商品 → 打开详情 */
function onProfileProduct(p) {
  showProfile.value = false
  detailProduct.value = p
}

/** 详情页选完规格点「立即购买」→ 进收银台 */
function onDirectBuy(payload) {
  detailProduct.value = null
  checkout.value = {
    source: 'direct',
    skuId: payload.skuId,
    items: [
      {
        productName: payload.product.name,
        spec: payload.spec,
        qty: payload.qty,
        price: payload.price,
        coverUrl: payload.product.coverUrl,
      },
    ],
  }
}

/** 购物车 → 进收银台 */
function onCartCheckout(items) {
  showCart.value = false
  checkout.value = { source: 'cart', items }
}

/** 立即购买 = 打开与点卡片相同的详情页 */
function buy(p) {
  detailProduct.value = p
}

function ask(p) {
  chatStore.open = true
  chatStore.pending = `我想买${p.name}，有什么规格可选？`
}
</script>

<template>
  <div v-if="!showMerchant && !showAdmin" class="page">
    <header class="nav">
      <div class="logo">星选商城</div>
      <nav>
        <a href="#" @click.prevent="pickCategory('全部')">首页</a>
        <a href="#" @click.prevent="pickCategory('数码')">数码</a>
        <a href="#" @click.prevent="pickCategory('家居')">家居</a>
        <a href="#" @click.prevent="pickCategory('厨房')">厨房</a>
        <a href="#" @click.prevent="pickCategory('服饰')">服饰</a>
      </nav>
      <div class="user-area">
        <template v-if="authStore.user">
          <button class="nav-btn" @click="showCart = true">
            购物车<sup v-if="cartCount">{{ cartCount }}</sup>
          </button>
          <button class="nav-btn bell" @click="openMessages">
            🔔<sup v-if="unread">{{ unread > 99 ? '99+' : unread }}</sup>
          </button>
          <button class="nav-btn" @click="openCoupons">优惠券</button>
          <button class="nav-btn profile-btn" @click="openProfile">
            <span class="mini-avatar">{{ authStore.user.nickname?.slice(0, 1) }}</span>
            我的
          </button>
        </template>
        <template v-else>
          <button class="nav-btn cart-entry" @click="openCart">
            购物车<sup v-if="cartCount">{{ cartCount }}</sup>
          </button>
          <button class="login-btn" @click="openLogin('USER')">登录 / 注册</button>
        </template>
      </div>
    </header>

    <!-- ================= 首页 ================= -->
    <div v-if="page === 'home'" class="home-wrap">
    <!-- 顶部广告轮播：销量前 8 的爆款 -->
    <section
      class="banner"
      @mouseenter="hoverBanner = true"
      @mouseleave="hoverBanner = false"
    >
      <div v-if="!topSelling.length" class="banner-empty">爆款加载中…</div>
      <template v-else>
        <div
          v-for="(p, i) in topSelling"
          :key="p.id"
          class="slide"
          :class="{ on: i === bannerIdx }"
          @click="detailProduct = p"
        >
          <img :src="p.coverUrl" :alt="p.name" />
          <div class="shade"></div>
          <div class="slide-info">
            <span class="hot-badge">🔥 热销 TOP {{ i + 1 }}</span>
            <h2>{{ p.name }}</h2>
            <div class="slide-meta">
              <span class="sp">¥{{ p.price }}</span>
              <span>已售 {{ p.soldCount || 0 }} 件</span>
              <span v-if="p.avgScore > 0">★ {{ p.avgScore }} · 好评率 {{ p.goodRate }}%</span>
            </div>
            <button class="slide-btn">立即查看</button>
          </div>
        </div>

        <button class="arrow prev" @click.stop="prevBanner">‹</button>
        <button class="arrow next" @click.stop="nextBanner">›</button>

        <div class="dots">
          <span
            v-for="(p, i) in topSelling"
            :key="i"
            :class="{ on: i === bannerIdx }"
            @click.stop="gotoBanner(i)"
          ></span>
        </div>
      </template>
    </section>

    <!-- 快捷分类：点「全部」进入全商品页 -->
    <div class="home-cats">
      <button class="cat-pill active" @click="goList('')">全部</button>
      <button
        v-for="c in categories.filter((x) => x.name !== '全部')"
        :key="c.name"
        class="cat-pill"
        @click="goList(c.name)"
      >
        {{ c.name }}
      </button>
    </div>

    <!-- 限时秒杀 -->
    <section v-if="seckillActivities.length" class="rank-sec seckill-sec">
      <div class="sec-head">
        <h2>⚡ 限时秒杀</h2>
        <span>Redis 原子扣库存 · 一人一单 · 订单异步生成</span>
      </div>
      <div class="seckill-scroll">
        <div v-for="a in seckillActivities" :key="a.id" class="seckill-card">
          <div class="sk-img">
            <img :src="a.coverUrl" :alt="a.productName" loading="lazy" />
            <span class="sk-state" :class="seckillState(a).toLowerCase()">{{ seckillStateLabel(a) }}</span>
          </div>
          <div class="sk-body">
            <div class="sk-title">{{ a.title }}</div>
            <div class="sk-price">
              <b>¥{{ a.seckillPrice }}</b><s>¥{{ a.originalPrice }}</s>
            </div>
            <div class="sk-progress"><i :style="{ width: seckillSoldPct(a) + '%' }"></i></div>
            <div class="sk-meta">
              <span>已抢 {{ a.sold }}/{{ a.totalStock }}</span>
              <span>{{ countdownText(a) }}</span>
            </div>
            <button class="sk-btn" :disabled="!canGrab(a)" @click="grabSeckill(a)">
              {{ seckillButtonText(a) }}
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- 热销榜 -->
    <section v-if="hotRank.length" class="rank-sec">
      <div class="sec-head">
        <h2>🔥 热销榜</h2>
        <span>按累计销量排序</span>
      </div>
      <div class="rank-scroll">
        <div
          v-for="(p, i) in hotRank"
          :key="p.id"
          class="rank-card"
          @click="detailProduct = p"
        >
          <span class="rk" :class="'rk' + (i + 1)">{{ i + 1 }}</span>
          <img :src="p.coverUrl" :alt="p.name" />
          <div class="rc-name">{{ p.name }}</div>
          <div class="rc-meta">
            <span class="rc-price">¥{{ p.price }}</span>
            <span>已售 {{ p.soldCount || 0 }}</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 好评榜 -->
    <section v-if="goodRank.length" class="rank-sec">
      <div class="sec-head">
        <h2>⭐ 好评榜</h2>
        <span>按好评率排序</span>
      </div>
      <div class="rank-scroll">
        <div
          v-for="(p, i) in goodRank"
          :key="p.id"
          class="rank-card"
          @click="detailProduct = p"
        >
          <span class="rk" :class="'rk' + (i + 1)">{{ i + 1 }}</span>
          <img :src="p.coverUrl" :alt="p.name" />
          <div class="rc-name">{{ p.name }}</div>
          <div class="rc-meta">
            <span class="rc-price">¥{{ p.price }}</span>
            <span>好评率 {{ p.goodRate }}%</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 新品榜 -->
    <section v-if="newRank.length" class="rank-sec">
      <div class="sec-head">
        <h2>🆕 新品榜</h2>
        <span>最近上架</span>
      </div>
      <div class="rank-scroll">
        <div
          v-for="(p, i) in newRank"
          :key="p.id"
          class="rank-card"
          @click="detailProduct = p"
        >
          <span class="rk" :class="'rk' + (i + 1)">{{ i + 1 }}</span>
          <img :src="p.coverUrl" :alt="p.name" />
          <div class="rc-name">{{ p.name }}</div>
          <div class="rc-meta">
            <span class="rc-price">¥{{ p.price }}</span>
            <span v-if="p.reviewCount > 0">★ {{ p.avgScore }}</span>
            <span v-else>新品</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 猜你喜欢 -->
    <section v-if="recommend.length" class="rank-sec">
      <div class="sec-head">
        <h2>✨ 猜你喜欢</h2>
        <span>{{ authStore.token ? '根据你的浏览与收藏推荐' : '登录后为你个性化推荐' }}</span>
      </div>
      <div class="rank-scroll">
        <div
          v-for="p in recommend"
          :key="p.id"
          class="rank-card like"
          @click="detailProduct = p"
        >
          <img :src="p.coverUrl" :alt="p.name" />
          <div class="rc-name">{{ p.name }}</div>
          <div v-if="p.recommendReason" class="rc-reason">{{ p.recommendReason }}</div>
          <div class="rc-meta">
            <span class="rc-price">¥{{ p.price }}</span>
            <span v-if="p.reviewCount > 0">★ {{ p.avgScore }}</span>
            <span v-else>新品</span>
          </div>
        </div>
      </div>
    </section>

      <div class="home-more">
        <button class="all-btn" @click="goList('')">查看全部商品 →</button>
      </div>
    </div><!-- /home-wrap -->

    <!-- ================= 全部商品页（无广告无榜单） ================= -->
    <template v-else>
      <section class="list-head">
        <button class="back-btn" @click="backHome">← 返回首页</button>
        <h1>{{ activeCategory || '全部' }}商品</h1>
        <span class="list-sub">{{ products.length }} 件</span>
      </section>

    <!-- 分类 + 搜索 + 排序 -->
    <section class="toolbar">
      <div class="cats">
        <button
          v-for="c in categories"
          :key="c.name"
          :class="{ active: (c.name === '全部' && !activeCategory) || c.name === activeCategory }"
          @click="goList(c.name === '全部' ? '' : c.name)"
        >
          {{ c.name }}
        </button>
      </div>
      <div class="search">
        <div class="search-wrap">
          <input
            v-model="keyword"
            placeholder="试试描述需求：能降噪的耳机、送女朋友的礼物"
            @focus="showHistory = true"
            @blur="showHistory = false"
            @keyup.enter="doSearch"
          />
          <div v-if="showHistory && searchHistory.length" class="history" @mousedown.prevent>
            <div class="h-head">
              <span>最近搜索</span>
              <button @click="clearSearchHistory">清空</button>
            </div>
            <div class="h-chips">
              <button v-for="k in searchHistory" :key="k" @click="pickSearch(k)">{{ k }}</button>
            </div>
          </div>
        </div>
        <button class="go" @click="doSearch">搜索</button>
        <select v-model="sort" @change="loadProducts">
          <option value="default">综合</option>
          <option value="price_asc">价格 ↑</option>
          <option value="price_desc">价格 ↓</option>
          <option value="newest">最新</option>
        </select>
      </div>
      <div class="ai-search-hint">
        ✨ <b>AI 语义搜索</b>：可以直接描述需求，如「适合通勤的降噪耳机」「送女朋友的礼物」
      </div>
    </section>

    <section class="grid">
      <div v-if="productsLoading" class="loading">商品加载中…</div>
      <div v-else-if="!products.length" class="loading">
        没有找到相关商品，换个关键词试试
      </div>
      <div v-for="p in products" :key="p.id" class="card" @click="detailProduct = p">
        <span v-if="topBadge(p.id)" class="card-badge" :class="topBadge(p.id).cls">
          {{ topBadge(p.id).text }}
        </span>
        <span v-if="p.matchScore != null" class="card-match">AI 匹配 {{ p.matchScore }}%</span>
        <img :src="p.coverUrl" :alt="p.name" loading="lazy" />
        <div class="card-body">
          <div class="card-name">{{ p.name }}</div>
          <div class="card-tag">{{ p.sellingPoints }}</div>
          <div class="card-rating" v-if="p.reviewCount > 0">
            <span class="stars">★★★★★</span>
            <b>{{ p.avgScore }}</b>
            <span class="rate">好评率 {{ p.goodRate }}%</span>
            <span class="cnt">{{ p.reviewCount }} 条</span>
          </div>
          <div class="card-rating none" v-else>暂无评价</div>
          <div class="card-price">¥{{ p.price }}</div>
          <div class="card-actions">
            <button class="btn-buy" @click.stop="buy(p)">立即购买</button>
            <button class="btn-ask" @click.stop="ask(p)">问问小星</button>
          </div>
        </div>
      </div>
    </section>
    </template>

    <!-- 右侧悬浮导航 -->
    <nav class="side-rail">
      <button @click="backHome"><span class="ri">🏠</span><span class="rl">首页</span></button>
      <button @click="showCatPanel = true"><span class="ri">🗂️</span><span class="rl">分类</span></button>
      <button @click="showShopDir = true"><span class="ri">🏪</span><span class="rl">店铺</span></button>
      <button @click="showNotice = true"><span class="ri">📢</span><span class="rl">公告</span></button>
      <button @click="openCart"><span class="ri">🛒</span><span class="rl">购物车</span></button>
      <button @click="openProfile"><span class="ri">👤</span><span class="rl">我的</span></button>
    </nav>

    <!-- 分类面板 -->
    <div v-if="showCatPanel" class="cat-mask" @click.self="showCatPanel = false">
      <div class="cat-dialog">
        <div class="cat-head">
          <h2>全部分类</h2>
          <button class="x" @click="showCatPanel = false">✕</button>
        </div>
        <div class="cat-grid">
          <button class="cat-cell" @click="goList(''); showCatPanel = false">
            <span class="cc-ic">🛍️</span>全部商品
          </button>
          <button
            v-for="c in categories.filter((x) => x.name !== '全部')"
            :key="c.name"
            class="cat-cell"
            @click="goList(c.name); showCatPanel = false"
          >
            <span class="cc-ic">{{ { 数码:'📱', 家居:'🛋️', 厨房:'🍳', 鞋靴:'👟', 箱包:'🎒', 服饰:'👕', 食品:'🍪', 美妆:'💄' }[c.name] || '📦' }}</span>
            {{ c.name }}
          </button>
        </div>
      </div>
    </div>

    <footer class="foot">
      <div>本项目为学习演示用途 · 数据均为虚构</div>
      <div class="entries">
        <button class="merchant-entry" @click="showMerchant = true">商家入口</button>
        <span v-if="authStore.user?.role === 'ADMIN'" class="divider">·</span>
        <button v-if="authStore.user?.role === 'ADMIN'" class="merchant-entry" @click="showAdmin = true">
          平台管理
        </button>
      </div>
    </footer>

    <!-- 首次访问欢迎页 -->
    <transition name="welcome">
      <div v-if="welcomeOpen" class="welcome-mask">
        <div class="welcome-screen" role="dialog" aria-modal="true" aria-label="欢迎光临星选商城">
          <img
            class="welcome-bg"
            :src="welcomeLandscape"
            alt=""
            width="1800"
            height="1200"
            fetchpriority="high"
            decoding="async"
          />
          <div class="welcome-shade"></div>
          <button class="welcome-x" aria-label="关闭" @click="closeWelcome">✕</button>

          <div class="welcome-content">
            <section class="welcome-intro">
              <div class="welcome-brand">
                <span class="brand-dot">星</span>
                <span>星选商城</span>
                <span class="brand-pill">AI MALL</span>
              </div>

              <div class="welcome-kicker">WELCOME TO XINGXUAN</div>
              <h1>欢迎光临<em>星选商城</em></h1>
              <p>AI 导购、语义搜索、限时秒杀，一站式智能购物体验。</p>
            </section>

            <section class="welcome-panel">
              <div class="panel-kicker">EXPLORE THE MALL</div>
              <div class="welcome-features">
                <span>✨ AI 导购</span>
                <span>🔍 语义搜索</span>
                <span>⚡ 限时秒杀</span>
                <span>🎧 24h 客服</span>
              </div>

              <div class="welcome-actions">
                <button class="welcome-primary" @click="closeWelcome">开始逛商城 →</button>
                <button class="welcome-ghost" @click="welcomeLogin">登录 / 注册</button>
              </div>

              <div class="welcome-links">
                <button @click="welcomeMerchant">商家入口</button>
                <span v-if="authStore.user?.role === 'ADMIN'" class="welcome-dot">·</span>
                <button v-if="authStore.user?.role === 'ADMIN'" @click="welcomeAdmin">平台管理</button>
              </div>

            </section>
          </div>
        </div>
      </div>
    </transition>

    <div v-if="seckillToast" class="seckill-toast">{{ seckillToast }}</div>
    <ChatWidget />
    <LoginModal
      v-if="showLogin"
      :initial-role="loginRole"
      :hint="loginHint"
      @close="showLogin = false; pendingAction = null"
      @success="onLoginSuccess"
    />
    <CartDrawer
      v-if="showCart"
      @close="showCart = false; loadCartCount()"
      @checkout="onCartCheckout"
    />
    <CouponCenter v-if="showCoupons" @close="showCoupons = false" />
    <ShopDirectory
      v-if="showShopDir"
      @close="showShopDir = false"
      @open-product="(p) => { showShopDir = false; detailProduct = p }"
    />
    <NoticeModal v-if="showNotice" @close="showNotice = false" />
    <MessagesModal
      v-if="showMessages"
      @close="showMessages = false; loadUnread()"
      @changed="loadUnread"
    />
    <CheckoutModal
      v-if="checkout"
      :source="checkout.source"
      :items="checkout.items"
      :sku-id="checkout.skuId"
      @close="checkout = null; loadCartCount(); loadProducts()"
      @done="loadCartCount(); loadProducts()"
    />
    <ProfileModal
      v-if="showProfile"
      @close="showProfile = false"
      @open-product="onProfileProduct"
    />
    <ProductDetailModal
      v-if="detailProduct"
      :key="detailProduct.id"
      :product="detailProduct"
      @close="detailProduct = null"
      @buy="onDetailBuy"
      @added="loadCartCount"
      @open-product="(p) => (detailProduct = p)"
      @need-login="requireLogin(null, '登录后即可收藏和加入购物车')"
    />
  </div>

  <MerchantPanel v-else-if="showMerchant" @close="showMerchant = false" />
  <AdminPanel v-else @close="showAdmin = false" />
</template>

<style scoped>
.page {
  min-height: 100vh;
}
.nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 40px;
  background: #fff;
  border-bottom: 1px solid #eef0f3;
}
.logo {
  font-size: 20px;
  font-weight: 700;
  color: #ff5a3c;
}
.nav nav {
  display: flex;
  gap: 28px;
}
.nav a {
  color: #555;
  text-decoration: none;
  font-size: 14px;
}
.nav a:hover {
  color: #ff5a3c;
}
.user-area {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 14px;
}
.hello {
  color: #555;
}
.login-btn {
  border: 1px solid #ff5a3c;
  background: #fff;
  color: #ff5a3c;
  border-radius: 8px;
  padding: 6px 14px;
  font-size: 13px;
  cursor: pointer;
}
.login-btn:hover {
  background: #fff6f2;
}
.nav-btn {
  border: none;
  background: none;
  color: #555;
  font-size: 14px;
  cursor: pointer;
  position: relative;
  padding: 4px 2px;
}
.nav-btn:hover {
  color: #ff5a3c;
}
.bell { font-size: 15px; }
.nav-btn sup {
  background: #ff5a3c;
  color: #fff;
  border-radius: 999px;
  font-size: 10px;
  padding: 0 4px;
  margin-left: 2px;
  vertical-align: super;
}
.link {
  border: none;
  background: none;
  color: #8a8f99;
  font-size: 13px;
  cursor: pointer;
}
.link:hover {
  color: #ff5a3c;
}

/* ---------- 顶部广告轮播（约占首屏 2/5）---------- */
.home-wrap { max-width: 1440px; margin: 0 auto; padding: 0 40px; }
.banner {
  position: relative;
  height: 42vh;
  min-height: 320px;
  max-height: 520px;
  margin-top: 20px;
  border-radius: 18px;
  overflow: hidden;
  background: #1a1a1a;
}
.banner-empty {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #888;
}
.slide {
  position: absolute;
  inset: 0;
  opacity: 0;
  transition: opacity 0.8s ease;
  cursor: pointer;
}
.slide.on { opacity: 1; z-index: 2; }
.slide img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transform: scale(1.02);
  transition: transform 8s linear;
}
.slide.on img { transform: scale(1.08); }
.shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, rgba(0,0,0,.72) 0%, rgba(0,0,0,.35) 45%, rgba(0,0,0,.05) 100%);
}
.slide-info {
  position: absolute;
  left: 56px;
  bottom: 56px;
  color: #fff;
  max-width: 52%;
}
.hot-badge {
  display: inline-block;
  background: #ff5a3c;
  color: #fff;
  font-size: 12px;
  padding: 4px 12px;
  border-radius: 999px;
  margin-bottom: 14px;
}
.slide-info h2 {
  margin: 0 0 12px;
  font-size: 34px;
  line-height: 1.25;
  text-shadow: 0 2px 12px rgba(0,0,0,.35);
}
.slide-meta {
  display: flex;
  gap: 18px;
  align-items: baseline;
  font-size: 14px;
  color: rgba(255,255,255,.85);
  margin-bottom: 20px;
}
.slide-meta .sp { font-size: 26px; font-weight: 700; color: #ffb39c; }
.slide-btn {
  background: #ff5a3c;
  color: #fff;
  border: none;
  border-radius: 999px;
  padding: 11px 28px;
  font-size: 14px;
  cursor: pointer;
}
.arrow {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 42px;
  height: 42px;
  border-radius: 50%;
  border: none;
  background: rgba(0,0,0,.35);
  color: #fff;
  font-size: 22px;
  cursor: pointer;
  z-index: 5;
  opacity: 0;
  transition: opacity .2s;
}
.banner:hover .arrow { opacity: 1; }
.arrow.prev { left: 16px; }
.arrow.next { right: 16px; }
.dots {
  position: absolute;
  bottom: 18px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  gap: 8px;
  z-index: 5;
}
.dots span {
  width: 8px;
  height: 8px;
  border-radius: 999px;
  background: rgba(255,255,255,.45);
  cursor: pointer;
  transition: all .25s;
}
.dots span.on { width: 26px; background: #ff5a3c; }

/* ---------- 榜单 ---------- */
.rank-sec { margin: 28px 0 0; padding: 0; }

/* 首页快捷分类 */
.home-cats { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 20px; }
.cat-pill {
  border: 1px solid #e6e8ec;
  background: #fff;
  color: #555;
  border-radius: 999px;
  padding: 9px 22px;
  font-size: 14px;
  cursor: pointer;
  transition: all .15s;
}
.cat-pill:hover { border-color: #ffb39c; color: #ff5a3c; }
.cat-pill.active { background: #ff5a3c; border-color: #ff5a3c; color: #fff; }

.home-more { display: flex; justify-content: center; margin: 34px 0 10px; }
.all-btn {
  border: 1px solid #ff5a3c;
  background: #fff;
  color: #ff5a3c;
  border-radius: 999px;
  padding: 12px 36px;
  font-size: 15px;
  cursor: pointer;
  transition: all .15s;
}
.all-btn:hover { background: #ff5a3c; color: #fff; }

/* 全部商品页头部 */
.list-head {
  max-width: 1200px;
  margin: 0 auto;
  padding: 26px 40px 0;
  display: flex;
  align-items: center;
  gap: 16px;
}
.back-btn {
  border: 1px solid #e3e6eb;
  background: #fff;
  color: #666;
  border-radius: 999px;
  padding: 8px 16px;
  font-size: 13px;
  cursor: pointer;
}
.back-btn:hover { border-color: #ffb39c; color: #ff5a3c; }
.list-head h1 { margin: 0; font-size: 22px; }
.list-sub { font-size: 12px; color: #a8adb6; }

/* 卡片榜单角标 */
.card { position: relative; }
.card-badge {
  position: absolute;
  left: 10px;
  top: 10px;
  z-index: 2;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  border-radius: 6px;
  padding: 3px 8px;
  backdrop-filter: blur(2px);
}
.card-badge.hot { background: rgba(255, 90, 60, .92); }
.card-badge.good { background: rgba(255, 159, 28, .92); }
.card-badge.new { background: rgba(76, 110, 245, .9); }
/* 语义搜索匹配度角标 */
.card-match {
  position: absolute;
  right: 10px;
  top: 10px;
  z-index: 2;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  border-radius: 999px;
  padding: 3px 8px;
  background: linear-gradient(135deg, #6a5cff, #4c6ef5);
  box-shadow: 0 2px 8px rgba(76, 110, 245, .35);
}
.sec-head {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 14px;
}
.sec-head h2 { margin: 0; font-size: 20px; color: #2b2b2b; }
.sec-head span { font-size: 12px; color: #a8adb6; }
.rank-scroll {
  display: flex;
  gap: 14px;
  overflow-x: auto;
  padding-bottom: 8px;
}
.rank-card {
  position: relative;
  flex: 0 0 190px;
  background: #fff;
  border: 1px solid #eef0f3;
  border-radius: 14px;
  overflow: hidden;
  cursor: pointer;
  transition: transform .15s, box-shadow .15s;
}
.rank-card:hover { transform: translateY(-3px); box-shadow: 0 10px 24px rgba(0,0,0,.08); }
.rank-card img { width: 100%; height: 140px; object-fit: cover; display: block; }
.rk {
  position: absolute;
  left: 8px;
  top: 8px;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: rgba(0,0,0,.55);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2;
}
.rk1 { background: #ff5a3c; }
.rk2 { background: #ff8a5c; }
.rk3 { background: #ffb39c; color: #7a2b18; }
.rc-name {
  padding: 10px 12px 4px;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rc-meta {
  display: flex;
  justify-content: space-between;
  padding: 0 12px 12px;
  font-size: 11px;
  color: #a0a5ae;
}
.rc-reason {
  padding: 0 12px 6px;
  font-size: 11px;
  color: #6a7fd6;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* ---------- 限时秒杀 ---------- */
.seckill-scroll {
  display: flex;
  gap: 14px;
  overflow-x: auto;
  padding-bottom: 8px;
}
.seckill-card {
  flex: 0 0 320px;
  display: flex;
  background: #fff;
  border: 1px solid #ffe0d5;
  border-radius: 14px;
  overflow: hidden;
}
.sk-img {
  position: relative;
  width: 120px;
  flex-shrink: 0;
  background: #f7f8fa;
}
.sk-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.sk-state {
  position: absolute;
  top: 8px;
  left: 8px;
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  padding: 3px 7px;
  border-radius: 6px;
  background: #8a8f99;
}
.sk-state.active { background: #ff5a3c; }
.sk-state.upcoming { background: #4c6ef5; }
.sk-state.sold_out { background: #6b7280; }
.sk-state.ended { background: #b0b5bd; }
.sk-body {
  flex: 1;
  min-width: 0;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.sk-title {
  font-size: 13px;
  font-weight: 600;
  color: #2b2b2b;
  line-height: 1.4;
  height: 36px;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.sk-price b {
  color: #ff5a3c;
  font-size: 20px;
}
.sk-price s {
  color: #a8adb6;
  font-size: 11px;
  margin-left: 6px;
}
.sk-progress {
  height: 6px;
  background: #ffe9e2;
  border-radius: 999px;
  overflow: hidden;
}
.sk-progress i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #ff8a6a, #ff5a3c);
  border-radius: 999px;
}
.sk-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #8a8f99;
}
.sk-btn {
  margin-top: auto;
  border: none;
  border-radius: 8px;
  padding: 8px 0;
  background: #ff5a3c;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}
.sk-btn:disabled {
  background: #d8dbe1;
  cursor: not-allowed;
}
.seckill-toast {
  position: fixed;
  top: 24px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 3000;
  max-width: 80vw;
  padding: 10px 18px;
  border-radius: 999px;
  background: rgba(32, 36, 44, .92);
  color: #fff;
  font-size: 13px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, .2);
}
.rc-price { color: #ff5a3c; font-size: 14px; font-weight: 700; }

.toolbar {
  max-width: 1200px;
  margin: 0 auto;
  padding: 24px 40px 0;
}
.cats {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}
.cats button {
  border: 1px solid #e6e8ec;
  background: #fff;
  color: #555;
  border-radius: 999px;
  padding: 6px 14px;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.cats button small {
  color: #a0a5ae;
  margin-left: 4px;
  font-size: 11px;
}
.cats button:hover {
  border-color: #ffb39c;
  color: #ff5a3c;
}
.cats button.active {
  background: #ff5a3c;
  border-color: #ff5a3c;
  color: #fff;
}
.cats button.active small {
  color: rgba(255, 255, 255, 0.75);
}
.search {
  display: flex;
  gap: 8px;
}
.ai-search-hint {
  margin-top: 10px;
  font-size: 12px;
  color: #8b93a1;
}
.ai-search-hint b {
  color: #4c6ef5;
  font-weight: 600;
}
.search-wrap {
  position: relative;
  flex: 1;
  max-width: 420px;
}
.search-wrap > input {
  width: 100%;
}
.history {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  right: 0;
  background: #fff;
  border: 1px solid #eef0f3;
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.08);
  padding: 10px 12px;
  z-index: 50;
}
.h-head {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #a8adb6;
  margin-bottom: 8px;
}
.h-head button {
  background: none;
  border: none;
  color: #a8adb6;
  font-size: 11px;
  cursor: pointer;
}
.h-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.h-chips button {
  border: 1px solid #eceef2;
  background: #fafbfc;
  border-radius: 999px;
  padding: 4px 10px;
  font-size: 12px;
  color: #555;
  cursor: pointer;
}
.h-chips button:hover {
  border-color: #ffb39c;
  color: #ff5a3c;
}
.search input {
  flex: 1;
  max-width: 420px;
  padding: 9px 14px;
  border: 1px solid #e3e6eb;
  border-radius: 10px;
  font-size: 14px;
  outline: none;
  font-family: inherit;
}
.search input:focus {
  border-color: #ffb39c;
  box-shadow: 0 0 0 3px rgba(255, 90, 60, 0.1);
}
.search .go {
  border: none;
  background: #ff5a3c;
  color: #fff;
  border-radius: 10px;
  padding: 0 20px;
  font-size: 14px;
  cursor: pointer;
}
.search select {
  border: 1px solid #e3e6eb;
  border-radius: 10px;
  padding: 0 10px;
  font-size: 13px;
  background: #fff;
  color: #555;
  outline: none;
  cursor: pointer;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 20px;
  padding: 40px;
  max-width: 1200px;
  margin: 0 auto;
}
.loading {
  grid-column: 1 / -1;
  text-align: center;
  color: #a8adb6;
  padding: 40px 0;
  font-size: 14px;
}
.card {
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #eef0f3;
  transition: box-shadow 0.2s, transform 0.2s;
  display: flex;
  flex-direction: column;
}
.card:hover {
  box-shadow: 0 10px 28px rgba(0, 0, 0, 0.08);
  transform: translateY(-3px);
}
.card img {
  width: 100%;
  height: 160px;
  object-fit: cover;
  display: block;
}
.card-body {
  padding: 14px;
  display: flex;
  flex-direction: column;
  flex: 1;
}
.card-name {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 6px;
}
.card-tag {
  font-size: 12px;
  color: #8a8f99;
  margin-bottom: 10px;
}
.card-rating {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  color: #8a8f99;
  margin-bottom: 6px;
}
.card-rating .stars {
  color: #ffb800;
  font-size: 10px;
  letter-spacing: 1px;
}
.card-rating b {
  color: #ff9f1c;
  font-size: 12px;
}
.card-rating .rate {
  color: #8a8f99;
}
.card-rating .cnt {
  color: #b0b5bd;
}
.card-rating.none {
  color: #c4c9d1;
}
.card-price {
  color: #ff5a3c;
  font-size: 18px;
  font-weight: 700;
  margin-bottom: 12px;
}
.card-actions {
  display: flex;
  gap: 8px;
  margin-top: auto;
}
.btn-buy,
.btn-ask {
  flex: 1;
  padding: 8px 0;
  border-radius: 8px;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s;
}
.btn-buy {
  background: #ff5a3c;
  color: #fff;
  border: 1px solid #ff5a3c;
}
.btn-buy:hover {
  background: #f04a2c;
}
.btn-ask {
  background: #fff;
  color: #ff5a3c;
  border: 1px solid #ffd0c0;
}
.btn-ask:hover {
  background: #fff6f2;
}

/* 右侧悬浮导航 */
.side-rail {
  position: fixed;
  right: 22px;
  top: 50%;
  transform: translateY(-50%);
  background: #fff;
  border: 1px solid #eef0f3;
  border-radius: 16px;
  box-shadow: 0 10px 30px rgba(0, 0, 0, 0.08);
  padding: 8px 6px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  z-index: 900;
}
.side-rail button {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  background: none;
  border: none;
  border-radius: 10px;
  padding: 10px 12px;
  cursor: pointer;
  color: #666;
  transition: all 0.15s;
}
.side-rail button:hover {
  background: #fff6f2;
  color: #ff5a3c;
}
.ri { font-size: 18px; }
.rl { font-size: 11px; }

/* 分类面板 */
.cat-mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2100;
}
.cat-dialog {
  width: 640px;
  max-width: calc(100vw - 40px);
  background: #fff;
  border-radius: 20px;
  overflow: hidden;
  box-shadow: 0 30px 80px rgba(0, 0, 0, 0.3);
}
.cat-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px 24px;
  border-bottom: 1px solid #f0f0f3;
}
.cat-head h2 { margin: 0; font-size: 19px; }
.cat-head .x { background: none; border: none; font-size: 16px; color: #b0b5bd; cursor: pointer; }
.cat-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  padding: 24px;
}
.cat-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 22px 0;
  border: 1px solid #eef0f3;
  border-radius: 14px;
  background: #fff;
  font-size: 14px;
  color: #444;
  cursor: pointer;
  transition: all 0.15s;
}
.cat-cell:hover {
  border-color: #ffb39c;
  background: #fff8f5;
  color: #ff5a3c;
  transform: translateY(-2px);
}
.cc-ic { font-size: 24px; }

.foot {
  text-align: center;
  padding: 30px;
  color: #a8adb6;
  font-size: 12px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}
.entries {
  display: flex;
  align-items: center;
  gap: 10px;
}
.divider {
  color: #d5d9df;
}
.merchant-entry {
  background: none;
  border: none;
  color: #c4c9d1;
  font-size: 12px;
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 3px;
}
.merchant-entry:hover {
  color: #ff5a3c;
}
.profile-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.mini-avatar {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #ff5a3c;
  color: #fff;
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

/* ---------- 首次访问欢迎页 ---------- */
.welcome-mask {
  position: fixed;
  inset: 0;
  z-index: 2600;
  background: #0d1119;
  overflow: auto;
}
.welcome-screen {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  background: #0d1119;
  color: #fff;
  overflow: hidden;
}
.welcome-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.welcome-shade {
  position: absolute;
  inset: 0;
  background: radial-gradient(ellipse at 50% 42%, rgba(8, 10, 16, 0.78) 0%, rgba(8, 10, 16, 0.54) 42%, rgba(8, 10, 16, 0.2) 72%, rgba(8, 10, 16, 0.18) 100%),
    linear-gradient(180deg, rgba(8, 10, 16, 0.35) 0%, transparent 32%, rgba(8, 10, 16, 0.35) 100%);
}
.welcome-x {
  position: absolute;
  top: 22px;
  right: 26px;
  z-index: 6;
  width: 38px;
  height: 38px;
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: 12px;
  background: rgba(0, 0, 0, 0.25);
  color: #fff;
  font-size: 15px;
  cursor: pointer;
  backdrop-filter: blur(10px);
  transition: background 0.15s;
}
.welcome-x:hover {
  background: rgba(0, 0, 0, 0.4);
}

.welcome-content {
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 28px;
  width: 100%;
  max-width: 860px;
  margin: 0 auto;
  padding: clamp(56px, 9vh, 110px) 24px 48px;
  text-align: center;
}
.welcome-intro {
  text-align: center;
}
.welcome-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  color: #ffd8c9;
}
.brand-dot {
  width: 30px;
  height: 30px;
  border-radius: 10px;
  background: linear-gradient(135deg, #ff9a72, #ff5a3c);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}
.brand-pill {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 1.2px;
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.3);
  border-radius: 5px;
  padding: 2px 6px;
}
.welcome-kicker {
  margin-top: 24px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 3.4px;
  color: #ffb08f;
}
.welcome-intro h1 {
  margin: 12px 0;
  font-size: clamp(34px, 5vw, 64px);
  line-height: 1.08;
  font-weight: 800;
  letter-spacing: -1.2px;
  color: #fff;
  white-space: nowrap;
  text-shadow: 0 2px 24px rgba(0, 0, 0, 0.25);
}
.welcome-intro h1 em {
  font-style: normal;
  background: linear-gradient(135deg, #ffd0bd, #ff7b52 70%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.welcome-intro > p {
  margin: 0 auto;
  max-width: 520px;
  font-size: 15px;
  line-height: 1.9;
  color: rgba(255, 255, 255, 0.72);
}

.welcome-panel {
  width: 100%;
  max-width: 760px;
  padding: 22px 26px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 22px;
  background: rgba(12, 16, 24, 0.35);
  backdrop-filter: blur(14px);
  box-shadow: 0 24px 60px rgba(0, 0, 0, 0.22);
}
.panel-kicker {
  margin-bottom: 14px;
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 2px;
  color: #ffc2a8;
}
.welcome-features {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 6px;
}
.welcome-features span {
  padding: 7px 6px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.06);
  color: rgba(255, 255, 255, 0.82);
  font-size: 11px;
  text-align: center;
}
.welcome-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  margin-top: 22px;
}
.welcome-primary,
.welcome-ghost {
  min-width: 230px;
  border-radius: 14px;
  padding: 16px 30px;
  font-size: 16px;
  font-weight: 700;
  cursor: pointer;
  transition: transform 0.15s, filter 0.15s;
}
.welcome-primary {
  border: none;
  background: linear-gradient(135deg, #ff7b52, #ff5a3c);
  color: #fff;
  box-shadow: 0 10px 26px rgba(255, 90, 60, 0.3);
}
.welcome-ghost {
  border: 1px solid rgba(255, 255, 255, 0.28);
  background: rgba(255, 255, 255, 0.07);
  color: #fff;
}
.welcome-primary:hover,
.welcome-ghost:hover {
  transform: translateY(-1px);
  filter: brightness(1.06);
}
.welcome-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 14px;
  font-size: 12px;
}
.welcome-links button {
  border: none;
  background: none;
  color: rgba(255, 255, 255, 0.68);
  cursor: pointer;
  padding: 0;
}
.welcome-links button:hover {
  color: #ffb08f;
}
.welcome-dot {
  color: rgba(255, 255, 255, 0.35);
}

.welcome-enter-active,
.welcome-leave-active {
  transition: opacity 0.25s ease;
}
.welcome-enter-active .welcome-screen,
.welcome-leave-active .welcome-screen {
  transition: transform 0.35s cubic-bezier(0.22, 0.8, 0.3, 1);
}
.welcome-enter-from,
.welcome-leave-to {
  opacity: 0;
}
.welcome-enter-from .welcome-screen,
.welcome-leave-to .welcome-screen {
  transform: scale(1.015);
}

@media (max-width: 900px) {
  .welcome-content {
    gap: 22px;
    padding: 44px 22px 44px;
  }
  .welcome-intro h1 {
    font-size: clamp(30px, 7vw, 46px);
  }
  .welcome-intro > p {
    font-size: 14px;
  }
  .welcome-panel {
    padding: 18px;
  }
  .welcome-features {
    grid-template-columns: repeat(2, 1fr);
  }
  .welcome-actions {
    flex-direction: column;
  }
  .welcome-primary,
  .welcome-ghost {
    width: 100%;
    min-width: 0;
  }
  .welcome-shade {
    background: linear-gradient(180deg, rgba(8, 10, 16, 0.58) 0%, rgba(8, 10, 16, 0.45) 45%, rgba(8, 10, 16, 0.8) 100%);
  }
  .welcome-x {
    top: 14px;
    right: 14px;
  }
}

@media (max-width: 560px) {
  .welcome-content {
    padding: 34px 16px 38px;
  }
  .welcome-intro h1 {
    font-size: 31px;
  }
  .welcome-panel {
    padding: 16px;
  }
}

</style>
