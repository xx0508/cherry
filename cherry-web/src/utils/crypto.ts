/**
 * 业务报文加密（P9 §7）。Web Crypto API：AES-GCM 报文体 + RSA-OAEP 包裹每请求随机 AES 密钥。
 *
 * <p>**缺省关闭**（VITE_CRYPTO_ENABLED !== 'true'）：isCryptoPath 恒返 false、拦截器零开销透传（§7）。
 * 启用时：请求拦截器随机 AES 密钥 -> RSA 公钥包裹置 X-Crypto-Key、body AES-GCM 加密、iv 置 X-Crypto-Iv；
 * 响应拦截器按 X-Crypto-Iv 头解密后按 Result<T>/ProblemDetail 解析。
 *
 * <p>**算法对齐后端**：RSA-OAEP hash=SHA-256（MGF1 同 SHA-256，与后端 OAEPParameterSpec 一致，§7 互操作）；
 * AES-GCM 256bit 密钥 + 12B iv。nonce 非密明文传（GCM 要求唯一不要求保密，§7）。
 *
 * <p>**401/403 明文**：安全过滤链层 401/403 不经后端加密 filter -> 无 X-Crypto-Iv 响应头 ->
 * {@link decryptResponseBody} 降级明文解码（§7）。
 */
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios'

const CRYPTO_ENABLED = import.meta.env.VITE_CRYPTO_ENABLED === 'true'
const RSA_PUB_B64 = import.meta.env.VITE_CRYPTO_RSA_PUBLIC_KEY ?? ''
const PATHS = (import.meta.env.VITE_CRYPTO_PATHS ?? '/auth/login,/system/**')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)

let rsaKey: CryptoKey | null = null
let rsaKeyPromise: Promise<CryptoKey> | null = null

/** base64 -> bytes（经 new Uint8Array(n) 构造，TS5.7 lib 下为 Uint8Array<ArrayBuffer>，满足 BufferSource） */
function base64ToBytes(b64: string): Uint8Array<ArrayBuffer> {
    const binary = atob(b64)
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i)
    }
    return bytes
}

/** bytes -> base64（分块避免 spread 栈溢出） */
function bytesToBase64(bytes: Uint8Array): string {
    let binary = ''
    const chunk = 0x8000
    for (let i = 0; i < bytes.length; i += chunk) {
        binary += String.fromCharCode(...bytes.subarray(i, i + chunk))
    }
    return btoa(binary)
}

/** Ant 模式匹配（** -> .*, * -> [^/]*；前端轻量实现，路径均为简单模式） */
function matchPath(pattern: string, path: string): boolean {
    const re = '^' + pattern.replace(/\*\*/g, '___ALL___').replace(/\*/g, '[^/]*').replace(/___ALL___/g, '.*') + '$'
    return new RegExp(re).test(path)
}

/** 是否启用业务加密（VITE_CRYPTO_ENABLED=true）。 */
export function isCryptoEnabled(): boolean {
    return CRYPTO_ENABLED
}

/** 是否加密路径（§7：命中 paths，排除 /openapi/** HMAC 与 /auth/captcha 图片）。 */
export function isCryptoPath(url: string | undefined): boolean {
    if (!CRYPTO_ENABLED || !url) {
        return false
    }
    const path = url.split('?')[0]
    if (path.startsWith('/openapi/') || path === '/auth/captcha') {
        return false
    }
    return PATHS.some((p) => matchPath(p, path))
}

/** RSA 公钥（spki，RSA-OAEP/SHA-256；缓存，首次 import）。 */
function getRsaPublicKey(): Promise<CryptoKey> {
    if (rsaKey) {
        return Promise.resolve(rsaKey)
    }
    if (rsaKeyPromise) {
        return rsaKeyPromise
    }
    rsaKeyPromise = crypto.subtle
        .importKey('spki', base64ToBytes(RSA_PUB_B64), { name: 'RSA-OAEP', hash: 'SHA-256' }, false, ['encrypt'])
        .then((k) => {
            rsaKey = k
            return k
        })
    return rsaKeyPromise
}

/** 随机 AES-256 密钥（raw bytes 用于 RSA 包裹 + CryptoKey 用于 AES-GCM）。 */
async function generateAesKey(): Promise<{ key: CryptoKey; raw: Uint8Array<ArrayBuffer> }> {
    const raw = crypto.getRandomValues(new Uint8Array(32))
    const key = await crypto.subtle.importKey('raw', raw, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt'])
    return { key, raw }
}

export interface CryptoRequestContext {
    /** AES 密钥（响应解密用，stash 至 config._cryptoKey） */
    aesKey: CryptoKey
    /** X-Crypto-Key 头值（RSA 包裹的 AES 密钥 base64） */
    xCryptoKey: string
    /** X-Crypto-Iv 头值（请求体 iv base64；GET 无 body 则空） */
    xCryptoIv?: string
    /** 加密后的请求体（ArrayBuffer；GET 无 body 则空） */
    body?: ArrayBuffer
}

/**
 * 准备加密请求：随机 AES 密钥 + RSA 包裹 + body AES-GCM 加密（§7）。
 * body 为 null/undefined 时不加密 body（GET），但仍生成 AES 密钥供响应加密。
 */
export async function prepareCryptoRequest(
    config: InternalAxiosRequestConfig,
    body: unknown
): Promise<CryptoRequestContext> {
    const { key: aesKey, raw: aesRaw } = await generateAesKey()
    const rsaKey = await getRsaPublicKey()
    const wrapped = new Uint8Array(await crypto.subtle.encrypt({ name: 'RSA-OAEP' }, rsaKey, aesRaw))
    const xCryptoKey = bytesToBase64(wrapped)

    let xCryptoIv: string | undefined
    let encBody: ArrayBuffer | undefined
    if (body !== undefined && body !== null) {
        const iv = crypto.getRandomValues(new Uint8Array(12))
        const plaintext = new TextEncoder().encode(JSON.stringify(body))
        const cipher = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, aesKey, plaintext))
        xCryptoIv = bytesToBase64(iv)
        encBody = cipher.buffer
    }
    return { aesKey, xCryptoKey, xCryptoIv, body: encBody }
}

/**
 * 解密响应体：X-Crypto-Iv 头在 -> AES-GCM 解密；缺 -> 明文（security 401/403 旁路，§7）。
 * 返回 UTF-8 文本（调用方 JSON.parse 后按 Result<T>/ProblemDetail 解析）。
 */
export async function decryptResponseBody(response: AxiosResponse, aesKey: CryptoKey): Promise<string> {
    const buf = (response.data as ArrayBuffer) ?? new ArrayBuffer(0)
    const iv = response.headers?.['x-crypto-iv'] as string | undefined
    if (iv) {
        const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: base64ToBytes(iv) }, aesKey, buf)
        return new TextDecoder().decode(plain)
    }
    return new TextDecoder().decode(buf)
}
