<template>
  <!-- 同屬 EMPLOYEE_MANAGE 的頁面互相切換不會上鎖；回「管理」才會上鎖 -->
  <div class="sub-nav">
    <RouterLink to="/admin">← 管理</RouterLink>
    <RouterLink to="/admin/employees">員工管理</RouterLink>
    <RouterLink to="/admin/shifts">出勤更正</RouterLink>
    <RouterLink to="/admin/audit">稽核紀錄</RouterLink>
  </div>
</template>

<style scoped>
.sub-nav {
  display: flex;
  flex-wrap: wrap;
  gap: 1.25rem;
  padding: 0.5rem 0;
  font-size: 1.1rem;
}
.sub-nav a.router-link-exact-active {
  font-weight: bold;
}
</style>
