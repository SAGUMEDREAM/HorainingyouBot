<template>
  <div>
    <h2 class="page-title">备份与运维</h2>
    <p class="page-desc">数据库与配置备份、数据库恢复、命令与插件整体重载</p>

    <div class="card-grid">
      <div class="stat-card">
        <div class="label">数据库大小</div>
        <div class="value">{{ formatBytes(info.databaseSize) }}</div>
        <div class="hint mono" style="word-break: break-all">{{ info.databasePath }}</div>
      </div>
      <div class="stat-card">
        <div class="label">备份数量</div>
        <div class="value">{{ info.backups || 0 }}</div>
        <div class="hint mono" style="word-break: break-all">{{ info.backupDir }}</div>
      </div>
      <div class="stat-card">
        <div class="label">待恢复数据库</div>
        <div class="value">{{ info.pendingRestore ? '是' : '否' }}</div>
        <div class="hint">重启后由启动器应用</div>
      </div>
    </div>

    <div class="section-card">
      <div class="toolbar" style="margin-bottom: 0">
        <n-button type="primary" :loading="busy" :disabled="busy" @click="createBackup">创建备份</n-button>
        <n-button secondary :loading="busy" :disabled="busy" @click="reloadAll">重载命令与插件</n-button>
        <n-button type="error" secondary :disabled="busy" @click="pickRestore">上传数据库恢复</n-button>
        <n-button quaternary @click="loadAll">刷新</n-button>
        <n-tag v-if="busy" type="info">{{ busyText }}</n-tag>
        <input ref="restoreInput" type="file" accept=".db" style="display: none" @change="onRestoreSelected" />
      </div>
    </div>

    <div class="section-card">
      <h3 class="section-title">备份列表</h3>
      <n-data-table
        :data="backups"
        :columns="backupColumns"
        :row-key="(row) => row.name"
        :bordered="false"
        size="small"
      />
    </div>

    <div class="section-card">
      <h3 class="section-title">最近任务</h3>
      <n-data-table
        :data="tasks"
        :columns="taskColumns"
        :row-key="(row) => row.id"
        :bordered="false"
        size="small"
      />
    </div>

    <n-alert type="warning" :show-icon="false" style="margin-top: 4px">
      数据库恢复采用「暂存 + 重启应用」的方式：上传的文件会写入
      <span class="mono">data/restore-pending.db</span>，下次启动时启动器先备份当前数据库，再替换为新库。
    </n-alert>
  </div>
</template>

<script setup>
import { h, onMounted, reactive, ref } from 'vue'
import { NButton, NTag, useDialog, useMessage } from 'naive-ui'
import { api, waitTask } from '../api'

const message = useMessage()
const dialog = useDialog()

const info = reactive({})
const backups = ref([])
const tasks = ref([])
const busy = ref(false)
const busyText = ref('')
const restoreInput = ref(null)

const backupColumns = [
  { title: '文件名', key: 'name' },
  {
    title: '大小',
    key: 'size',
    width: 120,
    render: (row) => formatBytes(row.size)
  },
  {
    title: '创建时间',
    key: 'createdAt',
    width: 200,
    render: (row) => h('span', { class: 'mono', style: 'font-size:12px' }, row.createdAt || '-')
  },
  {
    title: '操作',
    key: 'actions',
    width: 160,
    render: (row) =>
      h('div', { style: 'display:flex;gap:8px' }, [
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            type: 'primary',
            onClick: () => window.open(`/api/dashboard/ops/backups/${encodeURIComponent(row.name)}`, '_blank')
          },
          { default: () => '下载' }
        ),
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            type: 'error',
            onClick: () => confirmDelete(row)
          },
          { default: () => '删除' }
        )
      ])
  }
]

const taskColumns = [
  { title: '任务', key: 'name' },
  {
    title: '状态',
    key: 'status',
    width: 110,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          type: row.status === 'SUCCESS' ? 'success' : row.status === 'FAILED' ? 'error' : 'info'
        },
        { default: () => row.status }
      )
  },
  { title: '结果', key: 'message', ellipsis: { tooltip: true } },
  {
    title: '开始 / 结束',
    key: 'startedAt',
    width: 210,
    render: (row) => h('span', { class: 'mono', style: 'font-size:12px' }, `${row.startedAt} / ${row.finishedAt || '-'}`)
  }
]

function formatBytes(value) {
  if (!value) {
    return '0 B'
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let index = 0
  let number = Number(value)
  while (number >= 1024 && index < units.length - 1) {
    number /= 1024
    index++
  }
  return `${number.toFixed(number >= 100 ? 0 : 1)} ${units[index]}`
}

async function loadAll() {
  try {
    const [infoData, backupData, taskData] = await Promise.all([
      api.get('/ops/info'),
      api.get('/ops/backups'),
      api.get('/tasks')
    ])
    Object.assign(info, infoData)
    backups.value = backupData
    tasks.value = taskData.slice(0, 20)
  } catch (e) {
    message.error(e.message)
  }
}

async function runTask(promise, label) {
  busy.value = true
  busyText.value = `${label}...`
  try {
    const result = await promise
    const task = await waitTask(result.taskId)
    if (task.status === 'SUCCESS') {
      message.success(task.message || '完成')
    } else {
      message.error(task.message || '任务失败')
    }
  } catch (e) {
    message.error(e.message)
  } finally {
    busy.value = false
    busyText.value = ''
    await loadAll()
  }
}

function createBackup() {
  runTask(api.post('/ops/backup', {}), '创建备份')
}

function reloadAll() {
  dialog.warning({
    title: '重载命令与插件',
    content: '将重建命令表并重新加载全部插件，正在处理的消息可能被跳过。确认继续？',
    positiveText: '重载',
    negativeText: '取消',
    onPositiveClick: () => runTask(api.post('/ops/reload', {}), '重载命令与插件')
  })
}

function confirmDelete(row) {
  dialog.error({
    title: '删除备份',
    content: `确认删除备份 ${row.name}？`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await api.del(`/ops/backups/${encodeURIComponent(row.name)}`)
        message.success('已删除')
        await loadAll()
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

function pickRestore() {
  restoreInput.value?.click()
}

function onRestoreSelected(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) {
    return
  }
  dialog.error({
    title: '恢复数据库',
    content: `确认使用 ${file.name} 覆盖数据库？文件会暂存，重启后自动应用，当前数据库会先备份。`,
    positiveText: '暂存并等待重启',
    negativeText: '取消',
    onPositiveClick: async () => {
      busy.value = true
      busyText.value = '上传数据库...'
      try {
        const result = await api.upload('/ops/restore', file)
        message.success(result.message || '已暂存')
        await loadAll()
      } catch (e) {
        message.error(e.message)
      } finally {
        busy.value = false
        busyText.value = ''
      }
    }
  })
}

onMounted(loadAll)
</script>
