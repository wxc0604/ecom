<script setup>
import { ref, onMounted } from 'vue'
import { apiFetch, authStore, clearAuth } from '../store'

const emit = defineEmits(['close', 'open-orders'])

const profile = ref(null)
const addresses = ref([])
const loading = ref(true)
const error = ref('')
const showForm = ref(false)
const form = ref({ receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: 0 })

onMounted(load)

async function load() {
  loading.value = true
  try {
    const [p, a] = await Promise.all([
      apiFetch('/api/user/profile').then((r) => (r.ok ? r.json() : null)),
      apiFetch('/api/user/addresses').then((r) => (r.ok ? r.json() : [])),
    ])
    profile.value = p
    addresses.value = a
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function saveAddress() {
  const f = form.value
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
    form.value = { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: 0 }
    showForm.value = false
    error.value = ''
    await load()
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
    await load()
  } catch (e) {
    error.value = e.message
  }
}

async function removeAddress(a) {
  try {
    await apiFetch(`/api/user/addresses/${a.id}`, { method: 'DELETE' })
    await load()
  } catch (e) {
    error.value = e.message
  }
}

function logout() {
  clearAuth()
  emit('close')
}

const levelText = { NORMAL: '普通会员', SILVER: '银卡会员', GOLD: '金卡会员' }
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>我的</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div v-if="loading" class="empty">加载中…</div>

      <div v-else class="body">
        <!-- 用户卡片 -->
        <div class="user-card">
          <div class="avatar">{{ profile?.nickname?.slice(0, 1) || 'U' }}</div>
          <div class="info">
            <div class="name">{{ profile?.nickname }}</div>
            <div class="sub">{{ profile?.phone }}</div>
          </div>
          <div class="level">{{ levelText[profile?.level] || '普通会员' }}</div>
        </div>

        <div class="stats">
          <div><b>{{ profile?.points ?? 0 }}</b><span>积分</span></div>
          <div><b>{{ addresses.length }}</b><span>收货地址</span></div>
          <button class="stat-btn" @click="emit('open-orders')">我的订单 →</button>
        </div>

        <!-- 地址 -->
        <div class="section">
          <div class="section-head">
            <span>收货地址</span>
            <button class="link" @click="showForm = !showForm">{{ showForm ? '取消' : '+ 新增' }}</button>
          </div>

          <div v-if="showForm" class="form">
            <div class="row2">
              <input v-model.trim="form.receiver" placeholder="收件人" />
              <input v-model.trim="form.phone" maxlength="11" placeholder="手机号" />
            </div>
            <div class="row3">
              <input v-model.trim="form.province" placeholder="省" />
              <input v-model.trim="form.city" placeholder="市" />
              <input v-model.trim="form.district" placeholder="区" />
            </div>
            <input v-model.trim="form.detail" placeholder="详细地址" />
            <button class="primary" @click="saveAddress">保存地址</button>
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

          <div v-if="!addresses.length && !showForm" class="empty small">还没有收货地址</div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>

        <button class="logout" @click="logout">退出登录</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2000; }
.dialog { width: 440px; max-width: calc(100vw - 32px); max-height: 86vh; background:#fff; border-radius:16px; display:flex; flex-direction:column; overflow:hidden; }
.head { display:flex; justify-content:space-between; align-items:center; padding:16px 20px; font-weight:600; border-bottom:1px solid #f0f0f3; }
.x { background:none;border:none;font-size:15px;color:#999;cursor:pointer; }
.body { padding:16px 20px; overflow-y:auto; }
.empty { text-align:center;color:#a8adb6;padding:40px 0;font-size:14px; }
.empty.small { padding:16px 0; font-size:13px; }
.user-card { display:flex; align-items:center; gap:12px; padding:14px; background:linear-gradient(135deg,#fff4ef,#ffe8df); border-radius:12px; }
.avatar { width:46px;height:46px;border-radius:50%;background:#ff5a3c;color:#fff;display:flex;align-items:center;justify-content:center;font-size:18px;font-weight:600; }
.info { flex:1; }
.name { font-size:15px;font-weight:600; }
.sub { font-size:12px;color:#8a8f99;margin-top:2px; }
.level { font-size:11px;background:#fff;color:#ff5a3c;border-radius:999px;padding:4px 10px; }
.stats { display:flex; align-items:center; gap:24px; padding:16px 4px; border-bottom:1px solid #f5f6f8; }
.stats > div { display:flex; flex-direction:column; align-items:center; }
.stats b { font-size:18px; }
.stats span { font-size:11px; color:#8a8f99; margin-top:2px; }
.stat-btn { margin-left:auto; background:none;border:none;color:#ff5a3c;font-size:13px;cursor:pointer; }
.section { margin-top:16px; }
.section-head { display:flex; justify-content:space-between; align-items:center; font-size:14px; font-weight:600; margin-bottom:10px; }
.link { background:none;border:none;color:#ff5a3c;font-size:12px;cursor:pointer;padding:2px; }
.link.danger { color:#9aa0a9; }
.form { display:flex; flex-direction:column; gap:8px; margin-bottom:12px; }
.form input { padding:9px 12px; border:1px solid #e3e6eb; border-radius:8px; font-size:13px; outline:none; }
.row2, .row3 { display:flex; gap:8px; }
.row2 input, .row3 input { flex:1; }
.primary { background:#ff5a3c;color:#fff;border:none;border-radius:8px;padding:9px;font-size:13px;cursor:pointer; }
.addr { display:flex; justify-content:space-between; align-items:flex-start; gap:10px; padding:10px 12px; border:1px solid #eef0f3; border-radius:10px; margin-bottom:8px; }
.addr-top { font-size:13px; font-weight:600; }
.default { font-size:10px; color:#ff5a3c; border:1px solid #ffd0c0; border-radius:4px; padding:0 4px; margin-left:6px; }
.addr-detail { font-size:12px; color:#8a8f99; margin-top:3px; }
.addr-ops { display:flex; flex-direction:column; align-items:flex-end; gap:4px; }
.logout { width:100%; margin-top:20px; padding:10px; border:1px solid #e3e6eb; background:#fff; color:#d9483b; border-radius:10px; font-size:14px; cursor:pointer; }
.err { color:#d9483b;font-size:13px;margin-top:10px; }
</style>
