<template>
  <div>
    <h2 class="page-title">本地缓存</h2>
    <p class="page-desc">
      进程内缓存（Caffeine）运行状态。缓存用于数据库查询结果与远端接口快照，清空后会自动重建。
    </p>

    <n-grid :cols="6" :x-gap="12" :y-gap="12" style="margin-bottom: 18px">
      <n-gi>
        <n-card size="small"><n-statistic label="条目数" :value="stats.size" /></n-card>
      </n-gi>
      <n-gi>
        <n-card size="small"><n-statistic label="容量上限" :value="stats.maximumSize" /></n-card>
      </n-gi>
      <n-gi>
        <n-card size="small"><n-statistic label="命中" :value="stats.hits" /></n-card>
      </n-gi>
      <n-gi>
        <n-card size="small"><n-statistic label="未命中" :value="stats.misses" /></n-card>
      </n-gi>
      <n-gi>
        <n-card size="small">
          <n-statistic label="命中率" :value="hitRateText" />
        </n-card>
      </n-gi>
      <n-gi>
        <n-card size="small"><n-statistic label="淘汰数" :value="stats.evictions" /></n-card>
      </n-gi>
    </n-grid>

    <div class="toolbar">
      <n-input v-model:value="prefix" placeholder="按 key 前缀过滤，例如 text-list:" clearable
               style="width: 280px" @keyup.enter="load" />
      <n-button type="primary" @click="load">查询</n-button>
      <n-button quaternary @click="prefix = ''; load()">重置</n-button>
      <n-switch v-model:value="autoRefresh">
        <template #checked>自动刷新</template>
        <template #unchecked>手动刷新</template>
      </n-switch>
      <n-button type="error" secondary @click="clearAll">清空全部缓存</n-button>
    </div>

    <n-data-table
      :loading="loading"
      :data="entries"
      :columns="columns"
      :row-key="(row) => row.key"
      :bordered="false"
      size="small"
      :max-height="520"
      virtual-scroll
    />
  </div>
</template>

<script setup>
import { computed, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NButton, useDialog, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const dialog = useDialog()

const stats = ref({ size: 0, maximumSize: 0, hits: 0, misses: 0, evictions: 0, hitRate: 0 })
const entries = ref([])
const loading = ref(false)
const prefix = ref('')
const autoRefresh = ref(true)
let timer = null

const hitRateText = computed(() => `${(stats.value.hitRate * 100).toFixed(1)}%`)

const columns = [
  { title: 'Key', key: 'key', width: 280, render: (row) => h('span', { class: 'mono' }, row.key) },
  { title: '类型', key: 'type', width: 110 },
  { title: '大小', key: 'bytes', width: 100, render: (row) => formatBytes(row.bytes) },
  { title: 'TTL', key: 'ttlSeconds', width: 90, render: (row) => formatTtl(row.ttlSeconds) },
  { title: '预览', key: 'preview', ellipsis: { tooltip: true } },
  {
    title: '操作',
    key: 'actions',
    width: 90,
    render: (row) => h(NButton, {
      size: 'tiny',
      type: 'error',
      secondary: true,
      onClick: () => remove(row.key)
    }, { default: () => '删除' })
  }
]

function formatBytes(bytes) {
  if (bytes < 1024) {
    return `${bytes} B`
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KB`
  }
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

function formatTtl(seconds) {
  if (seconds === -1) {
    return '永久'
  }
  if (seconds < 60) {
    return `${seconds} 秒`
  }
  if (seconds < 3600) {
    return `${Math.floor(seconds / 60)} 分`
  }
  return `${(seconds / 3600).toFixed(1)} 小时`
}

async function load() {
  loading.value = true
  try {
    const query = new URLSearchParams({ limit: '200' })
    if (prefix.value.trim()) {
      query.set('prefix', prefix.value.trim())
    }
    const data = await api.get(`/cache?${query.toString()}`)
    stats.value = data.stats
    entries.value = data.entries
  } catch (e) {
    message.error(e.message)
  } finally {
    loading.value = false
  }
}

function remove(key) {
  dialog.warning({
    title: '删除缓存',
    content: `确认删除缓存「${key}」吗？下次访问会重新加载。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.del(`/cache?key=${encodeURIComponent(key)}`)
        message.success(result.message || '已删除')
        await load()
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

function clearAll() {
  dialog.error({
    title: '清空本地缓存',
    content: '确认清空全部缓存吗？所有条目会在下次访问时重新加载。',
    positiveText: '清空',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.post('/cache/clear')
        message.success(result.message || '已清空')
        await load()
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

function startTimer() {
  stopTimer()
  if (autoRefresh.value) {
    timer = setInterval(load, 5000)
  }
}

function stopTimer() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

watch(autoRefresh, startTimer)

onMounted(async () => {
  await load()
  startTimer()
})

onBeforeUnmount(stopTimer)
</script>
