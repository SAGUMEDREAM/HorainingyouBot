<template>
  <div>
    <h2 class="page-title">配置文件</h2>
    <p class="page-desc">仅允许编辑白名单内的配置；保存前会自动备份，YAML / JSON 会校验语法</p>

    <div style="display: grid; grid-template-columns: 250px 1fr; gap: 16px">
      <div class="section-card" style="margin-bottom: 0">
        <h3 class="section-title">文件列表</h3>
        <n-menu
          :value="selectedPath"
          :options="fileOptions"
          @update:value="selectFile"
        />
        <n-divider style="margin: 12px 0" />
        <div class="empty-hint" style="line-height: 1.8">
          修改 <span class="mono">bot.yml</span> 与
          <span class="mono">dashboard.yml</span> 需要重启生效；
          <span class="mono">shop.yml</span> 保存后会立即重新加载。
        </div>
      </div>

      <div class="section-card" style="margin-bottom: 0">
        <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px">
          <div>
            <h3 class="section-title" style="margin: 0">{{ selectedPath || '请选择文件' }}</h3>
            <div v-if="meta" style="font-size: 12px; color: #9ca3af; margin-top: 4px">
              {{ meta.size }} B · {{ meta.modifiedAt || '' }}
              <span v-if="meta.masked"> · 口令散列已隐藏</span>
            </div>
          </div>
          <n-space>
            <n-button quaternary :disabled="!selectedPath" @click="reload">重新读取</n-button>
            <n-button type="primary" :disabled="!selectedPath" :loading="saving" @click="save">
              保存
            </n-button>
          </n-space>
        </div>

        <n-alert v-if="selectedPath === 'config/dashboard.yml'" type="warning" :show-icon="false" style="margin-bottom: 10px">
          口令散列显示为 <span class="mono">******</span>，直接保存不会覆盖真实值；如需重置密码，请清空该字段后重启服务。
        </n-alert>

        <n-input
          v-model:value="content"
          type="textarea"
          class="mono"
          :rows="26"
          :disabled="!selectedPath"
          placeholder="选择左侧文件后在此编辑"
        />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useDialog, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const dialog = useDialog()

const files = ref([])
const selectedPath = ref('')
const content = ref('')
const meta = ref(null)
const saving = ref(false)

const fileOptions = computed(() =>
  files.value.map((file) => ({
    label: file.path,
    key: file.path,
    disabled: !file.exists
  }))
)

async function loadFiles() {
  try {
    files.value = await api.get('/config/files')
  } catch (e) {
    message.error(e.message)
  }
}

async function selectFile(path) {
  selectedPath.value = path
  await reload()
}

async function reload() {
  if (!selectedPath.value) {
    return
  }
  try {
    const data = await api.get(`/config/file?path=${encodeURIComponent(selectedPath.value)}`)
    content.value = data.content || ''
    meta.value = data
  } catch (e) {
    message.error(e.message)
  }
}

function save() {
  if (!selectedPath.value) {
    return
  }
  dialog.warning({
    title: '保存配置',
    content: `确认保存 ${selectedPath.value}？旧文件会备份到 config/backups。`,
    positiveText: '保存',
    negativeText: '取消',
    onPositiveClick: async () => {
      saving.value = true
      try {
        const result = await api.post('/config/file', {
          path: selectedPath.value,
          content: content.value
        })
        message.success(result.message || '已保存')
        if (result.requiresRestart) {
          message.warning('该配置需要重启服务后生效', { duration: 5000 })
        }
        await loadFiles()
        await reload()
      } catch (e) {
        message.error(e.message)
      } finally {
        saving.value = false
      }
    }
  })
}

onMounted(loadFiles)
</script>
