// @ts-check
/**
 * 会话摘要的 activity（protocol.md 5.1）：这一轮正在做什么，给 App 首页「正在做」的一行用。DSH 插件和 host 共用：
 * 各自把这一轮的消息部件（5.2）交给 [turnActivity]，变化时经 [ActivityThrottle] 推送 session.updated。
 *
 * 步骤种类和对象的对应表和 App 会话页的步骤一致（App 的 ChatBlocks.kt stepOf），改一边要同时改另一边。
 */
import { firstLine, safeCut } from './content/clip.js'

/** recent 最多几步 */
export const ACTIVITY_RECENT_LIMIT = 20
/** step.target 最多几个字符（超出的截短，以 … 结尾） */
export const ACTIVITY_TARGET_LIMIT = 200
/** 只是 activity 变了时，同一个会话最多多久推送一次 */
export const ACTIVITY_INTERVAL_MS = 1_000

/**
 * @typedef {'run' | 'read' | 'write' | 'edit' | 'search' | 'open' | 'web-search' | 'call' | 'think' | 'reply' | 'failed'} ActivityKind
 * @typedef {{ kind: ActivityKind, target?: string }} ActivityStep
 * @typedef {{ startedAt?: number, step?: ActivityStep, recent: ActivityKind[] }} Activity
 */

/** @param {unknown} value @returns {value is Record<string, any>} */
const isObject = (value) => typeof value === 'object' && value !== null && !Array.isArray(value)

/**
 * 工具名 → 种类和对象取自哪个参数（protocol.md 5.1 的表）。`file` 表示取 file_path 的最后一段，`line` 表示取第一行。
 * @type {Record<string, { kind: ActivityKind, field: string, as?: 'file' | 'line' }>}
 */
const TOOLS = {
  bash: { kind: 'run', field: 'command', as: 'line' },
  pwsh: { kind: 'run', field: 'command', as: 'line' },
  read: { kind: 'read', field: 'file_path', as: 'file' },
  read_image: { kind: 'read', field: 'file_path', as: 'file' },
  write: { kind: 'write', field: 'file_path', as: 'file' },
  edit: { kind: 'edit', field: 'file_path', as: 'file' },
  grep: { kind: 'search', field: 'pattern' },
  glob: { kind: 'search', field: 'pattern' },
  web_fetch: { kind: 'open', field: 'url' },
  web_search: { kind: 'web-search', field: 'query' },
}

/** 路径的最后一段，Windows 和 Linux 的分隔符都认（同 App 的 fileName）。 @param {string} path */
export function fileName(path) {
  const trimmed = path.replace(/[/\\]+$/, '')
  const name = trimmed.slice(Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\')) + 1)
  return name === '' ? path : name
}

/** @param {string} text */
function clipTarget(text) {
  if (text.length <= ACTIVITY_TARGET_LIMIT) return text
  return `${text.slice(0, safeCut(text, ACTIVITY_TARGET_LIMIT))}…`
}

/**
 * 一个工具调用部件（5.2）是哪一种步骤、对象是什么。
 * @param {{ name?: unknown, input?: unknown }} part
 * @returns {ActivityStep}
 */
export function toolStep(part) {
  const name = typeof part.name === 'string' ? part.name : ''
  const rule = TOOLS[name]
  if (!rule) return name.trim() === '' ? { kind: 'call' } : { kind: 'call', target: clipTarget(name) }
  const raw = isObject(part.input) ? part.input[rule.field] : undefined
  if (typeof raw !== 'string') return { kind: rule.kind }
  const value = rule.as === 'file' ? fileName(raw) : rule.as === 'line' ? firstLine(raw) : raw
  return value.trim() === '' ? { kind: rule.kind } : { kind: rule.kind, target: clipTarget(value) }
}

/**
 * 这一轮的 activity。
 * @param {object} turn
 * @param {number | undefined} turn.startedAt 这一轮开始的时间，拿不到时 undefined
 * @param {readonly unknown[]} turn.parts 这一轮模型回复里已经写定的部件（5.2），按发生的顺序
 * @param {readonly unknown[]} [turn.draftParts] 正在输出的部件（流式草稿），排在 parts 后面
 * @returns {Activity}
 */
export function turnActivity({ startedAt, parts, draftParts = [] }) {
  const all = [...parts, ...draftParts].filter(isObject)
  /** @type {ActivityKind[]} */
  const recent = []
  for (const part of all) {
    if (part.type === 'thinking') recent.push('think')
    else if (part.type === 'tool') recent.push(part.status === 'error' ? 'failed' : toolStep(part).kind)
  }
  const step = currentStep(all, all.length - draftParts.filter(isObject).length)
  // 键的顺序固定（startedAt、step、recent）：电脑端按 JSON 比较有没有变化
  return {
    ...(typeof startedAt === 'number' ? { startedAt } : {}),
    ...(step ? { step } : {}),
    recent: recent.slice(-ACTIVITY_RECENT_LIMIT),
  }
}

/**
 * 此刻在做的这一步：最后一段连续的步骤（思考、工具）里最后一个还在运行的工具；
 * 没有在运行的工具时，最后一个部件还在输出（草稿）就按它是思考还是回复。
 * @param {Record<string, any>[]} all @param {number} draftStart 草稿部件从第几个开始
 * @returns {ActivityStep | undefined}
 */
function currentStep(all, draftStart) {
  for (let i = all.length - 1; i >= 0; i--) {
    const part = /** @type {Record<string, any>} */ (all[i])
    if (part.type === 'text') break
    if (part.type === 'tool' && part.status === 'running') return toolStep(part)
  }
  const last = all[all.length - 1]
  if (!last || all.length - 1 < draftStart) return undefined
  if (last.type === 'thinking') return { kind: 'think' }
  if (last.type === 'text') return { kind: 'reply' }
  return undefined
}

/**
 * 只是 activity 变了时的推送限频：每个会话最多每 [ACTIVITY_INTERVAL_MS] 检查一次，检查时由 check 决定推不推。
 * 一段时间没有变化后的第一次变化在下一个事件循环里就检查，之后的变化合到下一次检查里。
 */
export class ActivityThrottle {
  #check
  #intervalMs
  #now
  /** @type {Map<string, number>} 上次检查的时间 */
  #checked = new Map()
  /** @type {Map<string, NodeJS.Timeout>} */
  #timers = new Map()

  /**
   * @param {(sessionId: string) => void} check 检查这个会话的 activity，变了就推送
   * @param {{ intervalMs?: number, now?: () => number }} [options]
   */
  constructor(check, options = {}) {
    this.#check = check
    this.#intervalMs = options.intervalMs ?? ACTIVITY_INTERVAL_MS
    this.#now = options.now ?? Date.now
  }

  /** 这个会话的 activity 可能变了。 @param {string} sessionId */
  changed(sessionId) {
    if (this.#timers.has(sessionId)) return
    const last = this.#checked.get(sessionId)
    const wait = last === undefined ? 0 : Math.max(0, last + this.#intervalMs - this.#now())
    const timer = setTimeout(() => {
      this.#timers.delete(sessionId)
      this.#checked.set(sessionId, this.#now())
      try { this.#check(sessionId) } catch { /* 一个会话出错不影响其他会话 */ }
    }, wait)
    timer.unref?.()
    this.#timers.set(sessionId, timer)
  }

  /** 会话不再需要检查（结束了、被删了）：取消等着的检查，忘掉它。 @param {string} sessionId */
  forget(sessionId) {
    clearTimeout(this.#timers.get(sessionId))
    this.#timers.delete(sessionId)
    this.#checked.delete(sessionId)
  }

  close() {
    for (const timer of this.#timers.values()) clearTimeout(timer)
    this.#timers.clear()
    this.#checked.clear()
  }
}
