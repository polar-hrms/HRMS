import source from '../../public/sw.js?raw'
import { describe, expect, it } from 'vitest'

type FetchLike = (input: unknown, init?: unknown) => Promise<unknown>

interface FetchEventLike {
  request: { url: string; method: string; mode: string }
  respondWith: (promise: Promise<unknown>) => void
}

function createWorker() {
  const listeners = new Map<string, (event: unknown) => void>()
  const entries = new Map<string, unknown>()
  const cache = {
    addAll: async (assets: string[]) => {
      entries.set('addAll', assets)
    },
    put: async (request: { url?: string } | string) => {
      const key = typeof request === 'string' ? request : request.url
      entries.set(`put:${key}`, true)
    },
  }
  const caches = {
    open: async () => cache,
    keys: async () => ['polar-shell-v1', 'polar-shell-v0'],
    delete: async () => true,
    match: async (key: string) => {
      if (encapsulate.matchResponse !== undefined) {
        return encapsulate.matchResponse
      }
      return entries.has(key) ? { key } : undefined
    },
  }
  const encapsulate: {
    matchResponse: unknown
    fetchImpl: FetchLike
    skipWaitingCalled: boolean
    claimCalled: boolean
  } = {
    matchResponse: undefined,
    fetchImpl: async () => ({ ok: true, type: 'basic', clone() { return this } }),
    skipWaitingCalled: false,
    claimCalled: false,
  }
  const self = {
    location: { origin: 'https://hrms.example' },
    addEventListener: (type: string, handler: (event: unknown) => void) => listeners.set(type, handler),
    skipWaiting: async () => {
      encapsulate.skipWaitingCalled = true
    },
    clients: {
      claim: async () => {
        encapsulate.claimCalled = true
      },
    },
  }
  const run = new Function('self', 'caches', 'URL', 'fetch', source) as (
    selfArg: typeof self,
    cachesArg: typeof caches,
    urlArg: typeof URL,
    fetchArg: FetchLike
  ) => void
  run(self, caches, URL, (input, init) => encapsulate.fetchImpl(input, init))
  return { listeners, entries, encapsulate }
}

async function fireFetch(
  worker: ReturnType<typeof createWorker>,
  request: { url: string; method?: string; mode?: string },
  fetchImpl?: () => Promise<unknown>
) {
  if (fetchImpl) {
    worker.encapsulate.fetchImpl = fetchImpl
  }
  let responded: Promise<unknown> | undefined
  const event: FetchEventLike = {
    request: { method: 'GET', mode: 'cors', ...request },
    respondWith: (promise: Promise<unknown>) => {
      responded = promise
    },
  }
  worker.listeners.get('fetch')?.(event)
  return { responded, result: responded ? await responded : undefined }
}

describe('service worker cache policy', () => {
  it('precaches only static shell assets and never API routes', async () => {
    const worker = createWorker()
    let installPromise: Promise<unknown> = Promise.resolve()
    worker.listeners.get('install')?.({
      waitUntil: (promise: Promise<unknown>) => {
        installPromise = promise
      },
    })
    await installPromise
    const assets = worker.entries.get('addAll') as string[]
    expect(assets).toContain('/index.html')
    expect(assets.some((asset) => asset.includes('/api/'))).toBe(false)
    expect(worker.encapsulate.skipWaitingCalled).toBe(true)
  })

  it('never intercepts or caches API requests, including non-GET', async () => {
    const worker = createWorker()
    const getResult = await fireFetch(worker, { url: 'https://hrms.example/api/v1/employees' })
    expect(getResult.responded).toBeUndefined()
    const postResult = await fireFetch(worker, {
      url: 'https://hrms.example/api/v1/employees',
      method: 'POST',
    })
    expect(postResult.responded).toBeUndefined()
    expect([...worker.entries.keys()].some((key) => key.includes('/api/'))).toBe(false)
  })

  it('falls back to the cached app shell for offline navigation', async () => {
    const worker = createWorker()
    worker.encapsulate.matchResponse = { shell: true }
    const { result } = await fireFetch(
      worker,
      { url: 'https://hrms.example/dashboard', mode: 'navigate' },
      () => Promise.reject(new Error('offline'))
    )
    expect(result).toEqual({ shell: true })
  })

  it('caches static assets at runtime but not navigations', async () => {
    const worker = createWorker()
    const asset = await fireFetch(worker, {
      url: 'https://hrms.example/assets/app-123.js',
      mode: 'no-cors',
    })
    expect(asset.responded).toBeDefined()
    expect(worker.entries.has('put:https://hrms.example/assets/app-123.js')).toBe(true)
    const navigation = await fireFetch(worker, {
      url: 'https://hrms.example/dashboard',
      mode: 'navigate',
    })
    expect(navigation.responded).toBeDefined()
    expect(worker.entries.has('put:https://hrms.example/dashboard')).toBe(false)
  })
})
