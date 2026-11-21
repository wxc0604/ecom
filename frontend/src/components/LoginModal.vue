<script setup>
import { ref, computed, onUnmounted } from 'vue'
import { setAuth } from '../store'

const emit = defineEmits(['close', 'success'])

const mode = ref('login') // login | register
const phone = ref('')
const password = ref('')
const code = ref('')
const nickname = ref('')
const error = ref('')
const loading = ref(false)
const countdown = ref(0)
const demoCode = ref('')

let timer = null

const phoneValid = computed(() => /^1[3-9]\d{9}$/.test(phone.value))
const canSubmit = computed(() => {
  if (!phoneValid.value || password.value.length < 6) return false
  if (mode.value === 'register' && code.value.length !== 6) return false
  return !loading.value
})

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

    setAuth(body.token, body.user)
    emit('success', body.user)
    emit('close')
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

function switchMode(m) {
  mode.value = m
  error.value = ''
  demoCode.value = ''
}

onUnmounted(() => timer && clearInterval(timer))
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>{{ mode === 'login' ? '登录' : '注册' }}</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="tabs">
        <button :class="{ active: mode === 'login' }" @click="switchMode('login')">登录</button>
        <button :class="{ active: mode === 'register' }" @click="switchMode('register')">注册</button>
      </div>

      <div class="body">
        <label>手机号</label>
        <input v-model.trim="phone" maxlength="11" placeholder="请输入手机号" />

        <template v-if="mode === 'register'">
          <label>验证码</label>
          <div class="code-row">
            <input v-model.trim="code" maxlength="6" placeholder="6 位验证码" />
            <button class="code-btn" :disabled="!phoneValid || countdown > 0" @click="sendCode">
              {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
            </button>
          </div>
          <div v-if="demoCode" class="hint">演示环境验证码：<b>{{ demoCode }}</b>（正式环境会发短信）</div>

          <label>昵称（可选）</label>
          <input v-model.trim="nickname" maxlength="20" placeholder="不填自动生成" />
        </template>

        <label>密码</label>
        <input v-model="password" type="password" maxlength="32" placeholder="至少 6 位" />

        <div v-if="error" class="err">{{ error }}</div>

        <button class="submit" :disabled="!canSubmit" @click="submit">
          {{ loading ? '处理中…' : mode === 'login' ? '登录' : '注册并登录' }}
        </button>

        <div class="demo">
          演示账号：13800138000 / 123456
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2000;
}
.dialog {
  width: 380px;
  max-width: calc(100vw - 32px);
  background: #fff;
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.25);
}
.head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px 8px;
  font-size: 16px;
  font-weight: 600;
}
.x {
  background: none;
  border: none;
  font-size: 15px;
  color: #999;
  cursor: pointer;
}
.tabs {
  display: flex;
  gap: 24px;
  padding: 0 20px;
  border-bottom: 1px solid #f0f0f3;
}
.tabs button {
  background: none;
  border: none;
  padding: 10px 0;
  font-size: 14px;
  color: #8a8f99;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}
.tabs button.active {
  color: #ff5a3c;
  border-bottom-color: #ff5a3c;
  font-weight: 600;
}
.body {
  padding: 20px;
}
label {
  display: block;
  font-size: 12px;
  color: #8a8f99;
  margin: 12px 0 6px;
}
input {
  width: 100%;
  padding: 10px 12px;
  border: 1px solid #e3e6eb;
  border-radius: 10px;
  font-size: 14px;
  outline: none;
  font-family: inherit;
}
input:focus {
  border-color: #ffb39c;
  box-shadow: 0 0 0 3px rgba(255, 90, 60, 0.1);
}
.code-row {
  display: flex;
  gap: 8px;
}
.code-btn {
  flex-shrink: 0;
  padding: 0 14px;
  border: 1px solid #ffd0c0;
  background: #fff6f2;
  color: #ff5a3c;
  border-radius: 10px;
  font-size: 13px;
  cursor: pointer;
}
.code-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.hint {
  margin-top: 8px;
  font-size: 12px;
  color: #22b573;
  background: #e9f8f0;
  padding: 6px 10px;
  border-radius: 8px;
}
.err {
  margin-top: 12px;
  color: #d9483b;
  font-size: 13px;
}
.submit {
  width: 100%;
  margin-top: 20px;
  padding: 11px 0;
  border: none;
  border-radius: 10px;
  background: #ff5a3c;
  color: #fff;
  font-size: 15px;
  cursor: pointer;
}
.submit:disabled {
  background: #ffc6b5;
  cursor: not-allowed;
}
.demo {
  margin-top: 14px;
  text-align: center;
  font-size: 12px;
  color: #a8adb6;
}
</style>
