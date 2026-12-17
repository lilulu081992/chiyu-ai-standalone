export default defineAppConfig({
  pages: [
    'pages/home/index',
    'pages/booking/index',
    'pages/mine/index',
    'pages/store-detail/index',
    'pages/doctor-slots/index',
    'pages/booking-confirm/index',
    // 无深度合成算法备案号，AI 问答暂不上架：页面源码保留，备案通过后放开本行即可恢复
    // 'pages/chat/index',
    'pages/campaign/index',
    'pages/campaign-records/index',
    'pages/settings/index',
    'pages/points-txns/index',
    'pages/staff-login/index',
    'pages/staff-workbench/index',
    'pages/staff-appointments/index',
    'pages/staff-patients/index',
    'pages/staff-calls/index',
    'pages/staff-followups/index'
  ],
  window: {
    backgroundTextStyle: 'dark',
    navigationBarBackgroundColor: '#ffffff',
    navigationBarTitleText: '齿语口腔',
    navigationBarTextStyle: 'black',
    backgroundColor: '#f2f7f7'
  },
  tabBar: {
    color: '#8aa39f',
    selectedColor: '#0ea5a4',
    backgroundColor: '#ffffff',
    borderStyle: 'white',
    list: [
      {
        pagePath: 'pages/home/index',
        text: '首页',
        iconPath: 'assets/tabbar/home.png',
        selectedIconPath: 'assets/tabbar/home-selected.png'
      },
      {
        pagePath: 'pages/booking/index',
        text: '预约',
        iconPath: 'assets/tabbar/calendar.png',
        selectedIconPath: 'assets/tabbar/calendar-selected.png'
      },
      {
        pagePath: 'pages/mine/index',
        text: '我的',
        iconPath: 'assets/tabbar/user.png',
        selectedIconPath: 'assets/tabbar/user-selected.png'
      }
    ]
  }
})
