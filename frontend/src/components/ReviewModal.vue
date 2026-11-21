<script setup>
import { ref, computed } from 'vue'
import { apiFetch } from '../store'

const props = defineProps({
  order: { type: Object, required: true },
})
const emit = defineEmits(['close', 'done'])

const productIndex = ref(0)
const score = ref(5)
const content = ref('')
const imageUrl = ref('')
const images = ref([])
const submitting = ref(false)
const error = ref('')

const items = computed(() => props.order.items || [])
const target = computed(() => items.value[productIndex.value] || null)

function addImage() {
  const u = imageUrl.value.trim()
  if (!u) return
  if (images.value.length >= 3) {
    error.value = '最多上传 3 张图片'
    return
  }
  images.value.push(u)
  imageUrl.value = ''
}

function removeImage(i) {
  images.value.splice(i, 1)
}

async function submit() {
  if (!target.value) return
  submitting.value = true
  error.value = ''
  try {
    const res = await apiFetch('/api/reviews', {
      method: 'POST',
      body: JSON.stringify({
        orderNo: props.order.orderNo,
        productId: target.value.productId,
        score: score.value,
        content: content.value,
        images: images.value,
      }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '评价失败')
    emit('done')
    emit('close')
  } catch (e) {
    error.value = e.message
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <span>评价商品</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="body">
        <!-- 选择商品 -->
        <div v-if="items.length > 1" class="section">
          <div class="label">选择商品</div>
          <label v-for="(it, i) in items" :key="i" class="item-radio">
            <input type="radio" :value="i" v-model="productIndex" />
            <span>{{ it.productName }} {{ it.spec }} ×{{ it.qty }}</span>
          </label>
        </div>
        <div v-else-if="target" class="product-name">{{ target.productName }} {{ target.spec }}</div>

        <!-- 评分 -->
        <div class="section">
          <div class="label">满意度</div>
          <div class="stars">
            <button
              v-for="s in 5"
              :key="s"
              class="star"
              :class="{ on: s <= score }"
              @click="score = s"
            >★</button>
            <span class="score-text">{{ ['', '很差', '较差', '一般', '满意', '非常满意'][score] }}</span>
          </div>
        </div>

        <!-- 内容 -->
        <div class="section">
          <div class="label">评价内容</div>
          <textarea
            v-model.trim="content"
            rows="4"
            maxlength="500"
            placeholder="说说商品怎么样，给其他买家一点参考～"
          ></textarea>
        </div>

        <!-- 晒图 -->
        <div class="section">
          <div class="label">晒图（选填，最多 3 张，填图片 URL）</div>
          <div class="img-input">
            <input v-model.trim="imageUrl" placeholder="https://..." @keyup.enter="addImage" />
            <button class="ghost" @click="addImage">添加</button>
          </div>
          <div v-if="images.length" class="thumbs">
            <div v-for="(u, i) in images" :key="i" class="thumb">
              <img :src="u" />
              <button @click="removeImage(i)">✕</button>
            </div>
          </div>
        </div>

        <div v-if="error" class="err">{{ error }}</div>
      </div>

      <div class="foot">
        <button class="cancel" @click="emit('close')">取消</button>
        <button class="primary" :disabled="submitting" @click="submit">
          {{ submitting ? '提交中…' : '提交评价' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2200; }
.dialog { width: 460px; max-width: calc(100vw - 32px); max-height: 88vh; background: #fff; border-radius: 16px; display: flex; flex-direction: column; overflow: hidden; }
.head { display: flex; justify-content: space-between; align-items: center; padding: 16px 20px; font-weight: 600; border-bottom: 1px solid #f0f0f3; }
.x { background: none; border: none; font-size: 15px; color: #999; cursor: pointer; }
.body { flex: 1; overflow-y: auto; padding: 16px 20px; }
.section { margin-bottom: 18px; }
.label { font-size: 12px; color: #8a8f99; margin-bottom: 8px; }
.product-name { font-size: 14px; font-weight: 600; margin-bottom: 16px; }
.item-radio { display: flex; align-items: center; gap: 8px; font-size: 13px; padding: 6px 0; cursor: pointer; }
.stars { display: flex; align-items: center; gap: 4px; }
.star { background: none; border: none; font-size: 26px; color: #e3e6eb; cursor: pointer; padding: 0 2px; transition: color .15s; }
.star.on { color: #ffb800; }
.score-text { margin-left: 10px; font-size: 13px; color: #ff9f1c; }
textarea { width: 100%; padding: 10px 12px; border: 1px solid #e3e6eb; border-radius: 10px; font-size: 13px; font-family: inherit; outline: none; resize: vertical; }
.img-input { display: flex; gap: 8px; }
.img-input input { flex: 1; padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.ghost { background: #fff; border: 1px solid #e3e6eb; color: #666; border-radius: 8px; padding: 0 14px; font-size: 13px; cursor: pointer; }
.thumbs { display: flex; gap: 8px; margin-top: 10px; }
.thumb { position: relative; width: 64px; height: 64px; }
.thumb img { width: 100%; height: 100%; object-fit: cover; border-radius: 8px; }
.thumb button { position: absolute; top: -6px; right: -6px; width: 18px; height: 18px; border-radius: 50%; border: none; background: #333; color: #fff; font-size: 10px; cursor: pointer; }
.err { color: #d9483b; font-size: 13px; }
.foot { display: flex; gap: 10px; padding: 14px 20px; border-top: 1px solid #f0f0f3; }
.cancel, .primary { flex: 1; padding: 11px 0; border-radius: 10px; font-size: 14px; cursor: pointer; }
.cancel { background: #fff; border: 1px solid #e3e6eb; color: #666; }
.primary { background: #ff5a3c; border: none; color: #fff; }
.primary:disabled { background: #ffc6b5; cursor: not-allowed; }
</style>
