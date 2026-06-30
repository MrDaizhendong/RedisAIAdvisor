import { createApp } from 'vue'
import { createPinia } from 'pinia'
import naive from 'naive-ui'
import App from './App.vue'
import router from './router'
import './styles/variables.css'
import './styles/transitions.css'

/**
 * 创建 Vue 应用实例，注册 Pinia、Vue Router、Naive UI 全局组件。
 */
const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(naive)

app.mount('#app')