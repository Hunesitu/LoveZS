import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { useUiStore } from './stores/ui'
import { tiltDirective } from './directives/tilt'
import './style.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
useUiStore(pinia).initTheme()
app.use(router)
app.directive('tilt', tiltDirective)

app.mount('#app')
