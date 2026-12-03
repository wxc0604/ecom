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
const showPassword = ref(false)
const visualImage =
  'https://images.unsplash.com/photo-1470770841072-f978cf4d019e?w=900&h=1100&fit=crop&q=75&auto=format'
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
    <div class="login-shell">
      <button class="x" type="button" aria-label="关闭" @click="emit('close')">✕</button>

      <aside class="visual">
        <img
          class="visual-img"
          :src="visualImage"
          alt="星选商城精选好物"
          width="900"
          height="1100"
          fetchpriority="high"
          decoding="async"
        />
        <div class="visual-shade"></div>

        <div class="visual-brand">
          <span class="logo-mark">星</span>
          <span>星选商城</span>
          <span class="brand-pill">AI MALL</span>
        </div>

        <div class="visual-copy">
          <div class="visual-kicker">A LITTLE JOY, EVERY DAY</div>
          <h2>把喜欢的，<br />慢慢挑。</h2>
          <p>AI 导购 · 正品保障 · 30 天无忧退换</p>
          <div class="visual-stats">
            <div><b>52+</b><span>精选好物</span></div>
            <div><b>24h</b><span>AI 客服</span></div>
            <div><b>4.9</b><span>用户好评</span></div>
          </div>
        </div>
      </aside>

      <section class="form-side">
        <div class="form-head">
          <div class="welcome-text">{{ mode === 'register' ? '加入星选商城' : '欢迎回来' }}</div>
          <h1>{{ currentRole.label }}</h1>
          <p>{{ currentRole.desc }}</p>
        </div>

        <div v-if="hint" class="hint">{{ hint }}</div>

        <div class="roles">
          <button
            v-for="r in roles"
            :key="r.key"
            type="button"
            class="role"
            :class="{ active: role === r.key }"
            @click="switchRole(r.key)"
          >
            <span class="role-ic">{{ r.icon }}</span>
            <span>{{ r.label.replace('登录', '') }}</span>
          </button>
        </div>

        <div v-if="canRegister" class="tabs">
          <button type="button" :class="{ active: mode === 'login' }" @click="switchMode('login')">登录</button>
          <button type="button" :class="{ active: mode === 'register' }" @click="switchMode('register')">
            注册新账号
          </button>
        </div>

        <form class="form" @submit.prevent="submit">
          <label class="field">
            <span class="field-label">手机号</span>
            <div class="input-wrap">
              <span class="field-ic">📱</span>
              <input
                v-model.trim="phone"
                maxlength="11"
                inputmode="tel"
                autocomplete="tel"
                placeholder="请输入手机号"
              />
            </div>
          </label>

          <template v-if="mode === 'register'">
            <label class="field">
              <span class="field-label">验证码</span>
              <div class="input-wrap">
                <span class="field-ic">🛡️</span>
                <input
                  v-model.trim="code"
                  maxlength="6"
                  inputmode="numeric"
                  autocomplete="one-time-code"
                  placeholder="6 位验证码"
                />
                <button
                  type="button"
                  class="code-btn"
                  :disabled="!phoneValid || countdown > 0"
                  @click="sendCode"
                >
                  {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
                </button>
              </div>
            </label>
            <div v-if="demoCode" class="hint green">演示环境验证码：<b>{{ demoCode }}</b></div>
            <label class="field">
              <span class="field-label">昵称（可选）</span>
              <div class="input-wrap">
                <span class="field-ic">✨</span>
                <input v-model.trim="nickname" maxlength="20" autocomplete="nickname" placeholder="不填自动生成" />
              </div>
            </label>
          </template>

          <label class="field">
            <span class="field-label">密码</span>
            <div class="input-wrap">
              <span class="field-ic">🔒</span>
              <input
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                maxlength="32"
                :autocomplete="mode === 'register' ? 'new-password' : 'current-password'"
                placeholder="至少 6 位"
              />
              <button type="button" class="eye" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </div>
          </label>

          <div v-if="error" class="err">{{ error }}</div>

          <button class="submit" type="submit" :disabled="!canSubmit">
            <span>{{ loading ? '处理中…' : mode === 'register' ? '注册并登录' : currentRole.label }}</span>
            <span v-if="!loading" class="arrow">→</span>
          </button>
        </form>

        <div class="demo">
          <div v-if="role === 'USER'">演示用户：13800138000 / 123456</div>
          <div v-else-if="role === 'MERCHANT'">演示商家：13800138000 / 123456（已是店主）</div>
          <div v-else>演示管理员：13800138000 / 123456</div>
        </div>
        <div class="terms">登录即表示同意《用户协议》与《隐私政策》 · 学习演示项目</div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.mask {
  position: fixed;
  inset: 0;
  z-index: 2300;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(10, 12, 18, 0.62);
  backdrop-filter: blur(10px);
}
.login-shell {
  position: relative;
  width: min(940px, 100%);
  height: min(620px, 92vh);
  display: grid;
  grid-template-columns: 42% 58%;
  background: #fff;
  border-radius: 24px;
  overflow: hidden;
  box-shadow: 0 40px 100px rgba(0, 0, 0, 0.45);
}
.x {
  position: absolute;
  top: 14px;
  right: 16px;
  z-index: 6;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 10px;
  background: rgba(31, 36, 48, 0.06);
  color: #8a8f99;
  font-size: 14px;
  cursor: pointer;
  transition: background 0.15s;
}
.x:hover {
  background: rgba(31, 36, 48, 0.12);
  color: #3a4050;
}

/* ---------- 左侧图片 ---------- */
.visual {
  position: relative;
  min-height: 0;
  overflow: hidden;
  background: #2a1a1a;
}
.visual-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.visual-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(10, 12, 18, 0.18) 0%, rgba(10, 12, 18, 0.02) 35%, rgba(10, 12, 18, 0.74) 100%),
    linear-gradient(90deg, rgba(10, 12, 18, 0.2), transparent 55%);
}
.visual-brand {
  position: absolute;
  top: 28px;
  left: 28px;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 9px;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
}
.logo-mark {
  width: 30px;
  height: 30px;
  border-radius: 10px;
  background: linear-gradient(135deg, #ff9a72, #ff5a3c);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}
.brand-pill {
  font-size: 9px;
  letter-spacing: 1.2px;
  border: 1px solid rgba(255, 255, 255, 0.35);
  border-radius: 5px;
  padding: 2px 6px;
  color: #fff;
}
.visual-copy {
  position: absolute;
  left: 28px;
  right: 28px;
  bottom: 28px;
  z-index: 2;
  color: #fff;
}
.visual-kicker {
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 2.4px;
  color: #ffc2a8;
}
.visual-copy h2 {
  margin: 10px 0 12px;
  font-size: 40px;
  line-height: 1.16;
  font-weight: 800;
  letter-spacing: -1px;
}
.visual-copy p {
  margin: 0;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.78);
  letter-spacing: 0.3px;
}
.visual-stats {
  display: flex;
  gap: 26px;
  margin-top: 24px;
  padding-top: 18px;
  border-top: 1px solid rgba(255, 255, 255, 0.2);
}
.visual-stats div {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.visual-stats b {
  font-size: 20px;
  font-weight: 700;
}
.visual-stats span {
  font-size: 10px;
  color: rgba(255, 255, 255, 0.62);
}

/* ---------- 右侧表单 ---------- */
.form-side {
  min-height: 0;
  height: 100%;
  max-height: none;
  overflow-y: auto;
  padding: 44px 48px 32px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}
.form-head {
  margin-bottom: 18px;
}
.welcome-text {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: #ff5a3c;
}
.form-head h1 {
  margin: 6px 0;
  font-size: 30px;
  color: #1f2430;
  letter-spacing: -0.5px;
}
.form-head p {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: #8a8f99;
}
.hint {
  margin-bottom: 14px;
  padding: 8px 12px;
  border: 1px solid #ffe0d5;
  border-radius: 10px;
  background: #fff6f2;
  color: #ff5a3c;
  font-size: 12px;
  text-align: center;
}
.hint.green {
  margin-top: 8px;
  border-color: #c9eeda;
  background: #e9f8f0;
  color: #22b573;
  text-align: left;
}

.roles {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin: 16px 0 14px;
}
.role {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 10px 6px;
  border: 1px solid #e8ebf1;
  border-radius: 11px;
  background: #fff;
  color: #7b8397;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s, color 0.15s;
}
.role:hover {
  border-color: #ffc7b5;
}
.role.active {
  border-color: #ff5a3c;
  background: #fff4ef;
  color: #ff5a3c;
  font-weight: 600;
  box-shadow: 0 4px 12px rgba(255, 90, 60, 0.08);
}
.role-ic {
  font-size: 15px;
}

.tabs {
  display: flex;
  gap: 22px;
  margin-bottom: 4px;
  border-bottom: 1px solid #f0f0f3;
}
.tabs button {
  border: none;
  background: none;
  padding: 8px 0;
  font-size: 13px;
  color: #8a8f99;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}
.tabs button.active {
  color: #ff5a3c;
  border-bottom-color: #ff5a3c;
  font-weight: 600;
}

.form {
  display: flex;
  flex-direction: column;
}
.field {
  display: block;
  margin-top: 12px;
}
.field-label {
  display: block;
  margin-bottom: 6px;
  font-size: 11.5px;
  color: #8a8f99;
}
.input-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 12px;
  border: 1px solid #e6e9f0;
  border-radius: 11px;
  background: #fff;
  transition: border-color 0.15s, box-shadow 0.15s;
}
.input-wrap:focus-within {
  border-color: #ffb39c;
  box-shadow: 0 0 0 3px rgba(255, 90, 60, 0.1);
}
.field-ic {
  font-size: 14px;
  opacity: 0.7;
}
.input-wrap input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  padding: 12px 0;
  font-size: 14px;
  font-family: inherit;
  color: #2b3140;
}
.input-wrap input::placeholder {
  color: #b3b8c2;
}
.eye {
  flex-shrink: 0;
  border: none;
  background: none;
  color: #8a8f99;
  font-size: 11px;
  cursor: pointer;
  padding: 2px;
}
.code-btn {
  flex-shrink: 0;
  border: none;
  border-left: 1px solid #eef0f4;
  background: none;
  color: #ff5a3c;
  font-size: 12px;
  padding: 4px 0 4px 10px;
  cursor: pointer;
}
.code-btn:disabled {
  color: #b3b8c2;
  cursor: not-allowed;
}
.err {
  margin-top: 10px;
  padding: 8px 10px;
  border: 1px solid #ffd9d3;
  border-radius: 9px;
  background: #fff3f1;
  color: #d9483b;
  font-size: 12px;
}
.submit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  margin-top: 18px;
  padding: 13px 0;
  border: none;
  border-radius: 12px;
  background: linear-gradient(135deg, #ff7b52, #ff5a3c);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 10px 24px rgba(255, 90, 60, 0.24);
  transition: transform 0.15s, filter 0.15s;
}
.submit:hover:not(:disabled) {
  transform: translateY(-1px);
  filter: brightness(1.03);
}
.submit:disabled {
  background: #e3e6eb;
  color: #b9bec7;
  box-shadow: none;
  cursor: not-allowed;
}
.arrow {
  font-size: 16px;
}
.demo {
  margin-top: 16px;
  padding: 9px 12px;
  border-radius: 9px;
  background: #fafbfc;
  text-align: center;
  font-size: 11px;
  color: #9aa0a9;
}
.terms {
  margin-top: 10px;
  text-align: center;
  font-size: 9.5px;
  color: #c3c8d2;
}

@media (max-width: 820px) {
  .login-shell {
    grid-template-columns: 1fr;
    grid-template-rows: 190px minmax(0, 1fr);
    height: 94vh;
  }
  .visual {
    min-height: 190px;
  }
  .visual-brand {
    top: 18px;
    left: 18px;
  }
  .visual-copy {
    left: 18px;
    right: 18px;
    bottom: 18px;
  }
  .visual-copy h2 {
    margin: 6px 0 4px;
    font-size: 26px;
  }
  .visual-copy p {
    display: none;
  }
  .visual-stats {
    display: none;
  }
  .form-side {
    min-height: 0;
    max-height: none;
    padding: 28px 24px 24px;
  }
  .x {
    top: 12px;
    right: 12px;
    background: rgba(0, 0, 0, 0.35);
    color: #fff;
  }
}

@media (max-width: 560px) {
  .mask {
    padding: 0;
  }
  .login-shell {
    width: 100%;
    height: 100vh;
    border-radius: 0;
    grid-template-rows: 170px minmax(0, 1fr);
  }
  .form-side {
    max-height: none;
    padding: 24px 18px 20px;
  }
  .form-head h1 {
    font-size: 26px;
  }
  .role {
    font-size: 11px;
  }
}

</style>
