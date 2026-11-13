<template>
  <div>
    <h2 class="page-title">经济流水</h2>
    <p class="page-desc">余额变动记录与排行榜快照，可按用户与类型筛选</p>

    <div class="section-card">
      <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px">
        <h3 class="section-title" style="margin: 0">排行榜</h3>
        <n-select v-model:value="metric" :options="metricOptions" style="width: 160px" @update:value="loadBoard" />
      </div>
      <n-data-table
        :data="board"
        :columns="boardColumns"
        :row-key="(row) => row.userId"
        :bordered="false"
        size="small"
      />
    </div>

    <div class="section-card">
      <h3 class="section-title">流水记录</h3>
      <div class="toolbar">
        <n-input v-model:value="userId" placeholder="按用户 QQ 筛选" clearable style="width: 190px" @keyup.enter="search" />
        <n-select v-model:value="type" :options="typeOptions" style="width: 190px" @update:value="search" />
        <n-button type="primary" @click="search">查询</n-button>
        <n-button quaternary @click="reset">重置</n-button>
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
  </div>
</template>

<script setup>
import { h, onMounted, reactive, ref } from 'vue'
import { NTag, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()

const board = ref([])
const metric = ref('balance')
const rows = ref([])
const loading = ref(false)
const userId = ref('')
const type = ref('')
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

const metricOptions = [
  { label: '余额', value: 'balance' },
  { label: '连续签到', value: 'sign' },
  { label: '信仰等级', value: 'faith' },
  { label: '老婆数量', value: 'wife' }
]

const typeOptions = [
  { label: '全部类型', value: '' },
  { label: '签到', value: 'SIGN' },
  { label: '参拜', value: 'WORSHIP' },
  { label: '转出', value: 'TRANSFER_OUT' },
  { label: '转入', value: 'TRANSFER_IN' },
  { label: '商店', value: 'SHOP' },
  { label: '任务', value: 'TASK' },
  { label: '重复老婆', value: 'WIFE_DUPLICATE' },
  { label: '今日人品', value: 'JRRP' },
  { label: '信仰升级', value: 'FAITH_LEVEL' },
  { label: '信仰连击', value: 'FAITH_STREAK' },
  { label: '管理调整', value: 'ADMIN' }
]

const boardColumns = [
  {
    title: '排名',
    key: 'rank',
    width: 70,
    render: (row, index) => index + 1
  },
  {
    title: '用户',
    key: 'username',
    render: (row) => h('span', null, `${row.username || row.userId}（${row.userId}）`)
  },
  {
    title: '余额',
    key: 'balance',
    width: 120,
    render: (row) => (row.balance ?? 0).toFixed(2)
  },
  { title: '连续签到', key: 'signStreak', width: 100 },
  { title: '信仰等级', key: 'faithLevel', width: 100 },
  { title: '信仰值', key: 'faithValue', width: 100 },
  { title: '老婆数', key: 'wifeCount', width: 90 }
]

const columns = [
  {
    title: '时间',
    key: 'createdAt',
    width: 170,
    render: (row) => h('span', { class: 'mono', style: 'font-size:12px' }, row.createdAt || '-')
  },
  {
    title: '用户',
    key: 'userId',
    width: 120,
    render: (row) => h('span', { class: 'mono' }, String(row.userId))
  },
  {
    title: '类型',
    key: 'type',
    width: 130,
    render: (row) => h(NTag, { size: 'small', bordered: false }, { default: () => row.type })
  },
  {
    title: '金额',
    key: 'amount',
    width: 110,
    render: (row) =>
      h(
        'span',
        { style: { color: row.amount >= 0 ? '#16a34a' : '#dc2626', fontWeight: 600 } },
        String(row.amount)
      )
  },
  { title: '变动后余额', key: 'balanceAfter', width: 120 },
  { title: '详情', key: 'detail', ellipsis: { tooltip: true } },
  { title: '对手方', key: 'counterparty', width: 110 }
]

async function loadBoard() {
  try {
    board.value = await api.get(`/economy/leaderboard?metric=${metric.value}&limit=10`)
  } catch (e) {
    message.error(e.message)
  }
}

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams({
      page: pagination.page,
      size: pagination.pageSize
    })
    if (userId.value.trim()) {
      params.set('userId', userId.value.trim())
    }
    if (type.value) {
      params.set('type', type.value)
    }
    const data = await api.get(`/economy/transactions?${params.toString()}`)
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
  userId.value = ''
  type.value = ''
  pagination.page = 1
  load()
}

onMounted(() => {
  loadBoard()
  load()
})
</script>
