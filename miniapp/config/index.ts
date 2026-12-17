import { defineConfig, type UserConfigExport } from '@tarojs/cli';
import TsconfigPathsPlugin from 'tsconfig-paths-webpack-plugin';
import devConfig from './dev';
import prodConfig from './prod';
// https://taro-docs.jd.com/docs/next/config#defineconfig-辅助函数
export default defineConfig<'webpack5'>(async (merge, { command, mode }) => {
  const baseConfig: UserConfigExport<'webpack5'> = {
    projectName: 'taro_template',
    date: '2025-12-10',
    designWidth: 375,
    deviceRatio: {
      640: 2.34 / 2,
      750: 1,
      375: 2,
      828: 1.81 / 2,
    },
    sourceRoot: 'src',
    outputRoot: process.env.TARO_OUTPUT_DIR || 'dist',
    plugins: ['@tarojs/plugin-html'],
    // 体验版/正式版通过 .env.production 注入 TARO_APP_API_BASE，
    // 未配置时回落到本地后端，保证开发环境开箱即用
    defineConstants: {
      API_BASE_URL: JSON.stringify(process.env.TARO_APP_API_BASE || 'http://localhost:8080'),
      // R4-11/L-01：是否走真实接口。H5 预览包可用 TARO_APP_USE_REAL_API=true 打开，
      // 微信小程序端由 platform.ts 强制为 true。默认 false 保留本地 mock 演示能力。
      // esbuild 的 define 只接受字符串字面量：注入 "true"/"false"（带引号的文本），
      // 业务代码用 USE_REAL_API === 'true' 判断。
      USE_REAL_API: JSON.stringify(process.env.TARO_APP_USE_REAL_API === 'true' ? 'true' : 'false')
    },
    copy: {
      // tabBar 图标不会被业务代码 import，必须显式复制到产物根目录，
      // 否则微信端 app.json 里的 iconPath 指向不存在的文件
      patterns: [
        { from: 'src/assets/tabbar', to: `${process.env.TARO_OUTPUT_DIR || 'dist'}/assets/tabbar` },
        // 微信搜索索引规则，缺失时开发者工具会告警
        { from: 'src/sitemap.json', to: `${process.env.TARO_OUTPUT_DIR || 'dist'}/sitemap.json` }
      ],
      options: {},
    },
    framework: 'react',
    compiler: {
      type: 'webpack5',
      prebundle: {
        enable: false,
      },
    },
    cache: {
      enable: false, // Webpack 持久化缓存配置，建议开启。默认配置请参考：https://docs.taro.zone/docs/config-detail#cache
    },
    mini: {
      postcss: {
        pxtransform: {
          enable: true,
          config: {
            selectorBlackList: ['nut-'],
          },
        },
        cssModules: {
          enable: true, // 开启 CSS Modules
          config: {
            namingPattern: 'module', // 仅 *.module.scss 生效
            generateScopedName: '[name]__[local]___[hash:base64:5]',
          },
        },
      },
      webpackChain(chain) {
        chain.resolve.plugin('tsconfig-paths').use(TsconfigPathsPlugin);
        // Windows 上 CssMinimizer / Terser 在小程序生产构建里可能卡十几分钟，
        // 本地验证编译产物时可用 TARO_SKIP_MINIMIZE=1 跳过；正式打包不设该变量。
        if (process.env.TARO_SKIP_MINIMIZE === '1') {
          chain.optimization.minimize(false);
        }
      },
    },
    h5: {
      // H5 预览挂在 /miniapp/ 下，静态资源必须跟着走，不能指向站点根
      // H5 预览挂在网关的 /miniapp/ 子路径下，默认必须用该前缀，
      // 否则产物里的 /js、/css 会落到站点根目录而 404。
      // 显式传环境变量时以传入值为准（Windows 下需 MSYS_NO_PATHCONV=1，避免被转成磁盘路径）。
      publicPath: process.env.TARO_H5_PUBLIC_PATH || '/miniapp/',
      staticDirectory: 'static',
      output: {
        filename: 'js/[name].[hash:8].js',
        chunkFilename: 'js/[name].[chunkhash:8].js',
      },
      miniCssExtractPluginOption: {
        ignoreOrder: true,
        filename: 'css/[name].[hash].css',
        chunkFilename: 'css/[name].[chunkhash].css',
      },
      postcss: {
        autoprefixer: {
          enable: true,
          config: {},
        },
        cssModules: {
          enable: true, // 开启 CSS Modules
          config: {
            namingPattern: 'module', // 仅 *.module.scss 生效
            generateScopedName: '[name]__[local]___[hash:base64:5]',
          },
        },
        pxtransform: {
          enable: true,
          config: {
            selectorBlackList: ['body'],
            baseFontSize: 37.5,
            unitPrecision: 5,
          },
        },
      },
      webpackChain(chain) {
        chain.resolve.plugin('tsconfig-paths').use(TsconfigPathsPlugin);
        // 预览构建跳过 JS/CSS 压缩：Windows 上 CssMinimizer 会把构建拖到十几分钟甚至卡死，
        // 而这份产物只用于 H5 预览，网关侧已开 gzip，未压缩的体积差异可忽略。
        if (process.env.TARO_SKIP_MINIMIZE === '1') {
          chain.optimization.minimize(false);
        }
      },
    },
    rn: {
      appName: 'taroDemo',
      postcss: {
        cssModules: {
          enable: true,
        },
      },
    },
  };
  if (process.env.NODE_ENV === 'development') {
    // 本地开发构建配置（不混淆压缩）
    return merge({}, baseConfig, devConfig);
  }
  // 生产构建配置（默认开启压缩混淆等）
  return merge({}, baseConfig, prodConfig);
});
