// @ts-check
/**
 * 机器标识（protocol.md 6.1「机器标识」）：同一台电脑、同一个用户下，DSH 插件和 host 读到同一个随机值，
 * App 用它把两次配对合成一台电脑显示。只放在需要认证的 hello 里。
 *
 * 不取硬件序列号、MAC 地址这些能追踪人的信息：第一次运行时生成 16 个随机字节。
 * 读不到或内容不对时返回 undefined，电脑端照常运行（App 不合并这台电脑）。
 */
import { randomBytes } from 'node:crypto'
import { chmod, link, mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join } from 'node:path'

export const MACHINE_ID_FILE = 'machine-id'
const FORMAT = /^[A-Za-z0-9_-]{22}$/
const IS_WINDOWS = process.platform === 'win32'

/**
 * 放机器标识的目录，DSH 插件和 host 共用：
 * - 环境变量 KITE_MACHINE_HOME 优先（测试和多开用）；
 * - Windows：%LOCALAPPDATA%\kite；
 * - 其他：$XDG_DATA_HOME/kite，默认 ~/.local/share/kite。
 * @param {NodeJS.ProcessEnv} [env] @param {NodeJS.Platform} [platform]
 */
export function machineHome(env = process.env, platform = process.platform) {
  const explicit = env.KITE_MACHINE_HOME
  if (explicit && explicit.trim() !== '') return explicit
  if (platform === 'win32') return join(env.LOCALAPPDATA && env.LOCALAPPDATA !== '' ? env.LOCALAPPDATA : join(homedir(), 'AppData', 'Local'), 'kite')
  const xdg = env.XDG_DATA_HOME
  return join(xdg && xdg !== '' ? xdg : join(homedir(), '.local', 'share'), 'kite')
}

/** @param {unknown} value @returns {value is string} */
export const isMachineId = (value) => typeof value === 'string' && FORMAT.test(value)

/**
 * 读出机器标识，没有时生成一个。DSH 插件和 host 可能同时第一次启动：先写到临时文件，再用硬链接放到位，
 * 已经有了就用已有的，所以两边一定读到同一个值。
 * @param {{ dir?: string, warn?: (message: string) => void }} [options]
 * @returns {Promise<string | undefined>}
 */
export async function loadMachineId({ dir = machineHome(), warn = () => {} } = {}) {
  const file = join(dir, MACHINE_ID_FILE)
  try {
    const existing = await readId(file)
    if (existing !== null) return checked(existing, file, warn)
    await mkdir(dir, { recursive: true, mode: 0o700 })
    const id = randomBytes(16).toString('base64url')
    const temp = join(dir, `${MACHINE_ID_FILE}.${process.pid}.${randomBytes(6).toString('hex')}.tmp`)
    await writeFile(temp, `${id}\n`, { mode: 0o600 })
    try {
      await link(temp, file)
      if (!IS_WINDOWS) await chmod(file, 0o600)
      return id
    } catch (error) {
      if (code(error) === 'EEXIST') return checked(await readId(file) ?? '', file, warn)
      // 不支持硬链接的文件系统：只在文件还不存在时创建
      try {
        await writeFile(file, `${id}\n`, { flag: 'wx', mode: 0o600 })
        return id
      } catch (inner) {
        if (code(inner) === 'EEXIST') return checked(await readId(file) ?? '', file, warn)
        throw inner
      }
    } finally {
      await rm(temp, { force: true })
    }
  } catch (error) {
    warn(`读不到机器标识（${file}）：${error instanceof Error ? error.message : String(error)}。手机上这台电脑的 DSH 和 host 会分开显示`)
    return undefined
  }
}

/** @param {string} file @returns {Promise<string | null>} 文件不存在时为 null */
async function readId(file) {
  try {
    return (await readFile(file, 'utf8')).trim()
  } catch (error) {
    if (code(error) === 'ENOENT') return null
    throw error
  }
}

/** @param {string} value @param {string} file @param {(message: string) => void} warn */
function checked(value, file, warn) {
  if (isMachineId(value)) return value
  warn(`机器标识文件的内容不对（${file}），删除它后重启就会重新生成。手机上这台电脑的 DSH 和 host 会分开显示`)
  return undefined
}

/** @param {unknown} error */
const code = (error) => /** @type {NodeJS.ErrnoException} */ (error)?.code
