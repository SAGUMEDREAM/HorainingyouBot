<template>
  <div>
    <h2 class="page-title">运行概览</h2>
    <p class="page-desc">Bot 连接、数据规模与系统资源实时状态（每 15 秒自动刷新）</p>

    <div class="card-grid">
      <div class="stat-card">
        <div class="label">在线 Bot</div>
        <div class="value">{{ overview.bots?.length || 0 }}</div>
        <div class="hint">{{ botNames }}</div>
      </div>
      <div class="stat-card">
        <div class="label">群数量</div>
        <div class="value">{{ overview.groups || 0 }}</div>
        <div class="hint">已写入数据库的群</div>
      </div>
      <div class="stat-card">
        <div class="label">用户数量</div>
        <div class="value">{{ overview.users || 0 }}</div>
        <div class="hint">已建立档案的用户</div>
      </div>
      <div class="stat-card">
        <div class="label">根命令</div>
        <div class="value">{{ overview.commands || 0 }}</div>
        <div class="hint">含插件注册命令</div>
      </div>
      <div class="stat-card">
        <div class="label">插件</div>
        <div class="value">{{ overview.pluginsEnabled || 0 }} / {{ overview.pluginsTotal || 0 }}</div>
        <div class="hint">已启用 / 总数</div>
      </div>
      <div class="stat-card">
        <div class="label">数据库写队列</div>
        <div class="value">{{ overview.dbQueue || 0 }}</div>
        <div class="hint">等待写锁的线程数</div>
      </div>
    </div>

    <div style="display: grid; grid-template-columns: 1.35fr 1fr; gap: 16px">
      <div class="section-card">
        <h3 class="section-title">系统资源</h3>
        <n-grid :cols="2" :x-gap="20" :y-gap="16">
          <n-gi>
            <div style="font-size: 13px; color: #6b7280; margin-bottom: 6px">
              CPU 使用率
              <span style="float: right; color: #111827">{{ system.cpuLoad >= 0 ? system.cpuLoad + '%' : '不可用' }}</span>
            </div>
            <n-progress
              type="line"
              :percentage="system.cpuLoad >= 0 ? Math.min(100, system.cpuLoad) : 0"
              :color="progressColor(system.cpuLoad)"
              :show-indicator="false"
            />
          </n-gi>
          <n-gi>
            <div style="font-size: 13px; color: #6b7280; margin-bottom: 6px">
              物理内存
              <span style="float: right; color: #111827">{{ system.memoryUsage || 0 }}%</span>
            </div>
            <n-progress
              type="line"
              :percentage="Math.min(100, system.memoryUsage || 0)"
              :color="progressColor(system.memoryUsage)"
              :show-indicator="false"
            />
          </n-gi>
        </n-grid>
        <div class="detail-list" style="margin-top: 20px">
          <span class="key">运行时长</span><span>{{ system.uptimeText || '-' }}</span>
          <span class="key">Java 版本</span><span>{{ system.java || '-' }}</span>
          <span class="key">操作系统</span><span>{{ system.os || '-' }} / {{ system.arch || '-' }}</span>
          <span class="key">JVM 堆内存</span>
          <span>{{ formatBytes(system.heapUsed) }} / {{ formatBytes(system.heapMax) }}</span>
          <span class="key">线程数</span><span>{{ system.threads || 0 }}</span>
          <span class="key">写库状态</span>
          <span>{{ system.dbWriting ? '正在写入' : '空闲' }}（排队 {{ system.dbWriters || 0 }}）</span>
        </div>
      </div>

      <div class="section-card">
        <h3 class="section-title">Bot 连接</h3>
        <n-table :bordered="false" :single-line="false" size="small">
          <thead>
            <tr>
              <th>QQ</th>
              <th>昵称</th>
              <th>状态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="bot in overview.bots || []" :key="bot.botId">
              <td class="mono">{{ bot.botId }}</td>
              <td>{{ bot.nickname }}</td>
              <td><n-tag size="small" type="success">在线</n-tag></td>
            </tr>
            <tr v-if="!overview.bots || overview.bots.length === 0">
              <td colspan="3" style="color: #9ca3af">当前没有 Bot 连接</td>
            </tr>
          </tbody>
        </n-table>
        <div style="margin-top: 16px; font-size: 12px; color: #9ca3af">
          Bot 通过 OneBot WebSocket 接入，状态以服务端连接池为准。
        </div>
      </div>
    </div>

    <div class="section-card" style="margin-top: 16px">
      <h3 class="section-title">余额排行（前 10）</h3>
      <div ref="chartRef" style="width: 100%; height: 300px"></div>
      <div v-if="board.length === 0" class="empty-hint">暂无排行榜数据</div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useMessage } from 'naive-ui'
import * as echarts from 'echarts'
import { api } from '../api'

const message = useMessage()
const overview = reactive({})
const system = reactive({})
const board = ref([])
const chartRef = ref(null)
let chart = null
let timer = null
let boardTimer = null

const botNames = computed(() => {
  const bots = overview.bots || []
  if (bots.length === 0) {
    return '未连接'
  }
  return bots.map((bot) => bot.nickname).join('、')
})

function progressColor(value) {
  if (value >= 85) {
    return '#ef4444'
  }
  if (value >= 65) {
    return '#f59e0b'
  }
  return '#4f7cff'
}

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

async function load() {
  try {
    const data = await api.get('/overview')
    Object.assign(overview, data)
    Object.assign(system, data.system || {})
  } catch (e) {
    message.error(e.message)
  }
}

async function loadBoard() {
  try {
    board.value = await api.get('/economy/leaderboard?metric=balance&limit=10')
    renderChart()
  } catch (e) {
    // 排行榜失败不打扰用户
  }
}

function renderChart() {
  if (!chartRef.value) {
    return
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  const names = board.value.map((item) => item.username || String(item.userId))
  const values = board.value.map((item) => Math.round(item.balance || 0))
  chart.setOption({
    grid: { left: 40, right: 20, top: 20, bottom: 50 },
    tooltip: { trigger: 'axis' },
    xAxis: {
      type: 'category',
      data: names,
      axisLabel: { rotate: names.length > 6 ? 30 : 0, color: '#6b7280' },
      axisLine: { lineStyle: { color: '#e5e7eb' } }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#6b7280' },
      splitLine: { lineStyle: { color: '#f1f5f9' } }
    },
    series: [
      {
        type: 'bar',
        data: values,
        barMaxWidth: 34,
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#6b92ff' },
            { offset: 1, color: '#4f7cff' }
          ])
        }
      }
    ]
  })
}

function resize() {
  if (chart) {
    chart.resize()
  }
}

onMounted(async () => {
  await load()
  await loadBoard()
  timer = setInterval(load, 15000)
  boardTimer = setInterval(loadBoard, 60000)
  window.addEventListener('resize', resize)
})

onBeforeUnmount(() => {
  if (timer) {
    clearInterval(timer)
  }
  if (boardTimer) {
    clearInterval(boardTimer)
  }
  window.removeEventListener('resize', resize)
  if (chart) {
    chart.dispose()
    chart = null
  }
})
</script>
