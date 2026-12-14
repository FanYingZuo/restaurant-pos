<script setup lang="ts">
/** 管理功能入口；各頁進入時才要求管理者 PIN，離開該頁即自動上鎖。 */
const LINKS = [
  { to: '/admin/employees', label: '員工管理', note: '新增員工、改名與角色、換 PIN、停用' },
  { to: '/admin/shifts', label: '出勤更正', note: '補打卡時間、修改班次、新增完整班次' },
  { to: '/admin/audit', label: '稽核紀錄', note: '依日期與動作查詢操作紀錄' },
  { to: '/admin/tables', label: '桌位版面', note: '拖曳移動、調整大小、新增與刪除桌位' },
  { to: '/admin/menu', label: '菜單管理', note: '售完、上下架、改價、排序、選項與圖片（不需管理者 PIN）' },
  { to: '/admin/devices', label: '裝置管理', note: '新增平板並產生配對碼、撤銷裝置' },
]
</script>

<template>
  <section>
    <h2>管理</h2>
    <p class="hint">需要管理者 PIN 的頁面，進入時才輸入；離開該頁面就會自動上鎖。</p>
    <ul class="links">
      <li v-for="link in LINKS" :key="link.to">
        <RouterLink :to="link.to">{{ link.label }}</RouterLink>
        <span>{{ link.note }}</span>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.hint {
  color: #555;
}
.links {
  list-style: none;
  padding: 0;
}
.links li {
  display: flex;
  flex-wrap: wrap;
  gap: 1rem;
  align-items: baseline;
  padding: 0.75rem 0;
  border-bottom: 1px solid #ddd;
}
.links a {
  min-width: 8rem;
  font-size: 1.3rem;
  font-weight: bold;
}
.links span {
  color: #555;
}
</style>
