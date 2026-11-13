<template>
  <div>
    <h2 class="page-title">插件管理</h2>
    <p class="page-desc">查看插件状态、生命周期操作与 jar 上传；耗时操作会转后台任务执行</p>

    <div class="toolbar">
      <n-upload :show-file-list="false" accept=".jar" :custom-request="uploadRequest">
        <n-button type="primary" :disabled="busy">上传插件 jar</n-button>
      </n-upload>
      <n-button secondary @click="installPending" :disabled="busy">扫描插件目录</n-button>
      <n-button quaternary @click="load" :disabled="busy">刷新</n-button>
      <n-tag v-if="busy" type="info">{{ busyText }}</n-tag>
    </div>

    <n-data-table
      :loading="loading"
      :data="rows"
      :columns="columns"
      :row-key="(row) => row.id"
      :bordered="false"
      size="small"
    />

    <div class="section-card" style="margin-top: 16px">
      <h3 class="section-title">说明</h3>
      <div class="empty-hint" style="line-height: 1.8">
        内置插件随主程序编译，卸载等价于「停止并持久禁用」；外部插件卸载会删除 plugins/ 下的 jar。
        上传新 jar 时不能与现有 jar 同名，请先卸载旧插件。
      </div>
    </div>
  </div>
</template>

<script setup>
import { h, onMounted, ref } from 'vue'
import { NButton, NSpace, NTag, useDialog, useMessage } from 'naive-ui'
import { api, waitTask } from '../api'

const message = useMessage()
const dialog = useDialog()

const rows = ref([])
const loading = ref(false)
const busy = ref(false)
const busyText = ref('')

const stateType = {
  ENABLED: 'success',
  LOADED: 'info',
  DISABLED: 'warning',
  FAILED: 'error',
  UNLOADED: 'default',
  DISCOVERED: 'default'
}

const columns = [
  {
    title: '插件',
    key: 'name',
    render: (row) =>
      h('div', null, [
        h('div', { style: 'font-weight:600' }, row.name),
        h('div', { class: 'mono', style: 'font-size:12px;color:#9ca3af' }, row.id)
      ])
  },
  { title: '版本', key: 'version', width: 90 },
  {
    title: '来源',
    key: 'origin',
    width: 90,
    render: (row) => (row.origin === 'BUILTIN' ? '内置' : '外部')
  },
  {
    title: '状态',
    key: 'state',
    width: 100,
    render: (row) =>
      h(NTag, { size: 'small', type: stateType[row.state] || 'default' }, { default: () => row.state })
  },
  {
    title: '命令 / 监听',
    key: 'commands',
    width: 110,
    render: (row) => `${row.commands} / ${row.listeners}`
  },
  {
    title: '描述',
    key: 'description',
    ellipsis: { tooltip: true }
  },
  {
    title: '操作',
    key: 'actions',
    width: 300,
    render: (row) =>
      h(
        NSpace,
        { size: 6 },
        {
          default: () => [
            h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                type: 'success',
                onClick: () => lifecycle(row, 'enable')
              },
              { default: () => '启用' }
            ),
            h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                type: 'warning',
                onClick: () => lifecycle(row, 'disable')
              },
              { default: () => '停用' }
            ),
            h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                onClick: () => lifecycle(row, 'reload')
              },
              { default: () => '重载' }
            ),
            h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                type: 'error',
                onClick: () => confirmUninstall(row)
              },
              { default: () => '卸载' }
            )
          ]
        }
      )
  }
]

async function load() {
  loading.value = true
  try {
    rows.value = await api.get('/plugins')
  } catch (e) {
    message.error(e.message)
  } finally {
    loading.value = false
  }
}

async function runTask(promise, label) {
  busy.value = true
  busyText.value = `${label}...`
  try {
    const result = await promise
    if (!result.taskId) {
      message.success(result.message || '完成')
      return
    }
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
    await load()
  }
}

function lifecycle(row, action) {
  const labels = {
    enable: '启用',
    disable: '停用',
    reload: '重载',
    unload: '卸载',
    uninstall: '卸载'
  }
  runTask(api.post(`/plugins/${row.id}/${action}`, {}), `${labels[action]}插件 ${row.id}`)
}

function confirmUninstall(row) {
  dialog.error({
    title: '卸载插件',
    content: `确认卸载插件 ${row.name}（${row.id}）？外部插件会同时删除 jar 文件。`,
    positiveText: '卸载',
    negativeText: '取消',
    onPositiveClick: () => lifecycle(row, 'uninstall')
  })
}

function uploadRequest({ file, onFinish, onError }) {
  if (!file || !file.file) {
    onError()
    return
  }
  if (!file.name.toLowerCase().endsWith('.jar')) {
    message.error('只允许上传 .jar 文件')
    onError()
    return
  }
  busy.value = true
  busyText.value = '上传并安装插件...'
  api
    .upload('/plugins/upload', file.file)
    .then(async (result) => {
      onFinish()
      const task = await waitTask(result.taskId)
      if (task.status === 'SUCCESS') {
        message.success(task.message || '安装完成')
      } else {
        message.error(task.message || '安装失败')
      }
    })
    .catch((e) => {
      onError()
      message.error(e.message)
    })
    .finally(async () => {
      busy.value = false
      busyText.value = ''
      await load()
    })
}

function installPending() {
  runTask(api.post('/plugins/install-pending', {}), '扫描插件目录')
}

onMounted(load)
</script>
