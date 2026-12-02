<script setup>
import { ref, onMounted } from 'vue'

const emit = defineEmits(['close', 'open-product'])

const shops = ref([])
const current = ref(null)
const products = ref([])
const loading = ref(true)
const error = ref('')

onMounted(loadShops)

async function loadShops() {
  loading.value = true
  try {
    const res = await fetch('/api/shops')
    shops.value = res.ok ? await res.json() : []
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function openShop(s) {
  current.value = s
  products.value = []
  try {
    const res = await fetch(`/api/shops/${s.id}/products`)
    products.value = res.ok ? await res.json() : []
  } catch (e) {
    error.value = e.message
  }
}

function pick(p) {
  emit('open-product', p)
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <div class="head-left">
          <button v-if="current" class="back" @click="current = null">← 全部店铺</button>
          <h2>{{ current ? current.name : '店铺' }}</h2>
          <span v-if="current" class="sub">{{ current.followers }} 粉丝 · {{ current.productCount }} 件在售</span>
        </div>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="body">
        <div v-if="loading" class="empty">加载中…</div>

        <!-- 店铺列表 -->
        <div v-else-if="!current" class="shop-list">
          <div v-for="s in shops" :key="s.id" class="shop-card" @click="openShop(s)">
            <div class="shop-avatar">{{ s.name?.slice(0, 1) }}</div>
            <div class="shop-info">
              <div class="shop-name">{{ s.name }}</div>
              <div class="shop-desc">{{ s.description || '暂无简介' }}</div>
              <div class="shop-meta">{{ s.followers }} 粉丝 · {{ s.productCount }} 件在售</div>
            </div>
            <span class="arrow">›</span>
          </div>
          <div v-if="!shops.length" class="empty">暂无店铺</div>
        </div>

        <!-- 店铺商品 -->
        <div v-else class="grid">
          <div v-for="p in products" :key="p.id" class="prod" @click="pick(p)">
            <img :src="p.coverUrl" :alt="p.name" />
            <div class="pname">{{ p.name }}</div>
            <div class="pmeta">
              <span class="price">¥{{ p.price }}</span>
              <span v-if="p.reviewCount > 0">★ {{ p.avgScore }}</span>
              <span v-else>已售 {{ p.soldCount || 0 }}</span>
            </div>
          </div>
          <div v-if="!products.length" class="empty">该店铺暂无在售商品</div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.5); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog { width: 92vw; max-width: 1100px; height: 86vh; background: #fff; border-radius: 20px; display: flex; flex-direction: column; overflow: hidden; box-shadow: 0 30px 80px rgba(0,0,0,.3); }
.head { display: flex; justify-content: space-between; align-items: center; padding: 20px 26px; border-bottom: 1px solid #f0f0f3; }
.head-left { display: flex; align-items: center; gap: 14px; }
.head h2 { margin: 0; font-size: 19px; }
.sub { font-size: 12px; color: #8a8f99; }
.back { background: none; border: 1px solid #e3e6eb; border-radius: 999px; padding: 6px 14px; font-size: 13px; color: #666; cursor: pointer; }
.back:hover { border-color: #ffb39c; color: #ff5a3c; }
.x { background: none; border: none; font-size: 17px; color: #b0b5bd; cursor: pointer; }
.body { flex: 1; overflow-y: auto; padding: 20px 26px; }

.shop-card { display: flex; align-items: center; gap: 16px; padding: 16px 18px; border: 1px solid #eef0f3; border-radius: 14px; margin-bottom: 12px; cursor: pointer; transition: all .15s; }
.shop-card:hover { border-color: #ffd0c0; box-shadow: 0 8px 22px rgba(255,90,60,.08); transform: translateY(-1px); }
.shop-avatar { width: 54px; height: 54px; border-radius: 14px; background: linear-gradient(135deg,#ff8a6a,#ff5a3c); color: #fff; display: flex; align-items: center; justify-content: center; font-size: 20px; font-weight: 600; flex-shrink: 0; }
.shop-info { flex: 1; min-width: 0; }
.shop-name { font-size: 16px; font-weight: 600; }
.shop-desc { font-size: 12px; color: #8a8f99; margin-top: 4px; }
.shop-meta { font-size: 11px; color: #a8adb6; margin-top: 6px; }
.arrow { color: #c7cbd3; font-size: 20px; }

.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 16px; }
.prod { border: 1px solid #eef0f3; border-radius: 14px; overflow: hidden; cursor: pointer; transition: all .15s; background: #fff; }
.prod:hover { transform: translateY(-3px); box-shadow: 0 10px 26px rgba(0,0,0,.08); }
.prod img { width: 100%; height: 160px; object-fit: cover; display: block; }
.pname { padding: 10px 12px 4px; font-size: 13px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pmeta { display: flex; justify-content: space-between; padding: 0 12px 12px; font-size: 12px; color: #a0a5ae; }
.price { color: #ff5a3c; font-weight: 700; font-size: 15px; }

.empty { text-align: center; color: #a8adb6; padding: 50px 0; font-size: 14px; }
.err { color: #d9483b; font-size: 13px; text-align: center; }
</style>
