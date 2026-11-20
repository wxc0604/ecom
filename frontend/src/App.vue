<script setup>
import ChatWidget from './components/ChatWidget.vue'

// 演示用的商品数据，和数据库里保持一致
const products = [
  { name: '轻羽蓝牙耳机 Pro', price: 399, tag: '主动降噪 · 36h 续航', seed: 'earbuds' },
  { name: '轻羽蓝牙耳机 Pro 青春版', price: 249, tag: '主动降噪 · 高性价比', seed: 'earbuds-lite' },
  { name: '极简保温杯 500ml', price: 129, tag: '316 不锈钢 · 6h 保温', seed: 'bottle' },
  { name: '轻量跑步鞋 疾风 2', price: 499, tag: '轻量 218g · 高回弹', seed: 'shoes' },
]
</script>

<template>
  <div class="page">
    <header class="nav">
      <div class="logo">小美商城</div>
      <nav>
        <a href="#">首页</a>
        <a href="#">数码</a>
        <a href="#">家居</a>
        <a href="#">鞋靴</a>
      </nav>
    </header>

    <section class="hero">
      <h1>双十一返场 · 全场会员 9 折</h1>
      <p>有疑问？右下角找小美，查商品、查订单、退换货都能问</p>
    </section>

    <section class="grid">
      <div v-for="p in products" :key="p.name" class="card">
        <img :src="`https://picsum.photos/seed/${p.seed}/400/300`" :alt="p.name" />
        <div class="card-body">
          <div class="card-name">{{ p.name }}</div>
          <div class="card-tag">{{ p.tag }}</div>
          <div class="card-price">¥{{ p.price }}</div>
        </div>
      </div>
    </section>

    <footer class="foot">本项目为学习演示用途 · 数据均为虚构</footer>

    <ChatWidget />
  </div>
</template>

<style scoped>
.page {
  min-height: 100vh;
}
.nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 40px;
  background: #fff;
  border-bottom: 1px solid #eef0f3;
}
.logo {
  font-size: 20px;
  font-weight: 700;
  color: #ff5a3c;
}
.nav nav {
  display: flex;
  gap: 28px;
}
.nav a {
  color: #555;
  text-decoration: none;
  font-size: 14px;
}
.nav a:hover {
  color: #ff5a3c;
}

.hero {
  padding: 56px 40px;
  text-align: center;
  background: linear-gradient(135deg, #fff4ef, #ffe8df);
}
.hero h1 {
  margin: 0 0 10px;
  font-size: 28px;
  color: #3a2b26;
}
.hero p {
  margin: 0;
  color: #8a7b74;
  font-size: 14px;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 20px;
  padding: 40px;
  max-width: 1100px;
  margin: 0 auto;
}
.card {
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #eef0f3;
  transition: box-shadow 0.2s, transform 0.2s;
}
.card:hover {
  box-shadow: 0 10px 28px rgba(0, 0, 0, 0.08);
  transform: translateY(-3px);
}
.card img {
  width: 100%;
  height: 160px;
  object-fit: cover;
  display: block;
}
.card-body {
  padding: 14px;
}
.card-name {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 6px;
}
.card-tag {
  font-size: 12px;
  color: #8a8f99;
  margin-bottom: 10px;
}
.card-price {
  color: #ff5a3c;
  font-size: 18px;
  font-weight: 700;
}

.foot {
  text-align: center;
  padding: 30px;
  color: #a8adb6;
  font-size: 12px;
}
</style>
