/** 当前是否运行在微信小程序端；H5 预览统一走本地 Mock */
export const IS_WEAPP = process.env.TARO_ENV === 'weapp'
