// @ts-check
/**
 * 机器标识（protocol.md 6.1「机器标识」）：DSH 插件和 host 读到同一个随机值。
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile, readdir, rm, stat, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { isMachineId, loadMachineId, machineHome, MACHINE_ID_FILE } from '../../src/machine.js'

/** @param {(dir: string) => Promise<void>} fn */
async function withDir(fn) {
  const dir = await mkdtemp(join(tmpdir(), 'kite-machine-'))
  try { await fn(join(dir, 'kite')) } finally { await rm(dir, { recursive: true, force: true }) }
}

test('第一次生成，之后读出同一个值；格式是 22 个字符的 base64url', () => withDir(async (dir) => {
  const first = await loadMachineId({ dir })
  assert.ok(isMachineId(first), String(first))
  assert.equal(await loadMachineId({ dir }), first)
  assert.equal((await readFile(join(dir, MACHINE_ID_FILE), 'utf8')).trim(), first)
  // 临时文件不留下
  assert.deepEqual(await readdir(dir), [MACHINE_ID_FILE])
  if (process.platform !== 'win32') assert.equal((await stat(join(dir, MACHINE_ID_FILE))).mode & 0o777, 0o600)
}))

test('DSH 插件和 host 同时第一次启动：两边读到同一个值', () => withDir(async (dir) => {
  const ids = await Promise.all(Array.from({ length: 8 }, () => loadMachineId({ dir })))
  assert.ok(isMachineId(ids[0]))
  assert.deepEqual(new Set(ids).size, 1)
}))

test('不同的电脑（不同的目录）生成不同的值', async () => {
  const a = await mkdtemp(join(tmpdir(), 'kite-machine-'))
  const b = await mkdtemp(join(tmpdir(), 'kite-machine-'))
  try {
    assert.notEqual(await loadMachineId({ dir: a }), await loadMachineId({ dir: b }))
  } finally {
    await rm(a, { recursive: true, force: true })
    await rm(b, { recursive: true, force: true })
  }
})

test('【反向】文件内容不对时不带标识、不改文件，并在日志里说明', () => withDir(async (dir) => {
  await loadMachineId({ dir })
  await writeFile(join(dir, MACHINE_ID_FILE), 'not an id\n')
  /** @type {string[]} */
  const warnings = []
  assert.equal(await loadMachineId({ dir, warn: (m) => warnings.push(m) }), undefined)
  assert.equal(await readFile(join(dir, MACHINE_ID_FILE), 'utf8'), 'not an id\n')
  assert.equal(warnings.length, 1)
  assert.match(warnings[0] ?? '', /删除它后重启/)
}))

test('【反向】目录建不了时不带标识，不抛出', () => withDir(async (dir) => {
  await writeFile(join(dir, '..', 'blocker'), 'x')
  /** @type {string[]} */
  const warnings = []
  assert.equal(await loadMachineId({ dir: join(dir, '..', 'blocker', 'kite'), warn: (m) => warnings.push(m) }), undefined)
  assert.equal(warnings.length, 1)
}))

test('目录：KITE_MACHINE_HOME 优先；Windows 在 LOCALAPPDATA 下，其他系统在 XDG_DATA_HOME 下', () => {
  assert.equal(machineHome({ KITE_MACHINE_HOME: '/tmp/m' }, 'linux'), '/tmp/m')
  assert.equal(machineHome({ XDG_DATA_HOME: '/data' }, 'linux'), join('/data', 'kite'))
  assert.match(machineHome({}, 'linux'), /\.local[\\/]share[\\/]kite$/)
  assert.equal(machineHome({ LOCALAPPDATA: 'C:\\Users\\a\\AppData\\Local' }, 'win32'), join('C:\\Users\\a\\AppData\\Local', 'kite'))
})

test('isMachineId', () => {
  assert.equal(isMachineId('Ab3_-xYz0123456789AbCd'), true)
  for (const bad of ['', 'short', 'Ab3_-xYz0123456789AbCd1', 'Ab3_-xYz0123456789AbC=', 'Ab3_-xYz0123456789AbC/', 42, null]) {
    assert.equal(isMachineId(bad), false, String(bad))
  }
})
