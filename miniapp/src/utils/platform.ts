/**
 * 是否走真实后端接口（R4-11 / L-01）。
 * - 微信小程序端：强制 true（有 wx.login 凭证，本就该走真实接口）
 * - H5 预览端：由构建常量 USE_REAL_API 决定（.env 的 TARO_APP_USE_REAL_API=true 时打开），
 *   默认 false 保留本地 mock 演示能力。
 *
 * USE_REAL_API 由 Taro defineConstants 在编译期注入为字符串字面量 "true"/"false"。
 */
export const USE_REAL_API_FLAG: boolean = USE_REAL_API === 'true'

/** 当前是否运行在微信小程序端 */
export const IS_WEAPP: boolean = process.env.TARO_ENV === 'weapp'

/** 最终是否使用真实接口：微信端强制开启，H5 端看构建开关 */
export const SHOULD_USE_REAL_API: boolean = IS_WEAPP || USE_REAL_API_FLAG
