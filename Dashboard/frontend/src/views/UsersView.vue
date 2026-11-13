<template>
  <div>
    <h2 class="page-title">用户管理</h2>
    <p class="page-desc">查看用户档案、调整权限与余额、封禁用户以及编辑扩展数据</p>

    <div class="toolbar">
      <n-input
        v-model:value="keyword"
        placeholder="搜索 QQ 号或昵称"
        clearable
        style="width: 240px"
        @keyup.enter="search"
      />
      <n-select
        v-model:value="bannedFilter"
        :options="bannedOptions"
        style="width: 150px"
        @update:value="search"
      />
      <n-button type="primary" @click="search">查询</n-button>
      <n-button quaternary @click="reset">重置</n-button>
    </div>

    <n-data-table
      remote
      :loading="loading"
      :data="rows"
      :columns="columns"
      :pagination="pagination"
      :row-key="(row) => row.userId"
      :bordered="false"
      size="small"
    />

    <n-drawer v-model:show="drawerVisible" :width="560" placement="right">
      <n-drawer-content :title="drawerTitle" closable>
        <template v-if="detail">
          <div class="detail-list" style="margin-bottom: 18px">
            <span class="key">QQ 号</span><span class="mono">{{ detail.userId }}</span>
            <span class="key">昵称</span><span>{{ detail.username || '-' }}</span>
            <span class="key">权限等级</span><span>{{ detail.permissionName }}（{{ detail.permissionLevel }}）</span>
            <span class="key">余额</span><span>{{ detail.balance }}</span>
            <span class="key">EULA</span><span>{{ detail.eula ? '已同意' : '未同意' }}</span>
          </div>

          <n-divider title-placement="left" style="margin: 8px 0 14px">账号状态</n-divider>
          <n-form label-placement="left" label-width="110" size="small">
            <n-form-item label="封禁用户">
              <n-switch :value="detail.banned" @update:value="toggleBan" />
            </n-form-item>
            <n-form-item label="EULA 状态">
              <n-switch :value="detail.eula" @update:value="toggleEula" />
            </n-form-item>
            <n-form-item label="权限等级">
              <n-select
                :value="detail.permissionLevel"
                :options="levelOptions"
                style="width: 100%"
                @update:value="changeLevel"
              />
            </n-form-item>
          </n-form>

          <n-divider title-placement="left" style="margin: 8px 0 14px">余额调整</n-divider>
          <n-form label-placement="left" label-width="90" size="small">
            <n-form-item label="变动金额">
              <n-input-number
                v-model:value="balanceAmount"
                placeholder="正数增加，负数扣减"
                style="width: 100%"
              />
            </n-form-item>
            <n-form-item label="原因">
              <n-input v-model:value="balanceReason" placeholder="将写入经济流水" />
            </n-form-item>
            <n-form-item label=" ">
              <n-button size="small" type="primary" @click="adjustBalance">提交调整</n-button>
            </n-form-item>
          </n-form>

          <n-divider title-placement="left" style="margin: 8px 0 14px">扩展数据</n-divider>
          <n-table :bordered="false" :single-line="false" size="small" style="margin-bottom: 12px">
            <thead>
              <tr>
                <th style="width: 45%">Key</th>
                <th>值</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(value, key) in detail.customData || {}" :key="key">
                <td class="mono">{{ key }}</td>
                <td class="mono" style="word-break: break-all">{{ formatValue(value) }}</td>
              </tr>
              <tr v-if="!detail.customData || Object.keys(detail.customData).length === 0">
                <td colspan="2" style="color: #9ca3af">暂无扩展数据</td>
              </tr>
            </tbody>
          </n-table>
          <n-space vertical>
            <n-input v-model:value="dataKey" size="small" placeholder="key，例如 economic.money" />
            <n-input
              v-model:value="dataValue"
              type="textarea"
              size="small"
              :rows="2"
              placeholder="值：支持 JSON（数字 / 布尔 / 对象 / 数组），否则按字符串保存"
            />
            <n-space>
              <n-button size="small" type="primary" @click="saveData">保存字段</n-button>
              <n-button size="small" type="error" secondary @click="deleteData">删除字段</n-button>
            </n-space>
          </n-space>

          <n-divider title-placement="left" style="margin: 20px 0 14px">最近经济流水</n-divider>
          <n-table :bordered="false" :single-line="false" size="small">
            <thead>
              <tr>
                <th>时间</th>
                <th>类型</th>
                <th>金额</th>
                <th>余额</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in history" :key="item.id">
                <td style="font-size: 12px">{{ item.createdAt }}</td>
                <td>{{ item.type }}</td>
                <td :style="{ color: item.amount >= 0 ? '#16a34a' : '#dc2626' }">{{ item.amount }}</td>
                <td>{{ item.balanceAfter }}</td>
              </tr>
              <tr v-if="history.length === 0">
                <td colspan="4" style="color: #9ca3af">暂无流水</td>
              </tr>
            </tbody>
          </n-table>
        </template>
        <n-spin v-else size="small" />
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<script setup>
import { computed, h, onMounted, reactive, ref } from 'vue'
import { NButton, NTag, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()

const rows = ref([])
const loading = ref(false)
const keyword = ref('')
const bannedFilter = ref('all')
const drawerVisible = ref(false)
const detail = ref(null)
const history = ref([])
const balanceAmount = ref(null)
const balanceReason = ref('')
const dataKey = ref('')
const dataValue = ref('')

const bannedOptions = [
  { label: '全部用户', value: 'all' },
  { label: '仅已封禁', value: 'banned' },
  { label: '仅正常', value: 'normal' }
]

const levelOptions = [
  { label: '访客（0）', value: 0 },
  { label: '普通用户（1）', value: 1 },
  { label: '协管（2）', value: 2 },
  { label: '管理员（3）', value: 3 },
  { label: '所有者（4）', value: 4 }
]

const pagination = reactive({
  page: 1,
  pageSize: 20,
  itemCount: 0,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }) => `共 ${itemCount} 个用户`,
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

const drawerTitle = computed(() => {
  if (!detail.value) {
    return '用户详情'
  }
  return `${detail.value.username || detail.value.userId}（${detail.value.userId}）`
})

const columns = [
  {
    title: 'QQ 号',
    key: 'userId',
    width: 130,
    render: (row) => h('span', { class: 'mono' }, String(row.userId))
  },
  { title: '昵称', key: 'username', ellipsis: { tooltip: true } },
  {
    title: '权限',
    key: 'permissionName',
    width: 100,
    render: (row) => h(NTag, { size: 'small', type: row.permissionLevel >= 3 ? 'warning' : 'default' }, { default: () => row.permissionName })
  },
  { title: '余额', key: 'balance', width: 100 },
  {
    title: '状态',
    key: 'banned',
    width: 90,
    render: (row) =>
      row.banned
        ? h(NTag, { size: 'small', type: 'error' }, { default: () => '已封禁' })
        : h(NTag, { size: 'small', type: 'success' }, { default: () => '正常' })
  },
  {
    title: 'EULA',
    key: 'eula',
    width: 80,
    render: (row) => (row.eula ? '已同意' : '未同意')
  },
  {
    title: '操作',
    key: 'actions',
    width: 90,
    render: (row) =>
      h(
        NButton,
        { size: 'small', secondary: true, type: 'primary', onClick: () => openDrawer(row) },
        { default: () => '管理' }
      )
  }
]

async function load() {
  loading.value = true
  try {
    const params = new URLSearchParams({
      page: pagination.page,
      size: pagination.pageSize
    })
    if (keyword.value.trim()) {
      params.set('keyword', keyword.value.trim())
    }
    if (bannedFilter.value === 'banned') {
      params.set('banned', 'true')
    } else if (bannedFilter.value === 'normal') {
      params.set('banned', 'false')
    }
    const data = await api.get(`/users?${params.toString()}`)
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
  keyword.value = ''
  bannedFilter.value = 'all'
  pagination.page = 1
  load()
}

async function openDrawer(row) {
  drawerVisible.value = true
  detail.value = row
  balanceAmount.value = null
  balanceReason.value = ''
  dataKey.value = ''
  dataValue.value = ''
  await loadDetail(row.userId)
}

async function loadDetail(userId) {
  try {
    detail.value = await api.get(`/users/${userId}`)
    history.value = await api.get(`/users/${userId}/economy?limit=20`)
  } catch (e) {
    message.error(e.message)
  }
}

async function toggleBan(value) {
  try {
    const result = await api.post(`/users/${detail.value.userId}/ban`, { banned: value })
    message.success(result.message)
    await loadDetail(detail.value.userId)
    await load()
  } catch (e) {
    message.error(e.message)
  }
}

async function toggleEula(value) {
  try {
    const result = await api.post(`/users/${detail.value.userId}/eula`, { accepted: value })
    message.success(result.message)
    await loadDetail(detail.value.userId)
  } catch (e) {
    message.error(e.message)
  }
}

async function changeLevel(level) {
  try {
    const result = await api.post(`/users/${detail.value.userId}/permission`, { level })
    message.success(result.message)
    await loadDetail(detail.value.userId)
    await load()
  } catch (e) {
    message.error(e.message)
  }
}

async function adjustBalance() {
  if (!balanceAmount.value) {
    message.warning('请输入变动金额')
    return
  }
  try {
    const result = await api.post(`/users/${detail.value.userId}/balance`, {
      amount: balanceAmount.value,
      reason: balanceReason.value
    })
    message.success(result.message)
    balanceAmount.value = null
    balanceReason.value = ''
    await loadDetail(detail.value.userId)
    await load()
  } catch (e) {
    message.error(e.message)
  }
}

function parseValue(text) {
  const trimmed = (text || '').trim()
  if (!trimmed) {
    return null
  }
  try {
    return JSON.parse(trimmed)
  } catch (e) {
    return text
  }
}

function formatValue(value) {
  if (value === null || value === undefined) {
    return ''
  }
  return typeof value === 'object' ? JSON.stringify(value) : String(value)
}

async function saveData() {
  if (!dataKey.value.trim()) {
    message.warning('请填写 key')
    return
  }
  try {
    const result = await api.post(`/users/${detail.value.userId}/custom-data`, {
      key: dataKey.value.trim(),
      value: parseValue(dataValue.value)
    })
    message.success(result.message)
    await loadDetail(detail.value.userId)
  } catch (e) {
    message.error(e.message)
  }
}

async function deleteData() {
  if (!dataKey.value.trim()) {
    message.warning('请填写要删除的 key')
    return
  }
  try {
    const result = await api.post(`/users/${detail.value.userId}/custom-data`, {
      key: dataKey.value.trim(),
      value: null
    })
    message.success(result.message)
    await loadDetail(detail.value.userId)
  } catch (e) {
    message.error(e.message)
  }
}

onMounted(load)
</script>
