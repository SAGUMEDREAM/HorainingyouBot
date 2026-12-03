<template>
  <div>
    <h2 class="page-title">文本规则</h2>
    <p class="page-desc">
      原先存放在 data/*.txt 的关键词与群号已迁移到数据库，修改后无需重启，机器人会在下一次读取时生效。
    </p>

    <div class="toolbar">
      <n-input
        v-model:value="newValue"
        :placeholder="`添加到「${activeLabel}」`"
        clearable
        style="width: 320px"
        @keyup.enter="addValue"
      />
      <n-button type="primary" :loading="saving" @click="addValue">添加</n-button>
      <n-button quaternary @click="load">刷新</n-button>
      <n-button type="error" secondary @click="clearActive">清空当前分类</n-button>
    </div>

    <n-tabs v-model:value="active" type="line" animated>
      <n-tab-pane v-for="category in categories" :key="category.key" :name="category.key"
                  :tab="`${category.label}（${category.entries.length}）`">
        <p style="color: #6b7280; margin: 4px 0 14px">{{ category.description }}</p>
        <n-data-table
          :loading="loading"
          :data="category.entries"
          :columns="columns"
          :row-key="(row) => row.id"
          :bordered="false"
          size="small"
        />
      </n-tab-pane>
    </n-tabs>
  </div>
</template>

<script setup>
import { computed, h, onMounted, ref } from 'vue'
import { NButton, useDialog, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const dialog = useDialog()

const categories = ref([])
const active = ref('')
const loading = ref(false)
const saving = ref(false)
const newValue = ref('')

const activeCategory = computed(() => categories.value.find((item) => item.key === active.value))
const activeLabel = computed(() => activeCategory.value?.label || '当前分类')

const columns = [
  { title: 'ID', key: 'id', width: 80 },
  { title: '内容', key: 'value', render: (row) => h('span', { class: 'mono' }, row.value) },
  { title: '创建时间', key: 'createdAt', width: 180 },
  {
    title: '操作',
    key: 'actions',
    width: 90,
    render: (row) => h(NButton, {
      size: 'tiny',
      type: 'error',
      secondary: true,
      onClick: () => remove(row)
    }, { default: () => '删除' })
  }
]

async function load() {
  loading.value = true
  try {
    categories.value = await api.get('/text-lists')
    if (!active.value && categories.value.length) {
      active.value = categories.value[0].key
    }
  } catch (e) {
    message.error(e.message)
  } finally {
    loading.value = false
  }
}

async function addValue() {
  if (!active.value) {
    return
  }
  const value = newValue.value.trim()
  if (!value) {
    message.warning('请输入内容')
    return
  }
  saving.value = true
  try {
    const result = await api.post('/text-lists', { category: active.value, value })
    message.success(result.message || '已添加')
    newValue.value = ''
    await load()
  } catch (e) {
    message.error(e.message)
  } finally {
    saving.value = false
  }
}

function remove(row) {
  dialog.warning({
    title: '删除条目',
    content: `确认删除「${row.value}」吗？`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.del(`/text-lists/${row.id}`)
        message.success(result.message || '已删除')
        await load()
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

function clearActive() {
  if (!active.value) {
    return
  }
  dialog.error({
    title: '清空分类',
    content: `确认清空「${activeLabel.value}」的全部条目吗？该操作不可撤销。`,
    positiveText: '清空',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.post('/text-lists/clear', { category: active.value })
        message.success(result.message || '已清空')
        await load()
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

onMounted(load)
</script>
