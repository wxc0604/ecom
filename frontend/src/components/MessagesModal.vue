<script setup>
import { ref, onMounted } from 'vue'
import { apiFetch } from '../store'

const emit = defineEmits(['close', 'changed'])

const messages = ref([])
const loading = ref(true)
const error = ref('')

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await apiFetch('/api/messages')
    messages.value = res.ok ? await res.json() : []
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function readOne(m) {
  if (m.readFlag === 1) return
  try {
    await apiFetch(`/api/messages/${m.id}/read`, { method: 'POST' })
    m.readFlag = 1
    emit('changed')
  } catch (e) {
    error.value = e.message
  }
}

async function readAll() {
  try {
    await apiFetch('/api/messages/read-all', { method: 'POST' })
    messages.value.forEach((m) => (m.readFlag = 1))
    emit('changed')
  } catch (e) {
    error.value = e.message
  }
}

function typeText(t) {
  return { ORDER: '订单', REFUND: '退款', SYSTEM: '系统', SHOP: '店铺' }[t] || '通知'
}

function timeText(t) {
  return (t || '').replace('T', ' ').slice(5, 16)
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>消息中心</span>
        <div class="head-right">
          <button class="link" @click="readAll">全部已读</button>
          <button class="x" @click="emit('close')">✕</button>
        </div>
      </div>

      <div class="body">
        <div v-if="loading" class="empty">加载中…</div>
        <div v-else-if="!messages.length" class="empty">暂无消息</div>

        <div
          v-for="m in messages"
          :key="m.id"
          class="msg"
          :class="{ unread: m.readFlag === 0 }"
          @click="readOne(m)"
        >
          <div class="msg-top">
            <span class="tag">{{ typeText(m.type) }}</span>
            <span class="title">{{ m.title }}</span>
            <span class="time">{{ timeText(m.createdAt) }}</span>
          </div>
          <div class="content">{{ m.content }}</div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog { width: 480px; max-width: calc(100vw - 32px); max-height: 80vh; background: #fff; border-radius: 16px; display: flex; flex-direction: column; overflow: hidden; }
.head { display: flex; justify-content: space-between; align-items: center; padding: 16px 20px; font-weight: 600; border-bottom: 1px solid #f0f0f3; }
.head-right { display: flex; align-items: center; gap: 12px; }
.link { background: none; border: none; color: #ff5a3c; font-size: 12px; cursor: pointer; }
.x { background: none; border: none; font-size: 15px; color: #999; cursor: pointer; }
.body { flex: 1; overflow-y: auto; padding: 12px 20px 20px; }
.empty { text-align: center; color: #a8adb6; padding: 50px 0; font-size: 14px; }
.msg { padding: 12px 12px; border-radius: 10px; border: 1px solid #f0f0f3; margin-bottom: 8px; cursor: pointer; }
.msg.unread { background: #fff8f5; border-color: #ffe0d5; }
.msg-top { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; }
.tag { font-size: 10px; color: #ff5a3c; border: 1px solid #ffd0c0; border-radius: 4px; padding: 0 5px; }
.title { flex: 1; font-size: 13px; font-weight: 600; color: #333; }
.time { font-size: 11px; color: #a8adb6; }
.content { font-size: 12px; color: #666; line-height: 1.7; }
.err { color: #d9483b; font-size: 13px; text-align: center; }
</style>
