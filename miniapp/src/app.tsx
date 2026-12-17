import { useEffect } from 'react';
import { useDidShow, useDidHide } from '@tarojs/taro';
import Taro from '@tarojs/taro';
// 全局样式
import './app.scss';

// 已注册的页面路径（与 app.config.ts 的 pages 保持一致；app.config 在运行时不可当作普通模块读取）
const REGISTERED_PAGES = [
  'pages/home/index', 'pages/booking/index', 'pages/mine/index', 'pages/store-detail/index',
  'pages/doctor-slots/index', 'pages/booking-confirm/index', 'pages/campaign/index',
  'pages/campaign-records/index', 'pages/settings/index', 'pages/points-txns/index',
  'pages/staff-login/index', 'pages/staff-workbench/index', 'pages/staff-appointments/index',
  'pages/staff-patients/index', 'pages/staff-calls/index', 'pages/staff-followups/index'
];

function App(props) {
  // H5 访问到未注册的页面路径时不留白屏，直接回首页（R7-P1-5）
  useEffect(() => {
    if (process.env.TARO_ENV !== 'h5' || typeof window === 'undefined') return;
    const path = (window.location.hash || '').replace(/^#/, '').split('?')[0].replace(/^\//, '');
    if (path && REGISTERED_PAGES.indexOf(path) < 0) {
      Taro.switchTab({ url: '/pages/home/index' }).catch(() => {
        window.location.hash = '#/pages/home/index';
      });
    }
  }, []);
  // H5 的 tabbar 是页面内固定层，底部操作栏需要按平台让出高度；
  // 这里只打一个平台标记，具体数值交给全局样式，避免页面里写平台判断
  useEffect(() => {
    if (process.env.TARO_ENV !== 'h5' || typeof document === 'undefined') return;
    document.documentElement.setAttribute('data-platform', 'h5');
    // tabbar 高度实测后写进 CSS 变量：H5 的 tabbar 是页面内固定层，
    // 底部操作栏必须让出这段高度，否则按钮会被压在它后面、点不到。
    // 实测而不是写死，避免不同机型/安全区下差几像素又盖住。
    const sync = () => {
      const tab = document.querySelector('.taro-tabbar__tabbar');
      const h = tab ? tab.getBoundingClientRect().height : 0;
      document.documentElement.style.setProperty('--app-tabbar-h', `${Math.round(h)}px`);
    };
    sync();
    const timer = setTimeout(sync, 300);
    return () => clearTimeout(timer);
  }, []);

  // 对应 onShow
  useDidShow(() => {});

  // 对应 onHide
  useDidHide(() => {});

  return props.children;
}

export default App;
