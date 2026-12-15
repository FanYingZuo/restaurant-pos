<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <nav v-if="route.path !== '/pair'">
    <RouterLink to="/">桌位</RouterLink>
    <RouterLink to="/clock">打卡</RouterLink>
    <RouterLink to="/bills">今日帳單</RouterLink>
    <RouterLink to="/reports">報表</RouterLink>
    <RouterLink to="/print-problems">列印問題</RouterLink>
    <RouterLink to="/admin">管理</RouterLink>
  </nav>
  <main>
    <!-- 換頁時重建畫面，避免沿用上一頁的資料 -->
    <RouterView :key="route.path" />
  </main>
</template>

<style>
body {
  font-family: system-ui, 'Microsoft JhengHei', sans-serif;
  margin: 0 1rem 2rem;
}
button {
  min-height: 3rem;
  padding: 0.5rem 1.25rem;
  font-size: 1.1rem;
}
nav {
  display: flex;
  gap: 1.5rem;
  padding: 0.75rem 0;
  border-bottom: 1px solid #ccc;
  font-size: 1.25rem;
}
nav a.router-link-exact-active {
  font-weight: bold;
}
</style>
