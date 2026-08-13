import { createRouter, createWebHistory } from 'vue-router'
import { auth } from './lib/state'

const LoginView = () => import('./views/LoginView.vue')
const MainView = () => import('./views/MainView.vue')
const HelpView = () => import('./views/HelpView.vue')

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/app' },
    { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
    { path: '/app', name: 'app', component: MainView },
    { path: '/help', name: 'help', component: HelpView },
    { path: '/:pathMatch(.*)*', redirect: '/app' },
  ],
})

router.beforeEach(async (to) => {
  const loggedIn = await auth.check()
  if (!to.meta.public && !loggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (loggedIn && auth.state.mustChangePassword && to.name !== 'app') {
    return { name: 'app' }
  }
  if (to.name === 'login' && loggedIn) return { name: 'app' }
  return true
})
