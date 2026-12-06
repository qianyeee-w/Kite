// @ts-check
/**
 * 指纹图案（protocol.md 2.3「指纹图案」）：由证书指纹算出 5 行 5 列、左右对称的色块，帮人一眼核对。
 *
 * App 用同一个算法（`ui/common/FingerprintPattern.kt`），两边都用 `docs/vectors/fingerprint-pattern.json` 测试。
 * 图案只是辅助，指纹校验本身不变。
 */

/** 颜色：墨、鸢黄、风蓝、灰。图案总是画在白底上，不随深浅色变。 */
export const PATTERN_COLORS = Object.freeze(['#161B2E', '#FFC83D', '#2E5BFF', '#CDD2DC'])

/**
 * 一格：形状 0 圆角方块、1 圆、2 叶形 ↘、3 叶形 ↗（已按镜像换好）；颜色是 [PATTERN_COLORS] 的下标。
 * @typedef {{ shape: number, color: number }} PatternCell
 */

/**
 * @param {string} fingerprint base64url（43 个字符）
 * @returns {PatternCell[][]} 5 行，每行 5 格
 */
export function fingerprintPattern(fingerprint) {
  const bytes = Buffer.from(fingerprint, 'base64url')
  if (fingerprint.length !== 43 || bytes.length !== 32) throw new Error('指纹格式不对')
  /** @type {PatternCell[][]} */
  const rows = []
  for (let r = 0; r < 5; r++) {
    /** @type {PatternCell[]} */
    const row = []
    for (let c = 0; c < 5; c++) {
      const k = 3 * r + Math.min(c, 4 - c)
      const byte = /** @type {number} */ (bytes[k >> 1])
      const n = k % 2 === 0 ? byte >> 4 : byte & 0x0f
      let shape = n >> 2
      // 右边两列照左边镜像：两种叶形互换
      if (c > 2 && shape >= 2) shape = 5 - shape
      row.push({ shape, color: n & 3 })
    }
    rows.push(row)
  }
  return rows
}

const SMALL = 0.2
const ROUND = 0.5

/**
 * 四个角（左上、右上、右下、左下）的半径占边长的比例。
 * @param {number} shape
 * @returns {[number, number, number, number]}
 */
function corners(shape) {
  switch (shape) {
    case 0: return [SMALL, SMALL, SMALL, SMALL]
    case 1: return [ROUND, ROUND, ROUND, ROUND]
    case 2: return [SMALL, ROUND, SMALL, ROUND]
    default: return [ROUND, SMALL, ROUND, SMALL]
  }
}

/** @param {number} x @param {number} y @param {number} s @param {number} shape */
function cellPath(x, y, s, shape) {
  const [ftl, ftr, fbr, fbl] = corners(shape)
  const tl = ftl * s
  const tr = ftr * s
  const br = fbr * s
  const bl = fbl * s
  const n = (/** @type {number} */ v) => Number(v.toFixed(2))
  return `M${n(x + tl)} ${n(y)}H${n(x + s - tr)}A${n(tr)} ${n(tr)} 0 0 1 ${n(x + s)} ${n(y + tr)}`
    + `V${n(y + s - br)}A${n(br)} ${n(br)} 0 0 1 ${n(x + s - br)} ${n(y + s)}`
    + `H${n(x + bl)}A${n(bl)} ${n(bl)} 0 0 1 ${n(x)} ${n(y + s - bl)}`
    + `V${n(y + tl)}A${n(tl)} ${n(tl)} 0 0 1 ${n(x + tl)} ${n(y)}Z`
}

const CELL = 40
const GAP = 6

/**
 * 图案的 SVG（只有色块，白底由外面的容器提供）。大小由 CSS 决定。
 * @param {string} fingerprint
 */
export function patternSvg(fingerprint) {
  const size = 5 * CELL + 4 * GAP
  const paths = fingerprintPattern(fingerprint).flatMap((row, r) =>
    row.map((cell, c) => `<path fill="${PATTERN_COLORS[cell.color]}" d="${cellPath(c * (CELL + GAP), r * (CELL + GAP), CELL, cell.shape)}"/>`))
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${size} ${size}" role="img" aria-label="证书指纹图案，5 行 5 列">${paths.join('')}</svg>`
}
