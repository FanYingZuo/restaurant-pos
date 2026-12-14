import { createApp } from 'vue'
import { createApiClient } from '../shared/api/client'
import App from './App.vue'
import { CUSTOMER_APP } from './context'
import { takeEntry } from './entry'

// 最先執行：讀出網址片段的 token 並清除網址列；token 之後只留在這個閉包，以 X-Session-Token 標頭送出
const entry = takeEntry(window)
const token = entry.token
const client = createApiClient({ sessionToken: () => token })

createApp(App)
  .provide(CUSTOMER_APP, { sessionId: entry.sessionId, hasToken: token !== null, client })
  .mount('#app')
