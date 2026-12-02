import { reactive } from 'vue'

/**
 * 极简全局状态（不引 Pinia，够用即可）。
 */

/** 聊天窗开关与预填消息 */
export const chatStore = reactive({
  open: false,
  pending: '',
  /** 聊天里点商品卡片时，交给 App 打开详情弹窗 */
  openProduct: null,
})

/** 登录态 */
/** 榜单数据（首页聚合后，详情页也用来自动打标） */
export const rankStore = reactive({
  hot: [],
  good: [],
  newest: [],
})

export const authStore = reactive({
  token: localStorage.getItem('ecom_token') || '',
  user: safeParse(localStorage.getItem('ecom_user')),
})

export function setAuth(token, user) {
  authStore.token = token
  authStore.user = user
  localStorage.setItem('ecom_token', token)
  localStorage.setItem('ecom_user', JSON.stringify(user))
}

export function clearAuth() {
  authStore.token = ''
  authStore.user = null
  localStorage.removeItem('ecom_token')
  localStorage.removeItem('ecom_user')
}

/** 普通请求带这个头 */
export function authHeaders() {
  return authStore.token ? { Authorization: `Bearer ${authStore.token}` } : {}
}

/** 统一请求：自动带 token，401 自动清登录态 */
export async function apiFetch(url, options = {}) {
  const res = await fetch(url, {
    ...options,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...authHeaders(),
      ...(options.headers || {}),
    },
  })
  if (res.status === 401) {
    clearAuth()
    throw new Error('登录已过期，请重新登录')
  }
  return res
}

function safeParse(str) {
  try {
    return str ? JSON.parse(str) : null
  } catch {
    return null
  }
}
