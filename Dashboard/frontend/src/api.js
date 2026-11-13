let csrfToken = ''

export function setCsrfToken(token) {
  csrfToken = token || ''
}

export function getCsrfToken() {
  return csrfToken
}

const BASE = '/api/dashboard'

function redirectToLogin() {
  if (!window.location.pathname.endsWith('/login')) {
    window.location.replace('/dashboard/login')
  }
}

async function request(path, options = {}) {
  const method = (options.method || 'GET').toUpperCase()
  const headers = { ...(options.headers || {}) }
  if (options.body && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
  }
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method) && csrfToken) {
    headers['X-CSRF-Token'] = csrfToken
  }
  const response = await fetch(BASE + path, {
    credentials: 'same-origin',
    ...options,
    method,
    headers
  })
  const text = await response.text()
  let data = {}
  if (text) {
    try {
      data = JSON.parse(text)
    } catch (e) {
      data = { raw: text }
    }
  }
  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/auth/login')) {
      redirectToLogin()
    }
    const error = new Error(data.error || `请求失败（HTTP ${response.status}）`)
    error.status = response.status
    throw error
  }
  return data
}

export const api = {
  get(path) {
    return request(path)
  },
  post(path, body) {
    return request(path, {
      method: 'POST',
      body: body === undefined ? undefined : JSON.stringify(body)
    })
  },
  del(path) {
    return request(path, { method: 'DELETE' })
  },
  upload(path, file) {
    const form = new FormData()
    form.append('file', file)
    return request(path, { method: 'POST', body: form })
  },
  session() {
    return request('/auth/session')
  },
  login(password) {
    return request('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ password })
    })
  },
  logout() {
    return request('/auth/logout', { method: 'POST' })
  }
}

/** 轮询后台任务，直到成功或失败。 */
export async function waitTask(taskId, onProgress, timeoutMs = 180000) {
  const start = Date.now()
  for (;;) {
    const task = await api.get(`/tasks/${taskId}`)
    if (onProgress) {
      onProgress(task)
    }
    if (task.status === 'SUCCESS' || task.status === 'FAILED') {
      return task
    }
    if (Date.now() - start > timeoutMs) {
      throw new Error('任务执行超时')
    }
    await new Promise((resolve) => setTimeout(resolve, 1000))
  }
}
