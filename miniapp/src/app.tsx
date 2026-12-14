import { useEffect } from 'react';
import { useDidShow, useDidHide } from '@tarojs/taro';
// 全局样式
import './app.scss';

function App(props) {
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
