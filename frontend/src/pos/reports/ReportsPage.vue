<script setup lang="ts">
import { computed, inject, onMounted, ref } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import DayClosePanel from './DayClosePanel.vue'
import { createLoader, type TodayOverview } from './reports'
import RevenueReport from './RevenueReport.vue'
import WorkHoursReport from './WorkHoursReport.vue'

type Tab = 'revenue' | 'dayClose' | 'workHours'

const TODAY_PATH = '/api/pos/reports/today'
const TABS: { id: Tab; label: string }[] = [
  { id: 'revenue', label: '營業額報表' },
  { id: 'dayClose', label: '日結' },
  { id: 'workHours', label: '工時報表' },
]

const overview = createLoader<TodayOverview>(inject(DEVICE_APP)!.client)
const state = computed(() => overview.state.value)
/** 各日期欄位的預設值；今日總覽讀不到時為 null，欄位留空。 */
const businessDate = computed(() => state.value.data?.businessDate ?? null)
const tab = ref<Tab>('revenue')

const refresh = () => overview.load(TODAY_PATH)
onMounted(refresh)
</script>

<template>
  <section>
    <h2>報表與日結</h2>

    <div class="overview">
      <h3>今日總覽<span v-if="state.data">（營業日 {{ state.data.businessDate }}）</span></h3>
      <ErrorNotice :failure="state.failure" />
      <dl v-if="state.data">
        <div>
          <dt>今日營業額</dt>
          <dd>${{ state.data.revenue }}</dd>
        </div>
        <div>
          <dt>使用中桌數</dt>
          <dd>{{ state.data.openTableCount }}</dd>
        </div>
        <div>
          <dt>上班中人數</dt>
          <dd>{{ state.data.onDutyCount }}</dd>
        </div>
      </dl>
      <p v-else-if="state.busy">讀取中…</p>
      <button type="button" :disabled="state.busy" @click="refresh">重新整理</button>
    </div>

    <div class="tabs" role="tablist">
      <button
        v-for="item in TABS"
        :key="item.id"
        type="button"
        role="tab"
        :aria-selected="tab === item.id"
        :class="{ active: tab === item.id }"
        @click="tab = item.id"
      >
        {{ item.label }}
      </button>
    </div>

    <!-- 用 v-show：切換分頁時保留已輸入的內容與查詢結果 -->
    <RevenueReport v-show="tab === 'revenue'" :business-date="businessDate" />
    <DayClosePanel v-show="tab === 'dayClose'" :business-date="businessDate" />
    <WorkHoursReport v-show="tab === 'workHours'" :business-date="businessDate" />
  </section>
</template>

<style scoped>
.overview {
  margin-bottom: 1rem;
  padding-bottom: 0.75rem;
  border-bottom: 1px solid #ccc;
}
dl {
  display: flex;
  flex-wrap: wrap;
  gap: 2rem;
  margin: 0.5rem 0 0.75rem;
}
dt {
  color: #555;
}
dd {
  margin: 0;
  font-size: 1.6rem;
  font-weight: bold;
}
.tabs {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}
.tabs .active {
  font-weight: bold;
  border-width: 3px;
}
</style>
