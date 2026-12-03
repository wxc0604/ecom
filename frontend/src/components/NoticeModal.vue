<script setup>
const emit = defineEmits(['close'])

// 演示用公告；生产环境应改为后台可配置
const notices = [
  {
    date: '2026-11-24',
    tag: '活动',
    title: '双十一返场 · 全场会员 9 折',
    content: '11 月 24 日至 30 日，金卡会员全场 9 折，银卡会员 95 折，可与优惠券叠加使用。',
  },
  {
    date: '2026-11-22',
    tag: '服务',
    title: 'AI 客服「小星」上线',
    content: '右下角点开即可咨询商品、查询订单物流、申请退换货，7×24 小时在线。遇到复杂问题会转接人工。',
  },
  {
    date: '2026-11-20',
    tag: '物流',
    title: '全场包邮，48 小时内发货',
    content: '本店所有商品全场包邮，付款后 48 小时内发货，默认顺丰快递。',
  },
  {
    date: '2026-11-18',
    tag: '售后',
    title: '七天无理由退货说明',
    content: '签收后 7 天内，商品未使用且不影响二次销售可申请退货。数码类商品拆封后如无质量问题不支持无理由退货。',
  },
]
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <div class="dialog">
      <div class="head">
        <h2>平台公告</h2>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <div class="body">
        <div v-for="(n, i) in notices" :key="i" class="notice">
          <div class="n-top">
            <span class="tag">{{ n.tag }}</span>
            <span class="title">{{ n.title }}</span>
            <span class="date">{{ n.date }}</span>
          </div>
          <div class="content">{{ n.content }}</div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.5); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog { width: 760px; max-width: calc(100vw - 40px); max-height: 80vh; background: #fff; border-radius: 20px; display: flex; flex-direction: column; overflow: hidden; box-shadow: 0 30px 80px rgba(0,0,0,.3); }
.head { display: flex; justify-content: space-between; align-items: center; padding: 20px 26px; border-bottom: 1px solid #f0f0f3; }
.head h2 { margin: 0; font-size: 19px; }
.x { background: none; border: none; font-size: 17px; color: #b0b5bd; cursor: pointer; }
.body { flex: 1; overflow-y: auto; padding: 8px 26px 24px; }
.notice { padding: 18px 0; border-bottom: 1px solid #f5f6f8; }
.notice:last-child { border-bottom: none; }
.n-top { display: flex; align-items: center; gap: 10px; }
.tag { font-size: 11px; color: #ff5a3c; border: 1px solid #ffd0c0; border-radius: 6px; padding: 1px 8px; }
.title { flex: 1; font-size: 15px; font-weight: 600; color: #333; }
.date { font-size: 12px; color: #a8adb6; }
.content { font-size: 13px; color: #666; line-height: 1.9; margin-top: 8px; }
</style>
