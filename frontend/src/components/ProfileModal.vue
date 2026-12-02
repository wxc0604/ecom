<script setup>
import { ref, onMounted } from 'vue'
import { apiFetch, authStore, clearAuth } from '../store'
import OrdersPanel from './OrdersPanel.vue'

const emit = defineEmits(['close', 'open-product'])

const menu = [
  {
    title: '订单中心',
    icon: '📦',
    items: [{ key: 'orders', label: '我的订单', icon: '🧾' }],
  },
  {
    title: '我的钱包',
    icon: '💰',
    items: [{ key: 'wallet', label: '余额充值', icon: '💳' }],
  },
  {
    title: '足迹收藏',
    icon: '⭐',
    items: [
      { key: 'history', label: '我的足迹', icon: '👣' },
      { key: 'favorites', label: '商品收藏', icon: '❤️' },
      { key: 'follows', label: '店铺关注', icon: '🏪' },
    ],
  },
  {
    title: '账户设置',
    icon: '⚙️',
    items: [
      { key: 'info', label: '个人信息', icon: '👤' },
      { key: 'address', label: '收货地址', icon: '📍' },
    ],
  },
]

const active = ref('orders')
const loading = ref(true)
const error = ref('')
const notice = ref('')

const profile = ref(null)
const wallet = ref({ balance: 0, points: 0, records: [] })
const favorites = ref([])
const history = ref([])
const follows = ref([])
const addresses = ref([])

// 地址表单
const showAddrForm = ref(false)
const addrForm = ref({ receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: 0 })

// 个人信息
const nicknameDraft = ref('')

// 充值
const rechargeAmount = ref(100)

const levelText = { NORMAL: '普通会员', SILVER: '银卡会员', GOLD: '金卡会员' }

onMounted(loadAll)

function flash(msg) {
  notice.value = msg
  setTimeout(() => (notice.value = ''), 2000)
}

async function loadAll() {
  loading.value = true
  try {
    const [p, w, f, h, fo, a] = await Promise.all([
      apiFetch('/api/user/profile').then((r) => (r.ok ? r.json() : null)),
      apiFetch('/api/wallet').then((r) => (r.ok ? r.json() : { balance: 0, points: 0, records: [] })),
      apiFetch('/api/user/favorites').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/user/history').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/user/follows').then((r) => (r.ok ? r.json() : [])),
      apiFetch('/api/user/addresses').then((r) => (r.ok ? r.json() : [])),
    ])
    profile.value = p
    wallet.value = w
    favorites.value = f
    history.value = h
    follows.value = fo
    addresses.value = a
    nicknameDraft.value = p?.nickname || ''
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function recharge() {
  const amount = Number(rechargeAmount.value)
  if (!amount || amount <= 0) {
    error.value = '请输入有效的充值金额'
    return
  }
  try {
    const res = await apiFetch('/api/wallet/recharge', {
      method: 'POST',
      body: JSON.stringify({ amount }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '充值失败')
    await loadAll()
    flash(`充值成功，当前余额 ¥${body.balance}`)
    error.value = ''
  } catch (e) {
    error.value = e.message
  }
}

async function saveNickname() {
  if (!nicknameDraft.value.trim()) {
    error.value = '昵称不能为空'
    return
  }
  try {
    const res = await apiFetch('/api/user/profile', {
      method: 'PUT',
      body: JSON.stringify({ nickname: nicknameDraft.value }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '保存失败')
    profile.value = body
    authStore.user = { ...authStore.user, nickname: body.nickname }
    localStorage.setItem('ecom_user', JSON.stringify(authStore.user))
    flash('昵称已更新')
  } catch (e) {
    error.value = e.message
  }
}

async function saveAddress() {
  const f = addrForm.value
  if (!f.receiver || !f.phone || !f.detail) {
    error.value = '请填写收件人、手机号和详细地址'
    return
  }
  try {
    const res = await apiFetch('/api/user/addresses', {
      method: 'POST',
      body: JSON.stringify(f),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '保存失败')
    addrForm.value = { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: 0 }
    showAddrForm.value = false
    await loadAll()
    flash('地址已保存')
  } catch (e) {
    error.value = e.message
  }
}

async function setDefault(a) {
  try {
    const res = await apiFetch(`/api/user/addresses/${a.id}`, {
      method: 'PUT',
      body: JSON.stringify({
        receiver: a.receiver, phone: a.phone, province: a.province,
        city: a.city, district: a.district, detail: a.detail, isDefault: 1,
      }),
    })
    if (!res.ok) throw new Error('设置失败')
    await loadAll()
  } catch (e) {
    error.value = e.message
  }
}

async function removeAddress(a) {
  try {
    await apiFetch(`/api/user/addresses/${a.id}`, { method: 'DELETE' })
    await loadAll()
  } catch (e) {
    error.value = e.message
  }
}

async function clearHistory() {
  try {
    await apiFetch('/api/user/history', { method: 'DELETE' })
    history.value = []
    flash('足迹已清空')
  } catch (e) {
    error.value = e.message
  }
}

function openProduct(item) {
  emit('open-product', {
    id: item.productId,
    shopId: item.shopId,
    name: item.name,
    price: item.price,
    coverUrl: item.coverUrl,
    sellingPoints: item.sellingPoints,
    category: item.category,
  })
}

function logout() {
  clearAuth()
  emit('close')
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <!-- 左侧导航 -->
      <aside class="side">
        <div class="me">
          <div class="avatar">{{ profile?.nickname?.slice(0, 1) || 'U' }}</div>
          <div class="me-name">{{ profile?.nickname }}</div>
          <div class="me-level">{{ levelText[profile?.level] || '普通会员' }}</div>
        </div>

        <nav>
          <div v-for="g in menu" :key="g.title" class="group">
            <div class="group-title">
              <span class="g-icon">{{ g.icon }}</span>
              <span>{{ g.title }}</span>
            </div>
            <div class="group-items">
              <button
                v-for="it in g.items"
                :key="it.key"
                :class="{ on: active === it.key }"
                @click="active = it.key"
              >
                <span class="i-icon">{{ it.icon }}</span>
                {{ it.label }}
              </button>
            </div>
          </div>
        </nav>

        <button class="logout" @click="logout">退出登录</button>
      </aside>

      <!-- 右侧内容 -->
      <main class="main">
        <div class="main-head">
          <h2>{{ menu.flatMap((g) => g.items).find((i) => i.key === active)?.label }}</h2>
          <button class="x" @click="emit('close')">✕</button>
        </div>

        <div v-if="loading" class="empty">加载中…</div>

        <div v-else class="content">
          <!-- 订单中心 -->
          <OrdersPanel v-if="active === 'orders'" @open-product="emit('open-product', $event)" />

          <!-- 我的钱包 -->
          <div v-else-if="active === 'wallet'">
            <div class="wallet-cards">
              <div class="wcard balance">
                <div class="wk">账户余额（元）</div>
                <div class="wv">¥{{ Number(wallet.balance || 0).toFixed(2) }}</div>
                <button class="wbtn" @click="rechargeAmount = 100">充值</button>
              </div>
              <div class="wcard">
                <div class="wk">积分</div>
                <div class="wv">{{ wallet.points || 0 }}</div>
                <div class="wsub">100 积分 = 1 元</div>
              </div>
            </div>

            <div class="recharge">
              <div class="label">选择充值金额</div>
              <div class="amounts">
                <button
                  v-for="a in [50, 100, 200, 500, 1000]"
                  :key="a"
                  :class="{ on: Number(rechargeAmount) === a }"
                  @click="rechargeAmount = a"
                >
                  ¥{{ a }}
                </button>
                <input v-model.number="rechargeAmount" type="number" min="1" placeholder="自定义" />
              </div>
              <button class="primary" @click="recharge">
                立即充值 ¥{{ Number(rechargeAmount) || 0 }}
              </button>
              <div class="hint">演示环境：点击后直接到账，不涉及真实支付</div>
            </div>

            <div class="label">账单流水</div>
            <div class="records">
              <div v-for="r in wallet.records || []" :key="r.id" class="record">
                <div class="rec-left">
                  <div class="rec-type">{{ r.remark || (r.type === 'RECHARGE' ? '充值' : '支付') }}</div>
                  <div class="rec-time">{{ (r.createdAt || '').replace('T', ' ').slice(0, 16) }}</div>
                </div>
                <div class="rec-right">
                  <div class="rec-amt" :class="{ minus: Number(r.amount) < 0 }">
                    {{ Number(r.amount) > 0 ? '+' : '' }}{{ r.amount }}
                  </div>
                  <div class="rec-after">余额 {{ r.balanceAfter }}</div>
                </div>
              </div>
              <div v-if="!(wallet.records || []).length" class="empty small">暂无流水</div>
            </div>
          </div>

          <!-- 我的足迹 -->
          <div v-else-if="active === 'history'" class="list">
            <div class="list-head">
              <span>最近浏览（{{ history.length }}）</span>
              <button v-if="history.length" class="link danger" @click="clearHistory">清空</button>
            </div>
            <div v-for="h in history" :key="h.productId" class="pitem" @click="openProduct(h)">
              <img :src="h.coverUrl" />
              <div class="pinfo">
                <div class="pname">{{ h.name }}</div>
                <div class="pprice">¥{{ h.price }}</div>
              </div>
              <span class="ptime">{{ (h.time || '').replace('T', ' ').slice(5, 16) }}</span>
            </div>
            <div v-if="!history.length" class="empty small">还没有浏览记录</div>
          </div>

          <!-- 商品收藏 -->
          <div v-else-if="active === 'favorites'" class="list">
            <div class="list-head"><span>收藏的商品（{{ favorites.length }}）</span></div>
            <div v-for="f in favorites" :key="f.productId" class="pitem" @click="openProduct(f)">
              <img :src="f.coverUrl" />
              <div class="pinfo">
                <div class="pname">{{ f.name }}</div>
                <div class="pprice">¥{{ f.price }}</div>
              </div>
              <span class="arrow">›</span>
            </div>
            <div v-if="!favorites.length" class="empty small">还没有收藏的商品</div>
          </div>

          <!-- 店铺关注 -->
          <div v-else-if="active === 'follows'" class="list">
            <div class="list-head"><span>关注的店铺（{{ follows.length }}）</span></div>
            <div v-for="s in follows" :key="s.shopId" class="shop-item">
              <div class="shop-avatar">{{ s.name?.slice(0, 1) }}</div>
              <div class="pinfo">
                <div class="pname">{{ s.name }}</div>
                <div class="psub">{{ s.description || '暂无简介' }} · {{ s.followers }} 粉丝</div>
              </div>
            </div>
            <div v-if="!follows.length" class="empty small">还没有关注的店铺</div>
          </div>

          <!-- 个人信息 -->
          <div v-else-if="active === 'info'" class="info">
            <div class="field">
              <label>昵称</label>
              <div class="row">
                <input v-model.trim="nicknameDraft" maxlength="20" />
                <button class="primary sm" @click="saveNickname">保存</button>
              </div>
            </div>
            <div class="field"><label>手机号</label><div class="ro">{{ profile?.phone }}</div></div>
            <div class="field"><label>会员等级</label><div class="ro">{{ levelText[profile?.level] || '普通会员' }}</div></div>
            <div class="field"><label>积分</label><div class="ro">{{ profile?.points ?? 0 }} 分</div></div>
            <div class="field"><label>账户余额</label><div class="ro">¥{{ Number(profile?.balance || 0).toFixed(2) }}</div></div>
            <div class="field"><label>用户 ID</label><div class="ro">{{ profile?.id }}</div></div>
          </div>

          <!-- 收货地址 -->
          <div v-else-if="active === 'address'" class="list">
            <div class="list-head">
              <span>收货地址（{{ addresses.length }}）</span>
              <button class="link" @click="showAddrForm = !showAddrForm">
                {{ showAddrForm ? '取消' : '+ 新增' }}
              </button>
            </div>

            <div v-if="showAddrForm" class="addr-form">
              <div class="row2">
                <input v-model.trim="addrForm.receiver" placeholder="收件人" />
                <input v-model.trim="addrForm.phone" maxlength="11" placeholder="手机号" />
              </div>
              <div class="row3">
                <input v-model.trim="addrForm.province" placeholder="省" />
                <input v-model.trim="addrForm.city" placeholder="市" />
                <input v-model.trim="addrForm.district" placeholder="区" />
              </div>
              <input v-model.trim="addrForm.detail" placeholder="详细地址" />
              <button class="primary sm" @click="saveAddress">保存地址</button>
            </div>

            <div v-for="a in addresses" :key="a.id" class="addr">
              <div class="addr-main">
                <div class="addr-top">
                  {{ a.receiver }} {{ a.phone }}
                  <span v-if="a.isDefault === 1" class="default">默认</span>
                </div>
                <div class="addr-detail">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
              </div>
              <div class="addr-ops">
                <button v-if="a.isDefault !== 1" class="link" @click="setDefault(a)">设默认</button>
                <button class="link danger" @click="removeAddress(a)">删除</button>
              </div>
            </div>
            <div v-if="!addresses.length && !showAddrForm" class="empty small">还没有收货地址</div>
          </div>

          <div v-if="error" class="err">{{ error }}</div>
        </div>

        <transition name="fade">
          <div v-if="notice" class="toast">{{ notice }}</div>
        </transition>
      </main>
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
  overflow: hidden;
  box-shadow: 0 30px 80px rgba(0,0,0,.3);
}

/* 左侧导航 */
.side { width: 240px; background: #fafbfc; border-right: 1px solid #eef0f3; display: flex; flex-direction: column; flex-shrink: 0; }
.me { padding: 24px 20px; text-align: center; border-bottom: 1px solid #eef0f3; }
.avatar { width: 64px; height: 64px; margin: 0 auto 10px; border-radius: 50%; background: linear-gradient(135deg,#ff8a6a,#ff5a3c); color: #fff; display: flex; align-items: center; justify-content: center; font-size: 24px; font-weight: 600; }
.me-name { font-size: 16px; font-weight: 600; }
.me-level { font-size: 11px; color: #ff5a3c; background: #fff2ec; border-radius: 999px; padding: 3px 10px; display: inline-block; margin-top: 6px; }
nav { flex: 1; overflow-y: auto; padding: 14px 12px; }
.group { margin-bottom: 22px; }
.group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
  color: #2b2b2b;
  padding: 6px 10px 10px;
}
.g-icon { font-size: 16px; }
.group-items { border-left: 2px solid #f0f0f3; margin-left: 14px; padding-left: 6px; }
nav button {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  text-align: left;
  background: none;
  border: none;
  padding: 9px 12px;
  border-radius: 8px;
  font-size: 13px;
  color: #6b7280;
  cursor: pointer;
  transition: all .15s;
}
.i-icon { font-size: 13px; opacity: .85; }
nav button:hover { background: #f2f4f7; color: #ff5a3c; }
nav button.on { background: #fff2ec; color: #ff5a3c; font-weight: 600; }
.logout { margin: 12px; padding: 10px; border: 1px solid #e3e6eb; background: #fff; color: #d9483b; border-radius: 10px; font-size: 13px; cursor: pointer; }
.logout:hover { background: #fff5f4; }

/* 右侧内容 */
.main { flex: 1; display: flex; flex-direction: column; min-width: 0; position: relative; }
.main-head { display: flex; justify-content: space-between; align-items: center; padding: 20px 28px; border-bottom: 1px solid #f0f0f3; }
.main-head h2 { margin: 0; font-size: 18px; }
.x { background: none; border: none; font-size: 16px; color: #b0b5bd; cursor: pointer; }
.content { flex: 1; overflow-y: auto; padding: 22px 28px 30px; }

.empty { text-align: center; color: #a8adb6; padding: 40px 0; font-size: 14px; }
.empty.small { padding: 16px 0; font-size: 13px; }

/* 钱包 */
.wallet-cards { display: grid; grid-template-columns: 1.6fr 1fr; gap: 16px; margin-bottom: 22px; }
.wcard { border: 1px solid #eef0f3; border-radius: 14px; padding: 20px 22px; background: #fff; }
.wcard.balance { background: linear-gradient(135deg,#ff7a55,#ff5a3c); border: none; color: #fff; position: relative; }
.wk { font-size: 12px; opacity: .85; }
.wv { font-size: 32px; font-weight: 700; margin-top: 8px; }
.wsub { font-size: 11px; color: #a8adb6; margin-top: 6px; }
.wbtn { position: absolute; right: 20px; bottom: 20px; background: #fff; color: #ff5a3c; border: none; border-radius: 999px; padding: 6px 16px; font-size: 12px; cursor: pointer; }
.recharge { border: 1px solid #eef0f3; border-radius: 14px; padding: 18px 20px; margin-bottom: 22px; }
.label { font-size: 12px; color: #8a8f99; margin-bottom: 10px; }
.amounts { display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 14px; }
.amounts button { border: 1px solid #e3e6eb; background: #fff; border-radius: 10px; padding: 10px 22px; font-size: 14px; cursor: pointer; }
.amounts button.on { border-color: #ff5a3c; color: #ff5a3c; background: #fff6f2; font-weight: 600; }
.amounts input { width: 120px; padding: 10px 12px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; }
.primary { background: #ff5a3c; color: #fff; border: none; border-radius: 10px; padding: 11px 24px; font-size: 14px; cursor: pointer; }
.primary.sm { padding: 8px 16px; font-size: 13px; }
.hint { font-size: 11px; color: #a8adb6; margin-top: 10px; }
.records { border: 1px solid #eef0f3; border-radius: 14px; overflow: hidden; }
.record { display: flex; justify-content: space-between; align-items: center; padding: 12px 18px; border-bottom: 1px solid #f7f8fa; }
.record:last-child { border-bottom: none; }
.rec-type { font-size: 13px; color: #333; }
.rec-time { font-size: 11px; color: #a8adb6; margin-top: 3px; }
.rec-right { text-align: right; }
.rec-amt { font-size: 15px; font-weight: 600; color: #22b573; }
.rec-amt.minus { color: #ff5a3c; }
.rec-after { font-size: 11px; color: #a8adb6; margin-top: 3px; }

/* 列表 */
.list-head { display: flex; justify-content: space-between; align-items: center; font-size: 13px; color: #8a8f99; margin-bottom: 12px; }
.link { background: none; border: none; color: #ff5a3c; font-size: 12px; cursor: pointer; padding: 2px; }
.link.danger { color: #9aa0a9; }
.pitem {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  border: 1px solid #eef0f3;
  border-radius: 12px;
  margin-bottom: 10px;
  cursor: pointer;
  transition: all .15s;
}
.pitem:hover { border-color: #ffd0c0; box-shadow: 0 6px 18px rgba(255,90,60,.08); transform: translateY(-1px); }
.pitem img { width: 64px; height: 64px; border-radius: 10px; object-fit: cover; }
.pinfo { flex: 1; min-width: 0; }
.pname { font-size: 14px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pprice { font-size: 14px; color: #ff5a3c; font-weight: 600; margin-top: 5px; }
.psub { font-size: 11px; color: #9aa0a9; margin-top: 4px; }
.ptime { font-size: 11px; color: #a8adb6; }
.arrow { color: #c7cbd3; font-size: 18px; }
.shop-item {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  border: 1px solid #eef0f3;
  border-radius: 12px;
  margin-bottom: 10px;
  transition: all .15s;
}
.shop-item:hover { border-color: #ffd0c0; box-shadow: 0 6px 18px rgba(255,90,60,.08); }
.shop-avatar { width: 48px; height: 48px; border-radius: 12px; background: linear-gradient(135deg,#ff8a6a,#ff5a3c); color: #fff; display: flex; align-items: center; justify-content: center; font-size: 17px; font-weight: 600; flex-shrink: 0; }

/* 个人信息 */
.info { max-width: 640px; }
.field {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 16px 18px;
  border: 1px solid #eef0f3;
  border-radius: 12px;
  margin-bottom: 10px;
}
.field label { width: 90px; flex-shrink: 0; font-size: 13px; color: #8a8f99; margin: 0; }
.field .ro { font-size: 14px; color: #333; }
.field .row { flex: 1; }
.row { display: flex; gap: 10px; }
.row input { flex: 1; padding: 10px 13px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; }

/* 地址 */
.addr-form { display: flex; flex-direction: column; gap: 8px; margin-bottom: 16px; }
.addr-form input { padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.row2, .row3 { display: flex; gap: 8px; }
.row2 input, .row3 input { flex: 1; }
.addr { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; padding: 12px 14px; border: 1px solid #eef0f3; border-radius: 10px; margin-bottom: 8px; }
.addr-top { font-size: 13px; font-weight: 600; }
.default { font-size: 10px; color: #ff5a3c; border: 1px solid #ffd0c0; border-radius: 4px; padding: 0 4px; margin-left: 6px; }
.addr-detail { font-size: 12px; color: #8a8f99; margin-top: 3px; }
.addr-ops { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; }

.err { color: #d9483b; font-size: 13px; margin-top: 12px; }
.toast { position: absolute; bottom: 24px; left: 50%; transform: translateX(-50%); background: rgba(31,36,48,.92); color: #fff; padding: 9px 18px; border-radius: 999px; font-size: 13px; }
.fade-enter-active, .fade-leave-active { transition: opacity .2s; }
.fade-enter-from, .fade-leave-to { opacity: 0; }
</style>
