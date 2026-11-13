<template>
  <div>
    <h2 class="page-title">命令列表</h2>
    <p class="page-desc">核心与插件注册的全部命令，可查看功能归属、冷却与权限要求</p>

    <div class="toolbar">
      <n-input
        v-model:value="keyword"
        placeholder="搜索命令或说明"
        clearable
        style="width: 240px"
        @keyup.enter="applyFilter"
      />
      <n-input v-model:value="owner" placeholder="归属（core / 插件 id）" clearable style="width: 200px" @keyup.enter="applyFilter" />
      <n-button type="primary" @click="applyFilter">筛选</n-button>
      <n-button quaternary @click="reset">重置</n-button>
      <n-checkbox v-model:checked="onlyExecutable" @update:checked="applyFilter">仅可执行</n-checkbox>
      <n-tag size="small" :bordered="false">根命令 {{ rootCount }} 条</n-tag>
    </div>

    <n-data-table
      :loading="loading"
      :data="rows"
      :columns="columns"
      :default-expand-all="false"
      :default-expanded-keys="expandedKeys"
      :row-key="(row) => row.key"
      :bordered="false"
      size="small"
    />
  </div>
</template>

<script setup>
import { h, onMounted, ref } from 'vue'
import { NTag, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const raw = ref([])
const rows = ref([])
const loading = ref(false)
const keyword = ref('')
const owner = ref('')
const onlyExecutable = ref(false)
const expandedKeys = ref([])
const rootCount = ref(0)

const columns = [
  {
    title: '命令',
    key: 'name',
    width: 240,
    render: (row) =>
      h('div', null, [
        h('div', { style: 'font-weight:600' }, '/' + row.path),
        row.aliases && row.aliases.length
          ? h('div', { style: 'font-size:11px;color:#9ca3af' }, '别名：' + row.aliases.join('、'))
          : null
      ])
  },
  { title: '说明', key: 'description', ellipsis: { tooltip: true } },
  {
    title: '归属',
    key: 'owner',
    width: 130,
    render: (row) => h('span', { class: 'mono' }, row.owner)
  },
  {
    title: '功能开关',
    key: 'feature',
    width: 110,
    render: (row) => row.feature || h('span', { style: 'color:#9ca3af' }, '-')
  },
  {
    title: '冷却',
    key: 'cooldown',
    width: 80,
    render: (row) => (row.cooldown > 0 ? `${row.cooldown}s` : '-')
  },
  {
    title: '权限',
    key: 'permissionLevel',
    width: 110,
    render: (row) => {
      if (row.predicate) {
        return h(NTag, { size: 'tiny', type: 'warning' }, { default: () => '上下文校验' })
      }
      if (row.permissionLevel < 0) {
        return h('span', { style: 'color:#9ca3af' }, '无限制')
      }
      return `等级 ${row.permissionLevel}`
    }
  },
  {
    title: '可执行',
    key: 'executable',
    width: 80,
    render: (row) => (row.executable ? '是' : '分组')
  }
]

function mapNodes(nodes) {
  return nodes.map((node) => ({
    key: node.path,
    name: node.name,
    path: node.path,
    description: node.description || '',
    owner: node.owner,
    feature: node.feature,
    cooldown: node.cooldown || 0,
    permissionLevel: node.permissionLevel,
    predicate: node.predicate,
    aliases: node.aliases || [],
    executable: node.executable,
    children: node.children && node.children.length ? mapNodes(node.children) : undefined
  }))
}

function filterTree(nodes, query, ownerFilter, executableOnly) {
  const result = []
  for (const node of nodes) {
    const children = node.children
      ? filterTree(node.children, query, ownerFilter, executableOnly)
      : []
    const text = `${node.path} ${node.description}`.toLowerCase()
    const matchQuery = !query || text.includes(query)
    const matchOwner = !ownerFilter || node.owner.toLowerCase().includes(ownerFilter)
    const matchExecutable = !executableOnly || node.executable || children.length > 0
    if ((matchQuery && matchOwner && matchExecutable) || children.length > 0) {
      result.push({ ...node, children: children.length ? children : undefined })
    }
  }
  return result
}

function applyFilter() {
  const query = keyword.value.trim().toLowerCase()
  const ownerFilter = owner.value.trim().toLowerCase()
  rows.value = filterTree(raw.value, query, ownerFilter, onlyExecutable.value)
}

function reset() {
  keyword.value = ''
  owner.value = ''
  onlyExecutable.value = false
  rows.value = raw.value
}

async function load() {
  loading.value = true
  try {
    const data = await api.get('/commands')
    rootCount.value = data.length
    expandedKeys.value = data.map((node) => node.path).slice(0, 30)
    raw.value = mapNodes(data)
    rows.value = raw.value
  } catch (e) {
    message.error(e.message)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>
