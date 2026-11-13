<template>
  <div class="login-page">
    <div class="login-card">
      <h1 class="login-title">蓬莱人形 Bot</h1>
      <p class="login-sub">管理面板 · 请输入管理密码</p>
      <n-input
        v-model:value="password"
        type="password"
        show-password-on="click"
        placeholder="管理密码"
        size="large"
        :disabled="loading"
        @keyup.enter="submit"
      />
      <n-alert v-if="error" type="error" :show-icon="false" style="margin-top: 12px">
        {{ error }}
      </n-alert>
      <n-button
        type="primary"
        size="large"
        block
        style="margin-top: 18px"
        :loading="loading"
        @click="submit"
      >
        登录
      </n-button>
      <p class="login-sub" style="margin: 16px 0 0; line-height: 1.6">
        初始密码见服务端首次启动日志，也可通过环境变量
        <span class="mono">DASHBOARD_PASSWORD</span> 指定。
      </p>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useMessage } from 'naive-ui'
import { api, setCsrfToken } from '../api'

const router = useRouter()
const message = useMessage()

const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  if (loading.value) {
    return
  }
  if (!password.value) {
    error.value = '请输入管理密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    const result = await api.login(password.value)
    setCsrfToken(result.csrfToken)
    message.success('登录成功')
    router.replace('/')
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>
