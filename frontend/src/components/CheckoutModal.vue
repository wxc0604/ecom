<script setup>
import { ref, computed, onMounted } from 'vue'
import { apiFetch } from '../store'

const props = defineProps({
  /** cart | direct */
  source: { type: String, default: 'cart' },
  /** [{ productName, spec, qty, price, subtotal, coverUrl }] */
  items: { type: Array, default: () => [] },
  /** direct 模式必填 */
  skuId: { type: Number, default: null },
})
const emit = defineEmits(['close', 'done'])

const addresses = ref([])
const addressId = ref(null)
const showAddrList = ref(false)
const showAddrForm = ref(false)
const newAddr = ref({ receiver: '', phone: '', province: '', city: '', district: '', detail: '' })

const payChannel = ref('WECHAT')
const remark = ref('')
const invoiceType = ref('NONE')
const invoiceTitle = ref('')
const invoiceTaxNo = ref('')
const submitting = ref(false)
const error = ref('')
const success = ref(null)

const channels = [
  { key: 'WECHAT', label: '微信支付', icon: '💚' },
  { key: 'ALIPAY', label: '支付宝', icon: '💙' },
  { key: 'BALANCE', label: '余额支付', icon: '💰' },
]

const coupons = ref([])
const userCouponId = ref(null)
const showCoupons = ref(false)
const points = ref(0)
const usePoints = ref(false)
const balance = ref(0)

/** 积分抵扣：100 积分 = 1 元，最多抵 20% */
const maxPointsDiscount = computed(() => {
  const afterCoupon = Math.max(0, goodsTotal.value - discount.value)
  return Math.min(Math.floor(points.value / 100), Math.floor(afterCoupon * 0.2))
})
const pointsDiscount = computed(() => (usePoints.value ? maxPointsDiscount.value : 0))
const pointsUsed = computed(() => (usePoints.value ? maxPointsDiscount.value * 100 : 0))

const currentAddress = computed(() => addresses.value.find((a) => a.id === addressId.value) || null)
const goodsTotal = computed(() =>
  props.items.reduce((s, i) => s + Number(i.price) * Number(i.qty), 0)
)
const freight = 0

const selectedCoupon = computed(
  () => coupons.value.find((c) => c.userCouponId === userCouponId.value) || null
)
const discount = computed(() => {
  const c = selectedCoupon.value
  if (!c) return 0
  if (c.type === 'AMOUNT') return Number(c.amount || 0)
  if (c.type === 'DISCOUNT') {
    return Number((goodsTotal.value - goodsTotal.value * Number(c.discount)).toFixed(2))
  }
  return 0
})
const payable = computed(() =>
  Math.max(0, goodsTotal.value + freight - discount.value - pointsDiscount.value).toFixed(2)
)

function couponFace(c) {
  return c.type === 'AMOUNT' ? `¥${c.amount}` : `${(Number(c.discount) * 10).toFixed(1)}折`
}

onMounted(async () => {
  try {
    const res = await apiFetch('/api/user/addresses')
    addresses.value = await res.json()
    const def = addresses.value.find((a) => a.isDefault === 1) || addresses.value[0]
    addressId.value = def ? def.id : null
    if (!addresses.value.length) showAddrForm.value = true
  } catch (e) {
    error.value = e.message
  }

  try {
    const res = await apiFetch(`/api/coupons/usable?amount=${goodsTotal.value}`)
    coupons.value = res.ok ? await res.json() : []
  } catch {
    coupons.value = []
  }

  try {
    const res = await apiFetch('/api/user/profile')
    if (res.ok) points.value = (await res.json()).points || 0
  } catch {
    points.value = 0
  }

  try {
    const res = await apiFetch('/api/wallet')
    if (res.ok) balance.value = Number((await res.json()).balance || 0)
  } catch {
    balance.value = 0
  }
})

const balanceShort = computed(
  () => payChannel.value === 'BALANCE' && balance.value < Number(payable.value)
)

async function saveAddress() {
  const a = newAddr.value
  if (!a.receiver || !a.phone || !a.detail) {
    error.value = '请填写收件人、手机号和详细地址'
    return
  }
  try {
    const res = await apiFetch('/api/user/addresses', {
      method: 'POST',
      body: JSON.stringify({ ...a, isDefault: addresses.value.length === 0 ? 1 : 0 }),
    })
    const body = await res.json()
    if (!res.ok) throw new Error(body.error || '保存失败')
    addresses.value.unshift(body)
    addressId.value = body.id
    showAddrForm.value = false
    showAddrList.value = false
    error.value = ''
  } catch (e) {
    error.value = e.message
  }
}

async function submit() {
  if (!addressId.value) {
    error.value = '请选择收货地址'
    return
  }
  submitting.value = true
  error.value = ''
  try {
    let order
    if (props.source === 'cart') {
      const res = await apiFetch('/api/orders/create-from-cart', {
        method: 'POST',
        body: JSON.stringify({
          addressId: addressId.value,
          payChannel: payChannel.value,
          remark: remark.value,
          userCouponId: userCouponId.value,
          invoiceType: invoiceType.value,
          invoiceTitle: invoiceTitle.value,
          invoiceTaxNo: invoiceTaxNo.value,
          usePoints: pointsUsed.value,
        }),
      })
      const body = await res.json()
      if (!res.ok) throw new Error(body.error || '下单失败')
      order = body

      // 创建后立即模拟支付
      const payRes = await apiFetch(`/api/orders/${order.orderNo}/pay`, { method: 'POST' })
      if (!payRes.ok) {
        const pb = await payRes.json()
        throw new Error(pb.error || '支付失败')
      }
    } else {
      const sid = localStorage.getItem('ecom_chat_session') || ''
      const q = new URLSearchParams({
        skuId: props.skuId,
        qty: props.items[0]?.qty ?? 1,
        sessionId: sid,
        addressId: addressId.value,
        payChannel: payChannel.value,
      })
      if (remark.value) q.set('remark', remark.value)
      if (userCouponId.value) q.set('userCouponId', userCouponId.value)
      if (invoiceType.value !== 'NONE') {
        q.set('invoiceType', invoiceType.value)
        if (invoiceTitle.value) q.set('invoiceTitle', invoiceTitle.value)
        if (invoiceTaxNo.value) q.set('invoiceTaxNo', invoiceTaxNo.value)
      }
      if (pointsUsed.value) q.set('usePoints', pointsUsed.value)
      const res = await apiFetch(`/api/orders/direct?${q}`, { method: 'POST' })
      const body = await res.json()
      if (!res.ok) throw new Error(body.error || '下单失败')
      order = body
    }

    success.value = order
    emit('done')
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
        <span>{{ success ? '支付成功' : '确认订单' }}</span>
        <button class="x" @click="emit('close')">✕</button>
      </div>

      <!-- 成功页 -->
      <div v-if="success" class="success">
        <div class="ok-icon">✓</div>
        <div class="ok-title">支付成功</div>
        <div class="ok-amount">¥{{ success.totalAmount }}</div>
        <div class="ok-info">
          <div><span>订单号</span><b>{{ success.orderNo }}</b></div>
          <div><span>收货人</span><b>{{ currentAddress?.receiver }} {{ currentAddress?.phone }}</b></div>
          <div><span>收货地址</span><b class="addr">{{ currentAddress?.province }}{{ currentAddress?.city }}{{ currentAddress?.district }}{{ currentAddress?.detail }}</b></div>
          <div><span>支付方式</span><b>{{ channels.find(c => c.key === payChannel)?.label }}</b></div>
        </div>
        <p class="tip">商家将在 48 小时内发货，可在「我的订单」查看进度</p>
        <button class="primary wide" @click="emit('close')">完成</button>
      </div>

      <template v-else>
        <div class="body">
          <!-- 收货地址 -->
          <div class="block">
            <div class="block-head">
              <span class="ico">📍</span><span>收货地址</span>
              <button class="link" @click="showAddrList = !showAddrList">
                {{ showAddrList ? '收起' : '更换地址' }}
              </button>
            </div>

            <div v-if="currentAddress && !showAddrList" class="addr-card">
              <div class="addr-line">
                <b>{{ currentAddress.receiver }}</b>
                <span class="phone">{{ currentAddress.phone }}</span>
                <span v-if="currentAddress.isDefault === 1" class="default">默认</span>
              </div>
              <div class="addr-detail">
                {{ currentAddress.province }}{{ currentAddress.city }}{{ currentAddress.district }}{{ currentAddress.detail }}
              </div>
            </div>

            <div v-if="showAddrList" class="addr-list">
              <div
                v-for="a in addresses"
                :key="a.id"
                class="addr-item"
                :class="{ active: a.id === addressId }"
                @click="addressId = a.id; showAddrList = false"
              >
                <b>{{ a.receiver }}</b> {{ a.phone }}
                <div class="addr-detail">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
              </div>
              <button class="link" @click="showAddrForm = !showAddrForm">
                {{ showAddrForm ? '取消新增' : '+ 新增收货地址' }}
              </button>
            </div>

            <div v-if="showAddrForm" class="addr-form">
              <div class="row2">
                <input v-model.trim="newAddr.receiver" placeholder="收件人" />
                <input v-model.trim="newAddr.phone" maxlength="11" placeholder="手机号" />
              </div>
              <div class="row3">
                <input v-model.trim="newAddr.province" placeholder="省" />
                <input v-model.trim="newAddr.city" placeholder="市" />
                <input v-model.trim="newAddr.district" placeholder="区" />
              </div>
              <input v-model.trim="newAddr.detail" placeholder="详细地址" />
              <button class="ghost" @click="saveAddress">保存并使用</button>
            </div>
          </div>

          <!-- 商品清单 -->
          <div class="block">
            <div class="block-head"><span class="ico">📦</span><span>商品清单</span></div>
            <div v-for="(it, i) in items" :key="i" class="item">
              <img :src="it.coverUrl" />
              <div class="item-info">
                <div class="item-name">{{ it.productName }}</div>
                <div class="item-spec">{{ it.spec }}</div>
              </div>
              <div class="item-right">
                <div class="item-price">¥{{ it.price }}</div>
                <div class="item-qty">×{{ it.qty }}</div>
              </div>
            </div>
          </div>

          <!-- 支付方式 -->
          <div class="block">
            <div class="block-head"><span class="ico">💳</span><span>支付方式</span></div>
            <div class="channels">
              <button
                v-for="c in channels"
                :key="c.key"
                class="channel"
                :class="{ active: payChannel === c.key }"
                @click="payChannel = c.key"
              >
                <span class="ch-icon">{{ c.icon }}</span>
                {{ c.label }}
              </button>
            </div>
          </div>

          <!-- 优惠券 -->
          <div class="block">
            <div class="block-head">
              <span class="ico">🎫</span><span>优惠券</span>
              <button class="link" @click="showCoupons = !showCoupons">
                {{ showCoupons ? '收起' : coupons.length ? `${coupons.length} 张可用` : '暂无可用' }}
              </button>
            </div>
            <div v-if="selectedCoupon && !showCoupons" class="coupon-picked">
              <span class="cpl">{{ selectedCoupon.name }}</span>
              <span class="cpv">-¥{{ discount.toFixed(2) }}</span>
              <button class="link" @click="userCouponId = null">不使用</button>
            </div>
            <div v-if="showCoupons" class="coupon-list">
              <div
                v-for="c in coupons"
                :key="c.userCouponId"
                class="coupon-opt"
                :class="{ active: c.userCouponId === userCouponId }"
                @click="userCouponId = c.userCouponId; showCoupons = false"
              >
                <span class="face">{{ couponFace(c) }}</span>
                <span class="cname">{{ c.name }}</span>
                <span class="cminus">
                  {{ c.type === 'AMOUNT' ? `-¥${c.amount}` : `约 -¥${Math.max(0, goodsTotal - goodsTotal * Number(c.discount)).toFixed(2)}` }}
                </span>
              </div>
              <div v-if="!coupons.length" class="no-coupon">当前金额暂无可用优惠券</div>
            </div>
          </div>

          <!-- 发票 -->
          <div class="block">
            <div class="block-head"><span class="ico">🧾</span><span>发票</span></div>
            <div class="invoice-tabs">
              <button :class="{ on: invoiceType === 'NONE' }" @click="invoiceType = 'NONE'">不开发票</button>
              <button :class="{ on: invoiceType === 'PERSONAL' }" @click="invoiceType = 'PERSONAL'">个人</button>
              <button :class="{ on: invoiceType === 'COMPANY' }" @click="invoiceType = 'COMPANY'">企业</button>
            </div>
            <div v-if="invoiceType !== 'NONE'" class="invoice-form">
              <input v-model.trim="invoiceTitle" :placeholder="invoiceType === 'COMPANY' ? '企业名称（发票抬头）' : '个人姓名'" />
              <input
                v-if="invoiceType === 'COMPANY'"
                v-model.trim="invoiceTaxNo"
                placeholder="税号（纳税人识别号）"
              />
            </div>
          </div>

          <!-- 备注 -->
          <div class="block">
            <div class="block-head"><span class="ico">📝</span><span>订单备注</span></div>
            <input v-model.trim="remark" class="remark" maxlength="100" placeholder="选填，如：工作日送货" />
          </div>

          <!-- 金额明细 -->
          <div class="block amount-block">
            <div class="amount-row"><span>商品合计</span><span>¥{{ goodsTotal.toFixed(2) }}</span></div>
            <div class="amount-row"><span>运费</span><span>¥{{ freight.toFixed(2) }}</span></div>
            <div class="amount-row"><span>优惠券</span><span class="minus">-¥{{ discount.toFixed(2) }}</span></div>
            <div class="amount-row points-row">
              <span>
                <label class="points-toggle" v-if="maxPointsDiscount > 0">
                  <input type="checkbox" v-model="usePoints" />
                  使用积分（{{ points }} 分）
                </label>
                <template v-else>积分抵扣</template>
              </span>
              <span class="minus">-¥{{ pointsDiscount.toFixed(2) }}</span>
            </div>
            <div class="amount-row total"><span>应付金额</span><b>¥{{ payable }}</b></div>
          </div>

          <div v-if="payChannel === 'BALANCE'" class="balance-hint" :class="{ bad: balanceShort }">
            当前余额 ¥{{ balance.toFixed(2) }}
            <span v-if="balanceShort">，余额不足，请先到「我的 → 我的钱包」充值</span>
          </div>

          <div v-if="error" class="err">{{ error }}</div>
        </div>

        <div class="foot">
          <div class="foot-total">应付 <b>¥{{ payable }}</b></div>
          <button class="primary" :disabled="submitting || !addressId || balanceShort" @click="submit">
            {{ submitting ? '支付中…' : '提交订单并支付' }}
          </button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.mask { position: fixed; inset: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 2100; }
.dialog { width: 520px; max-width: calc(100vw - 32px); max-height: 90vh; background: #fff; border-radius: 16px; display: flex; flex-direction: column; overflow: hidden; }
.head { display: flex; justify-content: space-between; align-items: center; padding: 16px 20px; font-weight: 600; border-bottom: 1px solid #f0f0f3; }
.x { background: none; border: none; font-size: 15px; color: #999; cursor: pointer; }
.body { flex: 1; overflow-y: auto; padding: 16px 20px; }
.block { margin-bottom: 18px; }
.block-head { display: flex; align-items: center; gap: 6px; font-size: 13px; font-weight: 600; color: #333; margin-bottom: 10px; }
.ico { font-size: 14px; }
.link { margin-left: auto; background: none; border: none; color: #ff5a3c; font-size: 12px; cursor: pointer; }

.addr-card { border: 1px solid #ffd9cc; background: #fff8f5; border-radius: 10px; padding: 12px 14px; }
.addr-line { display: flex; align-items: center; gap: 10px; font-size: 14px; }
.phone { color: #666; font-size: 13px; }
.default { font-size: 10px; color: #ff5a3c; border: 1px solid #ffd0c0; border-radius: 4px; padding: 0 4px; }
.addr-detail { font-size: 12px; color: #8a8f99; margin-top: 6px; line-height: 1.5; }

.addr-list { display: flex; flex-direction: column; gap: 8px; }
.addr-item { border: 1px solid #e3e6eb; border-radius: 10px; padding: 10px 12px; font-size: 13px; cursor: pointer; }
.addr-item.active { border-color: #ff5a3c; background: #fff6f2; }
.addr-form { display: flex; flex-direction: column; gap: 8px; margin-top: 10px; }
.addr-form input, .remark { padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; font-family: inherit; }
.row2, .row3 { display: flex; gap: 8px; }
.row2 input, .row3 input { flex: 1; }
.ghost { background: #fff; border: 1px solid #ffd0c0; color: #ff5a3c; border-radius: 8px; padding: 9px; font-size: 13px; cursor: pointer; }

.item { display: flex; align-items: center; gap: 10px; padding: 10px 0; border-bottom: 1px solid #f5f6f8; }
.item:last-child { border-bottom: none; }
.item img { width: 52px; height: 52px; border-radius: 8px; object-fit: cover; }
.item-info { flex: 1; min-width: 0; }
.item-name { font-size: 13px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.item-spec { font-size: 12px; color: #8a8f99; margin-top: 3px; }
.item-right { text-align: right; }
.item-price { color: #ff5a3c; font-weight: 600; font-size: 14px; }
.item-qty { font-size: 12px; color: #9aa0a9; }

.channels { display: flex; gap: 8px; }
.channel { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 4px; padding: 12px 0; border: 1px solid #e3e6eb; background: #fff; border-radius: 10px; font-size: 12px; color: #555; cursor: pointer; }
.channel.active { border-color: #ff5a3c; background: #fff6f2; color: #ff5a3c; }
.ch-icon { font-size: 18px; }

.invoice-tabs { display: flex; gap: 8px; }
.invoice-tabs button { padding: 6px 14px; border: 1px solid #e3e6eb; background: #fff; border-radius: 999px; font-size: 12px; color: #555; cursor: pointer; }
.invoice-tabs button.on { border-color: #ff5a3c; background: #fff6f2; color: #ff5a3c; }
.invoice-form { display: flex; flex-direction: column; gap: 8px; margin-top: 10px; }
.invoice-form input { padding: 9px 12px; border: 1px solid #e3e6eb; border-radius: 8px; font-size: 13px; outline: none; }
.coupon-picked { display: flex; align-items: center; gap: 10px; background: #fff8f5; border: 1px solid #ffe0d5; border-radius: 10px; padding: 10px 12px; font-size: 13px; }
.cpl { flex: 1; }
.cpv { color: #ff5a3c; font-weight: 600; }
.coupon-list { display: flex; flex-direction: column; gap: 8px; }
.coupon-opt { display: flex; align-items: center; gap: 10px; border: 1px solid #e3e6eb; border-radius: 10px; padding: 10px 12px; font-size: 13px; cursor: pointer; }
.coupon-opt.active { border-color: #ff5a3c; background: #fff6f2; }
.face { color: #ff5a3c; font-weight: 700; width: 58px; }
.cname { flex: 1; }
.cminus { color: #ff5a3c; font-size: 12px; }
.no-coupon { font-size: 12px; color: #a8adb6; padding: 6px 0; }
.amount-block { background: #fafbfc; border-radius: 10px; padding: 14px; }
.amount-row { display: flex; justify-content: space-between; font-size: 13px; color: #666; padding: 5px 0; }
.amount-row .minus { color: #22b573; }
.points-toggle { display: inline-flex; align-items: center; gap: 6px; cursor: pointer; font-size: 13px; color: #666; }
.points-toggle input { accent-color: #ff5a3c; }
.points-row { align-items: center; }
.amount-row.total { border-top: 1px dashed #e3e6eb; margin-top: 6px; padding-top: 10px; font-size: 14px; color: #333; }
.amount-row.total b { color: #ff5a3c; font-size: 20px; }

.foot { display: flex; align-items: center; justify-content: space-between; padding: 14px 20px; border-top: 1px solid #f0f0f3; }
.foot-total { font-size: 13px; color: #666; }
.foot-total b { color: #ff5a3c; font-size: 20px; margin-left: 6px; }
.primary { background: #ff5a3c; color: #fff; border: none; border-radius: 10px; padding: 11px 26px; font-size: 14px; cursor: pointer; }
.primary:disabled { background: #ffc6b5; cursor: not-allowed; }
.primary.wide { width: 100%; }

.balance-hint { font-size: 12px; color: #22b573; background: #e9f8f0; border-radius: 8px; padding: 8px 12px; margin-top: 10px; }
.balance-hint.bad { color: #d9483b; background: #fff1ef; }
.err { color: #d9483b; font-size: 13px; }

.success { padding: 36px 28px; text-align: center; }
.ok-icon { width: 60px; height: 60px; margin: 0 auto 14px; border-radius: 50%; background: #e8f8f0; color: #22b573; font-size: 30px; display: flex; align-items: center; justify-content: center; }
.ok-title { font-size: 18px; font-weight: 600; margin-bottom: 8px; }
.ok-amount { font-size: 30px; font-weight: 700; color: #ff5a3c; margin-bottom: 20px; }
.ok-info { text-align: left; background: #fafbfc; border-radius: 10px; padding: 14px 16px; display: flex; flex-direction: column; gap: 8px; }
.ok-info > div { display: flex; justify-content: space-between; gap: 20px; font-size: 13px; }
.ok-info span { color: #8a8f99; flex-shrink: 0; }
.ok-info b { font-weight: 500; color: #333; text-align: right; }
.ok-info .addr { line-height: 1.5; }
.tip { font-size: 12px; color: #8a8f99; margin: 16px 0 20px; }
</style>
