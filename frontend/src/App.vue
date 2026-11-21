<script setup>
import { ref, watch, onMounted } from 'vue'
import ChatWidget from './components/ChatWidget.vue'
import BuyModal from './components/BuyModal.vue'
import LoginModal from './components/LoginModal.vue'
import CartDrawer from './components/CartDrawer.vue'
import OrdersModal from './components/OrdersModal.vue'
import MerchantPanel from './components/MerchantPanel.vue'
import ProfileModal from './components/ProfileModal.vue'
import ProductDetailModal from './components/ProductDetailModal.vue'
import CheckoutModal from './components/CheckoutModal.vue'
import CouponCenter from './components/CouponCenter.vue'
import AdminPanel from './components/AdminPanel.vue'
import { chatStore, authStore, apiFetch } from './store'

// 商品从后端加载，不再前端硬编码
const products = ref([])
const productsLoading = ref(true)
const categories = ref([])
const activeCategory = ref('')
const keyword = ref('')
const sort = ref('default')

function pickCategory(name) {
  activeCategory.value = name === '全部' ? '' : name
  loadProducts()
}

const buyTarget = ref(null)
const showLogin = ref(false)
const showCart = ref(false)
const showOrders = ref(false)
const showMerchant = ref(false)
const showAdmin = ref(false)
const showProfile = ref(false)
const showCoupons = ref(false)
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

watch(() => authStore.token, loadCartCount)

async function loadProducts() {
  productsLoading.value = true
  try {
    const params = new URLSearchParams()
    if (activeCategory.value) params.set('category', activeCategory.value)
    if (keyword.value.trim()) params.set('keyword', keyword.value.trim())
    if (sort.value !== 'default') params.set('sort', sort.value)

    const res = await fetch(`/api/products?${params}`)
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
  loadCartCount()
  loadCategories()
  loadProducts()
  // 商家/平台后台走独立入口，普通用户端不出现入口按钮
  if (location.hash === '#merchant') showMerchant.value = true
  if (location.hash === '#admin') showAdmin.value = true
})

watch([showMerchant, showAdmin], ([m, a]) => {
  const hash = a ? '#admin' : m ? '#merchant' : ''
  history.replaceState(null, '', location.pathname + location.search + hash)
})

function onDetailBuy(p) {
  detailProduct.value = null
  buyTarget.value = p
}

/** BuyModal 选完规格 → 进收银台 */
function onDirectBuy(payload) {
  buyTarget.value = null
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

function buy(p) {
  buyTarget.value = p
}

function ask(p) {
  chatStore.open = true
  chatStore.pending = `我想买${p.name}，有什么规格可选？`
}
</script>

<template>
  <div v-if="!showMerchant && !showAdmin" class="page">
    <header class="nav">
      <div class="logo">小美商城</div>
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
          <button class="nav-btn" @click="showCoupons = true">优惠券</button>
          <button class="nav-btn" @click="showOrders = true">我的订单</button>
          <button class="nav-btn profile-btn" @click="showProfile = true">
            <span class="mini-avatar">{{ authStore.user.nickname?.slice(0, 1) }}</span>
            我的
          </button>
        </template>
        <button v-else class="login-btn" @click="showLogin = true">登录 / 注册</button>
      </div>
    </header>

    <section class="hero">
      <h1>双十一返场 · 全场会员 9 折</h1>
      <p>有疑问？点「问问小美」，查商品、查订单、退换货都能问</p>
    </section>

    <!-- 分类 + 搜索 + 排序 -->
    <section class="toolbar">
      <div class="cats">
        <button
          v-for="c in categories"
          :key="c.name"
          :class="{ active: (c.name === '全部' && !activeCategory) || c.name === activeCategory }"
          @click="pickCategory(c.name)"
        >
          {{ c.name }}<small>{{ c.count }}</small>
        </button>
      </div>
      <div class="search">
        <input
          v-model="keyword"
          placeholder="搜索商品，如 降噪耳机、保温杯"
          @keyup.enter="loadProducts"
        />
        <button class="go" @click="loadProducts">搜索</button>
        <select v-model="sort" @change="loadProducts">
          <option value="default">综合</option>
          <option value="price_asc">价格 ↑</option>
          <option value="price_desc">价格 ↓</option>
          <option value="newest">最新</option>
        </select>
      </div>
    </section>

    <section class="grid">
      <div v-if="productsLoading" class="loading">商品加载中…</div>
      <div v-else-if="!products.length" class="loading">
        没有找到相关商品，换个关键词试试
      </div>
      <div v-for="p in products" :key="p.id" class="card" @click="detailProduct = p">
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
            <button class="btn-ask" @click.stop="ask(p)">问问小美</button>
          </div>
        </div>
      </div>
    </section>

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

    <ChatWidget />
    <BuyModal
      v-if="buyTarget"
      :product="buyTarget"
      @close="buyTarget = null"
      @buy="onDirectBuy"
      @added="loadCartCount"
    />
    <LoginModal v-if="showLogin" @close="showLogin = false" />
    <CartDrawer
      v-if="showCart"
      @close="showCart = false; loadCartCount()"
      @checkout="onCartCheckout"
    />
    <CouponCenter v-if="showCoupons" @close="showCoupons = false" />
    <CheckoutModal
      v-if="checkout"
      :source="checkout.source"
      :items="checkout.items"
      :sku-id="checkout.skuId"
      @close="checkout = null; loadCartCount(); loadProducts()"
      @done="loadCartCount(); loadProducts()"
    />
    <OrdersModal v-if="showOrders" @close="showOrders = false" />
    <ProfileModal
      v-if="showProfile"
      @close="showProfile = false"
      @open-orders="showProfile = false; showOrders = true"
    />
    <ProductDetailModal
      v-if="detailProduct"
      :product="detailProduct"
      @close="detailProduct = null"
      @buy="onDetailBuy"
      @added="loadCartCount"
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

.hero {
  padding: 56px 40px;
  text-align: center;
  background: linear-gradient(135deg, #fff4ef, #ffe8df);
}
.hero h1 {
  margin: 0 0 10px;
  font-size: 28px;
  color: #3a2b26;
}
.hero p {
  margin: 0;
  color: #8a7b74;
  font-size: 14px;
}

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
</style>
