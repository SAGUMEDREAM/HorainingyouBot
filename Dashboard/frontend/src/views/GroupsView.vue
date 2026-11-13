<template>
  <div>
    <h2 class="page-title">群管理</h2>
    <p class="page-desc">查看群状态、切换群功能、禁言 / 踢人 / 退群，以及封禁整群</p>

    <div class="toolbar">
      <n-input
        v-model:value="keyword"
        placeholder="搜索群号或群名"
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
      :row-key="(row) => row.groupId"
      :bordered="false"
      size="small"
    />

    <n-drawer v-model:show="drawerVisible" :width="520" placement="right">
      <n-drawer-content :title="drawerTitle" closable>
        <template v-if="detail">
          <div class="detail-list" style="margin-bottom: 18px">
            <span class="key">群号</span><span class="mono">{{ detail.groupId }}</span>
            <span class="key">群名</span><span>{{ detail.groupName || '-' }}</span>
            <span class="key">成员</span>
            <span>{{ detail.memberCount || 0 }} / {{ detail.maxMemberCount || 0 }}</span>
            <span class="key">Bot 在群</span>
            <span>{{ detail.botInGroup ? '是' : '否' }}</span>
            <span class="key">数据库记录</span>
            <span>{{ detail.known ? '已建立' : '未建立（操作时自动创建）' }}</span>
          </div>

          <n-divider title-placement="left" style="margin: 8px 0 14px">群状态</n-divider>
          <n-form label-placement="left" label-width="110" size="small">
            <n-form-item label="封禁整群">
              <n-switch :value="detail.banned" @update:value="toggleBan" />
            </n-form-item>
            <n-form-item label="全员禁言">
              <n-switch :value="wholeMute" @update:value="toggleWholeMute" />
            </n-form-item>
          </n-form>

          <n-divider title-placement="left" style="margin: 8px 0 14px">功能开关</n-divider>
          <div
            v-for="feature in detail.features || []"
            :key="feature.key"
            style="display: flex; align-items: center; justify-content: space-between; padding: 6px 0"
          >
            <span style="font-size: 13px">{{ feature.name }} <span class="mono" style="color: #9ca3af">{{ feature.key }}</span></span>
            <n-switch
              size="small"
              :value="feature.enabled"
              @update:value="(value) => toggleFeature(feature, value)"
            />
          </div>

          <n-divider title-placement="left" style="margin: 8px 0 14px">成员操作</n-divider>
          <n-form label-placement="left" label-width="90" size="small">
            <n-form-item label="QQ 号">
              <n-input v-model:value="memberId" placeholder="目标成员 QQ" />
            </n-form-item>
            <n-form-item label="禁言秒数">
              <n-input-number v-model:value="muteSeconds" :min="0" :max="2592000" style="width: 100%" />
            </n-form-item>
            <n-form-item label=" ">
              <n-space>
                <n-button size="small" type="warning" secondary @click="muteMember(false)">禁言</n-button>
                <n-button size="small" secondary @click="muteMember(true)">解除禁言</n-button>
                <n-button size="small" type="error" secondary @click="kickMember">踢出成员</n-button>
              </n-space>
            </n-form-item>
          </n-form>

          <n-divider title-placement="left" style="margin: 8px 0 14px">群权限</n-divider>
          <n-space vertical>
            <n-space v-if="(detail.permissions || []).length">
              <n-tag
                v-for="permission in detail.permissions"
                :key="permission"
                closable
                size="small"
                @close="removePermission(permission)"
              >
                {{ permission }}
              </n-tag>
            </n-space>
            <div v-else class="empty-hint">暂无群级权限标记</div>
            <n-input-group>
              <n-input v-model:value="newPermission" size="small" placeholder="权限名，例如 custom.command" />
              <n-button size="small" type="primary" @click="addPermission">添加</n-button>
            </n-input-group>
          </n-space>

          <n-divider title-placement="left" style="margin: 20px 0 14px">危险操作</n-divider>
          <n-button type="error" secondary block @click="exitGroup">命令 Bot 退出该群</n-button>
        </template>
        <n-spin v-else size="small" />
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<script setup>
import { computed, h, onMounted, reactive, ref } from 'vue'
import { NButton, NTag, useDialog, useMessage } from 'naive-ui'
import { api } from '../api'

const message = useMessage()
const dialog = useDialog()

const rows = ref([])
const loading = ref(false)
const keyword = ref('')
const bannedFilter = ref('all')
const drawerVisible = ref(false)
const detail = ref(null)
const memberId = ref('')
const muteSeconds = ref(1800)
const newPermission = ref('')
const wholeMute = ref(false)

const bannedOptions = [
  { label: '全部群', value: 'all' },
  { label: '仅已封禁', value: 'banned' },
  { label: '仅正常', value: 'normal' }
]

const pagination = reactive({
  page: 1,
  pageSize: 20,
  itemCount: 0,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }) => `共 ${itemCount} 个群`,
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
    return '群详情'
  }
  return detail.value.groupName
    ? `${detail.value.groupName}（${detail.value.groupId}）`
    : String(detail.value.groupId)
})

const columns = [
  {
    title: '群号',
    key: 'groupId',
    width: 130,
    render: (row) => h('span', { class: 'mono' }, String(row.groupId))
  },
  {
    title: '群名',
    key: 'groupName',
    ellipsis: { tooltip: true },
    render: (row) => row.groupName || (row.online ? '-' : '（未在群列表）')
  },
  { title: '成员数', key: 'memberCount', width: 90 },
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
    title: '关闭的功能',
    key: 'disabledFeatures',
    render: (row) => {
      const list = row.disabledFeatures || []
      if (list.length === 0) {
        return h('span', { style: 'color:#9ca3af' }, '无')
      }
      return h(
        'div',
        { style: 'display:flex;gap:4px;flex-wrap:wrap' },
        list.map((key) => h(NTag, { size: 'tiny', type: 'warning' }, { default: () => key }))
      )
    }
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
    const data = await api.get(`/groups?${params.toString()}`)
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
  memberId.value = ''
  newPermission.value = ''
  await loadDetail(row.groupId)
}

async function loadDetail(groupId) {
  try {
    detail.value = await api.get(`/groups/${groupId}`)
    wholeMute.value = false
  } catch (e) {
    message.error(e.message)
  }
}

async function toggleBan(value) {
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/ban`, { banned: value })
    message.success(result.message)
    await loadDetail(detail.value.groupId)
    await load()
  } catch (e) {
    message.error(e.message)
  }
}

async function toggleWholeMute(value) {
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/mute-all`, { enabled: value })
    wholeMute.value = value
    message.success(result.message)
  } catch (e) {
    message.error(e.message)
  }
}

async function toggleFeature(feature, value) {
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/features`, {
      feature: feature.key,
      enabled: value
    })
    feature.enabled = value
    message.success(result.message)
  } catch (e) {
    message.error(e.message)
  }
}

async function addPermission() {
  if (!newPermission.value.trim()) {
    return
  }
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/permissions`, {
      permission: newPermission.value.trim(),
      enabled: true
    })
    message.success(result.message)
    newPermission.value = ''
    await loadDetail(detail.value.groupId)
  } catch (e) {
    message.error(e.message)
  }
}

async function removePermission(permission) {
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/permissions`, {
      permission,
      enabled: false
    })
    message.success(result.message)
    await loadDetail(detail.value.groupId)
  } catch (e) {
    message.error(e.message)
  }
}

async function muteMember(unmute) {
  const userId = Number(memberId.value)
  if (!userId) {
    message.warning('请填写成员 QQ 号')
    return
  }
  try {
    const result = await api.post(`/groups/${detail.value.groupId}/mute`, {
      userId,
      seconds: unmute ? 0 : Number(muteSeconds.value || 0)
    })
    message.success(result.message)
  } catch (e) {
    message.error(e.message)
  }
}

function kickMember() {
  const userId = Number(memberId.value)
  if (!userId) {
    message.warning('请填写成员 QQ 号')
    return
  }
  dialog.warning({
    title: '踢出成员',
    content: `确认将 ${userId} 踢出群 ${detail.value.groupId}？`,
    positiveText: '踢出',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.post(`/groups/${detail.value.groupId}/kick`, {
          userId,
          rejectAddRequest: true
        })
        message.success(result.message)
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

function exitGroup() {
  dialog.error({
    title: '退出群聊',
    content: `确认让 Bot 退出群 ${detail.value.groupId}？该操作会立即生效。`,
    positiveText: '确认退群',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const result = await api.post(`/groups/${detail.value.groupId}/exit`, {})
        message.success(result.message)
      } catch (e) {
        message.error(e.message)
      }
    }
  })
}

onMounted(load)
</script>
