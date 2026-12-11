import { createApp } from 'vue'
import { createWebHistory } from 'vue-router'
import { createDeviceApp, DEVICE_APP } from '../shared/device/deviceApp'
import PairPage from '../shared/device/PairPage.vue'
import App from './App.vue'
import { POS_PAGES } from './routes'
import BoardPage from './tables/BoardPage.vue'

const device = createDeviceApp('pos', {
  storage: window.localStorage,
  history: createWebHistory('/pos/'),
  homePage: BoardPage,
  pairPage: PairPage,
  pages: POS_PAGES,
})

// 關閉或重新整理分頁也算離開管控頁面
window.addEventListener('pagehide', () => device.unlock.release())

createApp(App).provide(DEVICE_APP, device).use(device.router).mount('#app')
