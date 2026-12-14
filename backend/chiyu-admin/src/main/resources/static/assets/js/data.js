/* 演示脚本数据：三个典型来电场景 */
const scenarios={
  implant:{
    name:'新客咨询种植牙',avatar:'王',caller:'王女士',num:'138****5678 · 新客户',
    steps:[
      {role:'patient',text:'你好，我想问一下种植牙多少钱？'},
      {role:'ai',text:'您好，我们目前韩国进口种植牙是 6800 元起一颗，瑞典诺贝尔是 12800 元起。请问您想了解哪一种呢？',intent:'价格咨询',latency:'1.3s',source:'项目价格库'},
      {role:'patient',text:'韩国的吧。你们有经验丰富的医生吗？'},
      {role:'ai',text:'有的，我们种植科的李主任有 15 年临床经验，本周三上午和周五下午出诊。需要帮您预约面诊吗？',intent:'医生查询',latency:'1.5s',source:'医生排班'},
      {role:'patient',text:'那约周三上午吧'},
      {role:'ai',text:'好的，为您确认一下：韩国进口种植牙面诊，李主任，本周三上午 9:30，国贸店。方便留一下您的姓名和电话吗？',intent:'预约意图',latency:'1.2s',source:'槽位收集'},
      {role:'patient',text:'我叫王芳，电话 13856785678'},
      {role:'ai',text:'王女士您好，预约已经成功！就诊前一天我们会发送提醒短信。请问还有其他需要帮您的吗？',intent:'预约成功',latency:'1.8s',source:'HIS 回写',booking:{title:'预约已成功写入 HIS',rows:[['诊疗项目','韩国进口种植牙面诊'],['医生','李主任'],['时间','12月9日 周三 09:30'],['门店','国贸店']]}}
    ],
    summary:{intent:'种植咨询',latency:'平均 1.45s',result:'预约成功'}
  },
  clean:{
    name:'老客预约洗牙',avatar:'张',caller:'张先生',num:'186****7712 · 老客户',
    steps:[
      {role:'patient',text:'我想预约一下洗牙'},
      {role:'ai',text:'张先生您好，欢迎再次来电。您上次是去年 11 月在我们三里屯店做的洁牙，还是约陈医生吗？',intent:'身份识别',latency:'1.1s',source:'患者档案'},
      {role:'patient',text:'对，就约陈医生'},
      {role:'ai',text:'好的。陈医生本周四上午 10:00 还有号，可以吗？',intent:'排班查询',latency:'1.4s',source:'HIS 排班'},
      {role:'patient',text:'可以，就这个时间'},
      {role:'ai',text:'已为您锁定：超声波洁牙，陈医生，本周四 10:00，三里屯店。老客户可直接到店，无需重复登记。',intent:'预约成功',latency:'1.6s',source:'HIS 回写',booking:{title:'预约已成功写入 HIS',rows:[['诊疗项目','超声波洁牙'],['医生','陈医生'],['时间','12月11日 周四 10:00'],['门店','三里屯店']]}}
    ],
    summary:{intent:'洗牙预约',latency:'平均 1.37s',result:'预约成功'}
  },
  emergency:{
    name:'急诊牙疼咨询',avatar:'刘',caller:'刘女士',num:'139****2043 · 新客户',
    steps:[
      {role:'patient',text:'我牙疼得厉害，半夜都睡不着，怎么办？'},
      {role:'ai',text:'非常理解您的不舒服。牙疼的原因有很多种，我这边不能替代医生做诊断。不过我可以帮您尽快安排面诊，或者为您转接值班客服。',intent:'急诊识别',latency:'1.4s',source:'合规话术'},
      {role:'patient',text:'那我今天能过去吗？'},
      {role:'ai',text:'可以的。国贸店今天有值班医生，最早 14:30 可以安排。我先帮您转接人工客服确认具体症状和到店时间，好吗？',intent:'转人工',latency:'1.3s',source:'转人工策略'},
      {role:'ai',text:'正在为您转接值班客服，已将对话摘要同步给同事，您不需要重复描述。请稍候。',intent:'转接完成',latency:'0.9s',source:'工单摘要'}
    ],
    summary:{intent:'急诊咨询',latency:'平均 1.23s',result:'转人工'}
  }
};
