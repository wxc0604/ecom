<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'

defineProps({ showAdmin: Boolean })
const emit = defineEmits(['close', 'login', 'merchant', 'admin'])

const dialog = ref(null)
onMounted(() => dialog.value.showModal())
onBeforeUnmount(() => dialog.value.close())
</script>

<template>
  <dialog ref="dialog" class="welcome-dialog" aria-labelledby="welcome-title" @cancel.prevent="emit('close')">
    <div class="welcome-frame">
      <header class="welcome-header">
        <span class="brand"><span class="brand-mark" aria-hidden="true">星</span>星选商城</span>
        <button class="skip" type="button" @click="emit('close')">跳过欢迎页</button>
      </header>

      <div class="welcome-main">
        <section class="welcome-copy">
          <h1 id="welcome-title" tabindex="-1" autofocus>发现日常 <span>好物。</span></h1>
          <p>从数码到家居，按需求找商品。拿不准时，问问小星 AI 客服。</p>

          <div class="actions">
            <button class="welcome-primary" type="button" @click="emit('close')">
              开始逛商城 <span aria-hidden="true">→</span>
            </button>
            <button class="welcome-ghost" type="button" @click="emit('login')">登录 / 注册</button>
          </div>

          <nav class="entry-links" aria-label="管理入口">
            <button type="button" @click="emit('merchant')">商家入口</button>
            <button v-if="showAdmin" type="button" @click="emit('admin')">平台管理</button>
          </nav>
        </section>

        <img
          class="welcome-hero"
          src="/brand/storefront-hero.webp"
          alt="星选商城的头戴式耳机、便携榨汁杯和露营灯"
          width="1100"
          height="1100"
          fetchpriority="high"
          decoding="async"
        />
      </div>
    </div>
  </dialog>
</template>

<style scoped>
.welcome-dialog {
  position: fixed;
  inset: 0;
  box-sizing: border-box;
  width: 100%;
  height: 100%;
  max-width: none;
  max-height: none;
  margin: 0;
  padding: 0;
  overflow: auto;
  border: 0;
  background: radial-gradient(ellipse at 94% 80%, #f6e3d8, transparent 45%), #fcf8f2;
  color: #2d221e;
}

.welcome-frame {
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  width: min(100%, 1380px);
  min-height: 100%;
  margin: 0 auto;
  padding: 36px clamp(24px, 5vw, 72px) 52px;
}

.welcome-header, .brand, .actions, .entry-links {
  display: flex;
  align-items: center;
}

.welcome-header { justify-content: space-between; gap: 16px; }
.brand { gap: 11px; font-size: 16px; font-weight: 750; }
.brand-mark {
  display: grid;
  width: 38px;
  height: 38px;
  place-items: center;
  border-radius: 12px;
  background: #c4432f;
  color: #fff;
  font-size: 19px;
}

.skip, .entry-links button {
  min-height: 42px;
  padding: 0 8px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #6d4b40;
  font: inherit;
  font-size: 14px;
  cursor: pointer;
}

.skip:hover, .entry-links button:hover { color: #ae3828; text-decoration: underline; }

.welcome-main {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, .88fr) minmax(0, 1.12fr);
  align-items: center;
  gap: clamp(32px, 6vw, 90px);
  padding-top: clamp(32px, 5vh, 56px);
}

.welcome-copy h1 {
  margin: 0;
  color: #2d221e;
  font-size: clamp(54px, 6.4vw, 96px);
  font-weight: 780;
  line-height: 1.09;
  letter-spacing: -.045em;
}

.welcome-copy h1 span { display: block; color: #be3e2b; }
.welcome-copy p { max-width: 25em; margin: 24px 0 32px; color: #6e5247; font-size: 17px; line-height: 1.8; }
.actions { flex-wrap: wrap; gap: 12px; }

.welcome-primary, .welcome-ghost {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 52px;
  padding: 0 22px;
  border: 1px solid transparent;
  border-radius: 12px;
  font: inherit;
  font-size: 15px;
  font-weight: 700;
  cursor: pointer;
}

.welcome-primary { background: #c4432f; color: #fff; }
.welcome-primary:hover { background: #a93425; }
.welcome-ghost { border-color: #dec4b9; background: #fffaf7; color: #7f3528; }
.welcome-ghost:hover { background: #f6e7df; }
.entry-links { gap: 14px; margin-top: 14px; }
.entry-links button:first-child { padding-left: 0; }

.welcome-hero {
  display: block;
  width: 100%;
  height: auto;
  aspect-ratio: 1;
  object-fit: cover;
  border-radius: clamp(20px, 3vw, 36px);
  background: #efc6ab;
  box-shadow: 0 24px 62px #57291420;
}

button:focus-visible { outline: 3px solid #8b3b2b; outline-offset: 4px; }

@media (max-width: 760px) {
  .welcome-frame { padding: 22px 22px 30px; }
  .welcome-main { align-content: start; grid-template-columns: 1fr; gap: 22px; padding-top: 30px; }
  .welcome-copy h1 { font-size: clamp(42px, 10vw, 62px); }
  .welcome-copy h1 span { display: inline-block; }
  .welcome-copy p { margin: 14px 0 20px; font-size: 15px; }
  .actions { gap: 8px; }
  .welcome-primary, .welcome-ghost { padding: 0 15px; }
  .entry-links { margin-top: 8px; }
  .welcome-hero { aspect-ratio: 1.22; object-position: 50% 57%; }
}
</style>
