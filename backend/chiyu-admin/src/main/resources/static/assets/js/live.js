/*
 * 真实后端演示模式（v2）。
 *
 * 与内置脚本演示的区别：这里每一句用户话语都会真正发到后端，
 * 由后端对话引擎做意图识别、槽位收集、号源校验与预约落库，再把结果返回渲染。
 * 这是验证「前后端是否真的打通」的唯一方式。
 *
 * v2 脚本按"一次只说一件事"编排，与引擎的追问节奏一致：
 * 项目 → 日期 → 时间 → 姓名 → 手机号 → 复述确认 → 落单。
 * 日期用「明天」，请在工作日演示（李主任周一到周五出诊）。
 */
(function () {
  var scripts = {
    implant: [
      '你好，我想问一下种植牙多少钱？',
      '我想约李主任',
      '明天',
      '上午',
      '我叫王芳',
      '13856785678',
      '对',
      '可以'
    ],
    clean: [
      '我想预约洗牙',
      '明天',
      '下午',
      '我叫张伟',
      '13900001111',
      '对',
      '可以'
    ],
    emergency: [
      '我牙疼得厉害，半夜都睡不着，怎么办？'
    ]
  };

  var running = false;

  function bubble(role, text, meta) {
    var area = document.getElementById('chatArea');
    if (!area) return;
    var isAi = role === 'ai';
    var div = document.createElement('div');
    div.className = 'msg ' + (isAi ? 'ai' : 'patient');
    var html = '<div class="msg-avatar">' + (isAi ? 'AI' : '患') + '</div>'
      + '<div class="msg-body"><div class="bubble">' + text + '</div>';
    if (isAi && meta) {
      html += '<div class="msg-meta">'
        + '<span class="chip">' + (meta.intent || '-') + '</span>'
        + '<span>状态 ' + (meta.state || '-') + '</span>'
        + '<span>来源 ' + (meta.source || '-') + '</span>'
        + '</div>';
    }
    html += '</div>';
    div.innerHTML = html;
    area.appendChild(div);
    area.scrollTop = area.scrollHeight;
  }

  function setStatus(text, cls) {
    var el = document.getElementById('callStatus');
    if (!el) return;
    el.textContent = text;
    el.className = 'call-status' + (cls ? ' ' + cls : '');
  }

  function setSummary(data) {
    var el = document.getElementById('demoSummary');
    if (!el) return;
    var result = '进行中';
    if (data && data.appointmentId) {
      result = '已生成预约 #' + data.appointmentId;
    } else if (data && data.needTransfer) {
      result = '已转人工';
    } else if (data && data.state === 'CONFIRM') {
      result = '等待确认';
    } else if (data && data.state === 'PHONE_CONFIRM') {
      result = '核对手机号';
    }
    el.innerHTML = '<div class="summary-item">通话状态<strong>' + (running ? '通话中' : '已结束') + '</strong></div>'
      + '<div class="summary-item">识别意图<strong>' + (data && data.intent ? data.intent : '—') + '</strong></div>'
      + '<div class="summary-item">对话状态<strong>' + (data && data.state ? data.state : '—') + '</strong></div>'
      + '<div class="summary-item">最终结果<strong style="color:var(--primary)">' + result + '</strong></div>';
  }

  function wait(ms) {
    return new Promise(function (resolve) { setTimeout(resolve, ms); });
  }

  window.startLiveDemo = function () {
    if (running) return;

    if (!window.ChiyuApi || !window.ChiyuApi.enabled) {
      if (typeof window.toast === 'function') {
        window.toast('未配置后端地址，请用 ?api=http://localhost:8080 打开本页');
      }
      return;
    }

    running = true;
    var scenario = (typeof currentScenario !== 'undefined') ? currentScenario : 'implant';
    var lines = scripts[scenario] || scripts.implant;
    var sessionId = null;

    var area = document.getElementById('chatArea');
    if (area) area.innerHTML = '';
    setStatus('正在接通', 'active');

    window.ChiyuApi.createSession('13856785678')
      .then(function (data) {
        sessionId = data.sessionId;
        setStatus('通话中 · 已连接后端', 'active');
        bubble('ai', data.reply, { intent: data.intent, state: data.state, source: data.source });
        setSummary(data);
        return next(0);
      })
      .catch(function (err) {
        setStatus('连接失败', 'end');
        bubble('ai', '后端连接失败：' + err.message + '（请确认后端已启动，且页面带 ?api= 参数）');
        running = false;
      });

    function next(i) {
      if (i >= lines.length) {
        running = false;
        setStatus('通话结束', 'end');
        if (sessionId) {
          window.ChiyuApi.hangup(sessionId).catch(function () { /* 挂机失败不影响演示 */ });
        }
        return Promise.resolve();
      }
      return wait(900)
        .then(function () {
          bubble('patient', lines[i]);
          return wait(700);
        })
        .then(function () {
          return window.ChiyuApi.sendTurn(sessionId, lines[i]);
        })
        .then(function (data) {
          bubble('ai', data.reply, { intent: data.intent, state: data.state, source: data.source });
          setSummary(data);
          return wait(600).then(function () { return next(i + 1); });
        });
    }
  };
})();
