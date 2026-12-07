// @ts-check
/**
 * 会话摘要的 activity（protocol.md 5.1）：步骤种类和对象和 App 共用 docs/vectors/activity-steps.json；
 * 这一轮的尾巴、正在做的这一步；推送限频。
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { ACTIVITY_RECENT_LIMIT, ACTIVITY_TARGET_LIMIT, ActivityThrottle, fileName, toolStep, turnActivity } from '../../src/activity.js'

/** @type {{ vectors: { part: Record<string, unknown>, kind: string, target?: string }[] }} */
const data = JSON.parse(readFileSync(new URL('../../../../docs/vectors/activity-steps.json', import.meta.url), 'utf8'))

/** @param {string} name @param {Record<string, unknown>} input @param {string} [status] */
const tool = (name, input, status = 'done') => ({ type: 'tool', callId: name, name, summary: name, status, input })
const thinking = { type: 'thinking', text: '想一想' }
const text = { type: 'text', text: '好的' }

test('测试向量：每个工具调用的种类和对象都和 App 一样', () => {
  assert.ok(data.vectors.length >= 10)
  for (const v of data.vectors) {
    assert.deepEqual(toolStep(v.part), v.target === undefined ? { kind: v.kind } : { kind: v.kind, target: v.target }, JSON.stringify(v.part))
  }
})

test('对象太长时截短到 200 个字符，以 … 结尾，不切开代理对', () => {
  const long = toolStep(tool('bash', { command: 'x'.repeat(500) }))
  assert.equal(long.target, `${'x'.repeat(ACTIVITY_TARGET_LIMIT)}…`)
  const emoji = toolStep(tool('bash', { command: `${'x'.repeat(ACTIVITY_TARGET_LIMIT - 1)}😀😀` }))
  assert.equal(emoji.target, `${'x'.repeat(ACTIVITY_TARGET_LIMIT - 1)}😀…`)
  assert.equal(toolStep(tool('x'.repeat(300), {})).target?.length, ACTIVITY_TARGET_LIMIT + 1)
})

test('fileName：Windows 和 Linux 的路径都取最后一段', () => {
  assert.equal(fileName('/a/b/c.txt'), 'c.txt')
  assert.equal(fileName('C:\\a\\b.txt'), 'b.txt')
  assert.equal(fileName('/'), '/')
})

test('recent：思考和工具调用各算一步，回复的文字不算；失败的是 failed，被拒绝的按本来的种类', () => {
  const activity = turnActivity({
    startedAt: 100,
    parts: [thinking, tool('read', { file_path: 'a.js' }), text, tool('bash', { command: 'npm test' }, 'error'), tool('edit', { file_path: 'a.js' }, 'rejected'), tool('grep', { pattern: 'x' })],
  })
  assert.deepEqual(activity, { startedAt: 100, recent: ['think', 'read', 'failed', 'edit', 'search'] })
})

test('recent 只留最近 20 步；没有开始时间时不带 startedAt', () => {
  const parts = Array.from({ length: 30 }, (_, i) => (i < 10 ? tool('edit', {}) : tool('read', {})))
  const activity = turnActivity({ startedAt: undefined, parts })
  assert.equal(activity.recent.length, ACTIVITY_RECENT_LIMIT)
  assert.deepEqual(new Set(activity.recent), new Set(['read']))
  assert.equal('startedAt' in activity, false)
})

test('step：最后一段步骤里最后一个还在运行的工具', () => {
  const parts = [tool('bash', { command: 'make' }, 'running'), tool('read', { file_path: 'b.txt' }, 'running'), tool('grep', { pattern: 'y' })]
  assert.deepEqual(turnActivity({ startedAt: 1, parts }).step, { kind: 'read', target: 'b.txt' })
  // 中间隔着一段回复：前面那个运行中的工具不算（会话页也只看最后一段步骤）
  assert.equal(turnActivity({ startedAt: 1, parts: [tool('bash', { command: 'make' }, 'running'), text, tool('read', {})] }).step, undefined)
  // 草稿里正在输出参数的工具调用也是运行中
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [text], draftParts: [thinking, tool('bash', { command: 'go test' }, 'running')] }).step, { kind: 'run', target: 'go test' })
})

test('step：没有运行中的工具时，草稿在输出思考是 think、输出回复是 reply；已经写定的不算', () => {
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [tool('read', {})], draftParts: [thinking] }).step, { kind: 'think' })
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [], draftParts: [thinking, text] }).step, { kind: 'reply' })
  assert.equal(turnActivity({ startedAt: 1, parts: [thinking] }).step, undefined)
  assert.equal(turnActivity({ startedAt: 1, parts: [tool('read', {}), text] }).step, undefined)
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [] }), { startedAt: 1, recent: [] })
  // 草稿里的思考也画进尾巴
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [tool('read', {})], draftParts: [thinking] }).recent, ['read', 'think'])
})

test('【反向】格式不对的部件被跳过，不抛错', () => {
  assert.deepEqual(turnActivity({ startedAt: 1, parts: [null, 'x', 3, { type: 'tool' }, { type: 'image' }] }), { startedAt: 1, recent: ['call'] })
})

/** @param {number} ms */
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

test('限频：第一次变化马上检查，之后一个间隔里的变化合成一次检查', async () => {
  /** @type {string[]} */
  const checks = []
  const throttle = new ActivityThrottle((id) => checks.push(id), { intervalMs: 120 })
  throttle.changed('s1')
  throttle.changed('s1')
  await sleep(20)
  assert.deepEqual(checks, ['s1'])
  for (let i = 0; i < 5; i++) throttle.changed('s1')
  throttle.changed('s2')
  await sleep(40)
  // 另一个会话不受影响
  assert.deepEqual(checks, ['s1', 's2'])
  await sleep(120)
  assert.deepEqual(checks, ['s1', 's2', 's1'])
  // 安静了一个间隔以后，下一次变化又马上检查
  await sleep(150)
  throttle.changed('s1')
  await sleep(20)
  assert.deepEqual(checks, ['s1', 's2', 's1', 's1'])
  throttle.close()
})

test('限频：forget 取消等着的检查；检查出错不影响以后的检查', async () => {
  let calls = 0
  const throttle = new ActivityThrottle(() => { calls++; throw new Error('boom') }, { intervalMs: 60 })
  throttle.changed('s1')
  await sleep(10)
  throttle.changed('s1')
  throttle.forget('s1')
  await sleep(100)
  assert.equal(calls, 1)
  throttle.changed('s1')
  await sleep(10)
  assert.equal(calls, 2)
  throttle.close()
})
