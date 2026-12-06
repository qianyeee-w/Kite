// @ts-check
/**
 * 指纹图案（protocol.md 2.3）：和 App 共用 docs/vectors/fingerprint-pattern.json。
 * 两边任何一边的算法变了，都会有一边的测试失败。
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { fingerprintPattern, patternSvg, PATTERN_COLORS } from '../../src/pairing/pattern.js'

/** @type {{ fingerprint: string, cells: string[] }[]} */
const vectors = JSON.parse(readFileSync(new URL('../../../../docs/vectors/fingerprint-pattern.json', import.meta.url), 'utf8'))

/** @param {string} fp */
const encode = (fp) => fingerprintPattern(fp).map((row) => row.map((c) => (c.shape * 4 + c.color).toString(16)).join(''))

test('测试向量：每一组算出的图案都一样', () => {
  assert.ok(vectors.length >= 5)
  for (const v of vectors) assert.deepEqual(encode(v.fingerprint), v.cells, v.fingerprint)
})

test('左右对称：颜色相同，形状是镜像（两种叶形互换）', () => {
  const mirror = [0, 1, 3, 2]
  for (let i = 0; i < 200; i++) {
    const rows = fingerprintPattern(randomBytes(32).toString('base64url'))
    assert.equal(rows.length, 5)
    for (const row of rows) {
      assert.equal(row.length, 5)
      for (let c = 0; c < 2; c++) {
        const left = /** @type {import('../../src/pairing/pattern.js').PatternCell} */ (row[c])
        const right = /** @type {import('../../src/pairing/pattern.js').PatternCell} */ (row[4 - c])
        assert.equal(right.color, left.color)
        assert.equal(right.shape, mirror[left.shape])
      }
    }
  }
})

test('只用到指纹的前 8 个字节：后面的字节变了图案不变，前面的变了图案会变', () => {
  const base = Buffer.alloc(32)
  const tail = Buffer.alloc(32)
  tail.fill(0xff, 8)
  assert.deepEqual(encode(tail.toString('base64url')), encode(base.toString('base64url')))
  for (let i = 0; i < 8; i++) {
    const changed = Buffer.alloc(32)
    changed[i] = 0x11
    assert.notDeepEqual(encode(changed.toString('base64url')), encode(base.toString('base64url')), `字节 ${i}`)
  }
})

test('【反向】指纹格式不对时不画图案', () => {
  for (const bad of ['', 'abc', 'A'.repeat(42), 'A'.repeat(44), Buffer.alloc(31).toString('base64url')]) {
    assert.throws(() => fingerprintPattern(bad), /指纹格式不对/, JSON.stringify(bad))
  }
})

test('SVG：25 格，颜色固定，有无障碍说明', () => {
  const v = /** @type {{ fingerprint: string, cells: string[] }} */ (vectors[2])
  const svg = patternSvg(v.fingerprint)
  const fills = [...svg.matchAll(/<path fill="(#[0-9A-F]{6})"/g)].map((m) => m[1])
  assert.equal(fills.length, 25)
  assert.deepEqual(fills, v.cells.join('').split('').map((d) => PATTERN_COLORS[parseInt(d, 16) & 3]))
  assert.match(svg, /role="img" aria-label="证书指纹图案，5 行 5 列"/)
})
