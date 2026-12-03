<script setup>
import { ref, computed, onMounted, onBeforeUnmount, onUnmounted } from 'vue'
import { setAuth, clearAuth } from '../store'

const props = defineProps({
  /** 默认身份入口：USER / MERCHANT / ADMIN */
  initialRole: { type: String, default: 'USER' },
  /** 顶部提示文案，如"登录后才能下单" */
  hint: { type: String, default: '' },
})
const emit = defineEmits(['close', 'success'])

const roles = [
  { key: 'USER', name: '用户', label: '用户登录', desc: '登录后可查看订单、收藏和优惠券。' },
  { key: 'MERCHANT', name: '商家', label: '商家登录', desc: '进入商家后台管理商品、订单和售后。' },
  { key: 'ADMIN', name: '平台管理', label: '平台登录', desc: '进入平台运营与审核后台，仅限内部账号。' },
]

const role = ref(props.initialRole)
const mode = ref('login') // login | register（仅用户端可注册）
const showPassword = ref(false)
const dialog = ref(null)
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

onMounted(() => dialog.value.showModal())
onBeforeUnmount(() => dialog.value.close())
onUnmounted(() => timer && clearInterval(timer))
</script>

<template>
  <dialog ref="dialog" class="login-dialog" aria-labelledby="login-title" @cancel.prevent="emit('close')" @keydown.esc.prevent.stop="emit('close')" @click.self="emit('close')">
    <div class="login-shell">
      <button class="x" type="button" aria-label="关闭登录窗口" @click="emit('close')">×</button>

      <aside class="visual">
        <span class="brand"><span class="brand-mark" aria-hidden="true">星</span>星选商城</span>
        <img class="visual-img" src="/brand/storefront-hero.webp" alt="" width="1100" height="1100" decoding="async" />
      </aside>

      <section class="form-side">
        <span class="brand mobile-brand"><span class="brand-mark" aria-hidden="true">星</span>星选商城</span>
        <div class="form-head">
          <h1 id="login-title" tabindex="-1" autofocus>{{ mode === 'register' ? '注册账号' : currentRole.label }}</h1>
          <p>{{ mode === 'register' ? '使用手机号创建星选商城账号。' : currentRole.desc }}</p>
        </div>

        <div v-if="hint" class="hint">{{ hint }}</div>

        <div class="roles" role="group" aria-label="登录身份">
          <button
            v-for="r in roles"
            :key="r.key"
            type="button"
            :aria-pressed="role === r.key"
            @click="switchRole(r.key)"
          >{{ r.name }}</button>
        </div>

        <form class="form" @submit.prevent="submit">
          <div class="field">
            <label for="login-phone">手机号</label>
            <div class="input-wrap">
              <input
                id="login-phone"
                v-model.trim="phone"
                type="tel"
                maxlength="11"
                autocomplete="username"
                placeholder="输入手机号"
              />
            </div>
          </div>

          <template v-if="mode === 'register'">
            <div class="field">
              <label for="login-code">验证码</label>
              <div class="input-wrap">
                <input
                  id="login-code"
                  v-model.trim="code"
                  maxlength="6"
                  inputmode="numeric"
                  autocomplete="one-time-code"
                  placeholder="6 位验证码"
                />
                <button type="button" class="input-action" :disabled="!phoneValid || countdown > 0" @click="sendCode">
                  {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
                </button>
              </div>
            </div>
            <div v-if="demoCode" class="hint code" role="status">演示环境验证码：<b>{{ demoCode }}</b></div>
            <div class="field">
              <label for="login-nickname">昵称 <span class="optional">可选</span></label>
              <div class="input-wrap">
                <input id="login-nickname" v-model.trim="nickname" maxlength="20" autocomplete="nickname" placeholder="不填时自动生成" />
              </div>
            </div>
          </template>

          <div class="field">
            <label for="login-password">密码</label>
            <div class="input-wrap">
              <input
                id="login-password"
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                maxlength="32"
                :autocomplete="mode === 'register' ? 'new-password' : 'current-password'"
                :placeholder="mode === 'register' ? '至少 6 位' : '输入密码'"
              />
              <button type="button" class="input-action eye" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏密码' : '显示密码' }}
              </button>
            </div>
          </div>

          <div v-if="error" class="err" role="alert">{{ error }}</div>
          <button class="submit" type="submit" :disabled="!canSubmit">
            {{ loading ? '处理中…' : mode === 'register' ? '注册并登录' : currentRole.label }}
          </button>
        </form>

        <div v-if="canRegister" class="mode-switch">
          <span>{{ mode === 'register' ? '已有账号？' : '还没有账号？' }}</span>
          <button type="button" @click="switchMode(mode === 'register' ? 'login' : 'register')">
            {{ mode === 'register' ? '返回登录' : '注册新账号' }}
          </button>
        </div>

        <details v-if="mode === 'login'" class="demo">
          <summary>查看演示账号</summary>
          <p>手机号 <b>13800138000</b> · 密码 <b>123456</b></p>
        </details>
      </section>
    </div>
  </dialog>
</template>

<style scoped>
.login-dialog {
  box-sizing: border-box;
  width: min(924px, calc(100% - 40px));
  max-width: none;
  max-height: calc(100dvh - 40px);
  padding: 0;
  border: 0;
  border-radius: 26px;
  background: #fffaf6;
  color: #30231d;
  box-shadow: 0 28px 90px #30190f52;
  overscroll-behavior: contain;
}

.login-dialog::backdrop { background: #2c1d18a8; backdrop-filter: blur(6px); }
.login-shell { position: relative; display: grid; grid-template-columns: minmax(0, 45fr) minmax(0, 55fr); }

.x {
  position: absolute;
  top: 18px;
  right: 18px;
  z-index: 1;
  width: 40px;
  height: 40px;
  padding: 0;
  border: 1px solid #e7d4ca;
  border-radius: 50%;
  background: #fffaf6;
  color: #694b40;
  font: inherit;
  font-size: 23px;
  line-height: 1;
  cursor: pointer;
}

.x:hover { background: #f4e3da; }

.visual {
  display: grid;
  align-content: center;
  gap: 30px;
  padding: 30px;
  background: #f1d7c5;
}

.brand { display: flex; align-items: center; gap: 9px; font-size: 15px; font-weight: 750; }
.brand-mark {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border-radius: 10px;
  background: #c4432f;
  color: #fff;
  font-size: 17px;
}

.visual-img { display: block; width: 100%; height: auto; border-radius: 19px; background: #ebbb9f; }
.mobile-brand { display: none; }
.form-side { min-width: 0; padding: 50px clamp(28px, 4vw, 55px) 36px; }
.form-head h1 { margin: 0; font-size: 34px; line-height: 1.2; letter-spacing: -.035em; }
.form-head p { margin: 8px 0 0; color: #6d5247; font-size: 14px; line-height: 1.55; }

.roles {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 4px;
  margin: 22px 0;
  padding: 4px;
  border: 1px solid #efded5;
  border-radius: 12px;
  background: #f5eae3;
}

.roles button {
  min-height: 40px;
  padding: 0 4px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: #63493f;
  font: inherit;
  font-size: 14px;
  cursor: pointer;
}

.roles button[aria-pressed='true'] { border-color: #e4c7b9; background: #fffaf6; color: #a53225; font-weight: 730; }
.roles button:hover { color: #a53225; }

.form, .field { display: grid; }
.form { gap: 15px; }
.field { gap: 6px; min-width: 0; }
.field label { color: #3d2a23; font-size: 14px; font-weight: 650; }
.optional { margin-left: 3px; color: #74564a; font-size: 12px; font-weight: 450; }
.input-wrap {
  display: flex;
  gap: 6px;
  min-height: 48px;
  padding: 0 12px;
  border: 1px solid #d9bfb2;
  border-radius: 10px;
  background: #fffdfb;
}

.input-wrap:focus-within { border-color: #ad3a2a; box-shadow: 0 0 0 2px #e2b2a5; }
.input-wrap input {
  flex: 1;
  min-width: 0;
  padding: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: inherit;
  font: inherit;
  font-size: 16px;
}

.input-wrap input::placeholder { color: #80695e; font-size: 14px; }
.input-action, .mode-switch button {
  padding: 0;
  border: 0;
  background: transparent;
  color: #a53225;
  font: inherit;
  font-size: 13px;
  font-weight: 680;
  white-space: nowrap;
  cursor: pointer;
}

.input-action:disabled { color: #735b50; font-weight: 450; cursor: not-allowed; }
.input-action:not(:disabled):hover, .mode-switch button:hover { text-decoration: underline; }
.hint, .err { padding: 10px 12px; border-radius: 9px; font-size: 13px; line-height: 1.45; }
.hint { margin-top: 12px; background: #f5e5d9; color: #694333; }
.hint.code { margin: 0; background: #eef1e5; color: #435536; }
.err { background: #fae3df; color: #9a281e; }

.submit {
  min-height: 49px;
  margin-top: 2px;
  padding: 0 16px;
  border: 0;
  border-radius: 10px;
  background: #c4432f;
  color: #fff;
  font: inherit;
  font-size: 15px;
  font-weight: 730;
  cursor: pointer;
}

.submit:not(:disabled):hover { background: #a93425; }
.submit:disabled { background: #eeddd2; color: #73574a; cursor: not-allowed; }
.mode-switch { display: flex; flex-wrap: wrap; gap: 4px; align-items: center; margin-top: 12px; color: #684f44; font-size: 13px; }
.mode-switch button { min-height: 34px; }
.demo { margin-top: 10px; border-top: 1px solid #ecdbd2; color: #684f44; font-size: 13px; }
.demo summary { padding-top: 12px; cursor: pointer; }
.demo p { margin: 8px 0 0; line-height: 1.5; }
button:focus-visible, summary:focus-visible { outline: 3px solid #8b3b2b; outline-offset: 3px; }

@media (max-width: 700px) {
  .login-dialog { width: min(100%, 460px); }
  .login-shell { grid-template-columns: 1fr; }
  .visual { display: none; }
  .mobile-brand { display: flex; margin-bottom: 23px; }
  .form-side { padding: 24px; }
  .form-head h1 { font-size: 30px; }
  .roles { margin: 18px 0; }
}

@media (max-width: 480px) {
  .login-dialog { width: 100%; min-height: 100%; max-height: 100%; margin: 0; border-radius: 0; }
  .form-side { padding: 20px 22px 26px; }
  .x { top: 15px; right: 16px; }
}
</style>
