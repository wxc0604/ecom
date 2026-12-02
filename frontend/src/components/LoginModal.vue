<script setup>
import { ref, computed, onUnmounted } from 'vue'
import { setAuth, clearAuth } from '../store'

const props = defineProps({
  /** 默认身份入口：USER / MERCHANT / ADMIN */
  initialRole: { type: String, default: 'USER' },
  /** 顶部提示文案，如"登录后才能下单" */
  hint: { type: String, default: '' },
})
const emit = defineEmits(['close', 'success'])

const roles = [
  { key: 'USER', label: '用户登录', icon: '🛍️', desc: '购物、下单、售后与 AI 客服' },
  { key: 'MERCHANT', label: '商家登录', icon: '🏪', desc: '商品、订单、售后与经营数据' },
  { key: 'ADMIN', label: '内部登录', icon: '🛡️', desc: '平台运营与审核（仅限内部人员）' },
]

const role = ref(props.initialRole)
const mode = ref('login') // login | register（仅用户端可注册）
const phone = ref('')
const password = ref('')
const code = ref('')
const nickname = ref('')
const error = ref('')
const loading = ref(false)
const countdown = ref(0)
const demoCode = ref('')

let timer = null

const currentRole = computed(() => roles.find((r) => r.key === role.value))
const canRegister = computed(() => role.value === 'USER')
const phoneValid = computed(() => /^1[3-9]\d{9}$/.test(phone.value))
const canSubmit = computed(() => {
  if (!phoneValid.value || password.value.length < 6) return false
  if (mode.value === 'register' && code.value.length !== 6) return false
  return !loading.value
})

function switchRole(r) {
  role.value = r
  mode.value = 'login'
  error.value = ''
  demoCode.value = ''
}

function switchMode(m) {
  mode.value = m
  error.value = ''
  demoCode.value = ''
}

async function sendCode() {
  if (!phoneValid.value || countdown.value > 0) return
  error.value = ''
  try {
    const res = await fetch('/api/user/send-code', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify({ phone: phone.value }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '发送失败')
    demoCode.value = body.code
    countdown.value = 60
    timer = setInterval(() => {
      countdown.value--
      if (countdown.value <= 0) clearInterval(timer)
    }, 1000)
  } catch (e) {
    error.value = e.message
  }
}

async function submit() {
  if (!canSubmit.value) return
  loading.value = true
  error.value = ''
  try {
    const url = mode.value === 'login' ? '/api/user/login' : '/api/user/register'
    const payload =
      mode.value === 'login'
        ? { phone: phone.value, password: password.value }
        : { phone: phone.value, password: password.value, code: code.value, nickname: nickname.value }

    const res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify(payload),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '操作失败')

    // 内部入口必须真的是管理员
    if (role.value === 'ADMIN' && body.user?.role !== 'ADMIN') {
      throw new Error('该账号不是平台内部账号，请使用「用户登录」')
    }

    setAuth(body.token, body.user)
    emit('success', { user: body.user, role: role.value })
    emit('close')
  } catch (e) {
    // 登录失败时不要留下半截登录态
    if (role.value === 'ADMIN') clearAuth()
    error.value = e.message
  } finally {
    loading.value = false
  }
}

onUnmounted(() => timer && clearInterval(timer))
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <button class="x" @click="emit('close')">✕</button>

      <div class="brand">
        <div class="logo">小美商城</div>
        <div class="sub">{{ currentRole.desc }}</div>
      </div>

      <div v-if="hint" class="hint">{{ hint }}</div>

      <!-- 身份选择 -->
      <div class="roles">
        <button
          v-for="r in roles"
          :key="r.key"
          class="role"
          :class="{ active: role === r.key }"
          @click="switchRole(r.key)"
        >
          <span class="role-ic">{{ r.icon }}</span>
          <span>{{ r.label }}</span>
        </button>
      </div>

      <div class="body">
        <div v-if="canRegister" class="tabs">
          <button :class="{ active: mode === 'login' }" @click="switchMode('login')">登录</button>
          <button :class="{ active: mode === 'register' }" @click="switchMode('register')">注册新账号</button>
        </div>

        <label>手机号</label>
        <input v-model.trim="phone" maxlength="11" placeholder="请输入手机号" @keyup.enter="submit" />

        <template v-if="mode === 'register'">
          <label>验证码</label>
          <div class="code-row">
            <input v-model.trim="code" maxlength="6" placeholder="6 位验证码" />
            <button class="code-btn" :disabled="!phoneValid || countdown > 0" @click="sendCode">
              {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
            </button>
          </div>
          <div v-if="demoCode" class="hint green">演示环境验证码：<b>{{ demoCode }}</b></div>

          <label>昵称（可选）</label>
          <input v-model.trim="nickname" maxlength="20" placeholder="不填自动生成" />
        </template>

        <label>密码</label>
        <input v-model="password" type="password" maxlength="32" placeholder="至少 6 位" @keyup.enter="submit" />

        <div v-if="error" class="err">{{ error }}</div>

        <button class="submit" :disabled="!canSubmit" @click="submit">
          {{ loading ? '处理中…' : mode === 'register' ? '注册并登录' : `进入${currentRole.label.replace('登录', '')}` }}
        </button>

        <div class="demo">
          <div v-if="role === 'USER'">演示用户：13800138000 / 123456</div>
          <div v-else-if="role === 'MERCHANT'">演示商家：13800138000 / 123456（已是店主）</div>
          <div v-else>演示管理员：13800138000 / 123456</div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.5); display: flex; align-items: center; justify-content: center; z-index: 2300; }
.dialog { position: relative; width: 420px; max-width: calc(100vw - 32px); max-height: 92vh; overflow-y: auto; background: #fff; border-radius: 18px; padding: 26px 26px 22px; box-shadow: 0 30px 80px rgba(0,0,0,.3); }
.x { position: absolute; right: 14px; top: 12px; background: none; border: none; font-size: 15px; color: #b0b5bd; cursor: pointer; }

.brand { text-align: center; margin-bottom: 16px; }
.logo { font-size: 21px; font-weight: 700; color: #ff5a3c; }
.sub { font-size: 12px; color: #8a8f99; margin-top: 6px; }

.hint { font-size: 12px; color: #ff5a3c; background: #fff6f2; border: 1px solid #ffe0d5; border-radius: 10px; padding: 8px 12px; margin-bottom: 14px; text-align: center; }
.hint.green { color: #22b573; background: #e9f8f0; border-color: #c9eeda; margin-top: 8px; text-align: left; }

.roles { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin-bottom: 18px; }
.role { display: flex; flex-direction: column; align-items: center; gap: 4px; padding: 12px 4px; border: 1px solid #e3e6eb; border-radius: 12px; background: #fff; font-size: 12px; color: #666; cursor: pointer; transition: all .15s; }
.role:hover { border-color: #ffb39c; }
.role.active { border-color: #ff5a3c; background: #fff6f2; color: #ff5a3c; font-weight: 600; }
.role-ic { font-size: 18px; }

.tabs { display: flex; gap: 20px; margin-bottom: 12px; border-bottom: 1px solid #f0f0f3; }
.tabs button { background: none; border: none; padding: 8px 0; font-size: 13px; color: #8a8f99; cursor: pointer; border-bottom: 2px solid transparent; }
.tabs button.active { color: #ff5a3c; border-bottom-color: #ff5a3c; font-weight: 600; }

label { display: block; font-size: 12px; color: #8a8f99; margin: 12px 0 6px; }
input { width: 100%; padding: 11px 13px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 14px; outline: none; font-family: inherit; }
input:focus { border-color: #ffb39c; box-shadow: 0 0 0 3px rgba(255,90,60,.1); }
.code-row { display: flex; gap: 8px; }
.code-btn { flex-shrink: 0; padding: 0 14px; border: 1px solid #ffd0c0; background: #fff6f2; color: #ff5a3c; border-radius: 10px; font-size: 13px; cursor: pointer; }
.code-btn:disabled { opacity: .5; cursor: not-allowed; }
.err { margin-top: 12px; color: #d9483b; font-size: 13px; }
.submit { width: 100%; margin-top: 20px; padding: 12px 0; border: none; border-radius: 10px; background: #ff5a3c; color: #fff; font-size: 15px; cursor: pointer; }
.submit:disabled { background: #ffc6b5; cursor: not-allowed; }
.demo { margin-top: 14px; text-align: center; font-size: 12px; color: #a8adb6; }
</style>
