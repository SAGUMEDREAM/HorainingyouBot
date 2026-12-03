import { createRouter, createWebHistory } from 'vue-router'
import { api, setCsrfToken } from './api'
import LayoutView from './views/LayoutView.vue'
import LoginView from './views/LoginView.vue'
import OverviewView from './views/OverviewView.vue'
import GroupsView from './views/GroupsView.vue'
import UsersView from './views/UsersView.vue'
import PluginsView from './views/PluginsView.vue'
import CommandsView from './views/CommandsView.vue'
import EconomyView from './views/EconomyView.vue'
import ConfigView from './views/ConfigView.vue'
import AuditView from './views/AuditView.vue'
import LogsView from './views/LogsView.vue'
import OpsView from './views/OpsView.vue'
import TextRulesView from './views/TextRulesView.vue'
import CacheView from './views/CacheView.vue'

const routes = [
  { path: '/login', name: 'login', component: LoginView, meta: { title: '登录' } },
  {
    path: '/',
    component: LayoutView,
    children: [
      { path: '', name: 'overview', component: OverviewView, meta: { title: '概览' } },
      { path: 'groups', name: 'groups', component: GroupsView, meta: { title: '群管理' } },
      { path: 'users', name: 'users', component: UsersView, meta: { title: '用户管理' } },
      { path: 'plugins', name: 'plugins', component: PluginsView, meta: { title: '插件管理' } },
      { path: 'commands', name: 'commands', component: CommandsView, meta: { title: '命令列表' } },
      { path: 'economy', name: 'economy', component: EconomyView, meta: { title: '经济流水' } },
      { path: 'config', name: 'config', component: ConfigView, meta: { title: '配置文件' } },
      { path: 'text-rules', name: 'text-rules', component: TextRulesView, meta: { title: '文本规则' } },
      { path: 'cache', name: 'cache', component: CacheView, meta: { title: '本地缓存' } },
      { path: 'audit', name: 'audit', component: AuditView, meta: { title: '审计日志' } },
      { path: 'logs', name: 'logs', component: LogsView, meta: { title: '实时日志' } },
      { path: 'ops', name: 'ops', component: OpsView, meta: { title: '备份与运维' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory('/dashboard/'),
  routes
})

router.beforeEach(async (to) => {
  if (to.name === 'login') {
    return true
  }
  try {
    const session = await api.session()
    if (!session.authenticated) {
      return { name: 'login' }
    }
    setCsrfToken(session.csrfToken)
    return true
  } catch (e) {
    return { name: 'login' }
  }
})

router.afterEach((to) => {
  document.title = to.meta.title
    ? `${to.meta.title} · 蓬莱人形 Bot`
    : '蓬莱人形 Bot 管理面板'
})

export default router
