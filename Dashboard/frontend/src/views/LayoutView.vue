<template>
  <n-layout has-sider style="height: 100vh">
    <n-layout-sider
      width="220"
      :native-scrollbar="false"
      content-style="background: #0f172a; height: 100%; display: flex; flex-direction: column;"
    >
      <div class="brand-block">
        <div class="brand-name">蓬莱人形 Bot</div>
        <div class="brand-sub">HORAINGYOU · CONSOLE</div>
      </div>
      <n-menu
        :value="activeKey"
        :options="menuOptions"
        inverted
        style="flex: 1"
        @update:value="navigate"
      />
      <div style="padding: 14px 18px; color: #4b5563; font-size: 11px">
        独立管理端口 · 仅限授权访问
      </div>
    </n-layout-sider>

    <n-layout>
      <n-layout-header
        bordered
        style="height: 58px; display: flex; align-items: center; justify-content: space-between; padding: 0 22px; background: #fff"
      >
        <div style="display: flex; align-items: center; gap: 14px">
          <span style="font-size: 16px; font-weight: 600; color: #111827">
            {{ currentTitle }}
          </span>
          <n-tag size="small" :bordered="false" type="info">{{ clock }}</n-tag>
        </div>
        <div style="display: flex; align-items: center; gap: 10px">
          <n-button size="small" quaternary @click="refresh">刷新</n-button>
          <n-button size="small" type="error" quaternary @click="logout">退出登录</n-button>
        </div>
      </n-layout-header>
      <n-layout-content
        content-style="padding: 20px; background: #f4f6f9; min-height: calc(100vh - 58px);"
      >
        <router-view />
      </n-layout-content>
    </n-layout>
  </n-layout>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useDialog, useMessage } from 'naive-ui'
import { api, setCsrfToken } from '../api'

const route = useRoute()
const router = useRouter()
const message = useMessage()
const dialog = useDialog()

const clock = ref('')
let timer = null

const menuOptions = [
  { label: '概览', key: 'overview' },
  { label: '群管理', key: 'groups' },
  { label: '用户管理', key: 'users' },
  { label: '插件管理', key: 'plugins' },
  { label: '命令列表', key: 'commands' },
  { label: '经济流水', key: 'economy' },
  { label: '配置文件', key: 'config' },
  { label: '文本规则', key: 'text-rules' },
  { label: '本地缓存', key: 'cache' },
  { label: '审计日志', key: 'audit' },
  { label: '实时日志', key: 'logs' },
  { label: '备份与运维', key: 'ops' }
]

const activeKey = computed(() => route.name)
const currentTitle = computed(() => route.meta.title || '管理面板')

function tick() {
  const now = new Date()
  clock.value = now.toLocaleString('zh-CN', { hour12: false })
}

function navigate(key) {
  router.push({ name: key })
}

function refresh() {
  window.location.reload()
}

function logout() {
  dialog.warning({
    title: '退出登录',
    content: '确认退出管理面板吗？',
    positiveText: '退出',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await api.logout()
      } catch (e) {
        // 会话可能已过期，直接回登录页
      }
      setCsrfToken('')
      router.replace({ name: 'login' })
      message.success('已退出登录')
    }
  })
}

onMounted(() => {
  tick()
  timer = setInterval(tick, 1000)
})

onBeforeUnmount(() => {
  if (timer) {
    clearInterval(timer)
  }
})
</script>
