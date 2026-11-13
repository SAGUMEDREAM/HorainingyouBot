<template>
  <div>
    <h2 class="page-title">实时日志</h2>
    <p class="page-desc">通过 SSE 推送服务端日志，最多保留最近 1000 条</p>

    <div class="toolbar">
      <n-select v-model:value="level" :options="levelOptions" style="width: 140px" />
      <n-checkbox v-model:checked="autoScroll">自动滚动</n-checkbox>
      <n-button :type="paused ? 'primary' : 'default'" secondary @click="paused = !paused">
        {{ paused ? '继续接收' : '暂停接收' }}
      </n-button>
      <n-button quaternary @click="entries = []">清空</n-button>
      <n-tag :type="connected ? 'success' : 'warning'" size="small" :bordered="false">
        {{ connected ? '已连接' : '连接中 / 已断开' }}
      </n-tag>
      <n-tag size="small" :bordered="false">{{ filtered.length }} 条</n-tag>
    </div>

    <div ref="box" class="log-view">
      <div v-for="(entry, index) in filtered" :key="index" class="log-line">
        <span class="log-time">{{ entry.time }}</span>
        <span class="log-level" :class="entry.level">{{ entry.level }}</span>
        <span style="color: #6b7280">{{ entry.logger }}</span>
        <span> · {{ entry.message }}</span>
      </div>
      <div v-if="filtered.length === 0" style="color: #6b7280">暂无日志</div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const entries = ref([])
const level = ref('ALL')
const autoScroll = ref(true)
const paused = ref(false)
const connected = ref(false)
const box = ref(null)
let source = null

const levelOptions = [
  { label: '全部级别', value: 'ALL' },
  { label: 'ERROR', value: 'ERROR' },
  { label: 'WARN', value: 'WARN' },
  { label: 'INFO', value: 'INFO' },
  { label: 'DEBUG', value: 'DEBUG' }
]

const filtered = computed(() => {
  if (level.value === 'ALL') {
    return entries.value
  }
  return entries.value.filter((entry) => entry.level === level.value)
})

function append(entry) {
  if (paused.value) {
    return
  }
  entries.value.push(entry)
  if (entries.value.length > 1000) {
    entries.value.splice(0, entries.value.length - 1000)
  }
}

function scrollToBottom() {
  if (autoScroll.value && box.value) {
    box.value.scrollTop = box.value.scrollHeight
  }
}

watch(
  () => filtered.value.length,
  () => {
    requestAnimationFrame(scrollToBottom)
  }
)

async function loadRecent() {
  try {
    const recent = await api.get('/logs/recent?limit=200')
    entries.value = recent
    requestAnimationFrame(scrollToBottom)
  } catch (e) {
    message.error(e.message)
  }
}

function connect() {
  if (source) {
    source.close()
  }
  source = new EventSource('/api/dashboard/logs/stream')
  source.onopen = () => {
    connected.value = true
  }
  source.onerror = () => {
    connected.value = false
  }
  source.addEventListener('log', (event) => {
    try {
      append(JSON.parse(event.data))
    } catch (e) {
      // 忽略无法解析的日志行
    }
  })
}

onMounted(async () => {
  await loadRecent()
  connect()
})

onBeforeUnmount(() => {
  if (source) {
    source.close()
    source = null
  }
})
</script>
