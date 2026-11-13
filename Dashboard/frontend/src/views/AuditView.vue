<template>
  <div>
    <h2 class="page-title">审计日志</h2>
    <p class="page-desc">管理命令与面板操作都会写入审计记录，便于追溯谁在何时做了什么</p>

    <div class="toolbar">
      <n-input v-model:value="type" placeholder="类型（留空为全部）" clearable style="width: 200px" @keyup.enter="search" />
      <n-button type="primary" @click="search">查询</n-button>
      <n-button quaternary @click="reset">重置</n-button>
      <n-button quaternary @click="load">刷新</n-button>
    </div>

    <n-data-table
      remote
      :loading="loading"
      :data="rows"
      :columns="columns"
      :pagination="pagination"
      :row-key="(row) => row.id"
      :bordered="false"
      size="small"
    />
  </div>
</template>

<script setup>
import { h, onMounted, reactive, ref } from 'vue'
import { NTag, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const rows = ref([])
const loading = ref(false)
const type = ref('audit')

const pagination = reactive({
  page: 1,
  pageSize: 20,
  itemCount: 0,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }) => `共 ${itemCount} 条`,
  onChange: (page) => {
    pagination.page = page
    load()
  },
  onUpdatePageSize: (size) => {
    pagination.pageSize = size
    pagination.page = 1
    load()
  }
})

const columns = [
  {
    title: '时间',
    key: 'time',
    width: 170,
    render: (row) => h('span', { class: 'mono', style: 'font-size:12px' }, row.time || '-')
  },
  {
    title: '类型',
    key: 'type',
    width: 100,
    render: (row) => h(NTag, { size: 'small', bordered: false }, { default: () => row.type })
  },
  { title: '动作', key: 'action', width: 170 },
  {
    title: '操作者',
    key: 'operator',
    width: 120,
    render: (row) => (row.operator === null || row.operator === undefined ? '-' : String(row.operator))
  },
  {
    title: '群',
    key: 'group',
    width: 130,
    render: (row) => (row.group === null || row.group === undefined ? '-' : String(row.group))
  },
  { title: '详情', key: 'detail', ellipsis: { tooltip: true } }
]

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams({
      page: pagination.page,
      size: pagination.pageSize
    })
    if (type.value.trim()) {
      params.set('type', type.value.trim())
    }
    const data = await api.get(`/audit?${params.toString()}`)
    rows.value = data.items
    pagination.itemCount = data.total
  } catch (e) {
    message.error(e.message)
  } finally {
    loading.value = false
  }
}

function search() {
  pagination.page = 1
  load()
}

function reset() {
  type.value = ''
  pagination.page = 1
  load()
}

onMounted(load)
</script>
