/* 齿语 AI 运营后台：登录、商户管理、账号权限、门店概览 */
(function () {
  'use strict';

  // 后端地址：部署在同域时留空；本地调试用 console.html?api=http://localhost:8080
  const API = (new URLSearchParams(location.search).get('api') || '').replace(/\/$/, '');
  const TOKEN_KEY = 'chiyu_token';
  const TENANT_KEY = 'chiyu_tenant';
  // 刷新时恢复上次所在页面，避免每次都从默认页重新进入
  const PAGE_KEY = 'chiyu_page';

  const state = {
    token: localStorage.getItem(TOKEN_KEY) || '',
    me: null,
    // 门店 ID 是雪花 ID（19 位），必须用字符串保存：Number() 会把末几位截断，
    // 结果就是 X-Tenant-Id 指向一个不存在的门店，影像/病历读到 404 而页面看起来"没反应"
    tenantId: localStorage.getItem(TENANT_KEY) || null,
    currentPage: localStorage.getItem(PAGE_KEY) || 'merchants',
    detailMerchantId: null,
    stores: [],
    marketing: [],
    subscriptions: null,
    aiUsageMonth: '',
    // 病历弹窗内正在编辑的牙位：code -> {condition, note}
    teeth: {},
    recId: null,
    recPatientId: null,
    // 在途请求数（含上传）：切门店时等它归零，才知道新门店的数据已经铺满界面
    pending: 0,
  };


  /**
   * 防重复触发：连点"刷新/搜索"时不并发发起同样请求。
   * 用定时释放而不是 try/finally，是为了保证任何异常下都不会把标记卡死。
   */
  function beginLoad(key) {
    state.loading = state.loading || {};
    if (state.loading[key]) {
      return false;
    }
    state.loading[key] = true;
    setTimeout(function () { state.loading[key] = false; }, 600);
    return true;
  }

  // ==================== HTTP ====================

  /**
   * 写操作防重复提交：同一 method + path + body 未返回前再点，直接拦下。
   * 逐个按钮加 disabled 容易漏（全站 61 处写操作），在这里收口一次覆盖全部。
   * 只拦写操作，GET 不受影响——搜索/刷新连点本来就是正常的。
   */
  var writeLock = {};
  var WRITE_COOLDOWN_MS = 400;

  async function api(path, opts) {
    const o = opts || {};
    const method = (o.method || 'GET').toUpperCase();
    const isWrite = method !== 'GET' && method !== 'HEAD';
    const key = isWrite
      ? method + ' ' + path + ' ' + (o.body === undefined || o.body === null ? '' : JSON.stringify(o.body))
      : '';

    if (isWrite) {
      if (writeLock[key]) {
        throw new Error('操作正在处理中，请勿重复提交');
      }
      writeLock[key] = true;
    }

    // 在途请求计数：切换门店时用它判断"该门店的数据是否真的都加载完了"
    state.pending = (state.pending || 0) + 1;
    try {
      return await sendRequest(path, o, method);
    } finally {
      state.pending = Math.max(0, (state.pending || 1) - 1);
      // 留一个很短的冷却窗：请求刚返回、界面还没重绘时的那一次双击也要挡住
      if (isWrite) {
        setTimeout(function () { delete writeLock[key]; }, WRITE_COOLDOWN_MS);
      }
    }
  }

  async function sendRequest(path, o, method, attempt) {
    const tryNo = attempt || 0;
    const headers = { 'Content-Type': 'application/json' };
    if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
    const tenant = o.tenant !== undefined ? o.tenant : state.tenantId;
    if (tenant) headers['X-Tenant-Id'] = String(tenant);

    let res;
    try {
      res = await fetch(API + path, {
        method: method,
        headers: headers,
        body: o.body ? JSON.stringify(o.body) : undefined,
      });
    } catch (e) {
      // R6-P2-15：读请求遇到网络抖动自动重试 2 次（退避 300ms / 700ms），仍失败给可操作提示
      if (method === 'GET' && tryNo < 2) {
        await new Promise(function (r) { setTimeout(r, tryNo === 0 ? 300 : 700); });
        return sendRequest(path, o, method, tryNo + 1);
      }
      throw new Error('无法连接后端服务，请检查网络后点击重试（' + (API || '同域') + '）');
    }

    // 502/503/504 网关抖动：读请求自动重试，写请求不自动重发避免重复提交
    if (method === 'GET' && (res.status === 502 || res.status === 503 || res.status === 504)) {
      if (tryNo < 2) {
        await new Promise(function (r) { setTimeout(r, tryNo === 0 ? 400 : 900); });
        return sendRequest(path, o, method, tryNo + 1);
      }
      throw new Error('服务暂时不可用（HTTP ' + res.status + '），已自动重试 2 次仍未成功，请稍后点击重试');
    }

    // 滑动会话：后端在令牌快过期时会续签一张，放在响应头里，这里直接替换本地令牌。
    // 不影响本次请求结果，只是把"下次还能不能进"这个问题提前解决掉
    var refreshed = res.headers.get('X-Refresh-Token');
    if (refreshed) {
      state.token = refreshed;
      localStorage.setItem(TOKEN_KEY, refreshed);
    }

    let payload = null;
    const text = await res.text();
    if (text) {
      try { payload = JSON.parse(text); } catch (e) { payload = null; }
    }

    if (res.status === 401) {
      clearSession();
      // 用后端给的原因（单点登录顶下线 / 令牌过期 / 账号停用），比前端一律
      // 说"账号可能已在其他设备登录"准确；后端没给才回退到通用文案
      showLogin((payload && payload.message) || '登录已过期，请重新登录');
      throw new Error('登录已失效');
    }

    if (!res.ok || (payload && payload.code !== 0)) {
      const msg = (payload && payload.message) || ('请求失败（HTTP ' + res.status + '）');
      // 带上业务码：调用方需要按码分支处理（如建档撞手机号时弹二次确认），
      // 只拿一句话没法判断该重试还是该改输入
      const err = new Error(msg);
      err.code = payload ? payload.code : 0;
      err.status = res.status;
      throw err;
    }
    return payload ? payload.data : null;
  }

  /**
   * 影像上传走 multipart，不能套 api() 的 JSON 封装。
   * 错误处理与 api() 保持一致：401 视为会话失效直接回登录页。
   */
  async function uploadApi(path, formData) {
    // P2-6：上传此前绕过了 writeLock，连点会重复提交；这里与 api() 收口到同一套防重逻辑。
    const key = 'POST ' + path;
    if (writeLock[key]) throw new Error('上传正在处理中，请勿重复提交');
    writeLock[key] = true;
    state.pending = (state.pending || 0) + 1;
    try {
      return await uploadApiInner(path, formData);
    } finally {
      state.pending = Math.max(0, (state.pending || 1) - 1);
      setTimeout(function () { delete writeLock[key]; }, WRITE_COOLDOWN_MS);
    }
  }

  async function uploadApiInner(path, formData) {
    const headers = {};
    if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
    if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
    let res;
    try {
      res = await fetch(API + path, { method: 'POST', headers: headers, body: formData });
    } catch (e) {
      throw new Error('无法连接后端服务，请确认服务已启动');
    }
    // P2-6：上传此前忽略 X-Refresh-Token，长时间开着页面传附件/影像时令牌滑动续签失效。
    var refreshed = res.headers.get('X-Refresh-Token');
    if (refreshed) {
      state.token = refreshed;
      localStorage.setItem(TOKEN_KEY, refreshed);
    }
    if (res.status === 401) {
      clearSession();
      showLogin('登录已失效，请重新登录');
      throw new Error('登录已失效');
    }
    let payload = null;
    const text = await res.text();
    if (text) { try { payload = JSON.parse(text); } catch (e) { payload = null; } }
    if (!res.ok || (payload && payload.code !== 0)) {
      // 413 通常来自 nginx，响应体是 HTML，只能自己翻译
      const fallback = res.status === 413
        ? '文件太大，上传被网关拒绝，请压缩后重试'
        : ('上传失败（HTTP ' + res.status + '）');
      throw new Error((payload && payload.message) || fallback);
    }
    return payload ? payload.data : null;
  }

  // ==================== 工具 ====================

  function esc(v) {
    if (v === null || v === undefined) return '';
    return String(v).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  // 大陆手机号统一校验：11 位、1 开头、第二位 3-9。返回错误文案，空串表示通过
  var PHONE_RE = /^1[3-9]\d{9}$/;

  function phoneError(id, required) {
    var el = document.getElementById(id);
    var value = el ? el.value.trim() : '';
    if (!value) return required ? '手机号必填' : '';
    return PHONE_RE.test(value) ? '' : '手机号格式不正确，请输入 11 位大陆手机号';
  }

  /** 请求期间锁住触发按钮，失败时恢复，避免用户以为没点上而反复点 */
  function lockBtn(btn, text) {
    if (!btn || !btn.dataset) return;
    // 已经在 loading 的按钮不要再覆盖 label：否则解锁时会把"刷新中…"当成原文恢复。
    // 连点两下 refresh 就是这条路径。
    if (!btn.disabled) {
      btn.dataset.label = btn.textContent;
      btn.disabled = true;
    }
    btn.textContent = text || '处理中…';
  }

  function unlockBtn(btn) {
    if (!btn || !btn.dataset || !btn.dataset.label) return;
    btn.disabled = false;
    btn.textContent = btn.dataset.label;
  }

  /**
   * 给按钮套一层 loading，并保证 loading 至少显示 minMs。
   * <p>
   * 本地接口 30ms 就返回时，按钮"闪"一下等于没有反馈——这正是用户反馈
   * "点了刷新没反应"的真实原因（请求确实发了，但看不见）。600ms 是刚好
   * 能让人确认"点上了"的最短时间，再长就成了拖沓。
   */
  async function withBtnLoading(btn, text, task, minMs) {
    const started = Date.now();
    if (btn) {
      lockBtn(btn, text || '处理中…');
      btn.classList.add('is-loading');
    }
    try {
      return await task();
    } finally {
      if (btn) {
        const wait = Math.max(0, (minMs || 600) - (Date.now() - started));
        setTimeout(function () {
          btn.classList.remove('is-loading');
          unlockBtn(btn);
        }, wait);
      }
    }
  }

  function has(perm) {
    return !!(state.me && state.me.permissions && state.me.permissions.indexOf(perm) >= 0);
  }

  function money(v) {
    if (v === null || v === undefined || v === '') return '—';
    return '¥' + Number(v).toLocaleString('zh-CN');
  }

  var uxBannerActions = [];
  window.__uxBannerAct = function (i) {
    var fn = uxBannerActions[i];
    if (typeof fn === 'function') { fn(); }
  };
  function banner(type, text, opts) {
    const slot = document.getElementById('bannerSlot');
    if (!slot) return;
    if (!text) {
      slot.innerHTML = '';
      slot.setAttribute('aria-live', 'polite');
      uxBannerActions = [];
      return;
    }
    const o = opts || {};
    const isAlert = type === 'danger' || type === 'warn';
    slot.setAttribute('aria-live', isAlert ? 'assertive' : 'polite');
    slot.setAttribute('role', isAlert ? 'alert' : 'status');
    uxBannerActions = [];
    let acts = '';
    const addAct = function (label, fn) {
      const idx = uxBannerActions.length;
      uxBannerActions.push(fn);
      acts += '<button type="button" onclick="__uxBannerAct(' + idx + ')">' + esc(label) + '</button>';
    };
    if (o.actionLabel && typeof o.onAction === 'function') addAct(o.actionLabel, o.onAction);
    if (o.retryFn) addAct('重试', o.retryFn);
    if (o.secondLabel && typeof o.secondAction === 'function') addAct(o.secondLabel, o.secondAction);
    if (o.closable !== false && !isAlert) addAct('关闭', function () { banner('info', ''); });
    slot.innerHTML = '<div class="banner banner-' + type + '"><div class="banner-text">' + esc(text) + '</div>'
      + (acts ? '<div class="banner-actions">' + acts + '</div>' : '') + '</div>';
  }

  function statusTag(text) {
    let cls = 'tag-green';
    if (/到期|停用|下线|已结束|封顶|逾期|未订阅/.test(text)) cls = 'tag-red';
    else if (/还剩|即将/.test(text)) cls = 'tag-amber';
    else if (/未配置|未开始/.test(text)) cls = 'tag-gray';
    return '<span class="tag ' + cls + '">' + esc(text) + '</span>';
  }

  function fmtTime(v) {
    if (!v) return '从未登录';
    return String(v).replace('T', ' ').substring(0, 16);
  }

  // ==================== 登录 ====================

  /**
   * 收起首屏占位层。console.html 的内联脚本在"本地有令牌"时给 html 加了
   * boot-pending，此时登录页被 CSS 压住不渲染；鉴权结果一回来就摘掉。
   */
  function endBoot() {
    document.documentElement.classList.remove('boot-pending');
  }

  function showLogin(message) {
    endBoot();
    document.getElementById('loginView').style.display = 'flex';
    document.getElementById('appView').style.display = 'none';
    document.getElementById('loginNotice').style.display = 'none';
    const box = document.getElementById('loginError');
    if (message) { box.textContent = message; box.style.display = 'block'; }
    else { box.style.display = 'none'; }
    // 演示账号只在本地开发或显式 ?demo=1 时展示；正式域名上不暴露任何初始口令。
    const demo = document.getElementById('demoAccounts');
    if (demo) {
      const local = location.hostname === 'localhost' || location.hostname === '127.0.0.1';
      const forced = new URLSearchParams(location.search).get('demo') === '1';
      demo.style.display = (local || forced) ? '' : 'none';
    }
    // 官网「用体验账号进入」：带 ?demo=1 打开时自动带入体验账号
    if (new URLSearchParams(location.search).get('demo') === '1' && !state.token && window.demoLogin) {
      window.demoLogin();
    }
  }

  function clearSession() {
    state.token = '';
    state.me = null;
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(TENANT_KEY);
  }

  // ==================== 找回密码（短信验证码） ====================
  // 三步：账号 → 验证码 → 新密码。不把密码放进短信，改由用户自己设置，
  // 也避免"知道对方账号就能把对方顶下线"。

  var fp = { account: '', ticket: '', timer: null };

  window.openForgot = async function () {
    var accountBox = document.getElementById('fpAccount');
    if (!accountBox.value) {
      accountBox.value = document.getElementById('username').value.trim();
    }
    fpReset();
    document.getElementById('fpMask').classList.add('open');
    // P1-20：打开弹窗即判定短信通道。不可用直接显示替代方案，不让用户填完账号才发现走不通。
    try {
      var st = await api('/api/v1/auth/forgot-password/status', { tenant: null });
      if (st && st.smsReady === false) {
        document.getElementById('fpSteps').style.display = 'none';
        document.getElementById('fpStep1').style.display = 'none';
        document.getElementById('fpStep2').style.display = 'none';
        document.getElementById('fpStep3').style.display = 'none';
        document.getElementById('fpUnavailable').style.display = 'block';
        return;
      }
    } catch (e) { /* 状态接口异常时不阻断，退回原流程由 fpStart 再判一次 */ }
    document.getElementById('fpUnavailable').style.display = 'none';
    document.getElementById('fpSteps').style.display = '';
    fpStep(1);
    accountBox.focus();
  };

  window.closeForgot = function () {
    document.getElementById('fpMask').classList.remove('open');
    clearInterval(fp.timer);
    fp.timer = null;
  };

  function fpReset() {
    fp.account = '';
    fp.ticket = '';
    clearInterval(fp.timer);
    fp.timer = null;
    ['fpCode', 'fpNewPwd', 'fpNewPwd2'].forEach(function (id) {
      document.getElementById(id).value = '';
    });
    document.getElementById('fpResendBtn').disabled = false;
    document.getElementById('fpResendRow').style.display = '';
    fpMessage(1, '');
    fpMessage(2, '');
    fpMessage(3, '');
    document.getElementById('fpCount').textContent = '';
    fpStep(1);
  }

  function fpStep(step) {
    [1, 2, 3].forEach(function (i) {
      document.getElementById('fpStep' + i).style.display = i === step ? 'block' : 'none';
    });
    var chips = document.querySelectorAll('#fpSteps .fp-step');
    for (var i = 0; i < chips.length; i++) {
      var n = Number(chips[i].getAttribute('data-step'));
      chips[i].classList.toggle('active', n === step);
      chips[i].classList.toggle('done', n < step);
    }
    if (step === 2) document.getElementById('fpCode').focus();
    if (step === 3) document.getElementById('fpNewPwd').focus();
  }

  function fpMessage(step, text, ok) {
    var box = document.getElementById('fpMsg' + step);
    box.textContent = text || '';
    box.className = text ? ('fp-msg ' + (ok ? 'ok' : 'err')) : 'fp-msg';
  }

  function fpBusy(btn, busyLabel, normalLabel, busy) {
    btn.disabled = busy;
    btn.textContent = busy ? busyLabel : normalLabel;
  }

  window.fpBack = function () {
    fpStep(1);
  };

  window.fpStart = async function (resend) {
    var account = (resend ? fp.account : document.getElementById('fpAccount').value).trim();
    if (!account) {
      fpMessage(1, '请输入登录账号或手机号', false);
      document.getElementById('fpAccount').focus();
      return;
    }
    // 纯数字输入按手机号对待，先拦下明显错误的号码；含字母的仍按登录名处理
    if (/^\d+$/.test(account) && !PHONE_RE.test(account)) {
      fpMessage(1, '手机号格式不正确，请输入 11 位大陆手机号', false);
      document.getElementById('fpAccount').focus();
      return;
    }
    var btn = document.getElementById(resend ? 'fpResendBtn' : 'fpBtn1');
    var label = resend ? '重新发送' : '获取验证码';
    fpBusy(btn, '发送中…', label, true);
    var data = null;
    try {
      data = await api('/api/v1/auth/forgot-password', {
        method: 'POST',
        tenant: null,
        body: { account: account },
      });
    } catch (e) {
      fpMessage(resend ? 2 : 1, e.message, false);
    } finally {
      fpBusy(btn, '', label, false);
    }
    if (!data) return;

    // 短信通道没接入时如实告知并停在第一步：把客户带进一个永远走不通的第二步只会更糟
    if (data.smsReady === false) {
      fpMessage(1, '短信通道尚未开通，请联系平台管理员重置密码', false);
      return;
    }
    fp.account = account;
    fpStep(2);
    fpMessage(2, data.message || '验证码已发送，请查收短信', true);
    fpCountdown(Number(data.retryAfter || 60));
  };

  /** 重发倒计时：后端限制了 60 秒冷却，这里只是让用户看得见 */
  function fpCountdown(seconds) {
    clearInterval(fp.timer);
    var left = Math.max(0, Math.round(seconds));
    var btn = document.getElementById('fpResendBtn');
    var label = document.getElementById('fpCount');
    function tick() {
      btn.disabled = left > 0;
      label.textContent = left > 0 ? left + ' 秒后可重发' : '';
      if (left <= 0) {
        clearInterval(fp.timer);
        fp.timer = null;
        return;
      }
      left--;
    }
    tick();
    if (left > 0) fp.timer = setInterval(tick, 1000);
  }

  window.fpVerify = async function () {
    var code = document.getElementById('fpCode').value.trim();
    if (!/^\d{6}$/.test(code)) {
      fpMessage(2, '请输入 6 位数字验证码', false);
      document.getElementById('fpCode').focus();
      return;
    }
    var btn = document.getElementById('fpBtn2');
    fpBusy(btn, '校验中…', '下一步', true);
    try {
      var data = await api('/api/v1/auth/forgot-password/verify', {
        method: 'POST',
        tenant: null,
        body: { account: fp.account, code: code },
      });
      if (!data || !data.ticket) {
        throw new Error('校验未通过，请重新获取验证码');
      }
      fp.ticket = data.ticket;
      clearInterval(fp.timer);
      fp.timer = null;
      fpStep(3);
      fpMessage(3, '');
    } catch (e) {
      fpMessage(2, e.message, false);
    } finally {
      fpBusy(btn, '', '下一步', false);
    }
  };

  window.fpCommit = async function () {
    var pwd = document.getElementById('fpNewPwd').value;
    var again = document.getElementById('fpNewPwd2').value;
    if (pwd.length < 8 || !/[A-Za-z]/.test(pwd) || !/\d/.test(pwd)) {
      fpMessage(3, '密码至少 8 位，且同时包含字母和数字', false);
      return;
    }
    if (pwd !== again) {
      fpMessage(3, '两次输入的新密码不一致', false);
      return;
    }
    var btn = document.getElementById('fpBtn3');
    fpBusy(btn, '保存中…', '保存新密码', true);
    try {
      await api('/api/v1/auth/forgot-password/commit', {
        method: 'POST',
        tenant: null,
        body: { ticket: fp.ticket, newPassword: pwd },
      });
      var account = fp.account;
      closeForgot();
      document.getElementById('username').value = account;
      document.getElementById('password').value = '';
      document.getElementById('password').focus();
      showLoginResult('密码已重置，请用新密码登录', true);
    } catch (e) {
      fpMessage(3, e.message, false);
    } finally {
      fpBusy(btn, '', '保存新密码', false);
    }
  };

  /** 登录页提示条：ok=true 用蓝色提示，false 用红色错误 */
  function showLoginResult(text, ok) {
    var notice = document.getElementById('loginNotice');
    var err = document.getElementById('loginError');
    if (ok) {
      err.style.display = 'none';
      notice.textContent = text;
      notice.style.display = 'block';
    } else {
      notice.style.display = 'none';
      err.textContent = text;
      err.style.display = 'block';
    }
  }

  // 弹窗内回车直接走当前步骤，省得每次都去点按钮
  document.getElementById('fpMask').addEventListener('keydown', function (e) {
    if (e.key !== 'Enter') return;
    e.preventDefault();
    for (var i = 1; i <= 3; i++) {
      if (document.getElementById('fpStep' + i).style.display !== 'none') {
        if (i === 1) fpStart();
        else if (i === 2) fpVerify();
        else fpCommit();
        return;
      }
    }
  });

  window.doLogin = async function (event) {
    event.preventDefault();
    const btn = document.getElementById('loginBtn');
    const err = document.getElementById('loginError');
    err.style.display = 'none';
    document.getElementById('loginNotice').style.display = 'none';
    btn.disabled = true;
    btn.textContent = '登录中…';
    try {
      const data = await api('/api/v1/auth/login', {
        method: 'POST',
        tenant: null,
        body: {
          username: document.getElementById('username').value.trim(),
          password: document.getElementById('password').value,
        },
      });
      await applyLogin(data);
    } catch (e) {
      err.textContent = e.message;
      err.style.display = 'block';
    } finally {
      btn.disabled = false;
      btn.textContent = '登录';
    }
    return false;
  };

  /** 登录成功后的统一落点：账号密码登录与官网体验登录共用 */
  async function applyLogin(data) {
    state.token = data.token;
    localStorage.setItem(TOKEN_KEY, data.token);
    state.me = data;
    // 每次重新登录都回到默认页、菜单默认全收起；刷新页面才保留原状态
    localStorage.removeItem(PAGE_KEY);
    localStorage.removeItem(NAV_GROUP_KEY);
    state.currentPage = 'merchants';
    // 默认选中第一家门店：客户最常见的场景就是只有一家
    const first = data.tenants && data.tenants[0];
    state.tenantId = first ? String(first.id) : null;
    if (state.tenantId) localStorage.setItem(TENANT_KEY, state.tenantId);

    document.getElementById('loginView').style.display = 'none';
    document.getElementById('appView').style.display = 'flex';
    await refreshMe();
    if (window.uxLoadPrefs) { try { await window.uxLoadPrefs(); } catch (e) { /* 偏好失败不挡登录 */ } }
    enterShell();

    if (data.mustChangePassword) {
      forceChangePassword();
    }
  }

  /**
   * 官网「在线体验」入口：带着 ?demo=1 打开后台时，直接用体验账号进入，不需要顾客输入账号密码。
   * 体验账号的密码由平台维护，登录后也不能修改；多人同时体验互不影响。
   */
  window.demoLogin = async function () {
    var err = document.getElementById('loginError');
    // 只自动进入一次：之后的退出登录、登录过期不再被这个参数拉回来
    if (history.replaceState) history.replaceState(null, '', location.pathname + location.hash);
    try {
      var data = await api('/api/v1/auth/demo-login', { method: 'POST', tenant: null });
      await applyLogin(data);
      if (window.uxToast) window.uxToast('已用体验账号进入，可以随意体验');
      return true;
    } catch (e) {
      if (err) { err.textContent = '体验账号暂时无法进入：' + (e.message || '') + '。也可以用账号密码手动登录。'; err.style.display = 'block'; }
      return false;
    }
  };

  window.logout = function (skipConfirm) {
    if (!skipConfirm && !confirm('退出登录？下次进入需要重新输入账号密码。')) {
      return;
    }
    // 通知后端清空会话，令牌立即失效；即使请求失败也照常退出本地
    if (state.token) {
      fetch(API + '/api/v1/auth/logout', {
        method: 'POST',
        headers: { 'Authorization': 'Bearer ' + state.token },
      }).catch(function () {});
    }
    clearSession();
    // R7-P1-3：退出登录即清除本机的建档草稿（共用前台电脑场景）
    if (window.uxPatientDraftClear) {
      try { window.uxPatientDraftClear(); } catch (e) { /* ignore */ }
    }
    location.reload();
  };

  /**
   * 刷新登录态。返回值告诉调用方"到底为什么没拿到用户信息"，不要一律当登录过期：
   *   ok      正常拿到
   *   expired 令牌失效（api() 已统一清会话并切登录页）
   *   offline 连不上后端（服务没起 / 端口不对），跟账号密码无关
   *   failed  其他失败（如门店鉴权、后端 500）
   */
  const OFFLINE_PREFIX = '无法连接后端服务';

  function isOffline(e) {
    return !!e && String(e.message || '').indexOf(OFFLINE_PREFIX) === 0;
  }

  async function refreshMe() {
    try {
      state.me = await api('/api/v1/auth/me');
      normalizeTenantSelection();
      return 'ok';
    } catch (e) {
      // 401 已由 api() 统一清理登录态并切到登录页，这里不再重复告警
      if (e && e.message === '登录已失效') {
        return 'expired';
      }
      // 连不上后端时不必再试：两次结果必然一样，早点把真实原因交给调用方
      if (isOffline(e)) {
        return 'offline';
      }
      // 本地记住的门店可能已被停用或取消授权：先不带门店拉一次拿可用门店，
      // 修正后再重试，避免一个过期的 localStorage 门店号把用户踢回登录页
      try {
        state.me = await api('/api/v1/auth/me', { tenant: null });
      } catch (e2) {
        console.warn('刷新登录态失败', e2);
        return isOffline(e2) ? 'offline' : 'failed';
      }
      normalizeTenantSelection();
      if (state.tenantId) {
        try {
          state.me = await api('/api/v1/auth/me');
        } catch (e3) {
          console.warn('按门店刷新登录态失败', e3);
        }
      }
      return 'ok';
    }
  }

  /** 校正本地记住的门店：为空时选第一家，失效时回退到第一家可用门店 */
  function normalizeTenantSelection() {
    if (!state.me) return;
    const tenants = state.me.tenants || [];
    if (!state.tenantId && tenants.length) {
      state.tenantId = String(tenants[0].id);
      localStorage.setItem(TENANT_KEY, state.tenantId);
    }
    if (state.tenantId && !tenants.some(function (t) { return sameTenant(t.id, state.tenantId); })) {
      state.tenantId = tenants.length ? String(tenants[0].id) : null;
      if (state.tenantId) {
        localStorage.setItem(TENANT_KEY, state.tenantId);
      } else {
        localStorage.removeItem(TENANT_KEY);
      }
    }
  }

  // ==================== 布局 ====================

  function enterShell() {
    const me = state.me;
    const user = me.user || {};
    const roleText = user.userType === 'PLATFORM' ? '平台管理员' : roleLabel(currentRole());

    document.getElementById('topUserName').textContent = user.displayName || user.username;
    document.getElementById('topUserRole').textContent = roleText;
    document.getElementById('sideUserName').textContent = user.displayName || user.username;
    document.getElementById('sideUserRole').textContent = roleText;
    document.getElementById('avatarText').textContent = (user.displayName || user.username || '?').substring(0, 1);

    // 菜单由后端下发（sys_permission + 角色授权），前端不硬编码角色，也不硬编码可见性
    // 顺序同样以后台下发的 sort 为准，先重排再按可见性显示
    applyNavOrder();
    const menuPaths = (state.me.menus || []).map(function (m) { return m.path; });
    document.querySelectorAll('#navList .nav-item').forEach(function (item) {
      const perm = item.getAttribute('data-perm');
      const page = item.getAttribute('data-page');
      let visible = has(perm);
      if (menuPaths.length) {
        visible = visible && menuPaths.indexOf(page) >= 0;
      }
      // 上手教程做兜底：有权限但后端菜单漏配时，也不能让新客户找不到引导
      // 若后台把教程菜单隐藏了（权限点被停用），这里不再强行显示
      if (page === 'tutorial' && has(perm)) {
        visible = true;
      }
      item.style.display = visible ? 'flex' : 'none';
    });
    applyNavGroups();

    renderStoreSelect();

    bindNav();
    applyPermissionUI();

    const visible = Array.prototype.filter.call(
      document.querySelectorAll('#navList .nav-item'),
      function (i) { return i.style.display !== 'none'; });
    const keep = state.currentPage && visible.some(function (i) {
      return i.getAttribute('data-page') === state.currentPage;
    });

    // .active 只在 switchPage 里设置，所以只要当前没有激活页面就必须走一次，
    // 否则登录后会出现"顶栏正常、内容空白"（手机上尤其明显，因为看不到侧边栏）
    const hasActive = !!document.querySelector('.page.active');
    if (visible.length && (!hasActive || !keep)) {
      // 登录/刷新进入时保持菜单默认收起，不因当前页自动展开分组
      switchPage(keep ? state.currentPage : visible[0].getAttribute('data-page'), { expand: false });
    } else if (!visible.length) {
      // 一个菜单都没有：给出明确提示，而不是留一片空白
      document.querySelectorAll('.page').forEach(function (p) { p.classList.remove('active'); });
      banner('warn', '当前账号还没有可访问的菜单，请联系管理员为你开通权限。');
    }

    // v23 AI 助理入口：与其他菜单一样按后端下发的权限显隐
    const aiBtn = document.getElementById('aiAssistantBtn');
    if (aiBtn) { aiBtn.style.display = has('assistant:view') ? '' : 'none'; }

    syncDatePlaceholders();
  }

  /**
   * 侧边栏顺序按后端菜单的 sort 排列。
   * 后端菜单只包含当前角色可见的项，没下发的（如余额兜底的教程）保持原有相对位置排在后面。
   */
  function applyNavOrder() {
    const nav = document.getElementById('navList');
    if (!nav) return;
    // 二级菜单分组后，只能在组内排序；把 item 直接 appendChild 到 nav 会拆散分组
    const groups = Array.prototype.slice.call(nav.querySelectorAll('.nav-group-body'));
    groups.forEach(function (body) {
      const items = Array.prototype.slice.call(body.querySelectorAll('.nav-item'));
      if (!items.length) return;
      const byPage = {};
      items.forEach(function (item) { byPage[item.getAttribute('data-page')] = item; });
      const ordered = [];
      const used = {};
      (state.me.menus || []).forEach(function (m) {
        const item = byPage[m.path];
        if (item && !used[m.path]) { ordered.push(item); used[m.path] = true; }
      });
      items.forEach(function (item) {
        const page = item.getAttribute('data-page');
        if (!used[page]) { ordered.push(item); used[page] = true; }
      });
      ordered.forEach(function (item) { body.appendChild(item); });
    });
  }

  // ---- 二级菜单折叠状态 ----
  const NAV_GROUP_KEY = 'chiyu.nav.groups.v1';

  function navGroupState() {
    try {
      return JSON.parse(localStorage.getItem(NAV_GROUP_KEY)) || {};
    } catch (e) {
      return {};
    }
  }

  function saveNavGroupState(next) {
    try {
      localStorage.setItem(NAV_GROUP_KEY, JSON.stringify(next));
    } catch (e) {
      // 隐私模式禁用存储时忽略，仅本次会话生效
    }
  }

  /**
   * 分组默认全部收起：登录后侧边栏只显示一级分组，点开才展开。
   * 用户手动展开/收起的状态按分组记在本地，刷新页面保持不变。
   */
  function applyNavGroups() {
    const nav = document.getElementById('navList');
    if (!nav) return;
    const saved = navGroupState();
    const groups = Array.prototype.slice.call(nav.querySelectorAll('.nav-group'));
    groups.forEach(function (group) {
      const hasVisible = Array.prototype.some.call(group.querySelectorAll('.nav-item'), function (item) {
        return item.style.display !== 'none';
      });
      group.style.display = hasVisible ? '' : 'none';
      if (!hasVisible) return;
      const key = group.getAttribute('data-group');
      // 默认展开：后台首次进入若只看到 6 行分组名、看不到任何菜单，
      // 新用户会以为功能没开通。用户手动折叠后仍按本地记忆还原。
      const collapsed = Object.prototype.hasOwnProperty.call(saved, key) ? !!saved[key] : false;
      group.classList.toggle('collapsed', collapsed);
    });
  }

  function expandNavGroupOf(page) {
    const nav = document.getElementById('navList');
    if (!nav) return;
    const item = nav.querySelector('.nav-item[data-page="' + page + '"]');
    const group = item && item.closest ? item.closest('.nav-group') : null;
    if (group) {
      group.style.display = '';
      group.classList.remove('collapsed');
    }
  }

  window.toggleNavGroup = function (head) {
    const group = head && head.parentNode;
    if (!group || !group.classList.contains('nav-group')) return;
    const collapsed = !group.classList.contains('collapsed');
    group.classList.toggle('collapsed', collapsed);
    const saved = navGroupState();
    saved[group.getAttribute('data-group')] = collapsed;
    saveNavGroupState(saved);
  };

  /** 移动端抽屉：窄屏侧边栏默认收起，点汉堡滑出，点菜单/遮罩收起 */
  window.toggleNav = function (force) {
    const sidebar = document.querySelector('.sidebar');
    const backdrop = document.getElementById('navBackdrop');
    if (!sidebar) {
      return;
    }
    const open = typeof force === 'boolean' ? force : !sidebar.classList.contains('open');
    sidebar.classList.toggle('open', open);
    if (backdrop) {
      backdrop.classList.toggle('show', open);
    }
    document.body.classList.toggle('nav-open', open);
  };

  // 拉宽到桌面尺寸时自动收起抽屉，避免遮罩残留
  window.addEventListener('resize', function () {
    if (window.innerWidth > 820) {
      window.toggleNav(false);
    }
  });

  /** 侧边栏导航绑定：事件委托，只绑一次，避免重复触发 */
  function bindNav() {
    if (state.navBound) {
      return;
    }
    const nav = document.getElementById('navList');
    if (!nav) {
      return;
    }
    nav.addEventListener('click', function (event) {
      const head = event.target.closest ? event.target.closest('.nav-group-head') : null;
      if (head) {
        window.toggleNavGroup(head);
        return;
      }
      const item = event.target.closest ? event.target.closest('.nav-item') : null;
      if (!item) {
        return;
      }
      const page = item.getAttribute('data-page');
      if (!page || item.style.display === 'none') {
        return;
      }
      // 已在该页面时不重复加载：防止连点导致重复请求与列表闪烁
      if (state.currentPage === page) {
        window.toggleNav(false);
        return;
      }
      switchPage(page);
      window.toggleNav(false);
    });
    state.navBound = true;
  }

  function currentRole() {
    const t = (state.me.tenants || []).filter(function (x) { return sameTenant(x.id, state.tenantId); })[0];
    if (t) return t.roleCode;
    if (state.me.user && state.me.user.userType === 'PLATFORM') return 'PLATFORM_ADMIN';
    return '';
  }

  function roleLabel(code) {
    if (code === 'PLATFORM_ADMIN') return '平台管理员';
    if (code === 'TENANT_ADMIN') return '商户管理员';
    if (code === 'STAFF') return '门店员工';
    return '—';
  }

  /**
   * 门店 ID 必须降级比较：后端对短 ID 下发数字（1001），对 19 位雪花 ID 下发字符串，
   * 而 localStorage 里一律存字符串。用 === 比较会把"刚选中的门店"判成不存在，
   * normalizeTenantSelection 随即回退到第一家门店 —— 外在表现就是「切换门店点了没反应」。
   */
  function sameTenant(a, b) {
    if (a === null || a === undefined || b === null || b === undefined) return false;
    return String(a) === String(b);
  }

  function renderStoreSelect() {
    const sel = document.getElementById('storeSelect');
    const tenants = state.me.tenants || [];
    if (!tenants.length) {
      sel.innerHTML = '<option>无可选门店</option>';
      sel.disabled = true;
      return;
    }
    sel.disabled = tenants.length === 1;
    sel.innerHTML = tenants.map(function (t) {
      const mark = t.serviceUsable ? '' : '（' + (t.statusText || '不可用') + '）';
      return '<option value="' + t.id + '"' + (sameTenant(t.id, state.tenantId) ? ' selected' : '') + '>'
        + esc(t.name + mark) + '</option>';
    }).join('');
  }

  /**
   * 切门店必须把「按门店缓存过的东西」全部作废，否则页面会继续用上一家门店的
   * 患者 / 病历 / 门店列表 / 订阅状态，看起来就是"切了没反应"。
   * state.loading 一并清空：各页 load 都有 600ms 防连点标记，不清会拦掉切换后的首次加载。
   */
  function clearTenantCaches() {
    CLINIC.patients = [];
    CLINIC.records = [];
    CLINIC.bills = [];
    CLINIC.tags = [];
    CLINIC_V22.templates = [];
    // 医生档案也是按门店的：排班、预约弹窗里如果留着上一家门店的医生，就会挂错人
    OPS_DOCTORS = [];
    state.stores = [];
    state.marketing = [];
    state.subscriptions = null;
    state.aiUsageMonth = '';
    state.detailMerchantId = null;
    state.loading = {};
    // P1-16：以下缓存此前未清——切店后椅位下拉、价目表、模板列表会残留上一家门店数据。
    if (typeof SCHED !== 'undefined' && SCHED) {
      SCHED.chairs = [];
      SCHED.chairView = null;
      SCHED.appts = [];
      SCHED.monthAppts = [];
      SCHED.shifts = [];
      SCHED.cal = [];
      SCHED.templates = [];
    }
    if (state.chargeItems !== undefined) state.chargeItems = null;
    if (typeof TPL !== 'undefined' && TPL) {
      TPL.charges = [];
      TPL.combos = [];
      TPL.prints = [];
      TPL.comboLines = [];
    }
    // AI 对话历史里带着上一家门店的报表图，切店后必须清空，否则老板会把两家店的数据混着看。
    var aiChat = document.getElementById('aiChat');
    if (aiChat) {
      aiChat.innerHTML = '<div class="ai-empty">已切换门店，输入问题开始新的分析</div>';
      aiChat.scrollTop = 0;
    }
    if (typeof AI !== 'undefined' && AI) {
      AI.last = null;
      AI.view = 'chart';
      AI.loading = false;
      // P1-15：Key 状态与推荐问题按门店缓存，切店后强制重新拉取。
      AI.hintsLoaded = false;
      AI.llm = null;
      var aiHints = document.getElementById('aiHints');
      if (aiHints) aiHints.innerHTML = '';
    }
  }

  function showStoreMask(name) {
    const mask = document.getElementById('storeMask');
    if (!mask) return;
    const label = document.getElementById('storeMaskName');
    if (label) label.textContent = name || '该门店';
    mask.classList.add('show');
    mask.setAttribute('aria-hidden', 'false');
  }

  function hideStoreMask() {
    const mask = document.getElementById('storeMask');
    if (!mask) return;
    mask.classList.remove('show');
    mask.setAttribute('aria-hidden', 'true');
  }

  /**
   * 等所有在途请求结束（切店后各页面是并发发起请求的，没有统一的 Promise）。
   * 连续 260ms 无新请求才算稳定，避免"第一波返回到第二波发出"的空档提前收遮罩。
   */
  function waitRequestsIdle(timeoutMs) {
    const deadline = Date.now() + (timeoutMs || 12000);
    let idleSince = 0;
    return new Promise(function (resolve) {
      (function tick() {
        if (!state.pending) {
          if (!idleSince) idleSince = Date.now();
          if (Date.now() - idleSince >= 260) { resolve(true); return; }
        } else {
          idleSince = 0;
        }
        if (Date.now() >= deadline) { resolve(false); return; }
        setTimeout(tick, 100);
      })();
    });
  }

  window.switchStore = async function () {
    const sel = document.getElementById('storeSelect');
    const next = sel && sel.value ? String(sel.value) : '';
    if (!next) return;
    // 选中项没变（键盘上下切回原值）不算切换，避免白跑一遍全量加载
    if (String(state.tenantId) === next) { renderStoreSelect(); return; }

    const opt = sel.options[sel.selectedIndex];
    // 选项文案可能带「（不可用）」后缀，遮罩里只留门店名
    const name = opt ? String(opt.textContent).replace(/（[^）]*）\s*$/, '').trim() : next;

    state.tenantId = next;
    try { localStorage.setItem(TENANT_KEY, String(next)); } catch (e) { /* 隐私模式忽略 */ }

    showStoreMask(name);
    clearTenantCaches();
    // 先让浏览器把遮罩画出来，再往下做同步重绘，否则遮罩可能和整屏刷新一起出现
    await new Promise(function (r) { setTimeout(r, 60); });

    try {
      const st = await refreshMe();
      if (st === 'expired') { return; }
      if (st === 'offline') {
        banner('warn', '网络不可用，暂时无法加载「' + name + '」的数据');
        return;
      }
      renderStoreSelect();
      // 摘掉 active，逼 enterShell 完整走一次 switchPage：它默认"当前页还在就不重新加载"，
      // 而切店恰恰必须重载当前页。
      document.querySelectorAll('.page').forEach(function (p) { p.classList.remove('active'); });
      enterShell();
      const settled = await waitRequestsIdle(12000);
      if (settled) {
        banner('info', '已切换到「' + name + '」，数据已刷新');
      } else {
        banner('warn', '已切换到「' + name + '」，部分数据加载较慢，可稍后点页面上的「刷新」再试');
      }
    } catch (e) {
      cFail(e);
      // 失败时把下拉还原成实际生效的门店，避免界面显示与数据不一致
      renderStoreSelect();
    } finally {
      hideStoreMask();
    }
  };

  function enterShellKeepingPage() {
    const page = state.currentPage;
    document.getElementById('sideUserRole').textContent = roleLabel(currentRole());
    if (page) switchPage(page);
  }

  window.switchPage = function (page, opts) {
    const options = opts || {};
    state.currentPage = page;
    // 刷新后回到同一页；详情页回到商户列表，避免没有 merchantId 的空白详情
    try {
      localStorage.setItem(PAGE_KEY, page === 'detail' ? 'merchants' : page);
    } catch (e) {
      // 隐私模式禁用存储时忽略
    }
    document.querySelectorAll('.page').forEach(function (p) { p.classList.remove('active'); });
    const el = document.getElementById('page-' + page);
    if (el) el.classList.add('active');
    // 详情页是从商户列表进来的，选中态仍落在"商户管理"，避免导航无高亮
    const activePage = page === 'detail' ? 'merchants' : page;
    document.querySelectorAll('#navList .nav-item').forEach(function (n) {
      n.classList.toggle('active', n.getAttribute('data-page') === activePage);
    });
    if (options.expand !== false) {
      expandNavGroupOf(activePage);
    }
    banner('info', '');
    if (page === 'merchants') loadMerchants();
    if (page === 'stores') loadStores();
    if (page === 'aiUsage') loadAiUsage();
    if (page === 'miniapp') loadMiniApp();
    if (page === 'marketing') loadMarketing();
    if (page === 'overview') loadOverview();
    if (page === 'accounts') loadAccounts();
    if (page === 'tutorial') loadTutorial();
    if (page === 'calls') loadCalls();
    if (page === 'kb') loadKb();
    if (page === 'roles') loadRoles();
    if (page === 'menus') loadMenus();
    if (page === 'audit') loadAudit(true); // 每次进页面从第一页开始读，避免停在不知第几页的旧位置
    if (page === 'feedback') loadFeedback();
    // 叫号屏只在工作台页轮询：离开页面必须停掉定时器，否则后台一直打接口
    if (page === 'workbench') { loadWorkbench(); startQueueBoard(); } else { stopQueueBoard(); }
    if (page === 'patients') loadPatients();
    if (page === 'records') loadRecords();
    if (page === 'oralexams') loadOralExams();
    if (page === 'imaging') loadImaging();
    if (page === 'denture') loadDenture();
    if (page === 'infection') loadInfection();
    if (page === 'message') loadMessages();
    if (page === 'backup') loadBackup();
    if (page === 'consult') loadConsult();
    if (page === 'attendance') loadAttendance();
    if (page === 'template') loadTemplate();
    if (page === 'voice') loadVoice();
    if (page === 'consents') loadConsents();
    if (page === 'plans') loadPlans();
    if (page === 'treatments') loadTreatmentOrders();
    if (page === 'triage') loadTriage();
    if (page === 'members') loadMembers();
    if (page === 'bills') loadBills();
    if (page === 'schedule') loadSchedule();
    if (page === 'followups') loadFollowups();
    if (page === 'finance') loadFinance();
    if (page === 'inventory') loadInventory();
    if (page === 'detail' && state.detailMerchantId) loadDetail(state.detailMerchantId);
    window.toggleNav(false);
    // 窄屏切页后回到顶部，避免停留在上一页的滚动位置
    if (window.innerWidth <= 820) {
      window.scrollTo(0, 0);
    }
    syncDatePlaceholders();
    if (window.uxOnPage) { window.uxOnPage(page, options); }
  };

  // ==================== 商户列表 ====================

  async function loadMerchants(force) {
    if (!force && !beginLoad('merchants')) { return; }
    const body = document.getElementById('merchantBody');
    body.innerHTML = '<tr><td colspan="8" class="empty">加载中…</td></tr>';
    try {
      const keyword = document.getElementById('merchantKeyword').value.trim();
      const list = await api('/api/v1/admin/merchants' + (keyword ? '?keyword=' + encodeURIComponent(keyword) : ''), { tenant: null });
      state.merchants = list || [];
      if (!list || !list.length) {
        body.innerHTML = '<tr><td colspan="8" class="empty"><b>还没有商户</b>'
          + '点右上角「开通商户」开第一单，系统会同时建好门店与管理员账号</td></tr>';
        return;
      }
      body.innerHTML = list.map(function (m) {
        return '<tr>'
          + '<td><b>' + esc(m.name) + '</b></td>'
          + '<td>' + esc(m.code) + '</td>'
          + '<td>' + esc(m.contactName || '—') + '<br><span style="color:var(--text-sub);font-size:11.5px">' + esc(m.contactPhone || '') + '</span></td>'
          + '<td>' + m.storeCount + ' / ' + m.storeQuota + '</td>'
          + '<td>' + money(m.monthlyFeeTotal) + '</td>'
          + '<td>' + esc(m.serviceEnd || '未配置') + '</td>'
          + '<td>' + statusTag(m.statusText) + '</td>'
          + '<td><div class="row-actions">'
          + '<button onclick="openDetail(\'' + m.id + '\')">详情</button>'
          + (has('merchant:manage')
            ? '<button onclick="openMerchantEditModal(\'' + m.id + '\')">编辑</button>'
              + '<button onclick="openRenewModal(\'' + m.id + '\',\'' + esc(m.name) + '\')">续费</button>'
              + (m.status === 1
                ? '<button class="danger" onclick="setMerchantStatus(\'' + m.id + '\',0)">停用</button>'
                : '<button onclick="setMerchantStatus(\'' + m.id + '\',1)">启用</button>')
            : '')
          + '</div></td>'
          + '</tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="8" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  window.openDetail = function (id) {
    state.detailMerchantId = id;
    switchPage('detail');
  };

  window.backToMerchants = function () {
    switchPage('merchants');
  };

  window.setMerchantStatus = async function (id, status) {
    const warn = status === 0
      ? '停用后该商户所有门店的电话会立刻回落到门店原号码，确认停用？'
      : '启用后请记得让客户重新开启呼叫转移。确认启用？';
    if (!confirm(warn)) return;
    try {
      await api('/api/v1/admin/merchants/' + id + '/status?status=' + status, { method: 'POST', tenant: null });
      banner('info', status === 0 ? '已停用，旗下门店电话已回到原号码' : '已启用');
      loadMerchants(true);
      if (state.detailMerchantId === id && state.currentPage === 'detail') loadDetail(id, true);
    } catch (e) {
      banner('danger', e.message);
    }
  };

  // ---- 编辑商户资料 ----
  window.openMerchantEditModal = async function (id) {
    let m = (state.merchants || []).filter(function (x) { return String(x.id) === String(id); })[0];
    if (!m) {
      try {
        await loadMerchants(true);
        m = (state.merchants || []).filter(function (x) { return String(x.id) === String(id); })[0];
      } catch (e) { /* loadMerchants 已提示 */ }
    }
    if (!m) { banner('warn', '商户不存在或已被删除'); return; }
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>商户名称 <span class="req">*</span></label><input id="meName" value="'
      + esc(m.name || '') + '"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>联系人</label><input id="meContactName" value="'
      + esc(m.contactName || '') + '"></div>'
      + '<div class="field"><label>联系电话</label><input id="meContactPhone" inputmode="numeric" maxlength="11" value="'
      + esc(m.contactPhone || '') + '"></div>'
      + '</div>'
      + '<div class="field-hint">编号 ' + esc(m.code) + ' 是合同引用，不可修改；服务期与门店数上限请用「续费」等入口调整。</div>';
    openModal('编辑商户', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitMerchantEdit(\'' + m.id + '\')">保存</button>');
  };

  window.submitMerchantEdit = async function (id) {
    const name = document.getElementById('meName').value.trim();
    if (!name) { modalError('mErr', '商户名称必填'); return; }
    const phoneErr = phoneError('meContactPhone', false);
    if (phoneErr) { modalError('mErr', phoneErr); return; }
    const btn = document.getElementById('mSubmit');
    btn.disabled = true; btn.textContent = '保存中…';
    try {
      await api('/api/v1/admin/merchants/' + id, {
        method: 'POST', tenant: null,
        body: {
          name: name,
          contactName: document.getElementById('meContactName').value.trim(),
          contactPhone: document.getElementById('meContactPhone').value.trim(),
        },
      });
      closeModal();
      banner('info', '商户资料已更新');
      await loadMerchants(true);
      if (String(state.detailMerchantId) === String(id) && state.currentPage === 'detail') {
        loadDetail(id, true);
      }
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false; btn.textContent = '保存';
    }
  };

  // ==================== 商户详情 ====================

  async function loadDetail(id, force) {
    if (!force && !beginLoad('detail')) { return; }
    try {
      const d = await api('/api/v1/admin/merchants/' + id, { tenant: null });
      const m = d.merchant;
      document.getElementById('detailTitle').textContent = m.name;
      document.getElementById('detailSub').textContent = '编号 ' + m.code + ' · 合同门店数上限 ' + m.storeQuota + ' 家';

      document.getElementById('detailInfo').innerHTML =
        infoItem('联系人', (m.contactName || '—') + (m.contactPhone ? ' / ' + m.contactPhone : ''))
        + infoItem('服务期', (m.serviceStart || '—') + ' 至 ' + (m.serviceEnd || '—'))
        + infoItem('状态', m.statusText, /到期|停用/.test(m.statusText) ? 'danger' : '')
        + infoItem('月费合计', money(m.monthlyFeeTotal));

      document.getElementById('storeCountHint').textContent = d.stores.length + ' / ' + m.storeQuota + ' 家';

      state.subscriptions = d.subscriptions || null;
      const subByStore = {};
      ((state.subscriptions && state.subscriptions.stores) || []).forEach(function (s) {
        subByStore[s.tenantId] = s;
      });
      document.getElementById('storeBody').innerHTML = d.stores.map(function (s) {
        const where = s.transferEnabled === 1
          ? '<span class="tag tag-green">AI 接听中</span>'
          : '<span class="tag tag-gray">回落到门店</span>';
        const sub = subByStore[s.id];
        const subCell = sub
          ? esc(sub.skuName) + '<br><span style="color:var(--text-sub);font-size:11.5px">AI '
            + sub.aiUsedMinutes + ' / ' + sub.aiIncludedMinutes + ' 分钟</span>'
          : '—';
        return '<tr>'
          + '<td><b>' + esc(s.name) + '</b></td><td>' + esc(s.publicPhone || '—') + '</td>'
          + '<td>' + esc(s.transferNumber || '—') + '</td><td>' + where + '</td>'
          + '<td>' + money(s.monthlyFee) + '</td>'
          + '<td>' + subCell + '</td>'
          + '<td>' + statusTag(s.serviceStatusText) + '</td></tr>';
      }).join('') || '<tr><td colspan="7" class="empty">该商户还没有门店</td></tr>';

      document.getElementById('detailAccountBody').innerHTML = accountRows(d.accounts, true);
      renderSubscription();
    } catch (e) {
      banner('danger', e.message);
    }
  }

  function infoItem(k, v, tone) {
    return '<div class="info-item"><div class="k">' + esc(k) + '</div>'
      + '<div class="v ' + (tone || '') + '">' + esc(v) + '</div></div>';
  }

  // ---- 门店订阅与菜单权限 ----
  function renderSubscription() {
    const info = document.getElementById('subscriptionInfo');
    const chips = document.getElementById('subscriptionModules');
    if (!info || !chips) return;
    const subs = state.subscriptions;
    if (!subs || !subs.stores || !subs.stores.length) {
      info.innerHTML = '';
      chips.innerHTML = '<span class="module-chip off">暂无订阅信息</span>';
      return;
    }
    const stores = subs.stores;
    const active = stores.filter(function (s) { return s.active; }).length;
    const ai = stores.filter(function (s) { return s.aiPhoneEnabled; }).length;
    const mini = stores.filter(function (s) { return s.miniappEnabled; }).length;
    info.innerHTML =
      infoItem('门店数', stores.length + ' 家')
      + infoItem('服务中', active + ' / ' + stores.length)
      + infoItem('AI 电话', ai + ' 家')
      + infoItem('患者小程序', mini + ' 家');
    chips.innerHTML = '<div class="tbl-wrap"><table class="compact"><thead><tr>'
      + '<th>门店</th><th>套餐</th><th>月费</th><th>到期</th><th>AI 已用</th><th>预计超量</th><th>状态</th>'
      + '</tr></thead><tbody>'
      + stores.map(function (s) {
          const over = s.aiOverageMinutes > 0
            ? s.aiOverageMinutes + ' 分钟 · ' + money(s.aiOverageAmount) : '—';
          return '<tr><td><b>' + esc(s.storeName) + '</b></td>'
            + '<td>' + esc(s.skuName) + '</td>'
            + '<td>' + money(s.monthlyFee) + '</td>'
            + '<td>' + esc(s.serviceEnd || '—') + '</td>'
            + '<td>' + s.aiUsedMinutes + ' / ' + s.aiIncludedMinutes + ' 分钟</td>'
            + '<td>' + over + '</td>'
            + '<td>' + statusTag(s.statusText) + '</td></tr>';
        }).join('')
      + '</tbody></table></div>';
  }

  function currentSku() {
    const code = document.getElementById('subSku').value;
    return ((state.subscriptions && state.subscriptions.skus) || [])
      .filter(function (s) { return s.code === code; })[0];
  }

  window.syncSkuHint = function () {
    const hint = document.getElementById('subSkuHint');
    if (!hint) return;
    const sku = currentSku();
    hint.textContent = sku ? sku.description : '';
  };

  window.openSubscriptionModal = function () {
    const subs = state.subscriptions;
    if (!subs || !subs.stores || !subs.stores.length) {
      banner('warn', '订阅信息还未加载，请刷新商户详情');
      return;
    }
    const first = subs.stores[0];
    const options = (subs.skus || []).map(function (s) {
      return '<option value="' + s.code + '"' + (s.code === first.skuCode ? ' selected' : '') + '>'
        + esc(s.name) + ' · ' + money(s.monthlyFee) + '/店/月</option>';
    }).join('');
    const storeChecks = subs.stores.map(function (s) {
      return '<label class="module-check"><input type="checkbox" data-store="' + s.tenantId + '" checked>'
        + '<span><b>' + esc(s.storeName) + '</b><small>当前：' + esc(s.skuName)
        + ' · ' + money(s.monthlyFee) + '/月</small></span></label>';
    }).join('');
    const groups = {};
    (first.modules || []).forEach(function (m) {
      groups[m.group] = groups[m.group] || [];
      groups[m.group].push(m);
    });
    const groupHtml = Object.keys(groups).map(function (group) {
      return '<div class="module-group"><div class="group-title">' + esc(group) + '</div>'
        + '<div class="module-grid">'
        + groups[group].map(function (m) {
            return '<label class="module-check' + (m.mandatory ? ' locked' : '') + '">'
              + '<input type="checkbox" data-module="' + m.code + '"'
              + (m.enabled ? ' checked' : '') + (m.mandatory ? ' disabled' : '') + '>'
              + '<span><b>' + esc(m.name) + '</b>' + (m.mandatory ? ' · 必选' : '')
              + '<small>' + esc(m.description) + '</small></span></label>';
          }).join('')
        + '</div></div>';
    }).join('');
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="section-title">应用到门店</div>'
      + '<div class="module-grid">' + storeChecks + '</div>'
      + '<div class="section-title">套餐与服务期</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>套餐</label>'
      + '<select id="subSku" onchange="syncSkuHint()">' + options + '</select>'
      + '<div class="field-hint" id="subSkuHint"></div></div>'
      + '<div class="field"><label>服务期</label>'
      + '<div style="display:flex;gap:6px;align-items:center">'
      + '<input id="subStart" type="date" value="' + (first.serviceStart || '') + '" style="min-width:0">'
      + '<span style="color:var(--text-sub)">至</span>'
      + '<input id="subEnd" type="date" value="' + (first.serviceEnd || '') + '" style="min-width:0">'
      + '</div></div></div>'
      + '<div class="section-title">菜单模块</div>'
      + '<div id="subscriptionModuleForm">' + groupHtml + '</div>'
      + '<div class="field-hint">关闭「AI 电话接听」会立即关闭呼叫转移并回落到门店号码；营销活动依赖患者小程序。</div>';
    openModal('配置门店订阅', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="subSubmit" onclick="submitSubscription()">保存</button>');
    syncSkuHint();
  };

  window.submitSubscription = async function () {
    const subs = state.subscriptions;
    const btn = document.getElementById('subSubmit');
    const skuCode = document.getElementById('subSku').value;
    const start = document.getElementById('subStart').value;
    const end = document.getElementById('subEnd').value;
    if (!end) { modalError('mErr', '请填写服务到期日'); return; }
    if (start && end < start) { modalError('mErr', '服务到期日不能早于起始日'); return; }
    const tenantIds = Array.from(document.querySelectorAll('#modalBody input[data-store]:checked'))
      .map(function (cb) { return Number(cb.getAttribute('data-store')); });
    if (!tenantIds.length) { modalError('mErr', '请选择至少一个门店'); return; }
    const modules = Array.from(
      document.querySelectorAll('#subscriptionModuleForm input[data-module]:checked'))
      .map(function (cb) { return cb.getAttribute('data-module'); });
    const willKeepAi = modules.indexOf('ai_inbound') >= 0;
    const anyAi = (subs.stores || []).some(function (s) {
      return tenantIds.indexOf(s.tenantId) >= 0 && s.aiPhoneEnabled;
    });
    if (anyAi && !willKeepAi
      && !confirm('关闭 AI 接听后，所选门店的呼叫转移会立即关闭，来电回落到原号码。确认保存？')) {
      return;
    }
    btn.disabled = true;
    btn.textContent = '保存中…';
    try {
      await api('/api/v1/admin/merchants/' + state.detailMerchantId + '/subscriptions', {
        method: 'POST',
        tenant: null,
        body: {
          skuCode: skuCode,
          tenantIds: tenantIds,
          serviceStart: start || null,
          serviceEnd: end,
          autoRenew: true,
          moduleCodes: modules,
        },
      });
      closeModal();
      banner('info', '门店订阅已保存，门店下次刷新后菜单生效');
      loadDetail(state.detailMerchantId, true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '保存';
    }
  };

  // ---- AI 用量与账单 ----
  window.loadAiUsage = async function (force) {
    const input = document.getElementById('aiUsageMonth');
    if (!input.value) input.value = new Date().toISOString().slice(0, 7);
    markDatePh(input);
    const month = input.value;
    if (state.aiUsageMonth === month && !force) return;
    state.aiUsageMonth = month;
    try {
      const rows = await api('/api/v1/admin/ai-usage?month=' + encodeURIComponent(month), { tenant: null });
      document.getElementById('aiUsageBody').innerHTML = (rows || []).map(function (r) {
        return '<tr><td><b>' + esc(r.storeName) + '</b></td>'
          + '<td>' + esc(r.merchantName || '—') + '</td>'
          + '<td>' + esc(r.skuName || '未订阅') + '</td>'
          + '<td>' + r.includedMinutes + '</td><td>' + r.usedMinutes + '</td>'
          + '<td>' + (r.overageMinutes > 0 ? r.overageMinutes + ' 分钟' : '—') + '</td>'
          + '<td>' + money(r.overageAmount) + '</td>'
          + '<td>' + (r.capMinutes > 0 ? r.capMinutes : '—') + '</td>'
          + '<td>' + statusTag(r.statusText) + '</td>'
          + '<td><button class="btn btn-ghost btn-sm" onclick="settleAiUsage(' + r.tenantId
          + ')">重算</button></td></tr>';
      }).join('') || '<tr><td colspan="10" class="empty">该月暂无数据</td></tr>';
      await loadInvoices(month);
    } catch (e) {
      banner('error', e.message);
    }
  };

  window.settleAiUsage = async function (tenantId) {
    try {
      await api('/api/v1/admin/ai-usage/' + tenantId + '/settle?month='
        + encodeURIComponent(state.aiUsageMonth), { method: 'POST', tenant: null });
      banner('info', '已按通话流水重算该门店用量');
      await loadAiUsage(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  async function loadInvoices(month) {
    const rows = await api('/api/v1/admin/subscription-invoices?month=' + encodeURIComponent(month),
      { tenant: null });
    document.getElementById('invoiceBody').innerHTML = (rows || []).map(function (i) {
      let action = '';
      if (i.status === 'PAID') {
        action = '<span class="tag tag-green">已支付</span>'
          + ' <button class="btn btn-ghost btn-sm" onclick="voidInvoice(' + i.id + ')">红冲</button>';
      } else if (i.status === 'VOID') {
        action = '<span class="tag tag-red">已作废</span>';
      } else {
        action = '<button class="btn btn-ghost btn-sm" onclick="markInvoicePaid(' + i.id + ')">标记已支付</button>'
          + ' <button class="btn btn-danger btn-sm" onclick="voidInvoice(' + i.id + ')">作废</button>';
      }
      return '<tr><td><b>' + esc(i.storeName || '—') + '</b></td>'
        + '<td>' + esc(i.invoiceMonth) + '</td>'
        + '<td>' + money(i.monthlyFee) + '</td><td>' + money(i.aiFee) + '</td>'
        + '<td><b>' + money(i.totalAmount) + '</b></td>'
        + '<td>' + esc(i.dueDate || '—') + '</td>'
        + '<td>' + statusTag(i.statusText) + '</td><td>' + action + '</td></tr>';
    }).join('') || '<tr><td colspan="8" class="empty">该月还未生成账单</td></tr>';
  }

  window.generateInvoices = async function () {
    const input = document.getElementById('aiUsageMonth');
    if (!input.value) input.value = new Date().toISOString().slice(0, 7);
    try {
      await api('/api/v1/admin/subscription-invoices/generate?month='
        + encodeURIComponent(input.value), { method: 'POST', tenant: null });
      banner('info', '已生成 ' + input.value + ' 的门店订阅账单');
      await loadAiUsage(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  window.markInvoicePaid = async function (id) {
    try {
      await api('/api/v1/admin/subscription-invoices/' + id + '/paid', { method: 'POST', tenant: null });
      banner('info', '账单已标记支付，逾期暂停的 AI 将自动恢复');
      await loadAiUsage(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  window.voidInvoice = async function (id) {
    const reason = prompt('作废/红冲原因（必填）');
    if (reason === null) return;
    if (!reason.trim()) { banner('error', '请填写作废原因'); return; }
    try {
      await api('/api/v1/admin/subscription-invoices/' + id + '/void?reason=' + encodeURIComponent(reason.trim()),
        { method: 'POST', tenant: null });
      banner('info', '账单已作废/红冲');
      await loadAiUsage(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  // ==================== 账号 ====================

  async function loadAccounts(force) {
    if (!force && !beginLoad('accounts')) { return; }
    const body = document.getElementById('accountBody');
    if (!state.tenantId) {
      body.innerHTML = '<tr><td colspan="7" class="empty">请先在右上角选择门店</td></tr>';
      return;
    }
    document.getElementById('accountsSub').textContent = '门店：' + currentTenantName() + ' · 密码只显示一次，丢了需重置';
    try {
      const list = await api('/api/v1/accounts');
      body.innerHTML = accountRows(list, false);
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  function accountRows(list, fromAdmin) {
    if (!list || !list.length) {
      return '<tr><td colspan="7" class="empty"><b>还没有账号</b>点上方「开通账号」添加，建议登录名直接用手机号</td></tr>';
    }
    return list.map(function (a) {
      const st = a.status === 1
        ? '<span class="tag tag-green">正常</span>'
        : '<span class="tag tag-gray">已停用</span>';
      const bad = a.mustChangePassword ? ' <span class="tag tag-amber">待改密</span>' : '';
      const prefix = fromAdmin ? '/api/v1/admin' : '/api/v1';
      return '<tr>'
        + '<td><b>' + esc(a.username) + '</b></td>'
        + '<td>' + esc(a.displayName || '—') + '</td>'
        + '<td>' + esc(a.roleName || '—') + '</td>'
        + '<td>' + esc(a.tenantNames || '—') + '</td>'
        + '<td>' + st + bad + '</td>'
        + '<td>' + esc(fmtTime(a.lastLoginAt)) + '</td>'
        + '<td><div class="row-actions">'
        + (has('account:manage')
          ? '<button onclick="resetPassword(\'' + a.id + '\',\'' + esc(a.username) + '\',' + (fromAdmin ? 'true' : 'false') + ')">重置密码</button>'
            + (a.status === 1
              ? '<button class="danger" onclick="setAccountStatus(\'' + a.id + '\',0,' + (fromAdmin ? 'true' : 'false') + ')">停用</button>'
              : '<button onclick="setAccountStatus(\'' + a.id + '\',1,' + (fromAdmin ? 'true' : 'false') + ')">启用</button>')
          : '<span style="color:var(--text-sub);font-size:11.5px">只读</span>')
        + '</div></td></tr>';
    }).join('');
  }

  window.resetPassword = async function (userId, username, fromAdmin) {
    if (!confirm('重置「' + username + '」的密码？旧密码会立即失效并解除登录锁定。')) return;
    try {
      const prefix = fromAdmin ? '/api/v1/admin' : '/api/v1';
      const cred = await api(prefix + '/accounts/' + userId + '/reset-password',
        { method: 'POST', tenant: fromAdmin ? null : state.tenantId });
      showCredential('密码已重置', cred);
      refreshCurrentList(fromAdmin);
    } catch (e) {
      banner('danger', e.message);
    }
  };

  window.setAccountStatus = async function (userId, status, fromAdmin) {
    try {
      const prefix = fromAdmin ? '/api/v1/admin' : '/api/v1';
      await api(prefix + '/accounts/' + userId + '/status?status=' + status,
        { method: 'POST', tenant: fromAdmin ? null : state.tenantId });
      banner('info', status === 1 ? '账号已启用' : '账号已停用');
      refreshCurrentList(fromAdmin);
    } catch (e) {
      banner('danger', e.message);
    }
  };

  function refreshCurrentList(fromAdmin) {
    if (fromAdmin && state.detailMerchantId) {
      loadDetail(state.detailMerchantId, true);
    } else {
      loadAccounts(true);
    }
    if (state.currentPage === 'merchants') {
      loadMerchants(true);
    }
  }

  function showCredential(title, cred) {
    const pwd = cred.initialPassword;
    const body = pwd
      ? '<div class="cred-box">'
        + '<div class="row"><span class="k">登录名</span><span class="v">' + esc(cred.username) + '</span></div>'
        + '<div class="row"><span class="k">初始密码</span><span class="v" id="credPwd">' + esc(pwd) + '</span></div>'
        + '</div>'
        + '<div class="cred-warn">' + esc(cred.notice || '') + '</div>'
        + '<div style="margin-top:14px;font-size:12.5px;color:var(--text-sub)">'
        + '建议直接复制发给客户，让其首次登录后立即修改密码。</div>'
      : '<div class="banner banner-info" style="margin:0">' + esc(cred.notice || '已处理') + '</div>';
    const foot = pwd
      ? '<button class="btn btn-ghost" onclick="copyCred()">复制密码</button>'
        + '<button class="btn btn-primary" onclick="closeModal()">我已交付给客户</button>'
      : '<button class="btn btn-primary" onclick="closeModal()">知道了</button>';
    openModal(title, body, foot);
  }

  window.copyCred = function () {
    const el = document.getElementById('credPwd');
    if (!el) return;
    const text = el.textContent;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () {
        banner('info', '密码已复制到剪贴板');
      });
    } else {
      const ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      banner('info', '密码已复制');
    }
  };

  // ==================== 门店概览 ====================

  async function loadOverview(force) {
    if (!force && !beginLoad('overview')) { return; }
    if (!state.tenantId) {
      document.getElementById('storeInfo').innerHTML = '<div class="empty">请先在右上角选择门店</div>';
      return;
    }
    // 首屏：先铺骨架，避免接口很快也看起来像"点了没反应"
    const grid = document.getElementById('monthGrid');
    const meta = document.getElementById('monthMeta');
    if (grid && !grid.dataset.loaded && !grid.querySelector('.usage-card')) {
      grid.innerHTML = '<div class="ux-skeleton ux-skeleton-card"></div>'.repeat(4);
    }
    if (meta) meta.innerHTML = '<span class="ux-meta-chip">正在同步本月经营数据…</span>';
    try {
      const tenantBrief = (state.me.tenants || []).filter(function (t) { return sameTenant(t.id, state.tenantId); })[0] || {};
      // 并行发起：之前 7 个接口串行 await，登录后首屏被硬生生拖到数秒
      const storeP = api('/api/v1/store');
      const usageP = api('/api/v1/ops/usage').catch(function () { return null; });
      const metricsP = api('/api/v1/ops/overview-metrics').catch(function () { return null; });
      const dailyP = api('/api/v1/ops/report/daily').catch(function (e) { return { __error: e }; });
      const financeP = loadStoreFinance();
      const wxP = renderWxMpBar();

      const store = await storeP;
      renderStoreInfo(store, tenantBrief);
      if (!tenantBrief.serviceUsable) {
        banner('danger', '该门店服务不可用（' + (tenantBrief.statusText || '未配置') + '）。'
          + '系统已把来电回落到门店原号码，续费后可恢复智能接听。');
      } else {
        banner('info', '');
      }

      const usage = await usageP;
      const metrics = await metricsP;
      renderOverviewMetrics(metrics, usage);

      renderTransferBox(store);

      const rep = await dailyP;
      if (rep && rep.__error) {
        document.getElementById('reportBody').textContent = rep.__error.message || '日报加载失败';
      } else if (rep) {
        document.getElementById('reportDate').textContent = rep.date || '';
        const lines = [];
        lines.push('<div style="display:flex;justify-content:space-between"><span>来电</span><b>' + rep.totalCalls + ' 通</b></div>');
        lines.push('<div style="display:flex;justify-content:space-between;margin-top:8px"><span>AI 接听</span><b>'
          + rep.aiHandledCalls + ' 通（' + rep.answerRate + '%）</b></div>');
        lines.push('<div style="display:flex;justify-content:space-between;margin-top:8px"><span>今日预约</span><b>'
          + rep.appointments + ' 个</b></div>');
        lines.push('<div style="display:flex;justify-content:space-between;margin-top:8px"><span>其中已到店 / 未到店</span><b>'
          + (rep.arrivedAppointments || 0) + ' / ' + (rep.notArrivedAppointments || 0)
          + '（到诊率 ' + (rep.arrivalRate || 0) + '%）</b></div>');
        lines.push('<div style="display:flex;justify-content:space-between;margin-top:8px"><span>转人工</span><b>'
          + rep.transfers + ' 通</b></div>');
        (rep.highlights || []).forEach(function (h) {
          lines.push('<div style="margin-top:12px;padding-top:10px;border-top:1px dashed var(--border)">'
            + esc(h) + '</div>');
        });
        document.getElementById('reportBody').innerHTML = lines.join('');
      }

      await Promise.all([financeP, wxP]);
      if (window.uxRefreshTodos) window.uxRefreshTodos();
    } catch (e) {
      banner('danger', (e && e.message) || '概览加载失败', {
        actionLabel: '重试', onAction: function () { loadOverview(true); }
      });
    }
  }

  function uxDelta(cur, prev, isPercentPoint) {
    if (prev === null || prev === undefined || prev === 0 || cur === null || cur === undefined) {
      // R7-P2-14：没有上月数据时说明原因，而不是留一排看不懂的破折号
      return '<span class="ux-cmp flat" title="上月同期没有可对比的数据（新店或上月无业务），累计一个月后这里会显示环比">较上月 —</span>';
    }
    const diff = Number(cur) - Number(prev);
    if (isPercentPoint) {
      const sign = diff > 0 ? '+' : '';
      const cls = diff > 0 ? 'up' : (diff < 0 ? 'down' : 'flat');
      return '<span class="ux-cmp ' + cls + '" title="较上月 ' + sign + diff.toFixed(2) + ' 个百分点">较上月 '
        + (diff > 0 ? '↑' : (diff < 0 ? '↓' : '→')) + ' ' + sign + diff.toFixed(2) + 'pp</span>';
    }
    const pct = diff / Math.abs(Number(prev)) * 100;
    const sign = pct > 0 ? '+' : '';
    const cls = pct > 0 ? 'up' : (pct < 0 ? 'down' : 'flat');
    return '<span class="ux-cmp ' + cls + '" title="上月 ' + prev + '，本月 ' + cur + '">较上月 '
      + (pct > 0 ? '↑' : (pct < 0 ? '↓' : '→')) + ' ' + sign + pct.toFixed(1) + '%</span>';
  }

  function uxMonthMeta(m) {
    const t = m && m.updatedAt ? String(m.updatedAt).replace('T', ' ').substring(11, 19) : new Date().toLocaleTimeString('zh-CN', { hour12: false });
    return '<span class="ux-meta-chip">数据更新于 ' + esc(t) + '</span>'
      + '<span class="ux-meta-chip">当前门店：' + esc(m && m.storeName ? m.storeName : currentTenantName()) + '</span>'
      + '<button type="button" class="ux-meta-link" onclick="uxShowCaliber()">指标口径说明</button>';
  }

  // R7-P2-8：口径说明给老板看，不展示程序字段名
  var UX_CALIBER_LABELS = {
    visitPatients: '就诊人数', visitTimes: '就诊人次', firstVisitPatients: '初诊人数',
    revisitPatients: '复诊人数', revisitRate: '复诊率', appointmentCount: '预约数',
    arrivalRate: '预约到诊率', billCount: '账单笔数', paidBillCount: '已收款账单数',
    received: '实收', net: '实收', receivable: '应收', outstanding: '欠费', avgTicket: '客单价',
    snapshotUsage: '月用量快照', updatedAt: '更新时间'
  };
  window.uxShowCaliber = function () {
    const cal = (state.overviewMetrics && state.overviewMetrics.caliber) || {};
    const rows = Object.keys(cal).map(function (k) {
      const text = UX_CALIBER_LABELS[k] ? String(cal[k]).replace(/^[^：:=]{1,12}[：:]\s*/, '') : String(cal[k]);
      return '<div><b>' + esc(UX_CALIBER_LABELS[k] || '') + '</b>'
        + (UX_CALIBER_LABELS[k] ? '：' : '') + esc(text) + '</div>';
    }).join('');
    openModal('指标口径说明',
      '<div class="field-hint" style="margin-bottom:8px">同一口径同时用于门店概览、对账报表本月 KPI 与 AI 助理，三处数字同源。</div>'
      + '<div class="ux-caliber-box">' + (rows || '暂无口径说明') + '</div>',
      '<button class="btn btn-primary" onclick="closeModal()">知道了</button>');
  };

  function renderOverviewMetrics(m, usage) {
    const grid = document.getElementById('monthGrid');
    const extra = document.getElementById('monthExtra');
    const meta = document.getElementById('monthMeta');
    const more = document.getElementById('monthMore');
    if (!m || !m.current) {
      // 接口不可用时退回旧接口，至少不让首屏空白
      loadStoreMonthly(usage);
      return;
    }
    state.overviewMetrics = m;
    const cur = m.current;
    const prev = m.previousMonth || {};
    const lastYear = m.lastYearSameMonth || {};
    const fin = cur.money || null;
    const finPrev = prev.money || null;
    const finLast = lastYear.money || null;
    document.getElementById('monthLabel').textContent = cur.month || m.month || '';
    if (more) more.innerHTML = '<span class="ux-meta-chip">较上月同期</span>';
    if (meta) meta.innerHTML = uxMonthMeta(m);

    const cards = [
      monthCardRich('就诊人数', numOr0(cur.visitPatients), '人',
        '当月共 ' + numOr0(cur.visitTimes) + ' 人次 · ' + uxDelta(cur.visitPatients, prev.visitPatients)),
      monthCardRich('复诊人数', numOr0(cur.revisitPatients), '人',
        (cur.revisitRate === null || cur.revisitRate === undefined ? '当月暂无就诊' : '复诊率 ' + cur.revisitRate + '%')
        + ' · ' + uxDelta(cur.revisitPatients, prev.revisitPatients)),
      monthCardRich('预约人数', numOr0(cur.appointmentPatients), '人',
        numOr0(cur.appointmentCount) + ' 个预约'
        + (cur.arrivalRate === null || cur.arrivalRate === undefined ? '' : ' · 到诊 ' + numOr0(cur.arrivedAppointments) + '（' + cur.arrivalRate + '%）')
        + ' · ' + uxDelta(cur.appointmentPatients, prev.appointmentPatients))
    ];
    if (fin) {
      cards.push(monthCardRich('本期实收', money(fin.received), '',
        '客单价 ' + money(fin.avgTicket) + ' · ' + uxDelta(fin.received, finPrev && finPrev.received)));
    } else {
      cards.push(monthCardRich('初诊人数', numOr0(cur.firstVisitPatients), '人',
        '当月首次到店 · ' + uxDelta(cur.firstVisitPatients, prev.firstVisitPatients)));
    }
    grid.dataset.loaded = '1';
    grid.innerHTML = cards.join('');

    const bits = [];
    if (fin) {
      bits.push('初诊 ' + numOr0(cur.firstVisitPatients) + ' 人');
      bits.push('应收 ' + money(fin.receivable));
      bits.push('欠费 ' + money(fin.outstanding));
      bits.push('账单 ' + numOr0(cur.billCount) + ' 笔');
      bits.push('复诊率 ' + (cur.revisitRate == null ? '—' : cur.revisitRate + '%') + '（上月 ' + (prev.revisitRate == null ? '—' : prev.revisitRate + '%') + '，去年同月 ' + (lastYear.revisitRate == null ? '—' : lastYear.revisitRate + '%') + '）');
      if (finLast) bits.push('去年同月实收 ' + money(finLast.received));
    } else {
      bits.push('初诊 ' + numOr0(cur.firstVisitPatients) + ' 人');
      bits.push('预约到诊 ' + numOr0(cur.arrivedAppointments) + ' 人');
    }
    // 保留 month-card 的副文案纯文本样式：把比较 chip 渲染在下方独立行
    // R7-P0-2：这里的每个 bit 都会经过 esc()，HTML 片段不能混进 bits，只能在转义之后单独拼接
    var bitsHtml = bits.map(function (b) { return esc(b); }).join('<i>·</i>');
    if (fin) bitsHtml += '<i>·</i>' + uxDelta(cur.billCount, prev.billCount);
    extra.innerHTML = '<div class="month-bits">' + bitsHtml + '</div>'
      + usageLine(usage)
      + '<div class="ux-metric-meta" style="margin:8px 0 0">'
      + '<span class="ux-meta-chip">数据范围：本门店全量（' + esc(m.storeName || currentTenantName()) + '）</span>'
      + '<span class="ux-meta-chip">口径：见「指标口径说明」· AI 助理与对账报表同源</span>'
      + '<button type="button" class="ux-meta-link" onclick="uxShowCaliber()">查看口径</button>'
      + '</div>';
  }

  /** 概览页刷新：与今日工作同一套按钮 loading，避免"点了没反应" */
  window.refreshOverview = async function (btn) {
    await withBtnLoading(btn, '刷新中…', function () { return loadOverview(true); });
  };

  function usageCard(k, v) {
    return '<div class="usage-card"><div class="k">' + esc(k) + '</div><div class="v">'
      + esc(v === undefined || v === null ? '0' : v) + '</div></div>';
  }

  // ==================== 门店概览：本月运营（到店 / 复诊 / 预约 / 收费） ====================

  /**
   * 本月运营。四个数回答"这个月生意怎么样"：
   * 来了多少人（去重）、其中多少是复诊、约了多少人、收了多少钱。
   *
   * 接口 404 时给一句能照着做的提示：页面上直接显示"接口不存在"，
   * 用户唯一能做的动作就是来找我，不如直接告诉他原因是服务端还是旧包。
   */
  async function loadStoreMonthly(usage) {
    const grid = document.getElementById('monthGrid');
    try {
      const m = await api('/api/v1/ops/store-monthly');
      renderMonth(grid, m, usage);
    } catch (e) {
      const msg = /不存在|404/.test(e.message)
        ? '后台服务版本较旧，缺少本月运营接口，更新并重启服务后即可显示'
        : e.message;
      grid.innerHTML = '<div class="empty">' + esc(msg) + '</div>';
      document.getElementById('monthMore').textContent = '';
      document.getElementById('monthExtra').innerHTML = usageLine(usage);
    }
  }

  function monthCard(k, v, unit, sub) {
    return monthCardRich(k, v, unit, sub ? esc(sub) : '');
  }

  function monthCardRich(k, v, unit, subHtml) {
    return '<div class="usage-card"><div class="k">' + esc(k) + '</div>'
      + '<div class="v">' + esc(v === undefined || v === null || v === '' ? '0' : v)
      + (unit ? '<span class="unit">' + esc(unit) + '</span>' : '') + '</div>'
      + (subHtml ? '<div class="sub">' + subHtml + '</div>' : '')
      + '</div>';
  }

  function usageLine(usage) {
    if (!usage) { return ''; }
    const month = usage.statMonth || '';
    const updated = usage.updatedAt ? String(usage.updatedAt).replace('T', ' ').substring(0, 16) : '';
    const hasData = Number(usage.callCount || 0) + Number(usage.aiHandledCount || 0)
      + Number(usage.appointmentCount || 0) + Number(usage.transferCount || 0) > 0;
    // R6-P0-2：月用量是 T+1 快照（按日汇总，次日更新），必须标注数据截至时间与月份，
    // 不能和实时经营指标并排展示却不说明口径差异
    const snap = !hasData
      ? '<span class="ux-meta-chip" style="color:var(--text-sub)">' + esc(month || '本月') + ' 用量快照：暂无数据（T+1 更新）</span>'
      : '<span class="ux-meta-chip" style="color:var(--text-sub)">用量快照（T+1，非实时'
        + (updated ? ' · 数据截至 ' + esc(updated) : ' · 数据截至次日更新') + '）</span>';
    return '<div class="month-bits muted">' + snap + ' 电话：' + esc(month || '本月') + ' 来电 '
      + numOr0(usage.callCount) + ' 通 · AI 独立处理 ' + numOr0(usage.aiHandledCount)
      + ' 通 · 转人工 ' + numOr0(usage.transferCount) + ' 通'
      + (usage.durationSec ? ' · 时长 ' + Math.round(Number(usage.durationSec) / 60) + ' 分钟' : '') + '</div>';
  }

  function renderMonth(grid, m, usage) {
    const fin = m.money || null;
    document.getElementById('monthLabel').textContent = m.month || '';

    const cards = [
      monthCard('就诊人数', numOr0(m.visitPatients), '人', '当月共 ' + numOr0(m.visitTimes) + ' 人次'),
      monthCard('复诊人数', numOr0(m.revisitPatients), '人',
        m.revisitRate === null || m.revisitRate === undefined
          ? '当月暂无就诊' : '复诊率 ' + m.revisitRate + '%'),
      monthCard('预约人数', numOr0(m.appointmentPatients), '人',
        numOr0(m.appointmentCount) + ' 个预约'
        + (m.arrivalRate === null || m.arrivalRate === undefined
          ? '' : ' · 到诊 ' + numOr0(m.arrivedAppointments) + '（' + m.arrivalRate + '%）'))
    ];
    // 前台员工看不到金额：第四张换成初诊人数，仍然是一眼能用的数
    if (fin) {
      cards.push(monthCard('本期实收', money(fin.received), '', '客单价 ' + money(fin.avgTicket)));
    } else {
      cards.push(monthCard('初诊人数', numOr0(m.firstVisitPatients), '人', '当月首次到店'));
    }
    grid.innerHTML = cards.join('');

    // 细项：初诊是区分"新客还是老客回头"的关键，欠费是唯一需要立刻处理的数字
    let bits;
    if (fin) {
      bits = ['初诊 ' + numOr0(m.firstVisitPatients) + ' 人',
        '应收 ' + money(fin.receivable),
        '欠费 ' + money(fin.outstanding),
        '账单 ' + numOr0(m.billCount) + ' 笔'];
    } else {
      bits = ['初诊 ' + numOr0(m.firstVisitPatients) + ' 人',
        '预约到诊 ' + numOr0(m.arrivedAppointments) + ' 人'];
    }
    document.getElementById('monthExtra').innerHTML =
      '<div class="month-bits">' + bits.join('<i>·</i>') + '</div>' + usageLine(usage);
  }

  // ==================== 门店概览：营业 / 付费 / 结算 ====================

  /**
   * 门店档案（营业信息）。这一栏每一项在患者侧都有实际后果：
   * 公布号码决定患者打给谁，转移开关决定 AI 能不能接，地址与停车是前台被问最多的两句话。
   */
  function renderStoreInfo(store, brief) {
    const status = brief.statusText || (store.status === 1 ? '营业中' : '已停用');
    const danger = /到期|停用|逾期/.test(status) ? 'danger' : '';
    const transferOn = store.transferEnabled === 1;
    const transfer = (store.transferNumber || '未配置')
      + (transferOn ? '（AI 接听中）' : '（已回落到门店）');
    document.getElementById('storeInfo').innerHTML =
      infoItem('门店', store.name)
      + infoItem('服务状态', status + (brief.serviceEnd ? ' · 至 ' + brief.serviceEnd : ''), danger)
      + infoItem('公布号码', store.publicPhone || '未配置')
      + infoItem('呼叫转移', transfer, transferOn ? '' : 'warn')
      + infoItem('营业时间', store.businessHours || '未配置')
      + infoItem('门店地址', store.address || '未配置')
      + infoItem('停车指引', store.parking || '未配置')
      + infoItem('联系人', (store.contactName || '—') + (store.contactPhone ? ' · ' + store.contactPhone : ''));
  }

  /**
   * 套餐与额度 + 本期结算。
   * 金额只给店长看：前台（STAFF）能看到用量，但月费、欠费属于经营信息，
   * 不该出现在前台那台电脑上——这是排版上唯一按角色分叉的地方。
   */
  async function loadStoreFinance() {
    const row = document.getElementById('financeRow');
    const role = currentRole();
    if (role !== 'TENANT_ADMIN' && role !== 'PLATFORM_ADMIN') {
      row.style.display = 'none';
      return;
    }
    row.style.display = '';
    try {
      const f = await api('/api/v1/ops/store-finance');
      const sub = f.subscription || {};
      renderPlan(sub);
      renderBill(f.bill || {}, f.invoice || null, sub);
    } catch (e) {
      const msg = /不存在|404/.test(e.message)
        ? '后台服务版本较旧，缺少门店结算接口，更新并重启服务后即可显示'
        : e.message;
      document.getElementById('planMore').textContent = '';
      document.getElementById('planBox').textContent = '加载失败：' + msg;
      document.getElementById('billBox').textContent = '加载失败：' + msg;
    }
  }

  function finRow(k, v) {
    return '<div class="fin-row"><span>' + esc(k) + '</span><b>' + v + '</b></div>';
  }

  function numOr0(v) { return (v === null || v === undefined) ? 0 : v; }

  function renderPlan(sub) {
    document.getElementById('planMore').innerHTML = sub.serviceEnd
      ? '服务期至 ' + esc(sub.serviceEnd) + ' · ' + (sub.autoRenew ? '自动续费' : '到期停用')
      : '';

    const included = Number(sub.aiMinutesIncluded || 0);
    const used = Number(sub.aiUsedMinutes || 0);
    const cap = Number(sub.aiMinutesCap || 0);
    const overage = Number(sub.aiOverageMinutes || 0);
    // 有封顶按封顶算进度（封顶才是真正的红线），没有封顶按包含额度算；都为 0 就不画条
    const base = cap > 0 ? cap : included;
    const pct = base > 0 ? Math.min(100, Math.round(used / base * 100)) : 0;
    let meterCls = '';
    if (overage > 0) meterCls = ' warn';
    if (cap > 0 && used >= cap) meterCls = ' danger';

    const bar = base > 0
      ? '<div class="meter' + meterCls + '"><i style="width:' + pct + '%"></i></div>'
        + '<div style="display:flex;justify-content:space-between;font-size:11.5px;color:var(--text-sub)">'
        + '<span>本月已用 ' + used + ' 分钟</span>'
        + '<span>含 ' + included + ' 分钟' + (cap > 0 ? ' · 封顶 ' + cap : '') + '</span></div>'
      : '<div style="font-size:12px;color:var(--text-sub)">套餐未配置 AI 分钟额度</div>';

    document.getElementById('planBox').innerHTML =
      finRow('套餐', esc(sub.skuName || sub.skuCode || '未订阅'))
      +       finRow('AI 套餐月费', esc(money(sub.aiPlanMonthlyFee != null ? sub.aiPlanMonthlyFee : sub.monthlyFee))
        + ' <span style="font-weight:400;color:var(--text-sub);font-size:11.5px">/月</span>')
      + (Number(sub.systemMonthlyFee || 0) > 0
        ? '<div class="field-hint" style="font-size:11px">门店系统月费（旧合同口径）' + esc(money(sub.systemMonthlyFee))
          + '/月，不参与当前订阅出账</div>' : '')
      + '<div style="margin-top:12px">' + bar + '</div>'
      + (overage > 0
        ? '<div style="margin-top:8px;font-size:12px;color:var(--warning)">超量 ' + overage + ' 分钟，'
          + '按 ' + esc(money(sub.aiOveragePrice)) + '/分钟计 ' + esc(money(sub.aiOverageAmount)) + '</div>'
        : '')
      + '<div style="margin-top:10px;padding-top:8px;border-top:1px dashed var(--border);'
      + 'font-size:12px;color:var(--text-sub)">超量单价 ' + esc(money(sub.aiOveragePrice)) + '/分钟'
      + (sub.outboundMinutesCap ? ' · 外呼上限 ' + esc(sub.outboundMinutesCap) + ' 分钟' : '')
      + (sub.serviceStart ? ' · 起租 ' + esc(sub.serviceStart) : '')
      + '</div>';
  }

  /**
   * 结算卡片。
   * 金额口径统一走「套餐 + AI 超量」（与 tenant_subscription / subscription_invoice 一致），
   * 不用旧的 tenant.monthly_fee：那是接入初期的合同价快照，和现售套餐价不是一回事，
   * 两张卡并排出现两个不同月费最难解释。
   */
  function renderBill(bill, invoice, sub) {
    const hasInvoice = !!invoice;
    const planFee = sub.aiPlanMonthlyFee != null ? sub.aiPlanMonthlyFee : sub.monthlyFee;
    const monthFee = hasInvoice ? invoice.monthlyFee : planFee;
    const aiFee = hasInvoice ? invoice.aiFee : sub.aiOverageAmount;
    const total = hasInvoice ? invoice.totalAmount
      : Number(planFee || 0) + Number(sub.aiOverageAmount || 0);

    document.getElementById('billMore').innerHTML = hasInvoice
      ? '账期 ' + esc(invoice.invoiceMonth) + ' · ' + statusTag(invoice.statusText || invoice.status || '')
      : '<span style="color:var(--text-sub)">本期未出账</span>';

    let html = finRow('账期', esc(bill.month || (invoice && invoice.invoiceMonth) || '—'))
      + finRow('AI 套餐月费', esc(money(monthFee)))
      + finRow('AI 超量费', esc(money(aiFee)) + (Number(sub.aiOverageMinutes || 0) > 0
        ? ' <span style="font-weight:400;color:var(--text-sub);font-size:11.5px">'
          + esc(sub.aiOverageMinutes) + ' 分钟</span>' : ''));

    if (hasInvoice && invoice.dueDate) {
      html += finRow('缴费截止', esc(invoice.dueDate));
    }
    if (hasInvoice && invoice.paidAt) {
      html += finRow('支付时间', esc(cdate(invoice.paidAt)));
    }
    html += '<div class="fin-total"><span>应付合计</span><b>' + esc(money(total)) + '</b></div>';

    if (!hasInvoice) {
      html += '<div style="margin-top:10px;font-size:12px;color:var(--text-sub)">'
        + '平台尚未生成本期账单，上行为按套餐价与当前用量预估。</div>';
    } else if (invoice.status === 'UNPAID') {
      html += '<div style="margin-top:10px;font-size:12px;color:var(--warning)">'
        + '账单未支付，逾期超过 7 天会暂停 AI 接听（其他功能不受影响）。</div>';
    }

    html += '<div style="margin-top:10px;padding-top:8px;border-top:1px dashed var(--border);'
      + 'font-size:12px;color:var(--text-sub)">本月来电 ' + esc(numOr0(bill.callCount)) + ' 通 · AI 接听 '
      + esc(numOr0(bill.aiHandledCount)) + ' 通 · 预约 ' + esc(numOr0(bill.appointmentCount)) + ' 个</div>';

    document.getElementById('billBox').innerHTML = html;
  }

  function renderTransferBox(store) {
    const on = store.transferEnabled === 1;
    const html =
      '<div style="margin-bottom:12px">患者拨打 <b>' + esc(store.publicPhone || '—') + '</b>，'
      + '遇忙/无应答转到 <b>' + esc(store.transferNumber || '—') + '</b></div>'
      + '<div style="margin-bottom:14px">' + (on
        ? '<span class="tag tag-green">AI 接听中</span>'
        : '<span class="tag tag-gray">来电直接进门店座机</span>') + '</div>'
      + (has('ops:control')
        ? (on
          ? '<button class="btn btn-ghost btn-sm" onclick="toggleTransfer(0)">关闭转移（电话回门店）</button>'
          : '<button class="btn btn-primary btn-sm" onclick="toggleTransfer(1)">开启转移（AI 接听）</button>')
        : '<div style="color:var(--text-sub);font-size:12px">当前账号无操作权限</div>');
    document.getElementById('transferBox').innerHTML = html;
  }

  window.toggleTransfer = async function (enable) {
    try {
      await api(enable ? '/api/v1/ops/transfer/enable' : '/api/v1/ops/transfer/disable', { method: 'POST' });
      banner('info', enable ? '已开启，来电将由 AI 接听' : '已关闭，来电已回到门店原号码');
      loadOverview();
    } catch (e) {
      banner('danger', e.message);
    }
  };

  // ==================== 公众号日报接收人 ====================
  //
  // 订阅号没有模板消息、没有带参二维码、没有网页授权，所以"扫码绑定"和"静默推送"都不成立。
  // 这里统一的做法是：后台生成一次性绑定码 → 负责人在公众号里发「绑定 码」→ 微信把 openid 推给后端。
  // 取报则是负责人发关键词/点菜单，被动回复，不受任何额度限制。

  let WXMP_STATUS = null;

  /**
   * 在「今日日报」卡片底部补一行接收状态。
   * 目的很实际：运营点「推送今日日报」后如果没人收到，得能立刻看出是"没绑定"
   * 还是"绑了但 48 小时窗口过期"，否则只会反复点按钮。
   */
  async function renderWxMpBar() {
    const host = document.getElementById('wxmpBar');
    if (!host) return;
    try {
      const st = await api('/api/v1/wxmp/status');
      WXMP_STATUS = st;
      const pushBtn = document.querySelector('button[onclick="pushReport()"]')
        || document.querySelector('button[data-ux-push]');
      if (pushBtn) {
        pushBtn.setAttribute('data-ux-push', '1');
        if (!st.enabled) {
          // v50：未接入公众号时不允许产生「已推送」假成功，按钮直接引导去配置接收人
          pushBtn.textContent = '去配置接收人';
          pushBtn.removeAttribute('onclick');
          pushBtn.onclick = function () { openWxMpBind(); };
          pushBtn.title = '未接入公众号：只能站内查看日报，先配置接收人';
          pushBtn.classList.remove('btn-primary');
          pushBtn.classList.add('btn-ghost');
        } else {
          pushBtn.textContent = '推送今日日报';
          pushBtn.onclick = function () { pushReport(); };
          pushBtn.classList.add('btn-primary');
          pushBtn.classList.remove('btn-ghost');
          pushBtn.title = '';
        }
      }
      if (!st.enabled) {
        host.innerHTML = '<span style="color:var(--text-sub)">微信接收：未接入公众号，'
          + '「推送今日日报」已改为「去配置接收人」，不会写假成功记录。'
          + (has('report:view') ? ' <a href="javascript:;" onclick="openWxMpBind()">怎么接入？</a>' : '')
          + '</span>';
        return;
      }
      const list = await api('/api/v1/wxmp/followers');
      const active = list.filter(function (f) { return f.subscribed === 1; });
      const windowed = active.filter(function (f) { return f.windowActive; });
      let text;
      if (active.length === 0) {
        text = '<span style="color:var(--warning,#b45309)">微信接收：还没有负责人绑定，'
          + '点「推送」会明确提示未发出，不会显示已推送。先点「管理接收人」</span>';
      } else {
        text = '<span>微信接收：已绑定 <b>' + active.length + '</b> 人'
          + '（其中 <b>' + windowed.length + '</b> 人当前可直接送达）</span>';
      }
      host.innerHTML = text
        + (has('report:view')
          ? ' <a href="javascript:;" onclick="openWxMpBind()">管理接收人</a>'
          : '');
    } catch (e) {
      host.innerHTML = '';
    }
  }

  window.openWxMpBind = async function () {
    openModal('微信接收日报',
      '<div id="wxmpErr" class="login-error"></div>'
      + '<div id="wxmpBody" style="font-size:13px;line-height:1.8">加载中…</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + '<button class="btn btn-primary" id="wxmpGenBtn">生成绑定码</button>');

    const draw = async function () {
      const body = document.getElementById('wxmpBody');
      try {
        const st = await api('/api/v1/wxmp/status');
        let html = '<div style="margin-bottom:12px;color:var(--text-sub)">' + esc(st.note || '') + '</div>';
        if (!st.enabled) {
          html += '<div style="padding:12px;border:1px dashed var(--border);border-radius:8px">'
            + '需要先在服务器上配置公众号凭证（app-id / app-secret / token）并打开开关，'
            + '然后在公众号后台把「服务器配置」的 URL 指向 <code>/api/v1/wx/mp/callback</code>，'
            + '消息加解密方式选「明文模式」。配置完成后刷新本页。</div>';
          body.innerHTML = html;
          const btn = document.getElementById('wxmpGenBtn');
          if (btn) btn.style.display = 'none';
          return;
        }
        const list = await api('/api/v1/wxmp/followers');
        if (list.length === 0) {
          html += '<div style="padding:12px;border:1px dashed var(--border);border-radius:8px">'
            + '还没有人绑定。点下方「生成绑定码」，把码发给门店负责人，'
            + '让他用微信关注「' + esc(st.name) + '」公众号后发送：<br>'
            + '<b>「' + esc(st.bindKeyword) + ' 绑定码」</b></div>';
        } else {
          html += '<div class="tbl-wrap"><table class="compact"><thead><tr><th>微信昵称</th><th>openid</th>'
            + '<th>绑定时间</th><th>当前可推送</th><th>操作</th></tr></thead><tbody>';
          list.forEach(function (f) {
            html += '<tr><td>' + esc(f.nickname || '—') + '</td>'
              + '<td style="font-family:monospace;font-size:12px">' + esc(f.openidMasked) + '</td>'
              + '<td>' + esc(cdate(f.boundAt)) + '</td>'
              + '<td>' + (f.subscribed !== 1
                ? '<span class="tag tag-gray">已取关</span>'
                : (f.windowActive
                  ? '<span class="tag tag-green">可推送</span>'
                  : '<span class="tag tag-gray">需互动</span>')) + '</td>'
              + '<td><a href="javascript:;" onclick="unbindWxMp(' + f.id + ')">解除</a></td></tr>';
          });
          html += '</tbody></table></div>';
          html += '<div class="field-hint" style="margin-top:10px">'
            + '「需互动」不是故障：微信规定客服消息只能在对方最近 48 小时与公众号互动过时下发。'
            + '让负责人在公众号里发一句「' + esc(st.reportKeyword) + '」，窗口就会重新打开。</div>';
        }
        body.innerHTML = html;
      } catch (e) {
        body.innerHTML = '<div class="empty">' + esc(e.message) + '</div>';
      }
    };

    document.getElementById('wxmpGenBtn').onclick = async function () {
      const btn = this;
      lockBtn(btn, '生成中…');
      try {
        const r = await api('/api/v1/wxmp/bind-code', { method: 'POST' });
        const body = document.getElementById('wxmpBody');
        body.innerHTML = '<div style="padding:16px;border:1px solid var(--border);border-radius:10px;text-align:center">'
          + '<div style="color:var(--text-sub)">绑定码（' + esc(cdate(r.expireAt)) + ' 前有效）</div>'
          + '<div style="font-size:30px;letter-spacing:6px;font-weight:700;margin:10px 0;font-family:monospace">'
          + esc(r.code) + '</div>'
          + '<div style="color:var(--text-sub);font-size:13px">让负责人用微信关注「' + esc(r.mpName) + '」公众号后发送：'
          + '<br><b>' + esc(r.bindKeyword) + ' ' + esc(r.code) + '</b></div></div>';
        renderWxMpBar();
      } catch (e) {
        modalError('wxmpErr', e.message);
      } finally {
        unlockBtn(btn);
      }
    };

    draw();
  };

  window.unbindWxMp = async function (id) {
    try {
      await api('/api/v1/wxmp/followers/' + id, { method: 'DELETE' });
      closeModal();
      openWxMpBind();
      renderWxMpBar();
    } catch (e) {
      banner('danger', e.message);
    }
  };

  // R6-P0-3：推送前先预览可编辑，确认后再发送；推送后在服务器归档，可查历史版本
  window.pushReport = async function () {
    try {
      let st = WXMP_STATUS;
      if (!st) st = await api('/api/v1/wxmp/status');
      let rep = null;
      try { rep = await api('/api/v1/ops/report/daily'); } catch (e) { rep = null; }
      const text = (rep && rep.text) || '';
      const body = ((rep && rep.appointments === 0 && Number(rep.totalCalls || 0) > 0)
        ? '<div class="banner banner-warn" style="margin-bottom:8px">今日有来电但没有成功预约，请核对后视需要调整推送文案。</div>'
        : '')
        + '<div class="field-hint" style="margin-bottom:6px">以下为系统生成的今日日报，可直接编辑；推送后原文与修改稿都会留档。</div>'
        + '<textarea id="reportEditText" rows="11" style="width:100%;font-size:13px;line-height:1.7;padding:10px 12px;'
        + 'border:1px solid var(--border);border-radius:9px">' + esc(text) + '</textarea>';
      const foot = '<button class="btn btn-ghost" onclick="showReportHistory()">历史版本</button>'
        + '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" id="reportPushConfirm" onclick="doPushReport()">确认推送</button>';
      openModal('预览今日日报', body, foot);
    } catch (e) {
      banner('danger', '日报预览失败：' + (e.message || '请稍后重试'), {
        actionLabel: '重试', onAction: function () { pushReport(); }
      });
    }
  };

  window.doPushReport = async function () {
    const el = document.getElementById('reportEditText');
    const edited = el ? el.value : '';
    try {
      let st = WXMP_STATUS;
      if (!st) st = await api('/api/v1/wxmp/status');
      if (!st || !st.enabled) {
        // 未接入：直接打开接收人配置，绝不调用推送接口
        closeModal();
        openWxMpBind();
        return;
      }
      const r = await api('/api/v1/ops/report/daily/push', { method: 'POST', body: { text: edited } });
      const ok = !!(r && r.delivered);
      const status = (r && r.status) || 'FAIL';
      const title = (r && r.title) || (ok ? '日报已送达' : '日报未发出');
      const detail = (r && r.detail) || '';
      let body = '<div style="display:flex;align-items:center;gap:8px;margin-bottom:10px">'
        + '<span class="tag ' + (ok ? 'tag-green' : 'tag-red') + '">' + (ok ? '已送达' : '未送达') + '</span>'
        + '<span style="font-size:12.5px;color:var(--text-sub)">' + esc(detail) + '</span></div>';
      if (!ok) {
        if (status === 'NOBIND') {
          body += '<div class="banner banner-warn" style="margin-bottom:10px">'
            + '还没有负责人绑定公众号，本次日报没有发出。先点「管理接收人」生成绑定码，'
            + '让负责人用微信发「绑定 码」完成绑定。</div>';
        } else if (status === 'NEED_INTERACT') {
          body += '<div class="banner banner-warn" style="margin-bottom:10px">'
            + '接收人最近 48 小时没有与公众号互动，微信拒绝主动下发。'
            + '让负责人在公众号里发一句关键词即可重新打开窗口，然后点「重试」。</div>';
        } else if (status === 'NO_CHANNEL') {
          body += '<div class="banner banner-warn" style="margin-bottom:10px">'
            + '公众号通道未接入或未配置，日报只生成在服务器日志里，没有送达任何人。</div>';
        } else {
          body += '<div class="banner banner-danger" style="margin-bottom:10px">'
            + '推送通道返回失败，请检查公众号配置后重试。</div>';
        }
      }
      body += '<div style="white-space:pre-wrap;font-size:13px;line-height:1.7;padding:10px 12px;'
        + 'border:1px dashed var(--border);border-radius:9px;background:var(--surface-2)">'
        + esc((r && r.reportText) || edited || '') + '</div>'
        + '<div class="field-hint" style="margin-top:10px">推送时间：'
        + esc((r && r.pushedAt ? String(r.pushedAt).replace('T', ' ').substring(0, 19) : '')) + '</div>';
      const foot = ok
        ? '<button class="btn btn-ghost" onclick="showReportHistory()">历史版本</button>'
          + '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        : '<button class="btn btn-ghost" onclick="closeModal();openWxMpBind()">管理接收人</button>'
          + '<button class="btn btn-primary" onclick="closeModal();pushReport()">重试</button>'
          + '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>';
      openModal(title, body, foot);
      renderWxMpBar();
    } catch (e) {
      banner('danger', '日报推送失败：' + (e.message || '请稍后重试'), {
        actionLabel: '重试', onAction: function () { doPushReport(); },
        secondLabel: '管理接收人', secondAction: function () { openWxMpBind(); }
      });
    }
  };

  window.showReportHistory = async function () {
    try {
      const rows = await api('/api/v1/ops/report/daily/history') || [];
      const body = rows.length
        ? rows.map(function (h) {
            return '<div style="border:1px dashed var(--border);border-radius:9px;padding:10px 12px;margin-bottom:8px">'
              + '<div style="font-size:12px;color:var(--text-sub);margin-bottom:4px">'
              + esc(String(h.pushedAt || h.createdAt || '').replace('T', ' ').substring(0, 19))
              + ' · ' + esc(h.reportDate) + ' · ' + (h.edited ? '已编辑后发送' : '系统原文')
              + ' · ' + esc(h.pushStatus || '') + '</div>'
              + '<div style="white-space:pre-wrap;font-size:12.5px;line-height:1.6">' + esc(h.finalText || '') + '</div>'
              + '</div>';
          }).join('')
        : '<div class="empty">还没有推送记录</div>';
      openModal('日报推送历史', body, '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
    } catch (e) {
      banner('danger', e.message || '历史版本加载失败');
    }
  };

  function currentTenantName() {
    const t = (state.me.tenants || []).filter(function (x) { return sameTenant(x.id, state.tenantId); })[0];
    return t ? t.name : '未选择';
  }

  // ==================== 弹窗 ====================

  /** 日期框占位统一
   *  浏览器原生的 date / month / datetime-local 在中文环境会把占位画成
   *  「yyyy/mm/日」「---- 年 -- 月」这种中英混排，和全站文案不统一，而且这几个
   *  类型不接受 placeholder 属性，改不了文案。
   *  办法：空值时给框挂 .dt-ph，CSS 把原生文字调成透明、用一张 SVG 画 yyyy/mm/dd；
   *  有值、或聚焦（正在键盘输入分段）时摘掉，交回原生渲染。 */
  function markDatePh(el) {
    if (!el || !el.type) return;
    const t = el.type;
    if (t !== 'date' && t !== 'month' && t !== 'datetime-local') return;
    el.classList.toggle('dt-ph', !el.value);
  }

  function syncDatePlaceholders(root) {
    (root || document)
      .querySelectorAll('input[type="date"],input[type="month"],input[type="datetime-local"]')
      .forEach(markDatePh);
  }
  window.syncDatePlaceholders = syncDatePlaceholders;

  var uxModalOpener = null;

  function openModal(title, bodyHtml, footHtml, size) {
    const mask = document.getElementById('modalMask');
    if (mask && !mask.classList.contains('show')) {
      uxModalOpener = document.activeElement;
    }
    document.getElementById('modalTitle').textContent = title;
    document.getElementById('modalBody').innerHTML = bodyHtml;
    document.getElementById('modalFoot').innerHTML = footHtml || '';
    // 尺寸按内容给：病历、计划这类多字段长表单用 wide，一句话确认仍用默认窄弹窗。
    const box = document.querySelector('#modalMask .modal');
    if (box) { box.className = 'modal' + (size ? ' modal-' + size : ''); }
    mask.classList.add('show');
    // 弹窗体整体重渲染，日期框的占位状态跟着重算一次
    syncDatePlaceholders(document.getElementById('modalBody'));
    // 打开后焦点进入弹窗，键盘用户可直接 Tab/输入，Esc 可关闭
    setTimeout(function () {
      if (!mask.classList.contains('show')) return;
      const target = document.querySelector('#modalMask .modal input:not([type="hidden"]):not([disabled]),'
        + '#modalMask .modal select:not([disabled]),#modalMask .modal textarea:not([disabled]),'
        + '#modalMask .modal button:not([disabled])');
      if (target && target.focus) { try { target.focus({ preventScroll: true }); } catch (e) { target.focus(); } }
      else if (box && box.focus) { try { box.focus({ preventScroll: true }); } catch (e) { box.focus(); } }
    }, 30);
  }

  window.closeModal = function () {
    document.getElementById('modalMask').classList.remove('show');
    const opener = uxModalOpener;
    uxModalOpener = null;
    if (opener && opener.focus && document.body.contains(opener)) {
      setTimeout(function () { try { opener.focus({ preventScroll: true }); } catch (e) { opener.focus(); } }, 0);
    }
  };

  function modalError(id, msg) {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = msg || '';
    el.style.display = msg ? 'block' : 'none';
  }

  /**
   * 必填项实时校验：用户每改一个字段就重新计算还缺哪些，
   * 避免"填了第一个，错误提示还停留在三个都必填"的旧文案。
   */
  function requiredFields(defs) {
    return defs.map(function (d) {
      return { id: d.id, label: d.label, el: document.getElementById(d.id) };
    });
  }

  function missingRequired(fields) {
    return fields.filter(function (f) { return f.el && !f.el.value.trim(); })
      .map(function (f) { return f.label; });
  }

  function bindLiveRequired(defs, errorId) {
    const fields = requiredFields(defs);
    fields.forEach(function (f) {
      if (!f.el) return;
      function refresh() {
        const missing = missingRequired(fields);
        modalError(errorId, missing.length ? '还需填写：' + missing.join('、') : '');
      }
      f.el.addEventListener('input', refresh);
      f.el.addEventListener('change', refresh);
    });
    return fields;
  }

  function validateRequired(fields, errorId) {
    const missing = missingRequired(fields);
    if (missing.length) {
      modalError(errorId, '请填写：' + missing.join('、'));
      return false;
    }
    modalError(errorId, '');
    return true;
  }

  // ---- 开通商户 ----
  window.openMerchantModal = function () {
    const body =
      '<div id="mErr" class="login-error"></div>'
      + '<div class="section-title">商户（合同主体）</div>'
      + '<div class="field"><label>商户名称 <span class="req">*</span></label><input id="mName" placeholder="如：康乐齿科连锁"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>联系人</label><input id="mContact" placeholder="张院长"></div>'
      + '<div class="field"><label>联系电话</label><input id="mPhone" inputmode="numeric" maxlength="11" placeholder="13900005555"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>服务月数</label><input id="mMonths" type="number" value="12" min="1"></div>'
      + '<div class="field"><label>门店数上限</label><input id="mQuota" type="number" value="3" min="1"></div>'
      + '</div>'
      + '<div class="section-title">首店</div>'
      + '<div class="field"><label>门店名称 <span class="req">*</span></label><input id="sName" placeholder="如：康乐齿科（三里屯店）"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>公布号码（患者拨打） <span class="req">*</span></label><input id="sPublic" placeholder="010-88880003"></div>'
      + '<div class="field"><label>转移落地号码（选填）</label><input id="sTransfer" placeholder="400-100-0003"></div>'
      + '</div>'
      + '<div class="field"><label>门店地址</label><input id="sAddress" placeholder="三里屯路 19 号"></div>'
      + '<div class="field"><label>营业时间</label><input id="sHours" placeholder="每天 09:00–18:00"></div>'
      + '<div class="section-title">管理员账号</div>'
      + '<div class="field"><label>登录名 <span class="req">*</span>（建议直接用手机号）</label><input id="aUser" placeholder="13900005555"></div>'
      + '<div class="field"><label>姓名</label><input id="aName" placeholder="张院长"></div>'
      + '<div class="field-hint">初始密码由系统生成，开通成功后只显示一次</div>';

    const foot = '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitMerchant()">开通</button>';
    openModal('开通商户', body, foot);
    bindLiveRequired([
      { id: 'mName', label: '商户名称' },
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
      { id: 'aUser', label: '管理员登录名' },
    ], 'mErr');
  };

  window.submitMerchant = async function () {
    const btn = document.getElementById('mSubmit');
    const required = requiredFields([
      { id: 'mName', label: '商户名称' },
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
      { id: 'aUser', label: '管理员登录名' },
    ]);
    if (!validateRequired(required, 'mErr')) return;
    const contactPhoneErr = phoneError('mPhone', false);
    if (contactPhoneErr) { modalError('mErr', contactPhoneErr); return; }
    const name = document.getElementById('mName').value.trim();
    const storeName = document.getElementById('sName').value.trim();
    const adminUsername = document.getElementById('aUser').value.trim();
    btn.disabled = true;
    btn.textContent = '开通中…';
    try {
      const result = await api('/api/v1/admin/merchants', {
        method: 'POST',
        tenant: null,
        body: {
          name: name,
          contactName: document.getElementById('mContact').value.trim(),
          contactPhone: document.getElementById('mPhone').value.trim(),
          serviceMonths: Number(document.getElementById('mMonths').value) || 12,
          storeQuota: Number(document.getElementById('mQuota').value) || 3,
          firstStore: {
            name: storeName,
            publicPhone: document.getElementById('sPublic').value.trim(),
            transferNumber: document.getElementById('sTransfer').value.trim(),
            address: document.getElementById('sAddress').value.trim(),
            businessHours: document.getElementById('sHours').value.trim(),
          },
          adminUsername: adminUsername,
          adminDisplayName: document.getElementById('aName').value.trim(),
          adminPhone: document.getElementById('mPhone').value.trim(),
        },
      });
      showCredential('开通成功 · 请把密码交给客户', result.credential);
      loadMerchants(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '开通';
    }
  };

  // ---- 加开门店 ----
  window.openStoreModal = function () {
    if (!state.detailMerchantId) return;
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>门店名称 <span class="req">*</span></label><input id="sName" placeholder="如：望京二店"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>公布号码 <span class="req">*</span></label><input id="sPublic"></div>'
      + '<div class="field"><label>转移落地号码（选填）</label><input id="sTransfer" placeholder="留空则不启用呼叫转移"></div>'
      + '</div>'
      + '<div class="field"><label>门店地址</label><input id="sAddress"></div>'
      + '<div class="field"><label>营业时间</label><input id="sHours"></div>'
      + '<div class="field-hint">受合同门店数上限约束；开通后该商户现有管理员会自动获得新门店访问权</div>';
    openModal('加开门店', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitStore()">开通门店</button>');
    bindLiveRequired([
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
    ], 'mErr');
  };

  window.submitStore = async function () {
    const btn = document.getElementById('mSubmit');
    const required = requiredFields([
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
    ]);
    if (!validateRequired(required, 'mErr')) return;
    const name = document.getElementById('sName').value.trim();
    btn.disabled = true;
    btn.textContent = '开通中…';
    try {
      await api('/api/v1/admin/merchants/' + state.detailMerchantId + '/stores', {
        method: 'POST', tenant: null,
        body: {
          name: name,
          publicPhone: document.getElementById('sPublic').value.trim(),
          transferNumber: document.getElementById('sTransfer').value.trim(),
          address: document.getElementById('sAddress').value.trim(),
          businessHours: document.getElementById('sHours').value.trim(),
        },
      });
      closeModal();
      banner('info', '门店已开通，现有管理员已自动获得访问权');
      loadDetail(state.detailMerchantId, true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '开通门店';
    }
  };

  // ---- 门店管理（平台跨商户） ----
  async function loadStores(force) {
    if (!force && !beginLoad('stores')) return;
    const body = document.getElementById('storeAdminBody');
    if (!body) return;
    body.innerHTML = '<tr><td colspan="7" class="empty">加载中…</td></tr>';
    try {
      const keyword = document.getElementById('storeKeyword').value.trim();
      const list = await api('/api/v1/admin/stores'
        + (keyword ? '?keyword=' + encodeURIComponent(keyword) : ''), { tenant: null });
      state.stores = list || [];
      renderStores();
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">加载失败：' + esc(e.message) + '</td></tr>';
    }
  }
  // P2-2：console.html 的搜索/回车/刷新按钮内联调用 loadStores，此前仅局部定义导致 ReferenceError。
  window.loadStores = loadStores;

  function renderStores() {
    const body = document.getElementById('storeAdminBody');
    if (!body) return;
    if (!state.stores.length) {
      body.innerHTML = '<tr><td colspan="7" class="empty">没有匹配的门店</td></tr>';
      return;
    }
    body.innerHTML = state.stores.map(function (s) {
      const enabled = s.status === 1;
      return '<tr>'
        + '<td><b>' + esc(s.name) + '</b></td>'
        + '<td>' + esc(s.merchantName || '—') + '</td>'
        + '<td>' + esc(s.publicPhone || '—') + '</td>'
        + '<td>' + esc(s.transferNumber || '—') + '</td>'
        + '<td>' + esc(s.businessHours || '—') + '</td>'
        + '<td>' + statusTag(s.serviceStatusText || (enabled ? '服务中' : '已停用')) + '</td>'
        + '<td>'
        + '<button class="btn btn-ghost btn-sm" onclick="openStoreMiniAppCode(' + s.id + ')">小程序码</button> '
        + '<button class="btn btn-ghost btn-sm" onclick="openStoreAdminModal(' + s.id + ')">编辑</button> '
        + '<button class="btn btn-ghost btn-sm" onclick="toggleStoreStatus(' + s.id + ',' + (enabled ? 0 : 1) + ')">'
        + (enabled ? '停用' : '启用') + '</button>'
        + '</td></tr>';
    }).join('');
  }

  window.openStoreMiniAppCode = async function (id) {
    const store = state.stores.filter(function (s) { return s.id === id; })[0] || {};
    openModal('门店小程序码',
      '<div id="mErr" class="login-error"></div>'
      + '<div id="miniAppCodeBody" class="empty">正在生成 ' + esc(store.name || '门店') + ' 的小程序码…</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>');
    try {
      const d = await api('/api/v1/admin/stores/' + id + '/miniapp-code', {
        method: 'POST', tenant: null,
      });
      const image = 'data:' + d.mimeType + ';base64,' + d.imageBase64;
      document.getElementById('miniAppCodeBody').innerHTML = '<div style="text-align:center">'
        + '<img src="' + image + '" alt="' + esc(d.storeName) + '小程序码" '
        + 'style="width:280px;max-width:100%;aspect-ratio:1;border-radius:12px">'
        + '<h3>' + esc(d.storeName) + '</h3>'
        + '<p class="subtitle">扫码后进入该门店首页，自动展示门店名称与门店信息</p>'
        + '<p><b>入口页面：</b>' + esc(d.page) + '<br><b>场景参数：</b>' + esc(d.scene) + '</p>'
        + '<a class="btn btn-primary" href="' + image + '" download="'
        + esc(d.storeName) + '-小程序码' + (d.mimeType === 'image/jpeg' ? '.jpg' : '.png')
        + '">下载小程序码</a>'
        + '</div>';
    } catch (e) {
      modalError('mErr', e.message);
      document.getElementById('miniAppCodeBody').innerHTML = '<div class="empty">'
        + '小程序码生成失败。入口参数为 <b>pages/home/index?storeId=' + id + '</b>'
        + '</div>';
    }
  };

  window.toggleStoreStatus = async function (id, status) {
    const action = status === 0 ? '停用' : '启用';
    const tip = status === 0 ? '停用后呼叫转移会关闭，电话将回落到门店原号码。' : '';
    if (!confirm('确认' + action + '该门店？' + tip)) return;
    try {
      await api('/api/v1/admin/stores/' + id + '/status?status=' + status, { method: 'POST', tenant: null });
      banner('info', '门店已' + action);
      loadStores(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  window.openStoreAdminModal = async function (id) {
    // 一律按 id 取详情回显：列表可能因为搜索/节流/未加载而不含该门店，导致编辑表单全空
    let editing = null;
    if (id) {
      try {
        editing = await api('/api/v1/admin/stores/' + id, { tenant: null });
      } catch (e) {
        banner('error', '读取门店详情失败：' + e.message);
        return;
      }
    }
    let merchants = [];
    if (!editing) {
      try {
        merchants = await api('/api/v1/admin/merchants', { tenant: null });
      } catch (e) {
        banner('error', e.message);
        return;
      }
      if (!merchants || !merchants.length) {
        banner('warn', '还没有商户，请先在“商户管理”开通商户');
        return;
      }
    }
    const s = editing || {};
    const merchantField = editing
      ? '<div class="field"><label>所属商户</label><input value="' + esc(s.merchantName || '') + '" disabled></div>'
      : '<div class="field"><label>所属商户 <span class="req">*</span></label><select id="sMerchant">'
        + merchants.map(function (m) {
          return '<option value="' + m.id + '">' + esc(m.name) + '</option>';
        }).join('')
        + '</select></div>';
    const body = '<div id="mErr" class="login-error"></div>'
      + merchantField
      + '<div class="field"><label>门店名称 <span class="req">*</span></label><input id="sName" value="' + esc(s.name || '') + '"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>公布号码（患者拨打） <span class="req">*</span></label><input id="sPublic" value="' + esc(s.publicPhone || '') + '"></div>'
      + '<div class="field"><label>转移落地号码（选填）</label><input id="sTransfer" value="' + esc(s.transferNumber || '') + '"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>联系人</label><input id="sContactName" value="' + esc(s.contactName || '') + '"></div>'
      + '<div class="field"><label>联系电话</label><input id="sContactPhone" value="' + esc(s.contactPhone || '') + '"></div>'
      + '</div>'
      + '<div class="field"><label>营业时间</label><input id="sHours" value="' + esc(s.businessHours || '') + '"></div>'
      + '<div class="field"><label>门店地址</label><input id="sAddress" value="' + esc(s.address || '') + '"></div>'
      + '<div class="field"><label>停车说明</label><input id="sParking" value="' + esc(s.parking || '') + '"></div>'
      + '<div class="field"><label>月服务费</label><input id="sFee" type="number" step="0.01" value="'
      + (s.monthlyFee == null ? '' : s.monthlyFee) + '"></div>';
    const foot = '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitStoreAdmin('
      + (editing ? editing.id : 'null') + ')">保存</button>';
    openModal(editing ? '编辑门店' : '新增门店', body, foot);
    bindLiveRequired([
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
    ], 'mErr');
  };

  window.submitStoreAdmin = async function (id) {
    const btn = document.getElementById('mSubmit');
    const required = requiredFields([
      { id: 'sName', label: '门店名称' },
      { id: 'sPublic', label: '公布号码' },
    ]);
    if (!validateRequired(required, 'mErr')) return;
    const feeValue = document.getElementById('sFee').value.trim();
    const payload = {
      name: document.getElementById('sName').value.trim(),
      publicPhone: document.getElementById('sPublic').value.trim(),
      transferNumber: document.getElementById('sTransfer').value.trim(),
      contactName: document.getElementById('sContactName').value.trim(),
      contactPhone: document.getElementById('sContactPhone').value.trim(),
      businessHours: document.getElementById('sHours').value.trim(),
      address: document.getElementById('sAddress').value.trim(),
      parking: document.getElementById('sParking').value.trim(),
      monthlyFee: feeValue ? Number(feeValue) : null,
    };
    btn.disabled = true;
    btn.textContent = '保存中…';
    try {
      if (id) {
        await api('/api/v1/admin/stores/' + id, { method: 'POST', tenant: null, body: payload });
      } else {
        const merchantId = document.getElementById('sMerchant').value;
        await api('/api/v1/admin/stores?merchantId=' + merchantId, { method: 'POST', tenant: null, body: payload });
      }
      closeModal();
      banner('info', '门店资料已保存');
      loadStores(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '保存';
    }
  };

  // ---- 营销活动（租户给患者小程序发代金券/积分） ----
  const CAMPAIGN_TEMPLATES = {
    store: {
      title: '新客到店礼', subtitle: '到店即领 50 元代金券',
      description: '完成资料登记即可领取，到店消费满 200 元直接抵扣。',
      rewardType: 'COUPON', rewardName: '50 元代金券', rewardValue: 50,
      rewardThreshold: '满 200 元可用，领取后 30 天内有效', totalStock: 500,
    },
    share: {
      title: '分享有礼', subtitle: '邀请好友，双方各得 100 积分',
      description: '把活动分享给好友，好友领取后你也能获得积分，积分可兑换洁牙券。',
      rewardType: 'POINTS', rewardName: '100 积分', rewardValue: 100,
      rewardThreshold: '积分可在门店兑换洁牙券或抵扣项目', totalStock: 1000,
    },
    new: {
      title: '新客首诊礼', subtitle: '首诊即送 30 元检查券',
      description: '新患者首次到店检查即可领取，用于抵扣全景片或口腔检查费用。',
      rewardType: 'COUPON', rewardName: '30 元检查券', rewardValue: 30,
      rewardThreshold: '限新患者首诊使用，不与其他优惠同享', totalStock: 300,
    },
    repeat: {
      title: '复诊回馈', subtitle: '复诊后送 200 积分',
      description: '完成治疗后按时复诊，赠送积分用于兑换洁牙或护理项目。',
      rewardType: 'POINTS', rewardName: '200 积分', rewardValue: 200,
      rewardThreshold: '复诊完成后自动发放，积分有效期 12 个月', totalStock: 800,
    },
  };

  function fmtCampaignDate(value) {
    if (!value) return '—';
    return String(value).replace('T', ' ').substring(0, 16);
  }

  function toDateTimeInput(value) {
    const d = value instanceof Date ? value : new Date(value);
    if (isNaN(d.getTime())) return '';
    const pad = function (n) { return String(n).padStart(2, '0'); };
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
      + 'T' + pad(d.getHours()) + ':' + pad(d.getMinutes());
  }

  // ---- 小程序设置（增长包） ----
  async function loadMiniApp() {
    if (!beginLoad('miniapp')) return;
    const wrap = document.getElementById('miniAppStatusWrap');
    const entry = document.getElementById('miniAppEntry');
    if (!wrap || !entry) return;
    wrap.innerHTML = '<div class="empty">加载中…</div>';
    entry.innerHTML = '<div class="empty">加载中…</div>';
    try {
      const d = await api('/api/v1/admin/miniapp/settings');
      state.miniAppSettings = d;
      wrap.innerHTML = '<div class="info-grid">'
        + infoItem('门店', d.storeName)
        + infoItem('患者小程序', d.miniappEnabled ? '已开通' : '未开通')
        + infoItem('营销活动', d.marketingEnabled ? '已开通' : '未开通')
        + infoItem('AI 电话', d.aiPhoneEnabled ? '已开通' : '未开通')
        + '</div>';
      entry.className = '';
      entry.innerHTML = '<div class="mini-kv"><span>入口页面</span><code>' + esc(d.entryPage) + '</code></div>'
        + '<div class="mini-kv"><span>场景参数</span><code>' + esc(d.scene) + '</code></div>'
        + '<div class="mini-note">患者扫码进入本店首页，自动展示门店名称、地址、营业时间与电话。'
        + '小程序码里带着门店参数，所以一个码只对应一家店，连锁不能混用。</div>'
        + '<div class="mini-kv"><span>换店提醒</span><code>切换门店后需重新生成</code></div>';
    } catch (e) {
      const denied = /403|未开通|权限/.test(e.message || '');
      wrap.innerHTML = '<div class="empty">' + (denied
        ? '当前门店未开通增长包（小程序 + 营销活动），开通后菜单与页面自动出现。'
        : '加载失败：' + esc(e.message)) + '</div>';
      entry.innerHTML = '<div class="empty">—</div>';
    }
  }

  window.genMiniAppQr = async function () {
    const area = document.getElementById('miniAppQrArea');
    if (!area) return;
    area.className = 'empty';
    area.textContent = '正在生成小程序码…';
    try {
      const d = await api('/api/v1/admin/miniapp/qrcode', { method: 'POST' });
      const image = 'data:' + d.mimeType + ';base64,' + d.imageBase64;
      area.className = 'mini-qr';
      area.innerHTML = '<div style="text-align:center">'
        + '<img src="' + image + '" alt="门店小程序码" '
        + 'style="width:260px;max-width:100%;aspect-ratio:1;border-radius:12px">'
        + '<p class="subtitle">' + esc(d.storeName) + ' · ' + esc(d.scene) + '</p>'
        + '<a class="btn btn-primary" href="' + image + '" download="'
        + esc(d.storeName) + '-小程序码' + (d.mimeType === 'image/jpeg' ? '.jpg' : '.png')
        + '">下载小程序码</a>'
        + '</div>';
    } catch (e) {
      area.className = 'empty';
      area.textContent = '生成失败：' + e.message;
    }
  };

  async function loadMarketing(force) {
    if (!force && !beginLoad('marketing')) return;
    const body = document.getElementById('campaignBody');
    if (!body) return;
    body.innerHTML = '<tr><td colspan="6" class="empty">加载中…</td></tr>';
    try {
      const keyword = document.getElementById('campaignKeyword').value.trim();
      const status = document.getElementById('campaignStatus').value;
      const params = [];
      if (keyword) params.push('keyword=' + encodeURIComponent(keyword));
      if (status !== '') params.push('status=' + status);
      const query = params.length ? '?' + params.join('&') : '';
      const results = await Promise.all([
        api('/api/v1/admin/marketing/campaigns' + query),
        api('/api/v1/admin/marketing/campaigns/stats'),
        api('/api/v1/admin/marketing/points/rate').catch(function () { return null; }),
        api('/api/v1/admin/marketing/points/share-reward').catch(function () { return null; }),
      ]);
      state.marketing = results[0] || [];
      renderMarketingStats(results[1] || {});
      const rateInput = document.getElementById('pointsRate');
      if (rateInput && results[2]) rateInput.value = results[2];
      const shareInput = document.getElementById('shareRewardPoints');
      if (shareInput && results[3]) shareInput.value = results[3];
      renderMarketing();
    } catch (e) {
      body.innerHTML = '<tr><td colspan="6" class="empty">加载失败：' + esc(e.message) + '</td></tr>';
    }
  }

  function renderMarketingStats(stats) {
    const set = function (id, value) {
      const el = document.getElementById(id);
      if (el) el.textContent = value == null ? '—' : value;
    };
    set('marketingStatTotal', stats.campaignCount);
    set('marketingStatActive', stats.activeCount);
    set('marketingStatClaimed', stats.claimedTotal);
    set('marketingStatStock', stats.remainingStock);
  }

  window.savePointsRate = async function () {
    const rate = Number(cval('pointsRate'));
    if (!rate || rate < 1) { cFail(new Error('积分兑换比例必须大于 0')); return; }
    try {
      await api('/api/v1/admin/marketing/points/rate', {
        method: 'POST', body: { pointsPerYuan: rate }
      });
      cOk('积分兑换比例已保存');
    } catch (e) { cFail(e); }
  };

  window.saveShareReward = async function () {
    const points = Number(cval('shareRewardPoints'));
    if (!points || points < 1) { cFail(new Error('分享奖励积分必须大于 0')); return; }
    try {
      await api('/api/v1/admin/marketing/points/share-reward', {
        method: 'POST', body: { points: points }
      });
      cOk('分享奖励积分已保存');
    } catch (e) { cFail(e); }
  };

  function renderMarketing() {
    const body = document.getElementById('campaignBody');
    if (!body) return;
    if (!state.marketing.length) {
      body.innerHTML = '<tr><td colspan="6" class="empty">还没有营销活动，点击右上角“新建活动”开始</td></tr>';
      return;
    }
    const manage = has('marketing:manage');
    body.innerHTML = state.marketing.map(function (c) {
      const reward = c.rewardType === 'COUPON'
        ? '¥' + c.rewardValue
        : c.rewardValue + ' 积分';
      const actions = [];
      if (manage) {
        actions.push('<button class="btn btn-ghost btn-sm" onclick="openCampaignModal(' + c.id + ')">编辑</button>');
        actions.push('<button class="btn btn-ghost btn-sm" onclick="toggleCampaignStatus('
          + c.id + ',' + (c.status === 1 ? 0 : 1) + ')">'
          + (c.status === 1 ? '下线' : '上线') + '</button>');
      }
      actions.push('<button class="btn btn-ghost btn-sm" onclick="showCampaignClaims(' + c.id + ')">领取记录</button>');
      return '<tr>'
        + '<td><div class="camp-title">' + esc(c.title) + '</div>'
        + '<div class="camp-code">' + esc(c.code || '') + '</div>'
        + '<div class="camp-sub">' + esc(c.subtitle || '') + '</div></td>'
        + '<td><b>' + esc(reward) + '</b><div class="camp-sub">' + esc(c.rewardName || '') + '</div></td>'
        + '<td>' + c.claimedCount + ' / ' + c.totalStock
        + '<div class="camp-progress"><span style="width:' + Math.min(100, c.claimRate || 0) + '%"></span></div>'
        + '<div class="camp-sub">剩余 ' + c.remainingStock + ' 份</div></td>'
        + '<td>' + fmtCampaignDate(c.startAt) + '<div class="camp-sub">至 ' + fmtCampaignDate(c.endAt) + '</div></td>'
        + '<td>' + statusTag(c.statusText || '—') + '</td>'
        + '<td>' + actions.join(' ') + '</td>'
        + '</tr>';
    }).join('');
  }

  window.applyCampaignTemplate = function (key) {
    const tpl = CAMPAIGN_TEMPLATES[key];
    if (!tpl) return;
    Object.keys(tpl).forEach(function (field) {
      const el = document.getElementById('c_' + field);
      if (el) el.value = tpl[field];
    });
    syncCampaignRewardHint();
    modalError('mErr', '');
  };

  window.syncCampaignRewardHint = function () {
    const type = document.getElementById('c_rewardType').value;
    const hint = document.getElementById('campaignRewardHint');
    if (hint) {
      hint.textContent = type === 'POINTS'
        ? '积分数量，例如 100；患者领取后进入积分账户'
        : '代金券面额，例如 50；单位默认为元';
    }
  };

  window.openCampaignModal = function (id) {
    const editing = id ? state.marketing.filter(function (c) { return c.id === id; })[0] : null;
    const c = editing || {};
    const now = new Date();
    const end = new Date(now.getTime() + 30 * 24 * 60 * 60 * 1000);
    const startValue = editing ? toDateTimeInput(c.startAt) : toDateTimeInput(now);
    const endValue = editing ? toDateTimeInput(c.endAt) : toDateTimeInput(end);
    const templates = editing ? '' :
      '<div class="section-title">从模板开始</div>'
      + '<div class="camp-templates">'
      + '<button class="btn btn-ghost" onclick="applyCampaignTemplate(\'store\')">到店礼 · 50 元代金券</button>'
      + '<button class="btn btn-ghost" onclick="applyCampaignTemplate(\'share\')">分享有礼 · 100 积分</button>'
      + '<button class="btn btn-ghost" onclick="applyCampaignTemplate(\'new\')">新客首诊 · 30 元券</button>'
      + '<button class="btn btn-ghost" onclick="applyCampaignTemplate(\'repeat\')">复诊回馈 · 200 积分</button>'
      + '</div>';
    const body = '<div id="mErr" class="login-error"></div>'
      + templates
      + '<div class="section-title">活动信息</div>'
      + '<div class="field"><label>活动名称 <span class="req">*</span></label>'
      + '<input id="c_title" value="' + esc(c.title || '') + '" placeholder="如：新客到店礼"></div>'
      + '<div class="field"><label>活动副标题</label>'
      + '<input id="c_subtitle" value="' + esc(c.subtitle || '') + '" placeholder="一句话说明奖励"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>奖励类型 <span class="req">*</span></label>'
      + '<select id="c_rewardType" onchange="syncCampaignRewardHint()">'
      + '<option value="COUPON"' + ((c.rewardType || 'COUPON') === 'COUPON' ? ' selected' : '') + '>代金券</option>'
      + '<option value="POINTS"' + (c.rewardType === 'POINTS' ? ' selected' : '') + '>积分</option>'
      + '</select></div>'
      + '<div class="field"><label>奖励名称 <span class="req">*</span></label>'
      + '<input id="c_rewardName" value="' + esc(c.rewardName || '') + '" placeholder="如：50 元代金券"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>奖励数值 <span class="req">*</span></label>'
      + '<input id="c_rewardValue" type="number" min="1" value="' + (c.rewardValue || '') + '">'
      + '<div class="field-hint" id="campaignRewardHint"></div></div>'
      + '<div class="field"><label>发放总量 <span class="req">*</span></label>'
      + '<input id="c_totalStock" type="number" min="1" value="' + (c.totalStock || '') + '">'
      + '<div class="field-hint">已领取 ' + (c.claimedCount || 0) + ' 份，总量不能低于该值</div></div>'
      + '</div>'
      + '<div class="field"><label>使用门槛说明</label>'
      + '<input id="c_rewardThreshold" value="' + esc(c.rewardThreshold || '') + '" placeholder="如：满 200 元可用"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>最低消费金额（元）</label>'
      + '<input id="c_minSpend" type="number" min="0" step="0.01" value="' + (c.minSpend == null ? 0 : c.minSpend) + '">'
      + '<div class="field-hint">0 表示无门槛；领取后固化到券实例</div></div>'
      + '<div class="field"><label>领取后有效天数</label>'
      + '<input id="c_validDays" type="number" min="1" max="3650" value="' + (c.validDays || 30) + '"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>开始时间 <span class="req">*</span></label>'
      + '<input id="c_startAt" type="datetime-local" value="' + startValue + '"></div>'
      + '<div class="field"><label>结束时间 <span class="req">*</span></label>'
      + '<input id="c_endAt" type="datetime-local" value="' + endValue + '"></div>'
      + '</div>'
      + '<div class="field"><label>活动说明</label>'
      + '<input id="c_description" value="' + esc(c.description || '') + '" placeholder="领取规则、使用范围"></div>'
      + '<div class="field"><label>上线状态</label><select id="c_status">'
      + '<option value="1"' + ((c.status == null || c.status === 1) ? ' selected' : '') + '>立即上线</option>'
      + '<option value="0"' + (c.status === 0 ? ' selected' : '') + '>暂不上线</option>'
      + '</select></div>'
      + '<div class="field-hint">上线后患者小程序首页立即可见；同一患者同一活动只能领取一次</div>';
    const foot = '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitCampaign('
      + (editing ? editing.id : 'null') + ')">保存</button>';
    openModal(editing ? '编辑活动' : '新建营销活动', body, foot);
    bindLiveRequired([
      { id: 'c_title', label: '活动名称' },
      { id: 'c_rewardName', label: '奖励名称' },
      { id: 'c_rewardValue', label: '奖励数值' },
      { id: 'c_totalStock', label: '发放总量' },
      { id: 'c_startAt', label: '开始时间' },
      { id: 'c_endAt', label: '结束时间' },
    ], 'mErr');
    syncCampaignRewardHint();
  };

  window.submitCampaign = async function (id) {
    const btn = document.getElementById('mSubmit');
    const required = requiredFields([
      { id: 'c_title', label: '活动名称' },
      { id: 'c_rewardName', label: '奖励名称' },
      { id: 'c_rewardValue', label: '奖励数值' },
      { id: 'c_totalStock', label: '发放总量' },
      { id: 'c_startAt', label: '开始时间' },
      { id: 'c_endAt', label: '结束时间' },
    ]);
    if (!validateRequired(required, 'mErr')) return;
    const rewardValue = Number(document.getElementById('c_rewardValue').value);
    const totalStock = Number(document.getElementById('c_totalStock').value);
    if (rewardValue <= 0) { modalError('mErr', '奖励数值必须大于 0'); return; }
    if (totalStock <= 0) { modalError('mErr', '发放总量必须大于 0'); return; }
    const start = document.getElementById('c_startAt').value;
    const end = document.getElementById('c_endAt').value;
    if (start >= end) { modalError('mErr', '开始时间必须早于结束时间'); return; }
    const payload = {
      title: document.getElementById('c_title').value.trim(),
      subtitle: document.getElementById('c_subtitle').value.trim(),
      description: document.getElementById('c_description').value.trim(),
      rewardType: document.getElementById('c_rewardType').value,
      rewardName: document.getElementById('c_rewardName').value.trim(),
      rewardValue: rewardValue,
      rewardThreshold: document.getElementById('c_rewardThreshold').value.trim(),
      minSpend: Number(document.getElementById('c_minSpend').value || 0),
      validDays: Number(document.getElementById('c_validDays').value || 30),
      totalStock: totalStock,
      startAt: start.length === 16 ? start + ':00' : start,
      endAt: end.length === 16 ? end + ':00' : end,
      status: Number(document.getElementById('c_status').value),
    };
    btn.disabled = true;
    btn.textContent = '保存中…';
    try {
      await api('/api/v1/admin/marketing/campaigns' + (id ? '/' + id : ''), {
        method: 'POST',
        body: payload,
      });
      closeModal();
      banner('info', '活动已保存，患者小程序将实时同步');
      loadMarketing(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '保存';
    }
  };

  window.toggleCampaignStatus = async function (id, status) {
    const action = status === 1 ? '上线' : '下线';
    if (!confirm('确认' + action + '该活动？' + (status === 0 ? '下线后患者小程序不再展示，已领取奖励不受影响。' : ''))) return;
    try {
      await api('/api/v1/admin/marketing/campaigns/' + id + '/status?status=' + status,
        { method: 'POST' });
      banner('info', '活动已' + action);
      loadMarketing(true);
    } catch (e) {
      banner('error', e.message);
    }
  };

  window.showCampaignClaims = async function (id) {
    const campaign = state.marketing.filter(function (c) { return c.id === id; })[0] || {};
    openModal('领取记录 · ' + (campaign.title || ''),
      '<div id="mErr" class="login-error"></div>'
      + '<div class="tbl-wrap"><table class="compact"><thead><tr>'
      + '<th>患者</th><th>手机号</th><th>奖励</th><th>兑换码</th><th>状态</th><th>来源</th><th>领取时间</th>'
      + '</tr></thead><tbody id="campaignClaimsBody">'
      + '<tr><td colspan="7" class="empty">加载中…</td></tr></tbody></table></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>');
    const body = document.getElementById('campaignClaimsBody');
    try {
      const claims = await api('/api/v1/admin/marketing/campaigns/' + id + '/claims');
      if (!claims || !claims.length) {
        body.innerHTML = '<tr><td colspan="7" class="empty">还没有患者领取</td></tr>';
        return;
      }
      const sourceText = { SHARE: '分享', STORE: '到店', DIRECT: '直接' };
      const statusText = { GRANTED: '未使用', LOCKED: '账单占用', USED: '已核销', VOID: '已作废' };
      body.innerHTML = claims.map(function (x) {
        const reward = x.rewardUnit === '积分'
          ? x.rewardValue + ' 积分'
          : '¥' + x.rewardValue + ' 代金券';
        return '<tr>'
          + '<td>' + esc(x.patientName || '—') + '</td>'
          + '<td>' + esc(x.phoneMasked || '—') + '</td>'
          + '<td><b>' + esc(reward) + '</b><div class="camp-sub">' + esc(x.rewardName || '') + '</div></td>'
          + '<td><span class="camp-code">' + esc(x.rewardCode || '—') + '</span></td>'
          + '<td>' + esc(statusText[x.status] || x.status || '—')
          + (x.rewardCode ? ' <button onclick="couponLogs(' + x.id + ')">记录</button>' : '') + '</td>'
          + '<td>' + esc(sourceText[x.source] || x.source || '—') + '</td>'
          + '<td>' + fmtCampaignDate(x.createdAt) + '</td>'
          + '</tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">加载失败：' + esc(e.message) + '</td></tr>';
    }
  };

  window.couponLogs = async function (claimId, billId) {
    const q = new URLSearchParams();
    if (claimId) q.set('claimId', claimId);
    if (billId) q.set('billId', billId);
    try {
      const logs = await api('/api/v1/admin/marketing/coupons/redeem-logs?' + q.toString());
      const rows = (logs || []).map(function (x) {
        return '<tr><td>' + (x.action === 'REDEEM' ? '核销' : '释放') + '</td>'
          + '<td>' + money(x.amount) + '</td><td>' + esc(x.operator || '—') + '</td>'
          + '<td>' + esc(cdate(x.createdAt)) + '</td><td>' + esc(x.remark || '—') + '</td></tr>';
      }).join('');
      openModal('代金券核销记录',
        '<table class="compact"><thead><tr><th>动作</th><th>抵扣金额</th><th>操作人</th><th>时间</th><th>说明</th></tr></thead>'
        + '<tbody>' + (rows || '<tr><td colspan="5" class="empty">还没有核销或释放记录</td></tr>') + '</tbody></table>',
        '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
    } catch (e) { cFail(e); }
  };

  window.loadMarketing = loadMarketing;

  // ---- 续费 ----
  window.openRenewModal = function (id, name) {
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div style="font-size:13px;margin-bottom:14px">为「<b>' + esc(name) + '</b>」续费</div>'
      + '<div class="field"><label>续费月数</label><input id="mMonths" type="number" value="12" min="1"></div>'
      + '<div class="field-hint">在原到期日基础上顺延；若已过期，则从今天起算</div>';
    openModal('续费', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitRenew(\'' + id + '\')">确认续费</button>');
  };

  window.submitRenew = async function (id) {
    const months = Number(document.getElementById('mMonths').value) || 0;
    if (months <= 0) { modalError('mErr', '续费月数必须大于 0'); return; }
    try {
      const view = await api('/api/v1/admin/merchants/' + id + '/renew?months=' + months,
        { method: 'POST', tenant: null });
      closeModal();
      banner('info', '续费成功，新到期日：' + view.serviceEnd);
      loadMerchants(true);
      if (state.detailMerchantId === id) loadDetail(id);
    } catch (e) {
      modalError('mErr', e.message);
    }
  };

  // ---- 开通账号 ----
  window.openAccountModal = function () {
    const isPlatformAdmin = state.me.user.userType === 'PLATFORM';
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>登录名 *（建议手机号）</label><input id="aUser" placeholder="13900001234"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>姓名</label><input id="aName"></div>'
      + '<div class="field"><label>手机号</label><input id="aPhone" inputmode="numeric" maxlength="11" placeholder="用于接收账号短信"></div>'
      + '</div>'
      + '<div class="field"><label>角色</label><select id="aRole">'
      + '<option value="TENANT_ADMIN">商户管理员（可管本店账号）</option>'
      + '<option value="STAFF">门店员工（只读来电与日报）</option>'
      + '</select></div>'
      + '<div class="field-hint">'
      + (isPlatformAdmin
        ? '平台侧开通默认授权到当前详情商户的全部门店'
        : '业务界面只能开通商户管理员与门店员工，平台账号由系统初始化')
      + '</div>';
    openModal('开通账号', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitAccount()">开通</button>');
  };

  window.submitAccount = async function () {
    const btn = document.getElementById('mSubmit');
    const username = document.getElementById('aUser').value.trim();
    if (!username) { modalError('mErr', '登录名必填'); return; }
    const phoneErr = phoneError('aPhone', false);
    if (phoneErr) { modalError('mErr', phoneErr); return; }
    const isPlatformAdmin = state.me.user.userType === 'PLATFORM';
    const inDetail = state.currentPage === 'detail' && state.detailMerchantId;

    btn.disabled = true;
    btn.textContent = '开通中…';
    try {
      const payload = {
        username: username,
        displayName: document.getElementById('aName').value.trim(),
        phone: document.getElementById('aPhone').value.trim(),
        roleCode: document.getElementById('aRole').value,
      };
      let cred;
      if (isPlatformAdmin && inDetail) {
        cred = await api('/api/v1/admin/merchants/' + state.detailMerchantId + '/accounts',
          { method: 'POST', tenant: null, body: payload });
      } else {
        cred = await api('/api/v1/accounts',
          { method: 'POST', tenant: state.tenantId, body: payload });
      }
      showCredential('账号已开通', cred);
      if (isPlatformAdmin && inDetail) loadDetail(state.detailMerchantId);
      else loadAccounts();
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '开通';
    }
  };

  // ---- 强制改密 ----
  function forceChangePassword() {
    const body = '<div class="banner banner-warn" style="margin:0 0 16px">'
      + '这是初始密码登录，请先修改密码再继续操作。</div>'
      + '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>原密码</label><input id="pOld" type="password"></div>'
      + '<div class="field"><label>新密码（至少 8 位，含字母和数字）</label><input id="pNew" type="password"></div>'
      + '<div class="field"><label>确认新密码</label><input id="pNew2" type="password"></div>';
    openModal('首次登录请修改密码', body,
      '<button class="btn btn-primary" id="mSubmit" onclick="submitPassword(true)">修改并继续</button>');
  }

  window.openPasswordModal = function () {
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>原密码</label><input id="pOld" type="password"></div>'
      + '<div class="field"><label>新密码（至少 8 位，含字母和数字）</label><input id="pNew" type="password"></div>'
      + '<div class="field"><label>确认新密码</label><input id="pNew2" type="password"></div>';
    openModal('修改密码', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitPassword(false)">保存</button>');
  };

  window.submitPassword = async function (forced) {
    const oldPwd = document.getElementById('pOld').value;
    const newPwd = document.getElementById('pNew').value;
    const again = document.getElementById('pNew2').value;
    if (!oldPwd || !newPwd) { modalError('mErr', '请填写完整'); return; }
    if (newPwd !== again) { modalError('mErr', '两次输入的新密码不一致'); return; }
    try {
      await api('/api/v1/auth/password', {
        method: 'POST', tenant: null,
        body: { oldPassword: oldPwd, newPassword: newPwd },
      });
      closeModal();
      banner('info', '密码已修改');
      // 修改密码不换会话号，当前登录态继续有效；只需刷新一次登录信息
      // （强制改密标记会在 /auth/me 里变为 false），不要把用户踢回登录页
      await refreshMe();
      enterShellKeepingPage();
    } catch (e) {
      modalError('mErr', e.message);
    }
  };


  // ==================== v4：通话记录 ====================

  async function loadCalls() {
    if (!beginLoad('calls')) { return; }
    const body = document.getElementById('callBody');
    body.innerHTML = '<tr><td colspan="7" class="empty">加载中…</td></tr>';
    try {
      const list = await api('/api/v1/calls/sessions?limit=50');
      if (!list || !list.length) {
        body.innerHTML = '<tr><td colspan="7" class="empty"><b>还没有通话记录</b>门店有来电后会出现在这里</td></tr>';
        return;
      }
      body.innerHTML = list.map(function (c) {
        const time = (c.startTime || '').replace('T', ' ').substring(0, 16);
        const dur = c.durationSec === null || c.durationSec === undefined ? '—' : c.durationSec + 's';
        const level = c.fallbackLevel === 'L3'
          ? '<span class="tag tag-red">L3</span>'
          : (c.fallbackLevel === 'L2' ? '<span class="tag tag-amber">L2</span>'
            : '<span class="tag tag-green">L1</span>');
        return '<tr><td>' + esc(time) + '</td><td>' + esc(c.callerMasked || '—') + '</td>'
          + '<td>' + esc(c.intentPrimary || '—') + '</td>'
          + '<td>' + esc(c.status || '—') + '</td>'
          + '<td>' + esc(dur) + '</td><td>' + level + '</td>'
          + '<td style="max-width:320px;color:var(--text-sub);font-size:12px">' + esc(c.summary || '—') + '</td></tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  // ==================== v4：知识库 ====================

  state.kbCache = [];

  // 与后端 KbService.CATEGORIES 保持一致，导入时先在前端拦下脏分类
  const KB_CATEGORIES = ['价格', '就诊须知', '医保', '术后护理', '儿童', '其他'];

  async function loadKb(force) {
    if (!force && !beginLoad('kb')) { return; }
    const body = document.getElementById('kbBody');
    body.innerHTML = '<tr><td colspan="6" class="empty">加载中…</td></tr>';
    try {
      const keyword = document.getElementById('kbKeyword').value.trim();
      const category = document.getElementById('kbCategory').value;
      const params = [];
      if (keyword) params.push('keyword=' + encodeURIComponent(keyword));
      if (category) params.push('category=' + encodeURIComponent(category));
      const list = await api('/api/v1/kb' + (params.length ? '?' + params.join('&') : ''));
      state.kbCache = list || [];

      try {
        const stats = await api('/api/v1/kb/stats');
        document.getElementById('kbStats').innerHTML =
          usageCard('条目总数', stats.total)
          + usageCard('启用中', stats.enabled)
          + usageCard('已停用', stats.disabled)
          + usageCard('累计命中', stats.totalHits);
      } catch (e) { /* 统计失败不影响列表 */ }

      if (!list || !list.length) {
        body.innerHTML = '<tr><td colspan="6" class="empty"><b>还没有知识库条目</b>'
          + '患者常问但价目表答不了的问题（医保、术后护理）放这里</td></tr>';
        return;
      }
      body.innerHTML = list.map(function (a) {
        const st = a.status === 1
          ? '<span class="tag tag-green">启用</span>'
          : '<span class="tag tag-gray">停用</span>';
        return '<tr><td><b>' + esc(a.question) + '</b>'
          + '<div style="color:var(--text-sub);font-size:11.5px;margin-top:3px;max-width:420px;'
          + 'overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' + esc(a.answer) + '</div></td>'
          + '<td>' + esc(a.category || '—') + '</td>'
          + '<td style="max-width:200px;font-size:11.5px;color:var(--text-sub)">' + esc(a.keywords || '—') + '</td>'
          + '<td>' + (a.hitCount || 0) + '</td>'
          + '<td>' + st + '</td>'
          + '<td><div class="row-actions">'
          + (has('kb:manage')
            ? '<button onclick="openKbModal(\'' + a.id + '\')">编辑</button>'
              + (a.status === 1
                ? '<button onclick="kbStatus(\'' + a.id + '\',0)">停用</button>'
                : '<button onclick="kbStatus(\'' + a.id + '\',1)">启用</button>')
              + '<button class="danger" onclick="kbDelete(\'' + a.id + '\')">删除</button>'
            : '<span style="color:var(--text-sub);font-size:11.5px">只读</span>')
          + '</div></td></tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="6" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  window.openKbModal = function (id) {
    const a = id ? state.kbCache.filter(function (x) { return x.id === id; })[0] : null;
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>问题（患者会怎么问）*</label><input id="kbQ" placeholder="可以用医保卡吗" value="'
      + esc(a ? a.question : '') + '"></div>'
      + '<div class="field"><label>关键词（逗号分隔，越多越容易被问到）</label><input id="kbK" placeholder="医保,医保卡,社保,报销" value="'
      + esc(a ? a.keywords || '' : '') + '"></div>'
      + '<div class="field"><label>答案 *</label><textarea id="kbA" rows="5" placeholder="直接写成能念给患者听的话">'
      + esc(a ? a.answer : '') + '</textarea></div>'
      + '<div class="field-row"><div class="field"><label>分类</label><select id="kbC">'
      + KB_CATEGORIES.map(function (c) {
        return '<option' + (a && a.category === c ? ' selected' : '') + '>' + c + '</option>';
      }).join('')
      + '</select></div><div class="field"><label>优先级（同分时大的优先）</label>'
      + '<input id="kbP" type="number" min="0" max="50" value="' + (a && a.priority ? a.priority : 0) + '"></div></div>'
      + '<div class="cred-warn">答案里如果出现金额，必须是价目表里真实存在的价格；'
      + '否则整条答案不会被播报，系统会转人工——避免患者听到过期价格。</div>';
    openModal(id ? '编辑知识库条目' : '新增知识库条目', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitKb(\'' + (id || '') + '\')">保存</button>');
  };

  window.submitKb = async function (id) {
    const question = document.getElementById('kbQ').value.trim();
    const answer = document.getElementById('kbA').value.trim();
    if (!question || !answer) { modalError('mErr', '问题和答案都必填'); return; }
    const btn = document.getElementById('mSubmit');
    btn.disabled = true; btn.textContent = '保存中…';
    const payload = {
      question: question,
      answer: answer,
      keywords: document.getElementById('kbK').value.trim(),
      category: document.getElementById('kbC').value,
      priority: Number(document.getElementById('kbP').value) || 0,
      status: 1,
    };
    try {
      if (id) {
        await api('/api/v1/kb/' + id, { method: 'PUT', body: payload });
      } else {
        await api('/api/v1/kb', { method: 'POST', body: payload });
      }
      closeModal();
      banner('info', id ? '条目已更新，立即生效' : '条目已新增，来电时可命中');
      loadKb(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false; btn.textContent = '保存';
    }
  };

  window.kbStatus = async function (id, status) {
    try {
      await api('/api/v1/kb/' + id + '/status?status=' + status, { method: 'POST' });
      banner('info', status === 1 ? '已启用' : '已停用，不再被检索到');
      loadKb(true);
    } catch (e) { banner('danger', e.message); }
  };

  window.kbDelete = async function (id) {
    if (!confirm('删除后该问题将不再被回答，确定删除？')) return;
    try {
      await api('/api/v1/kb/' + id, { method: 'DELETE' });
      banner('info', '已删除');
      loadKb(true);
    } catch (e) { banner('danger', e.message); }
  };

  window.openKbImport = function () {
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div style="font-size:12.5px;color:var(--text-sub);margin-bottom:10px">'
      + '每行一条，用竖线分隔：<b>问题|答案|关键词|分类</b>。例：<br>'
      + '<code>可以用医保卡吗|我们支持北京市医保…|医保,社保,报销|医保</code></div>'
      + '<div class="field"><textarea id="kbImport" rows="10" placeholder="问题|答案|关键词|分类"></textarea></div>'
      + '<div class="field-hint">分类只能是：' + KB_CATEGORIES.join(' / ')
      + '；单次最多 200 条；重复问题会被跳过，不会覆盖已有条目</div>';
    openModal('批量导入知识库', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitKbImport()">导入</button>');
  };

  window.submitKbImport = async function () {
    const raw = document.getElementById('kbImport').value;
    const items = [];
    const badCategories = [];
    raw.split('\n').forEach(function (line, idx) {
      const t = line.trim();
      if (!t) return;
      const parts = t.split('|');
      if (parts.length < 2) return;
      const category = (parts[3] || '其他').trim();
      if (KB_CATEGORIES.indexOf(category) < 0) {
        badCategories.push('第 ' + (idx + 1) + ' 行「' + category + '」');
        return;
      }
      items.push({
        question: parts[0].trim(),
        answer: parts[1].trim(),
        keywords: (parts[2] || '').trim(),
        category: category,
        priority: 0,
        status: 1,
      });
    });
    if (badCategories.length) {
      modalError('mErr', '分类只能填 ' + KB_CATEGORIES.join(' / ') + '，请修正：'
        + badCategories.slice(0, 5).join('；') + (badCategories.length > 5 ? ' 等' : ''));
      return;
    }
    if (!items.length) { modalError('mErr', '没有解析到可导入的行，检查格式'); return; }
    const btn = document.getElementById('mSubmit');
    btn.disabled = true; btn.textContent = '导入中…';
    try {
      const r = await api('/api/v1/kb/import', { method: 'POST', body: items });
      closeModal();
      banner('info', '导入完成：新增 ' + r.created + ' 条，跳过 ' + r.skipped + ' 条');
      loadKb(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false; btn.textContent = '导入';
    }
  };

  // ==================== v4：角色权限 ====================

  state.allPerms = [];
  state.roles = [];

  /** 权限点归属的业务域：只用于"角色权限"页的分组展示，不参与鉴权 */
  function permGroupOf(code) {
    if (/^clinic:/.test(code)) return '诊疗';
    if (/^ops:/.test(code)) return '运营';
    if (/^(call|report|usage):/.test(code)) return '电话与用量';
    if (/^(kb|marketing|miniapp|assistant|aiusage|feedback):/.test(code)) return '智能与增长';
    if (/^(merchant|store|account|role|menu|audit|tutorial):/.test(code)) return '平台与系统';
    return '其他';
  }

  async function loadRoles(force) {
    if (!force && !beginLoad('roles')) { return; }
    const box = document.getElementById('roleCards');
    box.innerHTML = '<div class="empty">加载中…</div>';
    try {
      state.roles = await api('/api/v1/admin/roles');
      state.allPerms = await api('/api/v1/admin/permissions');
      box.innerHTML = state.roles.map(function (r) {
        // 权限点原来是几十个小药丸糊成一片，看不出"这个角色能管哪些事"。
        // 按业务域分成四组，每组小标题 + 标签，扫一眼就知道边界在哪。
        const groups = {};
        const order = ['诊疗', '运营', '电话与用量', '智能与增长', '平台与系统', '其他'];
        r.perms.forEach(function (p) {
          const g = permGroupOf(p);
          groups[g] = groups[g] || [];
          groups[g].push(p);
        });
        const blocks = order.filter(function (g) { return groups[g] && groups[g].length; })
          .map(function (g) {
            const chips = groups[g].map(function (p) {
              const meta = state.allPerms.filter(function (x) { return x.code === p; })[0];
              return '<span class="tag tag-blue">' + esc(meta ? meta.name : p) + '</span>';
            }).join('');
            return '<div class="role-perm-group">'
              + '<div class="role-perm-h"><b>' + g + '</b><span>' + groups[g].length + ' 项</span></div>'
              + '<div class="role-perm-chips">' + chips + '</div></div>';
          }).join('');
        return '<div class="card role-card">'
          + '<div class="card-head"><h3>' + esc(r.name) + '</h3>'
          + (r.builtin ? '<span class="tag tag-gray">内置 · 不可修改</span>'
            : (has('role:manage')
              ? '<button class="btn btn-ghost btn-sm" onclick="openRoleModal(\'' + r.code + '\')">编辑权限</button>'
              : '<span class="tag tag-gray">只读</span>'))
          + '</div>'
          + '<div class="role-meta">' + esc(r.code)
          + ' · ' + (r.scope === 'PLATFORM' ? '平台侧' : '商户侧')
          + ' · 使用人数 ' + r.userCount
          + ' · 共 ' + r.perms.length + ' 项权限</div>'
          + (blocks || '<div class="empty" style="padding:16px 0">未授予任何权限</div>')
          + '</div>';
      }).join('');
    } catch (e) {
      box.innerHTML = '<div class="empty">' + esc(e.message) + '</div>';
    }
  }

  window.openRoleModal = function (code) {
    const role = state.roles.filter(function (r) { return r.code === code; })[0];
    if (!role) return;
    const groups = [
      { title: '菜单权限（决定能看到哪些页面）', type: 'MENU' },
      { title: '操作权限（决定能做什么）', type: 'ACTION' },
    ];
    let html = '<div id="mErr" class="login-error"></div>'
      + '<div style="font-size:12.5px;color:var(--text-sub);margin-bottom:12px">'
      + '勾选后立即生效，该角色下的账号下次请求即按新权限判断。</div>';
    groups.forEach(function (g) {
      html += '<div class="section-title">' + g.title + '</div>';
      state.allPerms.filter(function (p) { return p.type === g.type; }).forEach(function (p) {
        const checked = role.perms.indexOf(p.code) >= 0 ? ' checked' : '';
        html += '<label style="display:flex;align-items:center;gap:8px;padding:5px 0;font-size:13px">'
          + '<input type="checkbox" class="rolePerm" value="' + esc(p.code) + '"' + checked + '>'
          + '<span>' + esc(p.name) + '</span>'
          + '<code style="font-size:11px;color:var(--text-sub)">' + esc(p.code) + '</code></label>';
      });
    });
    openModal('编辑权限 · ' + role.name, html,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitRole(\'' + code + '\')">保存</button>');
  };

  window.submitRole = async function (code) {
    const perms = Array.prototype.map.call(
      document.querySelectorAll('.rolePerm:checked'), function (el) { return el.value; });
    const btn = document.getElementById('mSubmit');
    btn.disabled = true; btn.textContent = '保存中…';
    try {
      await api('/api/v1/admin/roles/permissions', {
        method: 'PUT', tenant: null,
        body: { roleCode: code, permCodes: perms },
      });
      closeModal();
      banner('info', '权限已保存并立即生效');
      loadRoles(true);
      await refreshMe();
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false; btn.textContent = '保存';
    }
  };

  // ==================== v4：菜单管理 ====================

  async function loadMenus(force) {
    if (!force && !beginLoad('menus')) { return; }
    const body = document.getElementById('menuBody');
    body.innerHTML = '<tr><td colspan="7" class="empty">加载中…</td></tr>';
    try {
      const list = await api('/api/v1/admin/menus');
      state.allPerms = list;
      const manage = has('menu:manage');
      body.innerHTML = list.map(function (p, idx) {
        const enabled = p.status === 1;
        return '<tr><td><code>' + esc(p.code) + '</code></td><td>' + esc(p.name) + '</td>'
          + '<td>' + (p.type === 'MENU' ? '<span class="tag tag-blue">菜单</span>'
            : '<span class="tag tag-gray">按钮</span>') + '</td>'
          + '<td>' + esc(p.path || '—') + '</td><td>' + esc(p.sort) + '</td>'
          + '<td>' + (enabled ? '<span class="tag tag-green">显示</span>'
            : '<span class="tag tag-gray">已隐藏</span>') + '</td>'
          + '<td><div class="row-actions">'
          + (manage
            ? '<button onclick="moveMenu(\'' + p.code + '\',-1)"'
              + (idx === 0 ? ' disabled title="已在最前"' : ' title="上移"') + '>↑</button>'
              + '<button onclick="moveMenu(\'' + p.code + '\',1)"'
              + (idx === list.length - 1 ? ' disabled title="已在最后"' : ' title="下移"') + '>↓</button>'
              + '<button onclick="toggleMenuStatus(\'' + p.code + '\')">'
              + (enabled ? '隐藏' : '显示') + '</button>'
              + '<button onclick="openMenuModal(\'' + p.code + '\')">编辑</button>'
            : '<span style="color:var(--text-sub);font-size:11.5px">只读</span>')
          + '</div></td></tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  /** 上移/下移：整表重编号后一次提交，避免并列 sort 导致顺序抖动 */
  window.moveMenu = async function (code, dir) {
    const list = (state.allPerms || []).slice();
    const idx = list.findIndex(function (p) { return p.code === code; });
    const target = idx + dir;
    if (idx < 0 || target < 0 || target >= list.length) { return; }
    const tmp = list[idx]; list[idx] = list[target]; list[target] = tmp;
    const payload = list.map(function (p, i) { return { code: p.code, sort: (i + 1) * 10 }; });
    try {
      await api('/api/v1/admin/menus/sort', { method: 'PUT', tenant: null, body: payload });
      await loadMenus(true);
      await refreshMe();
      enterShell();
    } catch (e) {
      banner('warn', e.message);
    }
  };

  /** 显示/隐藏：菜单从侧边栏移除；按钮从前端隐藏，后端鉴权仍按角色授权 */
  window.toggleMenuStatus = async function (code) {
    const p = (state.allPerms || []).filter(function (x) { return x.code === code; })[0];
    if (!p) { return; }
    const next = p.status === 1 ? 0 : 1;
    try {
      await api('/api/v1/admin/menus', {
        method: 'POST', tenant: null,
        body: {
          code: p.code, name: p.name, type: p.type, path: p.path, icon: p.icon,
          sort: p.sort, status: next,
        },
      });
      banner('info', (next === 1 ? '已显示：' : '已隐藏：') + p.name);
      await loadMenus(true);
      await refreshMe();
      enterShell();
    } catch (e) {
      banner('warn', e.message);
    }
  };

  window.openMenuModal = function (code) {
    const p = code ? state.allPerms.filter(function (x) { return x.code === code; })[0] : null;
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>编码 *' + (p ? '（鉴权依据，不可修改）' : '') + '</label>'
      + '<input id="mnCode" value="' + esc(p ? p.code : '') + '"' + (p ? ' readonly style="background:#f8fafc"' : '') + '></div>'
      + '<div class="field-row"><div class="field"><label>名称</label>'
      + '<input id="mnName" value="' + esc(p ? p.name : '') + '"></div>'
      + '<div class="field"><label>类型</label><select id="mnType">'
      + '<option value="MENU"' + (p && p.type === 'MENU' ? ' selected' : '') + '>菜单</option>'
      + '<option value="ACTION"' + (p && p.type === 'ACTION' ? ' selected' : '') + '>操作</option>'
      + '</select></div></div>'
      + '<div class="field-row"><div class="field"><label>路由标识（菜单页面对应）</label>'
      + '<input id="mnPath" value="' + esc(p && p.path ? p.path : '') + '"></div>'
      + '<div class="field"><label>排序</label>'
      + '<input id="mnSort" type="number" value="' + (p && p.sort !== null ? p.sort : 999) + '"></div></div>'
      + '<div class="field"><label>显示状态</label><select id="mnStatus">'
      + '<option value="1"' + (!p || p.status === 1 ? ' selected' : '') + '>显示</option>'
      + '<option value="0"' + (p && p.status === 0 ? ' selected' : '') + '>隐藏</option></select></div>';
    openModal(p ? '编辑权限点' : '新增权限点', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitMenu()">保存</button>');
  };

  window.submitMenu = async function () {
    const payload = {
      code: document.getElementById('mnCode').value.trim(),
      name: document.getElementById('mnName').value.trim(),
      type: document.getElementById('mnType').value,
      path: document.getElementById('mnPath').value.trim(),
      sort: Number(document.getElementById('mnSort').value) || 999,
      status: Number(document.getElementById('mnStatus').value),
    };
    if (!payload.code || !payload.name) { modalError('mErr', '编码和名称必填'); return; }
    try {
      await api('/api/v1/admin/menus', { method: 'POST', tenant: null, body: payload });
      closeModal();
      banner('info', '已保存，菜单与鉴权同时生效');
      await loadMenus(true);
      await refreshMe();
      enterShell();
    } catch (e) {
      modalError('mErr', e.message);
    }
  };

  // ==================== v8：使用反馈 ====================

  state.feedback = [];

  function isPlatformUser() {
    return !!(state.me && state.me.user && state.me.user.userType === 'PLATFORM');
  }

  function feedbackTime(v) {
    return v ? String(v).replace('T', ' ').substring(0, 16) : '—';
  }

  function feedbackStatusTag(status) {
    return status === 'REPLIED'
      ? '<span class="tag tag-green">已回复</span>'
      : '<span class="tag tag-amber">待处理</span>';
  }

  /**
   * 一个页面两种用法：平台看全部并回复，商户只看本店并可提交。
   * 请求不传"看谁的数据"，可见范围由后端按登录主体收窄。
   */
  async function loadFeedback(force) {
    if (!force && !beginLoad('feedback')) { return; }
    const platform = isPlatformUser();
    const submitCard = document.getElementById('feedbackSubmitCard');
    const opsBar = document.getElementById('feedbackOpsBar');
    const sub = document.getElementById('feedbackSub');
    submitCard.style.display = platform ? 'none' : '';
    opsBar.style.display = platform ? 'flex' : 'none';
    sub.textContent = platform
      ? '商户提交的问题与建议。回复后商户端立即可见，可按状态筛选待处理项'
      : '遇到问题或想要新功能，直接提交给运营，回复会显示在下方列表';

    const head = document.getElementById('feedbackHead');
    const body = document.getElementById('feedbackBody');
    body.innerHTML = '<tr><td colspan="8" class="empty">加载中…</td></tr>';
    try {
      const params = ['limit=200'];
      if (platform) {
        const st = document.getElementById('fbStatusFilter').value;
        if (st) { params.push('status=' + encodeURIComponent(st)); }
      }
      // 平台显式不带门店头，看到全部门店；商户沿用当前选中门店
      const list = await api('/api/v1/admin/feedback?' + params.join('&'),
        platform ? { tenant: null } : undefined);
      state.feedback = list || [];
      document.getElementById('feedbackCount').textContent =
        platform ? '共 ' + state.feedback.length + ' 条' : '';

      if (platform) {
        head.innerHTML = '<tr><th>提交时间</th><th>门店</th><th>提交人</th><th>类型</th>'
          + '<th>内容</th><th>状态</th><th>运营回复</th><th>操作</th></tr>';
        body.innerHTML = state.feedback.length ? state.feedback.map(function (f) {
          return '<tr>'
            + '<td style="white-space:nowrap">' + esc(feedbackTime(f.createdAt)) + '</td>'
            + '<td>' + esc(f.tenantName || ('#' + f.tenantId)) + '</td>'
            + '<td>' + esc(f.userName || '—')
            + (f.contact ? '<div class="subtitle">' + esc(f.contact) + '</div>' : '') + '</td>'
            + '<td>' + esc(f.category || '其他') + '</td>'
            + '<td style="max-width:320px;white-space:pre-wrap">' + esc(f.content) + '</td>'
            + '<td>' + feedbackStatusTag(f.status) + '</td>'
            + '<td style="max-width:260px;white-space:pre-wrap">'
            + (f.reply
              ? esc(f.reply) + '<div class="subtitle">'
                + esc(f.repliedBy || '运营') + ' ' + esc(feedbackTime(f.repliedAt)) + '</div>'
              : '—')
            + '</td>'
            + '<td><div class="row-actions">'
            + (has('feedback:manage')
              ? '<button onclick="openFeedbackReply(\'' + f.id + '\')">'
                + (f.status === 'REPLIED' ? '修改回复' : '回复') + '</button>'
              : '')
            + '</div></td></tr>';
        }).join('') : '<tr><td colspan="8" class="empty">暂无反馈</td></tr>';
      } else {
        head.innerHTML = '<tr><th>提交时间</th><th>类型</th><th>内容</th>'
          + '<th>状态</th><th>运营回复</th></tr>';
        body.innerHTML = state.feedback.length ? state.feedback.map(function (f) {
          return '<tr>'
            + '<td style="white-space:nowrap">' + esc(feedbackTime(f.createdAt)) + '</td>'
            + '<td>' + esc(f.category || '其他') + '</td>'
            + '<td style="max-width:420px;white-space:pre-wrap">' + esc(f.content) + '</td>'
            + '<td>' + feedbackStatusTag(f.status) + '</td>'
            + '<td style="max-width:320px;white-space:pre-wrap">'
            + (f.reply
              ? esc(f.reply) + '<div class="subtitle">'
                + esc(f.repliedBy || '运营') + ' ' + esc(feedbackTime(f.repliedAt)) + '</div>'
              : '<span style="color:var(--text-sub)">运营还未回复</span>')
            + '</td></tr>';
        }).join('') : '<tr><td colspan="5" class="empty">还没有提交过反馈</td></tr>';
      }
    } catch (e) {
      head.innerHTML = '';
      body.innerHTML = '<tr><td colspan="8" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  window.submitFeedback = async function () {
    const content = document.getElementById('fbContent').value.trim();
    if (!content) {
      banner('warn', '请先填写反馈内容');
      return;
    }
    try {
      await api('/api/v1/admin/feedback', {
        method: 'POST',
        body: {
          category: document.getElementById('fbCategory').value,
          content: content,
          contact: document.getElementById('fbContact').value.trim(),
        },
      });
      document.getElementById('fbContent').value = '';
      document.getElementById('fbContact').value = '';
      banner('info', '反馈已提交，运营回复后会显示在列表里');
      await loadFeedback(true);
    } catch (e) {
      banner('warn', e.message);
    }
  };

  window.openFeedbackReply = function (id) {
    const f = (state.feedback || []).filter(function (x) { return x.id === id; })[0];
    if (!f) { return; }
    const body = '<div id="mErr" class="login-error"></div>'
      + '<div style="font-size:12.5px;color:var(--text-sub);margin-bottom:10px">'
      + esc(f.tenantName || '') + ' · ' + esc(f.userName || '') + ' · '
      + esc(f.category || '其他') + '</div>'
      + '<div style="background:#f8fafc;border-radius:8px;padding:10px;font-size:13px;'
      + 'white-space:pre-wrap;max-height:160px;overflow:auto">' + esc(f.content) + '</div>'
      + '<div class="field" style="margin-top:12px"><label>回复内容 *</label>'
      + '<textarea id="fbReply" rows="4" maxlength="2000" '
      + 'placeholder="告诉商户处理结果或改进计划">' + esc(f.reply || '') + '</textarea></div>';
    openModal('回复反馈', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" id="mSubmit" onclick="submitFeedbackReply(\'' + f.id + '\')">保存回复</button>');
  };

  window.submitFeedbackReply = async function (id) {
    const reply = document.getElementById('fbReply').value.trim();
    if (!reply) { modalError('mErr', '请填写回复内容'); return; }
    const btn = document.getElementById('mSubmit');
    btn.disabled = true;
    btn.textContent = '保存中…';
    try {
      await api('/api/v1/admin/feedback/' + id + '/reply', {
        method: 'PUT', tenant: null, body: { reply: reply },
      });
      closeModal();
      banner('info', '回复已保存，商户端立即可见');
      loadFeedback(true);
    } catch (e) {
      modalError('mErr', e.message);
    } finally {
      btn.disabled = false;
      btn.textContent = '保存回复';
    }
  };

  // ==================== v4：操作日志 ====================

  // 日志分页状态：页码与每页条数放这里，重新查询时由 loadAudit(true) 归零
  const AUDIT = { page: 1, size: 20, total: 0, pages: 0 };

  async function loadAudit(reset) {
    if (!beginLoad('audit')) { return; }
    if (reset) { AUDIT.page = 1; }
    const body = document.getElementById('auditBody');
    const pager = document.getElementById('auditPager');
    body.innerHTML = '<tr><td colspan="8" class="empty">加载中…</td></tr>';
    if (pager) { pager.innerHTML = ''; }
    try {
      const params = ['page=' + AUDIT.page, 'size=' + AUDIT.size];
      const kw = document.getElementById('auditKeyword').value.trim();
      const action = document.getElementById('auditAction').value.trim();
      if (kw) params.push('keyword=' + encodeURIComponent(kw));
      if (action) params.push('action=' + encodeURIComponent(action));
      const res = await api('/api/v1/admin/audit-logs?' + params.join('&')) || {};
      // 兼容老接口（直接返回数组）：没有 total 时按"只有一页"处理，不至于白屏
      const list = Array.isArray(res) ? res : (res.items || []);
      AUDIT.total = Array.isArray(res) ? list.length : (res.total || 0);
      AUDIT.pages = Array.isArray(res) ? (list.length ? 1 : 0) : (res.pages || 0);
      AUDIT.page = Array.isArray(res) ? 1 : (res.page || 1);
      AUDIT.size = Array.isArray(res) ? list.length || AUDIT.size : (res.size || AUDIT.size);
      renderAuditPager();
      if (!list.length) {
        body.innerHTML = '<tr><td colspan="8" class="empty"><b>暂无日志</b>'
          + '开号、改权限、开关转移等操作会自动留痕</td></tr>';
        return;
      }
      body.innerHTML = list.map(function (l) {
        const time = (l.createdAt || '').replace('T', ' ').substring(0, 19);
        const ok = l.result === 'SUCCESS'
          ? '<span class="tag tag-green">成功</span>'
          : '<span class="tag tag-red">失败</span>';
        const detail = l.result === 'FAIL' && l.errorMsg ? l.errorMsg : (l.detail || '—');
        return '<tr><td style="white-space:nowrap">' + esc(time) + '</td>'
          + '<td>' + esc(l.operatorName || '—') + '</td>'
          + '<td><code style="font-size:11.5px">' + esc(l.action) + '</code></td>'
          + '<td>' + esc((l.targetType || '') + (l.targetId ? '#' + l.targetId : '')) + '</td>'
          + '<td>' + ok + '</td>'
          + '<td>' + (l.durationMs === null || l.durationMs === undefined ? '—' : l.durationMs + 'ms') + '</td>'
          + '<td>' + esc(l.ip || '—') + '</td>'
          + '<td style="max-width:340px;font-size:11.5px;color:var(--text-sub);word-break:break-all">'
          + esc(detail) + '</td></tr>';
      }).join('');
    } catch (e) {
      body.innerHTML = '<tr><td colspan="8" class="empty">' + esc(e.message) + '</td></tr>';
    }
  }

  /** 分页条：总数、页码、每页条数、上一页/下一页。无数据时不显示，避免占一块空白 */
  function renderAuditPager() {
    const box = document.getElementById('auditPager');
    if (!box) { return; }
    if (!AUDIT.total) { box.innerHTML = ''; return; }
    const from = (AUDIT.page - 1) * AUDIT.size + 1;
    const to = Math.min(AUDIT.page * AUDIT.size, AUDIT.total);
    const prevOff = AUDIT.page <= 1;
    const nextOff = AUDIT.page >= AUDIT.pages;
    box.innerHTML = '<div class="pager-info">共 <b>' + AUDIT.total + '</b> 条，'
      + '第 ' + from + '–' + to + ' 条 · 第 ' + AUDIT.page + ' / ' + Math.max(AUDIT.pages, 1) + ' 页</div>'
      + '<div class="pager-ctl">'
      + '<select class="pager-size" onchange="auditSetSize(this.value)">'
      + [20, 50, 100].map(function (n) {
          return '<option value="' + n + '"' + (n === AUDIT.size ? ' selected' : '') + '>每页 ' + n + ' 条</option>';
        }).join('')
      + '</select>'
      + '<button class="btn btn-ghost btn-sm" onclick="auditGo(1)"' + (prevOff ? ' disabled' : '') + '>首页</button>'
      + '<button class="btn btn-ghost btn-sm" onclick="auditGo(' + (AUDIT.page - 1) + ')"'
      + (prevOff ? ' disabled' : '') + '>上一页</button>'
      + '<button class="btn btn-ghost btn-sm" onclick="auditGo(' + (AUDIT.page + 1) + ')"'
      + (nextOff ? ' disabled' : '') + '>下一页</button>'
      + '<button class="btn btn-ghost btn-sm" onclick="auditGo(' + AUDIT.pages + ')"'
      + (nextOff ? ' disabled' : '') + '>末页</button>'
      + '</div>';
  }

  window.auditGo = function (page) {
    const target = Math.min(Math.max(1, page || 1), Math.max(AUDIT.pages, 1));
    if (target === AUDIT.page) { return; }
    AUDIT.page = target;
    loadAudit(false);
  };

  window.auditSetSize = function (size) {
    const n = parseInt(size, 10);
    if (!n || n === AUDIT.size) { return; }
    AUDIT.size = n;
    AUDIT.page = 1;
    loadAudit(false);
  };


  /**
   * 按权限隐藏操作入口。
   * 只靠后端 403 不够友好：按钮看得见、点下去报错，运营会以为系统坏了。
   */
  function applyPermissionUI() {
    document.querySelectorAll('[data-perm]').forEach(function (el) {
      if (el.classList.contains('nav-item')) {
        return; // 导航已在 enterShell 里按菜单+权限处理
      }
      const perm = el.getAttribute('data-perm');
      const visible = has(perm);
      el.style.display = visible ? '' : 'none';
      if (visible && el.hasAttribute('data-perm-disabled')) {
        el.disabled = true;
        el.style.opacity = '.5';
        el.style.cursor = 'not-allowed';
      }
    });
  }

  // HTML 里的 onclick 需要全局可访问
  window.loadTutorial = loadTutorial;
  window.loadMerchants = loadMerchants;
  window.loadOverview = loadOverview;
  window.loadAccounts = loadAccounts;
  window.loadCalls = loadCalls;
  window.loadKb = loadKb;
  window.loadRoles = loadRoles;
  window.loadMenus = loadMenus;
  window.loadAudit = loadAudit;
  window.loadFeedback = loadFeedback;


  // ==================== 上手教程（商户引导） ====================

  /**
   * 教程内容放在前端常量里，改文案不用发版后端。
   * 每条都按"目标 → 从哪进 → 怎么做 → 做完看到什么 → 注意什么"组织，
   * 因为商户老板真正想知道的是"我点哪里、做完怎么确认成功"。
   */
  const TUTORIAL_STEPS = [
    {
      id: 'transfer',
      title: '开启呼叫转移',
      sub: '让患者的电话先进 AI',
      goal: '把门店对外公布号码的遇忙/无应答转到本系统。这是整个服务的开关，没开等于没接入。',
      path: ['门店概览', '电话去向'],
      ops: [
        '打开「门店概览」，确认右上角选中的是你要设置的那家门店',
        '在「电话去向」卡片点「开启转移（AI 接听）」',
        '用手机拨门店对外号码，能听到 AI 开场白就说明成功了',
      ],
      demo: [
        ['患者', '你们几点下班？'],
        ['AI', '我们营业时间是每天 09:00–18:00，地址在建国路 88 号。需要我帮您约个时间过来吗？'],
      ],
      expect: '卡片显示「AI 接听中」，之后的来电会出现在「通话记录」里。',
      tip: '如果拨过去还是店里直接接的，说明运营商侧的遇忙转移没配好，找服务商确认，别在系统里反复开关。',
      action: { label: '去门店概览', page: 'overview' },
    },
    {
      id: 'price',
      title: '核对价目表',
      sub: 'AI 只报这里有的价格',
      goal: '价格是唯一真源：AI 只念价目表里的数字，匹配不到就转前台，绝不猜。',
      path: ['价目表（服务商维护）'],
      ops: [
        '把门店实际价目表发给服务商，确认系统里的「服务项目与价格」与你的一致',
        '打进来问一个常见项目（比如种植牙），听它报的价对不对',
        '价格有变动随时提交，改完立即生效，不用重启',
      ],
      expect: 'AI 报出的价格与你说的完全一致；问到没录入的项目，它会说「查不到，帮您转前台」。',
      tip: '别想着在知识库里绕开价目表改价格——含未登记金额的答案会被系统拦下，这是故意的。',
      action: { label: '去门店概览', page: 'overview' },
    },
    {
      id: 'kb',
      title: '录入知识库',
      sub: '答得出「能刷医保吗」这类问题',
      goal: '价格、排班、门店信息之外的常见问题（医保、术后护理、儿童矫正）放这里，AI 才能答。',
      path: ['知识库', '新增条目'],
      ops: [
        '打开「知识库」，点右上角「新增条目」',
        '问题按患者会怎么问来写；关键词多写几种说法（医保 / 社保 / 报销）',
        '答案写成能直接念给患者听的话，不要写成说明书',
        '保存后立即生效，不用等同步',
      ],
      demo: [
        ['患者', '能刷医保吗？'],
        ['AI', '我们支持北京市医保，补牙、拔牙、根管治疗可以用医保，种植和正畸属于自费项目。还有其他想了解的吗？'],
      ],
      expect: '打进来问「能刷医保吗」，AI 直接回答，并顺势引导预约。',
      tip: '答案里如果写了金额，必须是价目表里真实存在的价格，否则整条都不会被播报、改转人工。',
      action: { label: '去知识库', page: 'kb' },
    },
    {
      id: 'calls',
      title: '看通话记录',
      sub: '每天花 1 分钟',
      goal: '知道今天谁打进来、AI 答了什么、哪些转给了前台。',
      path: ['通话记录'],
      ops: [
        '打开「通话记录」看最近来电',
        '重点看三列：意图（问什么）、状态（是否转人工）、摘要（患者诉求）',
        '转人工的来电当天回访，这类意向最强',
      ],
      expect: '能对上当天的来电；转人工的通话能看到摘要，不用再问前台发生了什么。',
      tip: '如果大量通话都是「未知意图」，说明知识库关键词写得不够口语，回去补几条。',
      action: { label: '去通话记录', page: 'calls' },
    },
    {
      id: 'report',
      title: '看每日日报',
      sub: '判断这件事值不值',
      goal: '四个数字：来电数、AI 独立处理、预约数、转人工。每天一分钟就知道效果。',
      path: ['门店概览', '今日日报'],
      ops: [
        '早上打开「门店概览」，看「今日日报」四个数字',
        '点「推送今日日报」可以把当天数据发到店里',
        '每周看一次趋势：AI 独立处理比例有没有上来',
      ],
      expect: '日报数字与通话记录能对上；AI 独立处理比例是核心指标。',
      tip: '独立处理低于 60% 通常不是模型问题，而是价目表或知识库没配全，先补内容。',
      action: { label: '去门店概览', page: 'overview' },
    },
    {
      id: 'account',
      title: '给前台开号',
      sub: '员工只能看，不能改',
      goal: '给前台同事一个只读账号，能看来电与日报，但改不了价目表和账号。',
      path: ['账号管理', '开通账号'],
      ops: [
        '打开「账号管理」，点「开通账号」',
        '登录名直接用前台手机号，角色选「门店员工」',
        '把显示一次的初始密码交给对方，提醒首次登录要改密',
      ],
      expect: '员工登录后只看到「通话记录」「知识库（只读）」，看不到账号、角色和操作日志。',
      tip: '前台离职就停用账号，不要删——删除会丢失操作记录，停用可以随时恢复。',
      action: { label: '去账号管理', page: 'accounts' },
    },
    {
      id: 'expire',
      title: '到期与续费',
      sub: '别让电话断在续费上',
      goal: '服务到期或停用时，电话会自动回到门店原号码，不会出现"患者打进来没人接"。',
      path: ['门店概览（状态）/ 联系服务商'],
      ops: [
        '到期前 30 天，门店状态会显示「即将到期」，提前安排续费',
        '需要续费或临时停用，直接找服务商，不用自己在系统里操作',
        '停用后电话回店里座机，AI 接听暂停，恢复后自动接回',
      ],
      expect: '到期当天起，拨门店号码直接进店里电话，患者不会打到空号上。',
      tip: '这是产品承诺：停服不等于让你的电话没人接。',
      action: { label: '去门店概览', page: 'overview' },
    },
  ];

  // url 为空表示素材还没上传：此时不显示播放/下载入口，避免点进去只有"入口已预留"。
  const TUT_VIDEOS = [
    { title: '5 分钟快速上手', duration: '05:12', status: '待上传', url: null },
    { title: '知识库怎么录才有人问', duration: '08:40', status: '待上传', url: null },
    { title: '前台如何接 AI 转来的电话', duration: '04:05', status: '待上传', url: null },
  ];

  const TUT_DOCS = [
    { name: '齿语 AI 操作手册', type: 'PDF', scope: '全部门店', by: '服务商', updated: '待上传', url: null },
    { name: '常见问题答复口径', type: 'Word', scope: '全部门店', by: '服务商', updated: '待上传', url: null },
    { name: '患者沟通话术模板', type: 'Excel', scope: '全部门店', by: '服务商', updated: '待上传', url: null },
  ];

  // v50：教程进度存账号偏好（/api/v1/ui-prefs），换设备登录一致；离线时 localStorage 兜底
  function tutDoneSet() {
    if (window.UX_PREFS && Array.isArray(window.UX_PREFS.tutorialDone)) {
      return window.UX_PREFS.tutorialDone.slice();
    }
    try {
      return JSON.parse(localStorage.getItem('chiyu_tut_done') || '[]');
    } catch (e) {
      return [];
    }
  }

  function tutSaveDone(set) {
    try { localStorage.setItem('chiyu_tut_done', JSON.stringify(set)); } catch (e) { /* 隐私模式 */ }
    if (window.uxSavePref) window.uxSavePref('tutorialDone', set);
  }

  async function loadTutorial() {
    if (!beginLoad('tutorial')) {
      return;
    }
    if (window.uxLoadPrefs && !window.UX_PREFS_LOADED) {
      try { await window.uxLoadPrefs(); } catch (e) { /* 忽略，用本地 */ }
    }
    renderTutSteps();
    renderVideos();
    renderDocs();
    const savedCurrent = window.UX_PREFS && window.UX_PREFS.tutorialCurrent;
    const current = Number(savedCurrent !== undefined ? savedCurrent : (localStorage.getItem('chiyu_tut_current') || 0));
    selectTutStep(isNaN(current) ? 0 : current);
  }

  function renderTutSteps() {
    const done = tutDoneSet();
    document.getElementById('tutStepList').innerHTML = TUTORIAL_STEPS.map(function (step, i) {
      const isDone = done.indexOf(step.id) >= 0;
      return '<div class="tut-step' + (isDone ? ' done' : '') + '" data-step="' + i
        + '" onclick="selectTutStep(' + i + ')">'
        + '<div class="tut-step-no">' + (isDone ? '✓' : (i + 1)) + '</div>'
        + '<div class="tut-step-body"><div class="tut-step-title">' + esc(step.title) + '</div>'
        + '<div class="tut-step-sub">' + esc(step.sub) + '</div></div></div>';
    }).join('');
  }

  window.selectTutStep = function (index) {
    const step = TUTORIAL_STEPS[index];
    if (!step) {
      return;
    }
    localStorage.setItem('chiyu_tut_current', String(index));
    if (window.uxSavePref) window.uxSavePref('tutorialCurrent', index);
    document.querySelectorAll('#tutStepList .tut-step').forEach(function (el) {
      el.classList.toggle('active', Number(el.getAttribute('data-step')) === index);
    });

    const done = tutDoneSet().indexOf(step.id) >= 0;
    const html =
      '<h2>' + esc(step.title) + '</h2>'
      + '<div class="tut-goal">' + esc(step.goal) + '</div>'
      + '<div class="tut-block"><h4>从哪进</h4><div class="tut-path">'
      + step.path.map(function (p) { return '<code>' + esc(p) + '</code>'; }).join(' → ')
      + '</div></div>'
      + '<div class="tut-block"><h4>怎么做</h4><ol class="tut-ol">'
      + step.ops.map(function (o) { return '<li>' + esc(o) + '</li>'; }).join('')
      + '</ol></div>'
      + (step.demo
        ? '<div class="tut-block"><h4>演示对话</h4><div class="tut-dialog">'
          + step.demo.map(function (line) {
            const isAi = line[0] === 'AI';
            return '<div class="line"><span class="who">' + esc(line[0]) + '</span>'
              + '<span class="' + (isAi ? 'say-ai' : '') + '">' + esc(line[1]) + '</span></div>';
          }).join('')
          + '</div></div>'
        : '')
      + '<div class="tut-block"><h4>做完会看到</h4><div class="tut-expect">' + esc(step.expect) + '</div></div>'
      + '<div class="tut-tip">注意：' + esc(step.tip) + '</div>'
      + '<div class="tut-actions">'
      + '<button class="btn btn-primary" onclick="switchPage(\'' + step.action.page + '\')">'
      + esc(step.action.label) + ' →</button>'
      + '<button class="btn btn-ghost" onclick="markTutDone(\'' + step.id + '\', ' + (index + 1) + ')">'
      + (done ? '已完成 ✓' : '标记为已完成') + '</button>'
      + '<button class="btn btn-ghost" onclick="selectTutStep(' + (index + 1) + ')">下一步 →</button>'
      + '</div>';
    document.getElementById('tutDetail').innerHTML = html;
  };

  window.markTutDone = function (id, index) {
    const done = tutDoneSet();
    if (done.indexOf(id) < 0) {
      done.push(id);
      tutSaveDone(done);
    }
    renderTutSteps();
    selectTutStep(index - 1);
    if (done.length === TUTORIAL_STEPS.length) {
      banner('info', '全部步骤已完成。之后有新人接手，把这个教程再点一遍就行');
    } else {
      banner('info', '已标记完成（' + done.length + '/' + TUTORIAL_STEPS.length + '）');
    }
  };

  window.resetTutorial = function () {
    tutSaveDone([]);
    localStorage.setItem('chiyu_tut_current', '0');
    renderTutSteps();
    selectTutStep(0);
    banner('info', '进度已重置，从第 1 步重新开始');
  };

  window.switchTutTab = function (tab) {
    document.querySelectorAll('#tutTabs .tut-tab').forEach(function (el) {
      el.classList.toggle('active', el.getAttribute('data-tab') === tab);
    });
    document.getElementById('tutPaneGuide').style.display = tab === 'guide' ? '' : 'none';
    document.getElementById('tutPaneVideo').style.display = tab === 'video' ? '' : 'none';
    document.getElementById('tutPaneDocs').style.display = tab === 'docs' ? '' : 'none';
    banner('info', '');
  };

  function renderVideos() {
    const grid = document.getElementById('tutVideoGrid');
    grid.innerHTML = TUT_VIDEOS.map(function (v) {
      const ready = !!v.url && v.status !== '待上传';
      const play = ready
        ? '<div class="play" data-video-url="' + esc(v.url) + '">'
          + '<svg width="16" height="16" viewBox="0 0 24 24" fill="#fff">'
          + '<path d="M8 5v14l11-7z"/></svg></div>'
        : '';
      const meta = ready
        ? esc(v.duration) + ' · 点击播放'
        : esc(v.duration) + ' · 素材待上传，暂不能播放';
      return '<div class="video-card">'
        + '<div class="video-thumb">'
        + '<span class="badge">' + esc(v.status) + '</span>' + play + '</div>'
        + '<div class="video-meta"><b>' + esc(v.title) + '</b>'
        + '<span>' + meta + '</span></div></div>';
    }).join('');
    grid.querySelectorAll('[data-video-url]').forEach(function (node) {
      node.addEventListener('click', function () { window.open(node.dataset.videoUrl, '_blank', 'noopener'); });
    });
  }

  function renderDocs() {
    const body = document.getElementById('tutDocBody');
    body.innerHTML = TUT_DOCS.map(function (d) {
      const ready = !!d.url && d.updated !== '待上传';
      const actions = ready
        ? '<div class="row-actions">'
          + '<button data-doc-url="' + esc(d.url) + '" data-doc-action="preview">预览</button>'
          + '<button data-doc-url="' + esc(d.url) + '" data-doc-action="download">下载</button>'
          + '</div>'
        : '<span class="field-hint">待上传</span>';
      return '<tr><td><b>' + esc(d.name) + '</b></td><td>' + esc(d.type) + '</td>'
        + '<td>' + esc(d.scope) + '</td><td>' + esc(d.by) + '</td>'
        + '<td>' + esc(d.updated) + '</td>'
        + '<td>' + actions + '</td></tr>';
    }).join('');
    body.querySelectorAll('[data-doc-url]').forEach(function (node) {
      node.addEventListener('click', function () {
        const url = node.dataset.docUrl;
        if (!url) return;
        if (node.dataset.docAction === 'download') {
          const a = document.createElement('a');
          a.href = url;
          a.download = '';
          document.body.appendChild(a);
          a.click();
          a.remove();
        } else {
          window.open(url, '_blank', 'noopener');
        }
      });
    });
  }

  /** 预留入口统一提示：明确告诉用户"没做完"而不是点了没反应 */
  window.tutReserved = function (action) {
    banner('info', action + '：入口已预留，后端上传与存储接口接通后即可使用（当前版本只做展示）');
  };

  // ==================== 启动 ====================

  async function boot() {
    if (!state.token) { showLogin(''); return; }
    try {
      const status = await refreshMe();
      // 三种失败要分开说：令牌过期、服务没起、其他异常。混成一句"登录已过期"
      // 会让用户以为被顶下线，去反复重输密码（服务没起时重输也没用）
      if (status === 'expired') {
        // 401 时 api() 已清会话并带着具体原因切到登录页，这里不覆盖那条提示
        return;
      }
      if (status === 'offline') {
        showLogin('无法连接后端服务，请确认服务已启动后刷新重试');
        return;
      }
      if (status === 'failed') {
        showLogin('登录状态校验失败，请稍后重试');
        return;
      }
      // refreshMe 内部吞掉了异常，这里必须再判一次，避免"空壳"：顶栏渲染了但没数据
      if (!state.me || !state.me.user) {
        showLogin('登录已过期，请重新登录');
        return;
      }
      endBoot();
      document.getElementById('loginView').style.display = 'none';
      document.getElementById('appView').style.display = 'flex';
      if (window.uxLoadPrefs) { try { await window.uxLoadPrefs(); } catch (e) { /* 偏好失败不挡进入 */ } }
      enterShell();
    } catch (e) {
      showLogin('登录已过期，请重新登录');
    }
  }

  // ==================== v6 门诊诊疗闭环 ====================

  const CLINIC = { patients: [], records: [], bills: [], tags: [] };

  function cval(id) {
    const el = document.getElementById(id);
    return el ? String(el.value || '').trim() : '';
  }

  function clinicStatusTag(s) {
    const map = {
      WAITING: ['候诊', 'tag-amber'], IN_TREATMENT: ['接诊中', 'tag-blue'],
      DONE: ['已完成', 'tag-green'], CANCELLED: ['已取消', 'tag-gray'],
      DRAFT: ['草稿', 'tag-amber'], FINAL: ['已定稿', 'tag-green'], VOID: ['已作废', 'tag-gray'],
      UNPAID: ['未收款', 'tag-red'], PARTIAL: ['部分收款', 'tag-amber'],
      PAID: ['已结清', 'tag-green'], REFUNDED: ['已退款', 'tag-blue']
    };
    const m = map[s] || [s || '—', 'tag-gray'];
    return '<span class="tag ' + m[1] + '">' + esc(m[0]) + '</span>';
  }

  // 状态码 → 中文纯文本，用于 confirm / <option> 这类不能再嵌 HTML 的位置
  function planStatusText(s) {
    const map = { DRAFT: '草稿', ACTIVE: '进行中', COMPLETED: '已完成', CANCELLED: '已取消' };
    return map[s] || s || '—';
  }

  function billStatusText(s) {
    const map = { UNPAID: '未收款', PARTIAL: '部分收款', PAID: '已结清', REFUNDED: '已退款', VOID: '已作废' };
    return map[s] || s || '—';
  }

  function cdate(v) { return v ? String(v).replace('T', ' ').substring(0, 16) : '—'; }
  function cFail(e) { banner('warn', e.message || '操作失败'); }
  function cOk(msg) { banner('info', msg); }

  async function ensurePatients() {
    if (!CLINIC.patients.length) {
      CLINIC.patients = await api('/api/v1/clinic/patients');
    }
    return CLINIC.patients;
  }

  function pname(id) {
    // 后端对 >2^53 的 Long 下发字符串，短 ID 下发数字，统一按字符串比较才都能命中
    const p = CLINIC.patients.find(function (x) { return String(x.id) === String(id); });
    // R6-P1-10：已删除/回收站档案不再回退成「档案 + 主键」暴露雪花 ID，统一显示已删除档案
    return p ? p.name : '已删除档案';
  }

  function patientOptions(selected) {
    return CLINIC.patients.map(function (p) {
      return '<option value="' + p.id + '"' + (String(p.id) === String(selected) ? ' selected' : '') + '>'
        + esc(p.name) + '（' + esc(p.chartNo) + '）</option>';
    }).join('');
  }

  // ---------------- 价目表（收费强关联） ----------------
  // 划价与开单都从价目表取项目：名称匹配到价目时，单价由服务端价目决定并锁定输入框；
  // 匹配不到的名称按“手工项”登记，后端落 manual=1，后续改价/退费纳入审批。
  async function ensureChargeItems() {
    if (state.chargeItems) return state.chargeItems;
    try {
      state.chargeItems = await api('/api/v1/clinic/template/charges?enabled=true') || [];
    } catch (e) {
      // 价目未订阅或接口异常时降级为手工录入，不阻塞开单
      state.chargeItems = [];
    }
    return state.chargeItems;
  }

  function chargeDatalistHtml() {
    const list = state.chargeItems || [];
    if (!list.length) return '';
    return '<datalist id="dl-chargeItems">' + list.map(function (c) {
      return '<option value="' + esc(c.name) + '" data-id="' + esc(String(c.id)) + '"'
        + ' data-price="' + esc(String(c.outpatientPrice == null ? 0 : c.outpatientPrice)) + '"'
        + ' data-unit="' + esc(c.billingUnit || '') + '"></option>';
    }).join('') + '</datalist>';
  }

  window.onChargeNameInput = function (input) {
    const row = input.closest('[data-item]');
    if (!row) return;
    const name = input.value.trim();
    const options = document.querySelectorAll('#dl-chargeItems option');
    let hit = null;
    for (let i = 0; i < options.length; i++) {
      if (options[i].value === name) { hit = options[i]; break; }
    }
    const price = row.querySelector('.i-price');
    if (!price) return;
    if (hit) {
      row.dataset.chargeItemId = hit.getAttribute('data-id') || '';
      price.value = hit.getAttribute('data-price') || '0';
      price.readOnly = true;
      price.style.background = '#f3f4f6';
      const unit = hit.getAttribute('data-unit');
      price.title = unit ? '按价目表计价（单位：' + unit + '），单价不可修改' : '按价目表计价，单价不可修改';
    } else {
      delete row.dataset.chargeItemId;
      price.readOnly = false;
      price.style.background = '';
      price.title = '';
    }
  };

  // 一行 = 项目（可输入或从价目表选择）/ 数量 / 单价 / 删除
  function chargeItemRowHtml(it) {
    it = it || {};
    const id = it.chargeItemId ? String(it.chargeItemId) : '';
    const price = it.unitPrice == null ? 0 : it.unitPrice;
    return '<div data-item class="rec-item-row"' + (id ? ' data-charge-item-id="' + esc(id) + '"' : '') + '>'
      + '<input class="i-name" list="dl-chargeItems" oninput="onChargeNameInput(this)"'
      + ' value="' + esc(it.itemName || '') + '" placeholder="输入或选择价目项目">'
      + '<input class="i-qty" type="number" value="' + (it.quantity || 1) + '" min="0.01" step="0.01" placeholder="数量">'
      + '<input class="i-price" type="number" value="' + price + '" min="0" step="0.01" placeholder="单价"'
      + (id ? ' readonly style="background:#f3f4f6" title="按价目表计价，单价不可修改"' : '') + '>'
      + '<button type="button" class="rm" title="删除该行"'
      + ' onclick="this.closest(\'[data-item]\').remove()">&times;</button>'
      + '</div>';
  }

  function itemRow() {
    return chargeItemRowHtml({});
  }

  function readItems(containerId) {
    const rows = document.querySelectorAll('#' + containerId + ' [data-item]');
    const out = [];
    rows.forEach(function (r) {
      const name = r.querySelector('.i-name').value.trim();
      const chargeItemId = r.dataset.chargeItemId || null;
      if (!name && !chargeItemId) return;
      const row = {
        itemName: name,
        quantity: Number(r.querySelector('.i-qty').value || 0),
        unitPrice: Number(r.querySelector('.i-price').value || 0)
      };
      // 引用价目的行只传 ID，名称与单价以服务端价目为准
      if (chargeItemId) row.chargeItemId = chargeItemId;
      out.push(row);
    });
    return out;
  }

  // ---------------- 今日工作 ----------------
  async function loadWorkbench(force) {
    if (!force && !beginLoad('workbench')) return;
    // 手动刷新必须有可见反馈：接口在本地几十毫秒就返回，
    // 按钮不压住一段时间、页面又没变化，用户只会看到"点了没反应"。
    // 所以 loading 图标 + 最短 600ms + 标题时间戳 + KPI 轻微高亮，四样都给。
    const refreshBtn = document.getElementById('wbRefresh');
    const started = Date.now();
    if (refreshBtn) {
      lockBtn(refreshBtn, '刷新中…');
      refreshBtn.classList.add('is-loading');
    }
    try {
      const d = await api('/api/v1/clinic/workbench');
      const k = d.kpi || {};
      const cards = [
        ['今日到诊', k.visits], ['候诊', k.waiting], ['接诊中', k.treating], ['已完成', k.done],
        ['新建档案', k.newPatients], ['病历', k.records],
        ['今日净收入', money(k.income)], ['欠费金额', money(k.outstanding)]
      ];
      document.getElementById('wbKpi').innerHTML = cards.map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');
      document.getElementById('wbDate').textContent = (k.date || '')
        + ' · 更新于 ' + new Date().toLocaleTimeString('zh-CN', { hour12: false });
      flashKpi();
      const q = d.queue || [];
      document.getElementById('wbQueueBody').innerHTML = q.length ? q.map(function (it) {
        const v = it.visit || {};
        let acts = '—';
        if (v.status === 'WAITING') {
          acts = '<button onclick="wbStatus(\'' + v.id + '\',\'IN_TREATMENT\')">开始接诊</button>'
            + '<button onclick="wbStatus(\'' + v.id + '\',\'CANCELLED\')">取消</button>';
        } else if (v.status === 'IN_TREATMENT') {
          acts = '<button onclick="wbStatus(\'' + v.id + '\',\'DONE\')">完成</button>'
            + '<button onclick="wbStatus(\'' + v.id + '\',\'CANCELLED\')">取消</button>';
        }
        return '<tr><td><b>' + esc(it.patientName) + '</b></td>'
          + '<td>' + esc(it.chartNo || '—') + '</td>'
          + '<td>' + esc(v.doctorName || '—') + '</td>'
          + '<td>' + esc(v.room || '—') + '</td>'
          + '<td>' + clinicStatusTag(v.status) + '</td>'
          + '<td>' + (v.remark
            ? '<span title="' + esc(v.remark) + '">' + esc(v.remark) + '</span>'
            : '<span class="subtitle">—</span>') + '</td>'
          + '<td>' + esc(cdate(v.checkInAt)) + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="8" class="empty">今天还没有到诊登记，点右上角「登记到诊」开始</td></tr>';
      const appts = d.appointments || [];
      const apptBody = document.getElementById('wbAppointmentBody');
      if (apptBody) {
        apptBody.innerHTML = appts.length ? appts.map(function (it) {
          const a = it.appointment || {};
          const arrived = it.arrivalStatus === 'ARRIVED';
          let acts = arrived ? ''
            : (it.clinicPatientId
              ? '<button onclick="wbCheckInAppointment(\'' + a.id + '\')">一键签到</button>'
              : '<button title="该预约未匹配到门诊档案，点此手选" onclick="openLinkPatientModal(\'' + a.id + '\')">关联档案</button>');
          // 叫号只对「已确认 / 已到店」有意义：未到店的叫了也没人来，已取消的更不能叫
          if ((a.status === 'CONFIRMED' || a.status === 'ARRIVED') && has('ops:schedule:manage')) {
            acts += '<button onclick="callAppointment(\'' + a.id + '\')">'
              + (a.queueNo ? '重新叫号' : '叫号') + '</button>';
          }
          if (!acts) acts = '<span class="subtitle">—</span>';
          return '<tr><td><b>' + esc(it.patientName) + '</b></td>'
            + '<td>' + esc(it.chartNo || '—') + '</td>'
            + '<td>' + esc(a.appointTime || '—') + '</td>'
            + '<td>' + esc(it.doctorName || '—') + '</td>'
            + '<td>' + (a.queueNo
              ? '<b class="queue-no">' + esc(a.queueNo) + '</b>'
              : '<span class="subtitle">未发号</span>') + '</td>'
            + '<td>' + (arrived ? '<span class="tag tag-green">已到店</span>' : '<span class="tag tag-amber">未到店</span>') + '</td>'
            + '<td><div class="row-actions">' + acts + '</div></td></tr>';
        }).join('') : '<tr><td colspan="7" class="empty">今天没有已确认预约</td></tr>';
      }
    } catch (e) { cFail(e); }
    finally {
      if (refreshBtn) {
        const wait = Math.max(0, 600 - (Date.now() - started));
        setTimeout(function () {
          refreshBtn.classList.remove('is-loading');
          unlockBtn(refreshBtn);
        }, wait);
      }
    }
  }
  window.loadWorkbench = loadWorkbench;

  // ==================== v41 候诊叫号屏 ====================
  /**
   * 叫号屏状态。
   * <p>
   * 单独走 {@code /clinic/workbench/queue} 而不是复用 {@code /clinic/workbench}：
   * 候诊屏要 15 秒一刷，而工作台接口每次都会把当日 KPI、净收入这类聚合重算一遍，
   * 挂在同一接口上等于让前台屏一直拖库。这里只要当日队列与当前叫号。
   */
  const QUEUE_BOARD = { timer: null, date: '' };

  async function loadQueueBoard(force) {
    const noEl = document.getElementById('queueNowNo');
    if (!noEl) { stopQueueBoard(); return; }
    if (!force && document.hidden) return;   // 标签页在后台时不打单，回到前台立刻补一次
    try {
      const q = QUEUE_BOARD.date || todayStr();
      const d = await api('/api/v1/clinic/workbench/queue?date=' + encodeURIComponent(q)) || {};
      const entries = d.entries || [];
      // R6-P0-4：current 以后端返回为准；若旧版后端未返回，则从 entries 中「叫号中」的记录推导，
      // 保证叫号屏在服务端/前端任一版本下都能显示当前叫号，而不是永远「尚未开始叫号」。
      let cur = d.current || null;
      if (!cur) {
        const calledEntry = entries.filter(function (e) { return e.visitStatus === 'CALLED'; })[0];
        if (calledEntry) {
          cur = {
            appointmentId: calledEntry.appointmentId, queueNo: calledEntry.queueNo,
            patientName: calledEntry.patientName, doctorName: calledEntry.doctorName,
            chairLabel: calledEntry.chairLabel
          };
        }
      }
      noEl.textContent = cur && cur.queueNo != null ? String(cur.queueNo) : '—';
      const meta = document.getElementById('queueNowMeta');
      if (meta) {
        meta.textContent = cur
          ? '请 ' + (cur.patientName || '患者') + ' 就诊'
            + (cur.doctorName ? ' · ' + cur.doctorName : '')
            + (cur.chairLabel && cur.chairLabel !== '—' ? ' · ' + cur.chairLabel : '')
          : '尚未开始叫号';
      }
      const waiting = document.getElementById('queueWaiting');
      if (waiting) waiting.textContent = d.waiting || 0;
      const called = document.getElementById('queueCalled');
      if (called) called.textContent = d.called || 0;
      // 叫号屏下方的候诊明细：只保留已到店候诊与已发号两类，避免把当日全部预约堆上去
      const listEl = document.getElementById('queueBoardList');
      if (listEl) {
        const rows = entries.filter(function (e) {
          return e.queueNo != null || e.visitStatus === 'WAITING';
        });
        listEl.innerHTML = rows.length ? rows.map(function (e) {
          return '<span class="queue-chip' + (e.queueNo != null ? ' called' : '') + '">'
            + (e.queueNo != null ? '<b>' + esc(e.queueNo) + '</b>' : '<b>—</b>')
            + ' ' + esc(e.patientName || '患者')
            + (e.chairLabel && e.chairLabel !== '—'
              ? '<i>' + esc(e.chairLabel) + '</i>' : '')
            + '</span>';
        }).join('') : '<span class="subtitle">今日暂无可叫号患者</span>';
      }
    } catch (e) {
      // 叫号屏失败不弹全局错误（会一直闪），但必须在屏上显示可感知的错误与下次自动重试时间
      noEl.textContent = '—';
      const meta = document.getElementById('queueNowMeta');
      if (meta) {
        meta.textContent = '叫号屏数据加载失败（' + ((e && e.message) || '网络异常')
          + '），15 秒后自动重试；持续失败请检查网络或刷新页面';
      }
      const waiting = document.getElementById('queueWaiting');
      if (waiting) waiting.textContent = '!';
    }
  }
  window.loadQueueBoard = loadQueueBoard;

  function startQueueBoard() {
    stopQueueBoard();
    QUEUE_BOARD.date = todayStr();
    loadQueueBoard(true);
    QUEUE_BOARD.timer = setInterval(function () { loadQueueBoard(false); }, 15000);
  }

  function stopQueueBoard() {
    if (QUEUE_BOARD.timer) {
      clearInterval(QUEUE_BOARD.timer);
      QUEUE_BOARD.timer = null;
    }
  }

  /** 叫号：后端按当日顺序发号，重复点击只刷新队列，不会重号 */
  window.callAppointment = async function (id) {
    if (!id) return;
    try {
      const r = await api('/api/v1/ops/schedule/appointments/' + id + '/call', { method: 'POST' });
      const no = r && r.queueNo != null ? r.queueNo : '';
      cOk(no ? '已叫号：' + no + ' 号' : '已叫号');
      await loadQueueBoard(true);
      loadWorkbench(true);
    } catch (e) { cFail(e); }
  };


  /**
   * 刷新完成后给 KPI 区一圈淡淡的高亮，700ms 淡出。
   * 用户点刷新时眼睛在数字上，高亮比时间戳更容易被注意到；
   * 数据没变也能确认"确实重新拉过一遍"。
   */
  function flashKpi() {
    const el = document.getElementById('wbKpi');
    if (!el) return;
    if (el.animate) {
      el.animate([
        { boxShadow: 'inset 0 0 0 2px rgba(59,130,246,.45)', borderRadius: '14px' },
        { boxShadow: 'inset 0 0 0 2px rgba(59,130,246,0)', borderRadius: '14px' }
      ], { duration: 700, easing: 'ease-out' });
    }
  }

  window.wbCheckInAppointment = async function (id) {
    try {
      await api('/api/v1/clinic/workbench/appointments/' + id + '/check-in', { method: 'POST' });
      cOk('已从预约登记到诊');
      loadWorkbench(true);
    } catch (e) { cFail(e); }
  };

  // 电话预约没有档案：让前台在当前门店档案里手选一个，挂上后才能一键签到
  window.openLinkPatientModal = async function (appointmentId) {
    try {
      await ensurePatients();
      openModal('关联门诊档案', '<div id="linkErr" class="login-error"></div>'
        + '<div class="field"><label>患者档案 *</label><select id="linkPatient">'
        + '<option value="">请选择档案</option>' + patientOptions('') + '</select></div>'
        + '<div class="field-hint">只列出当前门店档案；查不到请先到「患者档案」建档再回来关联。</div>',
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + `<button class="btn btn-primary" onclick="submitLinkPatient('${appointmentId}')">确认关联</button>`);
    } catch (e) { cFail(e); }
  };

  window.submitLinkPatient = async function (appointmentId) {
    const pid = cval('linkPatient');
    if (!pid) return modalError('linkErr', '请选择患者档案');
    try {
      await api('/api/v1/ops/schedule/appointments/' + appointmentId + '/patient',
        { method: 'PUT', body: { clinicPatientId: pid } });
      closeModal(); cOk('已关联门诊档案，可一键签到'); loadWorkbench(true);
    } catch (e) { modalError('linkErr', e.message); }
  };

  window.wbStatus = async function (id, status) {
    try {
      await api('/api/v1/clinic/workbench/visits/' + id + '/status',
        { method: 'PUT', body: { status: status } });
      cOk('候诊状态已更新');
      loadWorkbench(true);
    } catch (e) { cFail(e); }
  };

  window.openCheckIn = async function () {
    try {
      await ensurePatients();
      if (!CLINIC.patients.length) {
        cFail(new Error('请先在「患者档案」建立至少一个档案'));
        return;
      }
      // 医生候选取不到也不影响登记（可直接手输），失败时静默降级为空列表
      let doctorList = [];
      try { doctorList = await loadDoctors(); } catch (e) { doctorList = []; }
      doctorList = doctorList || [];
      const body = '<div id="mErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="ciPatient">' + patientOptions() + '</select></div>'
        + '<div id="ciAllergy"></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>医生</label>' + doctorSelectHtml('ciDoctor') + '</div>'
        + '<div class="field"><label>诊室</label><input id="ciRoom" placeholder="1 诊室"></div></div>'
        + '<div class="field"><label>就诊备注</label>'
        + '<input id="ciRemark" list="dl-ciRemark" placeholder="初诊 / 复诊 / 点诊，可直接手输">'
        + '<datalist id="dl-ciRemark">'
        + ['初诊', '复诊', '点诊'].map(function (v) {
          return '<option value="' + v + '"></option>';
        }).join('') + '</datalist></div>';
      openModal('登记到诊', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitCheckIn()">确认登记</button>');
      fillDoctorSelect('ciDoctor', '');
      uxBindAllergyBanner('ciPatient', 'ciAllergy');
    } catch (e) { cFail(e); }
  };

  window.submitCheckIn = async function () {
    try {
      if (uxAllergyGate()) { modalError('mErr', uxAllergyGate()); return; }
      await api('/api/v1/clinic/workbench/check-in', {
        method: 'POST',
        body: {
          clinicPatientId: cval('ciPatient'),
          doctorName: cval('ciDoctor'), room: cval('ciRoom'), remark: cval('ciRemark')
        }
      });
      closeModal(); cOk('已加入今日候诊队列'); loadWorkbench(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  // ---------------- 患者档案 ----------------
  async function loadPatients(force) {
    if (!force && !beginLoad('patients')) return;
    const body = document.getElementById('patientBody');
    const kw = cval('ptKeyword').trim();
    const cnt = document.getElementById('ptCount');
    if (!body.querySelector('tr[data-ux-keep]')) {
      body.innerHTML = '<tr><td colspan="8" class="empty">加载中…</td></tr>';
    }
    try {
      const q = new URLSearchParams();
      if (kw) q.set('keyword', kw);
      if (document.getElementById('ptDeleted').checked) q.set('includeDeleted', 'true');
      const list = await api('/api/v1/clinic/patients?' + q.toString());
      CLINIC.patients = list;
      const sel = document.getElementById('recPatient');
      if (sel) {
        const prev = sel.value;
        sel.innerHTML = '<option value="">全部患者</option>' + patientOptions();
        if (prev) sel.value = prev;
      }
      if (cnt) {
        cnt.innerHTML = '共 <b>' + list.length + '</b> 条'
          + (kw ? '（关键词「' + esc(kw) + '」）' : '');
      }
      body.innerHTML = list.length ? list.map(function (p) {
        const del = p.deleted === 1;
        const merged = !!p.mergedInto;
        let acts = '<button onclick="openPatient360(\'' + p.id + '\')">详情</button>'
          + '<button onclick="openPatientModal(\'' + p.id + '\')">编辑</button>';
        if (has('clinic:patient:manage')) {
          if (del && !merged) acts += '<button onclick="ptRestore(\'' + p.id + '\')">恢复</button>';
          else if (!del) {
            acts += '<button onclick="openMerge(\'' + p.id + '\')">合并</button>';
            acts += '<button class="danger" onclick="ptDelete(\'' + p.id + '\')">删除</button>';
          }
        }
        return '<tr data-ux-keep="1"><td><b>' + esc(p.name) + '</b></td>'
          + '<td>' + esc(p.chartNo) + '</td>'
          + '<td>' + esc(p.phoneMasked || '—') + '</td>'
          + '<td>' + esc((p.sex || '—') + ' / ' + (p.birthday || '—')) + '</td>'
          + '<td>' + esc(p.tags || '—') + '</td>'
          + '<td>' + esc(p.source || '—') + '</td>'
          + '<td>' + (del ? '<span class="tag tag-gray">' + (merged ? '已合并' : '回收站') + '</span>'
            : '<span class="tag tag-green">正常</span>') + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : (kw
        ? '<tr><td colspan="8" class="empty">没有找到匹配「' + esc(kw) + '」的患者，请检查姓名/病历号/手机号，'
          + '或清空关键词查看全部。<div class="ux-empty-cta">'
          + '<button class="btn btn-ghost" onclick="resetPatientFilters()">清空筛选</button>'
          + (has('clinic:patient:manage') ? '<button class="btn btn-primary" onclick="openPatientModal()">新建档案</button>' : '')
          + '</div></td></tr>'
        : '<tr><td colspan="8" class="empty">还没有患者档案，点右上角「新建档案」建档'
          + (has('clinic:patient:manage') ? '<div class="ux-empty-cta"><button class="btn btn-primary" onclick="openPatientModal()">新建档案</button></div>' : '')
          + '</td></tr>');
    } catch (e) {
      cFail(e);
      body.innerHTML = '<tr><td colspan="8" class="empty">加载失败：' + esc(e.message || '请稍后重试')
        + '<div class="ux-empty-cta"><button class="btn btn-ghost" onclick="loadPatients(true)">重试</button></div></td></tr>';
    }
  }
  window.loadPatients = loadPatients;

  /** 一键清空患者筛选项，回到默认列表 */
  window.resetPatientFilters = function () {
    document.getElementById('ptKeyword').value = '';
    document.getElementById('ptDeleted').checked = false;
    loadPatients(true);
  };

  window.openPatientModal = async function (id) {
    try {
      await ensurePatients();
      if (!CLINIC.tags.length) {
        try {
          CLINIC.tags = await api('/api/v1/clinic/patients/tags');
        } catch (e) {
          CLINIC.tags = [];
        }
      }
      const p = id ? CLINIC.patients.find(function (x) { return x.id === id; }) : null;
      state.newPatientLinkId = null;
      const v = function (k) { return p && p[k] !== null && p[k] !== undefined ? esc(p[k]) : ''; };
      // 标签改为下拉多选：现有标签 + 档案里已存在但字典中没有的历史值，避免保存时丢失
      const currentTags = p && p.tags
        ? String(p.tags).split(/[,，]/).map(function (s) { return s.trim(); }).filter(Boolean)
        : [];
      const tagNames = [];
      (CLINIC.tags || []).forEach(function (t) {
        if (t.name && tagNames.indexOf(t.name) < 0) tagNames.push(t.name);
      });
      currentTags.forEach(function (name) {
        if (tagNames.indexOf(name) < 0) tagNames.push(name);
      });
      const tagOptions = tagNames.length ? tagNames.map(function (name) {
        const checked = currentTags.indexOf(name) >= 0 ? ' checked' : '';
        return '<label class="tag-option"><input type="checkbox" value="' + esc(name) + '"' + checked
          + ' onchange="syncPatientTags()"><span>' + esc(name) + '</span></label>';
      }).join('') : '<div class="field-hint">还没有标签，可先在「标签管理」中新增</div>';
      const tagText = currentTags.length ? currentTags.join('、') : '选择标签（可多选）';
      const body = '<div id="mErr" class="login-error" role="alert"></div>'
        + '<div id="cpDraftHint"></div>'
        + '<div class="field-row">'
        + '<div class="field"><label for="cpName">姓名 <span class="req">*</span></label>'
        + '<input id="cpName" required placeholder="患者姓名" autocomplete="off" value="' + v('name') + '"></div>'
        + '<div class="field"><label for="cpPhone">手机号' + (p ? '' : ' <span class="req">*</span>') + '</label>'
        + '<input id="cpPhone" inputmode="numeric" maxlength="11" autocomplete="tel" placeholder="11 位手机号" value="' + v('phone') + '"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label for="cpSex">性别</label><select id="cpSex"><option value="">未选择</option>'
        + '<option value="男"' + (p && p.sex === '男' ? ' selected' : '') + '>男</option>'
        + '<option value="女"' + (p && p.sex === '女' ? ' selected' : '') + '>女</option></select></div>'
        + '<div class="field"><label for="cpBirthday">生日</label><input id="cpBirthday" type="date" max="' + todayStr() + '" value="' + v('birthday') + '"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label for="cpIdCard">证件号</label>'
        + '<input id="cpIdCard" placeholder="' + (p ? '留空表示不修改' : '选填：身份证号') + '" autocomplete="off">'
        + '<div class="field-hint">' + (p && p.idCardMasked
            ? '当前：' + esc(p.idCardMasked) + '（脱敏显示，留空即保持不变）'
            : '仅在新建/修改时录入，保存后自动脱敏') + '</div></div>'
        + '<div class="field"><label for="cpSource">患者来源</label><input id="cpSource" placeholder="如：美团 / 转介绍 / 路过" value="' + v('source') + '"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>标签</label>'
        + '<details class="tag-select" id="cpTagsSelect">'
        + '<summary><span id="cpTagsText" class="' + (currentTags.length ? '' : 'placeholder') + '">'
        + esc(tagText) + '</span><span class="ms-caret"></span></summary>'
        + '<div class="tag-options" id="cpTagOptions">' + tagOptions + '</div>'
        + '</details>'
        + '<input type="hidden" id="cpTags" value="' + esc(currentTags.join(',')) + '"></div>'
        + '<div class="field"><label for="cpGroup">分组</label><input id="cpGroup" placeholder="选填，如：成人 / 儿童" value="' + v('patientGroup') + '"></div></div>'
        + '<div class="field"><label for="cpAddress">地址</label><input id="cpAddress" placeholder="选填" value="' + v('address') + '"></div>'
        + '<div class="field"><label for="cpAllergy">过敏史</label><input id="cpAllergy" placeholder="选填" value="' + v('allergyHistory') + '"></div>'
        + '<div class="field-row">'
        + '<div class="field"><label for="cpMedication">用药史</label><input id="cpMedication" value="' + v('medicationHistory') + '"></div>'
        + '<div class="field"><label for="cpPast">既往史</label><input id="cpPast" value="' + v('pastHistory') + '"></div></div>'
        + '<div class="field"><label for="cpRemark">备注</label><input id="cpRemark" value="' + v('remark') + '"></div>'
        + '<div class="field-hint">患者端仅展示脱敏手机号；后台档案可按权限查看完整手机号</div>'
        + '<div class="section-title">小程序身份与权益</div>'
        + '<div id="cpMember">' + (p ? '加载中…'
          : '<div class="field-hint">可按手机号或昵称搜索小程序用户，建档时一并关联积分与代金券；也可稍后在患者详情里关联。</div>'
            + '<div style="display:flex;gap:8px;margin-top:8px">'
            + '<input id="cpMiniKeyword" placeholder="手机号（可含 *）或昵称" style="flex:1">'
            + '<button class="btn btn-ghost" onclick="searchMiniPatients(true)">搜索</button></div>'
            + '<div id="cpMiniResults" style="margin-top:8px"></div>') + '</div>';
      openModal(p ? '编辑患者档案' : '新建患者档案', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + (p ? '<button class="btn btn-ghost" onclick="closeModal();patient360Action(\'schedule\',\'' + p.id + '\')">去预约</button>'
          + '<button class="btn btn-ghost" onclick="closeModal();patient360Action(\'bill\',\'' + p.id + '\')">去开单</button>'
          + '<button class="btn btn-ghost" onclick="closeModal();patient360Action(\'followup\',\'' + p.id + '\')">新建回访</button>' : '')
        + (has('clinic:patient:manage')
          ? '<button class="btn btn-primary" onclick="submitPatient(\'' + (p ? p.id : '') + '\')">保存</button>' : ''));
      document.getElementById('cpName').disabled = !has('clinic:patient:manage');
      if (window.uxPatientFormInit) window.uxPatientFormInit(p || null);
      if (p) {
        state.memberId = p.id;
        loadPatientMember(p.id);
      }
    } catch (e) { cFail(e); }
  };

  /** 标签多选：把勾选项同步为逗号分隔的隐藏值，并更新下拉框摘要 */
  window.syncPatientTags = function () {
    const box = document.getElementById('cpTagOptions');
    if (!box) return;
    const names = [];
    box.querySelectorAll('input[type="checkbox"]:checked').forEach(function (cb) {
      names.push(cb.value);
    });
    const hidden = document.getElementById('cpTags');
    if (hidden) hidden.value = names.join(',');
    const text = document.getElementById('cpTagsText');
    if (text) {
      text.textContent = names.length ? names.join('、') : '选择标签（可多选）';
      text.classList.toggle('placeholder', !names.length);
    }
  };

  window.submitPatient = async function (id) {
    const cmd = {
      name: cval('cpName'), phone: cval('cpPhone'), sex: cval('cpSex'),
      birthday: cval('cpBirthday') || null, idCard: cval('cpIdCard') || null,
      address: cval('cpAddress'), allergyHistory: cval('cpAllergy'),
      medicationHistory: cval('cpMedication'), pastHistory: cval('cpPast'),
      source: cval('cpSource'), tags: cval('cpTags'), patientGroup: cval('cpGroup'),
      remark: cval('cpRemark')
    };
    if (!id && state.newPatientLinkId) cmd.patientId = state.newPatientLinkId;
    if (!cmd.name) { modalError('mErr', '请填写姓名'); return; }
    const phoneErr = phoneError('cpPhone', !id);
    if (phoneErr) { modalError('mErr', phoneErr); return; }
    if (!id && !cmd.phone) { modalError('mErr', '请填写手机号（11 位）'); return; }
    if (cmd.birthday && cmd.birthday > todayStr()) { modalError('mErr', '生日不能晚于今天'); return; }
    if (cmd.idCard && !/^([0-9]{15}|[0-9]{17}[0-9Xx])$/.test(cmd.idCard)) {
      modalError('mErr', '证件号应为 15 位或 18 位身份证号（末位可为 X）');
      return;
    }
    const save = async function (forceNew) {
      return api((id ? '/api/v1/clinic/patients/' + id : '/api/v1/clinic/patients')
        + (forceNew ? '?forceNew=true' : ''),
      { method: id ? 'PUT' : 'POST', body: cmd });
    };
    try {
      await save(false);
      state.newPatientLinkId = null;
      if (window.uxPatientDraftClear) window.uxPatientDraftClear();
      closeModal(); CLINIC.patients = []; cOk('患者档案已保存'); loadPatients(true);
    } catch (e) {
      // 手机号在门店内唯一：撞号时先告诉前台是谁占了，再问是否确属家属共用号码。
      // 家属共用手机号在口腔门店很常见（孩子用家长号码），一刀切拒绝会把这类患者挡在门外，
      // 所以留一条显式确认的路，而不是让前台去编一个假号码。
      if (!id && e.code === 40942) {
        if (!confirm(e.message + '\n\n如果这是另一位患者（比如家属、孩子共用这个手机号），点「确定」继续新建；\n如果就是同一个人，点「取消」，改用搜索或「合并」处理。')) {
          modalError('mErr', e.message);
          return;
        }
        try {
          await save(true);
          state.newPatientLinkId = null;
          if (window.uxPatientDraftClear) window.uxPatientDraftClear();
          closeModal(); CLINIC.patients = []; cOk('患者档案已保存（手机号与已有档案重复）'); loadPatients(true);
          return;
        } catch (e2) {
          modalError('mErr', e2.message);
          return;
        }
      }
      modalError('mErr', e.message);
    }
  };

  // ---- 小程序身份、积分与代金券（患者详情内联操作） ----
  function memberCouponTag(status) {
    const map = {
      GRANTED: ['未使用', 'tag-green'], LOCKED: ['账单占用', 'tag-amber'],
      USED: ['已核销', 'tag-gray'], VOID: ['已作废', 'tag-red']
    };
    const m = map[status] || [status || '—', 'tag-gray'];
    return '<span class="tag ' + m[1] + '">' + esc(m[0]) + '</span>';
  }

  window.loadPatientMember = async function (clinicPatientId) {
    const box = document.getElementById('cpMember');
    if (!box) return;
    try {
      const linked = await api('/api/v1/clinic/patients/' + clinicPatientId + '/miniapp');
      if (!linked) {
        box.innerHTML = '<div class="field-hint">尚未关联小程序用户。积分和代金券只有关联后才能在小程序与收费时使用。</div>'
          + (has('clinic:patient:manage')
            ? '<div style="display:flex;gap:8px;margin-top:8px">'
              + '<input id="cpMiniKeyword" placeholder="输入手机号（可含 *）或昵称" style="flex:1">'
              + '<button class="btn btn-ghost" onclick="searchMiniPatients()">搜索</button></div>'
              + '<div id="cpMiniResults" style="margin-top:8px"></div>'
            : '');
        return;
      }
      let account = null;
      let coupons = [];
      if (has('marketing:view')) {
        const results = await Promise.all([
          api('/api/v1/admin/marketing/points?clinicPatientId=' + clinicPatientId)
            .catch(function () { return null; }),
          api('/api/v1/admin/marketing/coupons/by-patient?clinicPatientId=' + clinicPatientId)
            .catch(function () { return null; }),
        ]);
        account = results[0];
        coupons = results[1] || [];
      }
      let html = '<div class="info-grid">'
        + infoItem('小程序昵称', linked.nickname || '微信用户')
        + infoItem('手机号', linked.phone || linked.phoneMasked || '未绑定')
        + infoItem('积分余额', account ? account.balance + ' 分' : '—')
        + infoItem('兑换比例', account ? account.pointsPerYuan + ' 分 = 1 元' : '—')
        + '</div>';
      // 档案手机号为空时，用小程序登录手机号补全，保存后即可在档案里长期保留
      const phoneInput = document.getElementById('cpPhone');
      if (phoneInput && !phoneInput.value && linked.phone) {
        phoneInput.value = linked.phone;
      }

      if (has('clinic:patient:manage') || has('marketing:manage')) {
        html += '<div style="display:flex;gap:8px;margin-top:10px;flex-wrap:wrap;align-items:flex-end">';
        if (has('marketing:manage')) {
          html += '<input id="cpPointsAmt" type="number" min="1" step="1" placeholder="积分数量" style="max-width:150px">'
            + '<button class="btn btn-ghost" onclick="adjustPatientPoints(1)">增加积分</button>'
            + '<button class="btn btn-ghost" onclick="adjustPatientPoints(-1)">扣除积分</button>';
        }
        if (has('clinic:patient:manage')) {
          html += '<button class="btn btn-ghost" onclick="unbindMiniPatient()">解除关联</button>';
        }
        html += '</div>';
      }

      html += '<div style="margin-top:14px"><b>代金券</b></div>';
      html += coupons.length ? '<div class="tbl-wrap"><table class="compact"><thead><tr>'
        + '<th>券</th><th>券码</th><th>门槛</th><th>有效期</th><th>状态</th><th>操作</th></tr></thead><tbody>'
        + coupons.map(function (c) {
          const threshold = Number(c.minSpend || 0) > 0 ? '满 ' + Number(c.minSpend) + ' 元' : '无门槛';
          return '<tr><td>' + esc(c.rewardName) + '</td>'
            + '<td>' + esc(c.rewardCode) + '</td>'
            + '<td>' + threshold + '</td>'
            + '<td>' + esc(cdate(c.validTo)) + '</td>'
            + '<td>' + memberCouponTag(c.status) + '</td>'
            + '<td>' + (c.status === 'GRANTED' && has('marketing:manage')
              ? '<button class="danger" onclick="revokePatientCoupon(' + c.id + ')">扣除</button>' : '—') + '</td></tr>';
        }).join('') + '</tbody></table></div>'
        : '<div class="field-hint">该患者还没有代金券</div>';

      if (has('marketing:manage')) {
        html += '<div style="display:flex;gap:8px;margin-top:10px;flex-wrap:wrap;align-items:flex-end">'
          + '<input id="cpCouponAmount" type="number" min="1" step="1" value="50" placeholder="面额(元)" style="max-width:110px">'
          + '<input id="cpCouponMin" type="number" min="0" step="0.01" value="0" placeholder="门槛(元)" style="max-width:110px">'
          + '<input id="cpCouponDays" type="number" min="1" step="1" value="30" placeholder="有效天数" style="max-width:110px">'
          + '<button class="btn btn-primary" onclick="grantPatientCoupon(' + clinicPatientId + ')">发放代金券</button></div>';
      }
      box.innerHTML = html;
    } catch (e) {
      box.innerHTML = '<div class="field-hint">加载失败：' + esc(e.message) + '</div>';
    }
  };

  window.searchMiniPatients = async function (forNew) {
    const box = document.getElementById('cpMiniResults');
    if (!box) return;
    const keyword = cval('cpMiniKeyword');
    if (!keyword) { box.innerHTML = '<div class="field-hint">请输入手机号或昵称</div>'; return; }
    box.innerHTML = '<div class="field-hint">搜索中…</div>';
    try {
      const list = await api('/api/v1/clinic/patients/miniapp/search?keyword=' + encodeURIComponent(keyword));
      if (!list.length) { box.innerHTML = '<div class="field-hint">没有找到匹配的小程序用户</div>'; return; }
      state.miniSearchResults = list;
      box.innerHTML = list.map(function (m) {
        // id 是雪花 ID 的字符串形态，必须加引号传，否则 JS 会按数字截断
        let act;
        if (m.boundClinicPatientId) {
          act = '<span class="tag tag-amber">已关联 ' + esc(m.boundPatientName || '其他档案') + '</span>';
        } else if (forNew) {
          act = '<button class="btn btn-ghost btn-sm" onclick="selectNewPatientLink(\'' + m.id + '\')">选择</button>';
        } else {
          act = '<button class="btn btn-ghost btn-sm" onclick="bindMiniPatient(\'' + m.id + '\')">绑定</button>';
        }
        return '<div style="display:flex;justify-content:space-between;gap:8px;padding:6px 0;border-bottom:1px solid var(--line)">'
          + '<span>' + esc(m.nickname || '微信用户') + ' · ' + esc(m.phone || m.phoneMasked || '未绑定手机')
          + ' · ' + (m.pointsBalance || 0) + ' 分</span><span>' + act + '</span></div>';
      }).join('');
    } catch (e) {
      box.innerHTML = '<div class="field-hint">搜索失败：' + esc(e.message) + '</div>';
    }
  };

  /** 新建档案时先选中一个小程序用户，保存时随档案一起提交，不必二次进入详情 */
  window.selectNewPatientLink = function (id) {
    const m = (state.miniSearchResults || []).find(function (x) { return String(x.id) === String(id); });
    state.newPatientLinkId = id;
    const box = document.getElementById('cpMiniResults');
    if (box) box.innerHTML = '<div class="field-hint">已选择：<b>' + esc(m ? (m.nickname || '微信用户') : id)
      + '</b>，保存档案时一并关联 '
      + '<button class="btn btn-ghost btn-sm" onclick="clearNewPatientLink()">取消选择</button></div>';
  };

  window.clearNewPatientLink = function () {
    state.newPatientLinkId = null;
    const box = document.getElementById('cpMiniResults');
    if (box) box.innerHTML = '<div class="field-hint">已取消选择，可重新搜索</div>';
  };

  window.bindMiniPatient = async function (patientId) {
    if (!state.memberId) return;
    try {
      await api('/api/v1/clinic/patients/' + state.memberId + '/miniapp/bind?patientId=' + patientId,
        { method: 'POST' });
      cOk('小程序身份已关联');
      loadPatientMember(state.memberId);
    } catch (e) { cFail(e); }
  };

  window.unbindMiniPatient = async function () {
    if (!state.memberId || !confirm('解除该档案与小程序用户的关联？解除后积分和代金券将不能使用。')) return;
    try {
      await api('/api/v1/clinic/patients/' + state.memberId + '/miniapp/unbind', { method: 'POST' });
      cOk('已解除关联');
      loadPatientMember(state.memberId);
    } catch (e) { cFail(e); }
  };

  window.adjustPatientPoints = async function (sign) {
    const amount = Number(cval('cpPointsAmt'));
    if (!amount || amount <= 0) { cFail(new Error('请输入大于 0 的积分数量')); return; }
    try {
      await api('/api/v1/admin/marketing/points/adjust', {
        method: 'POST',
        body: {
          clinicPatientId: state.memberId,
          amount: sign * amount,
          remark: sign > 0 ? '门店手工发放' : '门店手工扣除'
        }
      });
      cOk(sign > 0 ? '积分已发放' : '积分已扣除');
      loadPatientMember(state.memberId);
    } catch (e) { cFail(e); }
  };

  window.grantPatientCoupon = async function (clinicPatientId) {
    const amount = Number(cval('cpCouponAmount'));
    if (!amount || amount <= 0) { cFail(new Error('请输入大于 0 的券面额')); return; }
    try {
      await api('/api/v1/admin/marketing/coupons/grant', {
        method: 'POST',
        body: {
          clinicPatientId: clinicPatientId,
          amount: amount,
          minSpend: Number(cval('cpCouponMin') || 0),
          validDays: Number(cval('cpCouponDays') || 30),
          remark: '门店手工发放'
        }
      });
      cOk('代金券已发放');
      loadPatientMember(clinicPatientId);
    } catch (e) { cFail(e); }
  };

  window.revokePatientCoupon = async function (claimId) {
    if (!confirm('扣除该代金券？扣除后患者将无法使用。')) return;
    try {
      await api('/api/v1/admin/marketing/coupons/revoke?claimId=' + claimId, { method: 'POST' });
      cOk('代金券已扣除');
      loadPatientMember(state.memberId);
    } catch (e) { cFail(e); }
  };

  window.openMerge = async function (id) {
    await ensurePatients();
    const others = CLINIC.patients.filter(function (p) { return p.id !== id && p.deleted !== 1; });
    openModal('合并患者档案',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>合并到（主档）*</label><select id="mgTarget">'
      + others.map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name) + '（' + esc(p.chartNo) + '）</option>';
      }).join('') + '</select></div>'
      + '<div class="field-hint">源档案的病历、账单、就诊记录会全部改挂到主档，源档案进入回收站且不可恢复。</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitMerge(\'' + id + '\')">确认合并</button>');
  };

  window.submitMerge = async function (id) {
    try {
      await api('/api/v1/clinic/patients/' + id + '/merge?targetId=' + cval('mgTarget'),
        { method: 'POST' });
      closeModal(); CLINIC.patients = []; cOk('合并完成，历史数据已迁移'); loadPatients(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.ptDelete = async function (id) {
    if (!confirm('将该档案移入回收站？')) return;
    try {
      await api('/api/v1/clinic/patients/' + id, { method: 'DELETE' });
      CLINIC.patients = []; cOk('已移入回收站'); loadPatients(true);
    } catch (e) { cFail(e); }
  };

  window.ptRestore = async function (id) {
    try {
      await api('/api/v1/clinic/patients/' + id + '/restore', { method: 'POST' });
      CLINIC.patients = []; cOk('已恢复'); loadPatients(true);
    } catch (e) { cFail(e); }
  };

  window.openTagManager = async function () {
    try {
      const tags = await api('/api/v1/clinic/patients/tags');
      CLINIC.tags = tags;
      const body = '<div id="mErr" class="login-error"></div>'
        + '<div id="tagList">' + (tags.length ? tags.map(function (t) {
          return '<div class="row-actions" style="justify-content:space-between;margin-bottom:6px">'
            + '<span>' + esc(t.name) + '</span>'
            + '<button class="danger" onclick="deleteClinicTag(\'' + t.id + '\')">删除</button></div>';
        }).join('') : '<div class="field-hint">还没有标签</div>') + '</div>'
        + '<div class="field-row" style="margin-top:14px">'
        + '<div class="field"><label>新标签名</label><input id="tgName"></div>'
        + '<div class="field"><label>排序</label><input id="tgSort" type="number" value="10"></div></div>';
      openModal('标签管理', body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + '<button class="btn btn-primary" onclick="submitClinicTag()">新增标签</button>');
    } catch (e) { cFail(e); }
  };

  window.submitClinicTag = async function () {
    try {
      await api('/api/v1/clinic/patients/tags', {
        method: 'POST', body: { name: cval('tgName'), sortNo: Number(cval('tgSort') || 0) }
      });
      closeModal(); cOk('标签已新增');
    } catch (e) { modalError('mErr', e.message); }
  };

  window.deleteClinicTag = async function (id) {
    try {
      await api('/api/v1/clinic/patients/tags/' + id, { method: 'DELETE' });
      cOk('标签已删除'); openTagManager();
    } catch (e) { cFail(e); }
  };

  // ---------------- 电子病历 ----------------
  async function loadRecords(force) {
    if (!force && !beginLoad('records')) return;
    const body = document.getElementById('recordBody');
    body.innerHTML = '<tr><td colspan="9" class="empty">加载中…</td></tr>';
    try {
      await ensurePatients();
      const q = new URLSearchParams();
      if (cval('recPatient')) q.set('patientId', cval('recPatient'));
      if (cval('recStatus')) q.set('status', cval('recStatus'));
      if (cval('recTooth')) q.set('tooth', cval('recTooth').trim());
      if (cval('recKeyword')) q.set('keyword', cval('recKeyword').trim());
      const list = await api('/api/v1/clinic/records?' + q.toString());
      CLINIC.records = list;
      const sel = document.getElementById('recPatient');
      const keep = sel.value;
      sel.innerHTML = '<option value="">全部患者</option>' + patientOptions();
      sel.value = keep;
      body.innerHTML = list.length ? list.map(function (r) {
        let acts = '<button onclick="openRecordModal(\'' + r.id + '\')">查看</button>';
        if (has('clinic:record:manage') && r.status === 'DRAFT') {
          acts += '<button onclick="recFinalize(\'' + r.id + '\')">定稿</button>';
        }
        if (has('clinic:bill:manage') && r.status === 'FINAL') {
          acts += '<button onclick="recToBill(\'' + r.id + '\')">生成账单</button>';
        }
        if (has('clinic:record:manage') && r.status !== 'VOID') {
          acts += '<button class="danger" onclick="recVoid(\'' + r.id + '\')">作废</button>';
        }
        return '<tr><td><b>' + esc(r.recordNo) + '</b></td>'
          + '<td>' + esc(pname(r.clinicPatientId)) + '</td>'
          + '<td>' + esc(r.visitDate || '—') + '</td>'
          + '<td>' + esc(r.doctorName || '—') + '</td>'
          + '<td>' + (r.toothPositions
            ? r.toothPositions.split(',').map(function (c) {
              return '<span class="tooth-tag">' + esc(c) + '</span>';
            }).join('')
            : '—') + '</td>'
          + '<td>' + esc(r.chiefComplaint || '—') + '</td>'
          + '<td>' + esc(r.diagnosis || '—') + '</td>'
          + '<td>' + clinicStatusTag(r.status) + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="9" class="empty">还没有病历，点右上角「书写病历」创建</td></tr>';
    } catch (e) { cFail(e); body.innerHTML = '<tr><td colspan="9" class="empty">加载失败</td></tr>'; }
  }
  window.loadRecords = loadRecords;

  // FDI 牙位排列：上颌 18→11 | 21→28，下颌 48→41 | 31→38（患者视角，中线在中间）
  const TOOTH_ROWS = [
    ['18', '17', '16', '15', '14', '13', '12', '11', '21', '22', '23', '24', '25', '26', '27', '28'],
    ['48', '47', '46', '45', '44', '43', '42', '41', '31', '32', '33', '34', '35', '36', '37', '38']
  ];
  const TOOTH_CONDITIONS = ['正常', '龋齿', '已充填', '缺失', '残根', '冠修复', '根管治疗后',
    '种植牙', '阻生', '松动', '待治疗'];
  const ATTACH_CATEGORIES = [
    ['XRAY', '根尖片'], ['PANORAMIC', '全景片'], ['CBCT', 'CBCT'], ['PHOTO', '口内照'], ['OTHER', '其他']
  ];

  // ---------------- 书写病历：下拉常用语 + 自由手输 ----------------
  let RECORD_PHRASES = {};

  async function loadRecordPhrases(force) {
    if (Object.keys(RECORD_PHRASES).length && !force) return RECORD_PHRASES;
    try {
      RECORD_PHRASES = (await api('/api/v1/clinic/records/phrases')) || {};
    } catch (e) {
      // 常用语只是提效，接口不可用不能挡住医生写病历
      RECORD_PHRASES = {};
    }
    return RECORD_PHRASES;
  }

  /** 短文本用原生 datalist：既能下拉选，也能继续手输，不必做自定义控件。 */
  /** 只读字段：标签在上、值在下，值缺失统一显示 —，避免详情里一片空白 */
  function recRo(label, value) {
    const blank = value === null || value === undefined || String(value).trim() === '';
    return '<div class="rec-ro"><span>' + esc(label) + '</span><div>'
      + (blank ? '—' : esc(value)) + '</div></div>';
  }

  /** 只读长文本：保留换行（white-space:pre-wrap），病历正文的分行是医生写的结构 */
  function recRoText(label, value) {
    const blank = value === null || value === undefined || String(value).trim() === '';
    return '<div class="rec-ro"><span>' + esc(label) + '</span>'
      + '<div class="rec-text' + (blank ? ' empty' : '') + '">'
      + (blank ? '未填写' : esc(value)) + '</div></div>';
  }

  /** 抬头那行「患者 · 病历号 · 日期 · 医生」随表单变化，免得填完还要回头看 */
  function syncRecHero() {
    const el = document.getElementById('recHeroMeta');
    if (!el) return;
    const pid = cval('rcPatient');
    const p = (CLINIC.patients || []).find(function (x) { return String(x.id) === String(pid); }) || {};
    el.textContent = (p.name || '未选患者')
      + (p.chartNo ? ' · ' + p.chartNo : '')
      + ' · ' + (cval('rcDate') || '未填日期')
      + ' · ' + (cval('rcDoctor') || '未填医生');
  }

  function bindRecHero() {
    ['rcPatient', 'rcDate', 'rcDoctor'].forEach(function (id) {
      const el = document.getElementById(id);
      if (!el) return;
      el.addEventListener('change', syncRecHero);
      el.addEventListener('input', syncRecHero);
    });
  }

  function phraseDataLists() {
    const fields = { rcChief: 'chiefComplaint', rcDiagnosis: 'diagnosis' };
    let html = '';
    Object.keys(fields).forEach(function (id) {
      html += '<datalist id="dl-' + id + '">'
        + (RECORD_PHRASES[fields[id]] || []).map(function (v) {
          return '<option value="' + esc(v) + '"></option>';
        }).join('') + '</datalist>';
    });
    html += '<datalist id="dl-rcDoctor">'
      + OPS_DOCTORS.filter(function (d) { return d.status === 1; }).map(function (d) {
        return '<option value="' + esc(d.name) + '">' + esc(doctorLabel(d)) + '</option>';
      }).join('') + '</datalist>';
    return html;
  }

  /** textarea 不支持 datalist，配一个「常用语」下拉，选中后追加到正文，仍可自由手输。 */
  function phrasePicker(field, targetId) {
    const list = RECORD_PHRASES[field] || [];
    if (!list.length) return '';
    return '<div class="phrase-picker"><span>常用语</span>'
      + '<select onchange="insertPhrase(\'' + targetId + '\', this)">'
      + '<option value="">选择后插入，也可直接手输</option>'
      + list.map(function (v) { return '<option value="' + esc(v) + '">' + esc(v) + '</option>'; }).join('')
      + '</select></div>';
  }

  window.insertPhrase = function (targetId, sel) {
    const text = sel.value;
    if (!text) return;
    const box = document.getElementById(targetId);
    if (box) {
      const old = box.value.trim();
      box.value = old ? old + '；' + text : text;
      box.focus();
    }
    sel.value = '';
  };

  /**
   * 影像元信息按 id 缓存。
   * 两个作用：① 雪花 id 是字符串，拼进 onclick 会退化成 Number 丢精度（超过 2^53），
   * 导致点「查看」请求到错误的 id 直接 404；② 文件名不参与拼接，避免引号/反斜杠拼坏脚本。
   */
  const ATTACH_CACHE = {};

  function toothChartHtml(locked) {
    return TOOTH_ROWS.map(function (row) {
      return '<div class="tooth-line">' + row.map(function (code, i) {
        const on = state.teeth[code] ? ' on' : '';
        const mid = i === 7 ? ' mid' : '';
        return '<button type="button" class="tooth-cell' + mid + on + '" data-tooth="' + code + '"'
          + (locked ? ' disabled' : ' onclick="toggleTooth(\'' + code + '\')"')
          + '>' + code + '</button>';
      }).join('') + '</div>';
    }).join('');
  }

  function renderToothList() {
    const box = document.getElementById('rcToothList');
    if (!box) return;
    const codes = Object.keys(state.teeth).sort(function (a, b) { return Number(a) - Number(b); });
    // 只读态用一行「牙位 · 状况 · 备注」的文本，不再给下拉框：
    // 定稿病历的牙位是记录，不是需要再选的表单
    if (state.recLocked) {
      box.innerHTML = codes.length ? codes.map(function (code) {
        const t = state.teeth[code];
        return '<div class="tooth-ro"><b>' + esc(code) + '</b>'
          + '<span>' + esc(t.condition || '未指定状况')
          + (t.note ? ' · ' + esc(t.note) : '') + '</span></div>';
      }).join('') : '<div class="field-hint">本次病历未标记具体牙位</div>';
      return;
    }
    if (!codes.length) {
      box.innerHTML = '<div class="field-hint">点击上方牙位标记本次涉及的患牙，可逐颗记录状况</div>';
      return;
    }
    box.innerHTML = codes.map(function (code) {
      const t = state.teeth[code];
      const opts = [''].concat(TOOTH_CONDITIONS).map(function (v) {
        return '<option value="' + v + '"' + (t.condition === v ? ' selected' : '') + '>'
          + (v || '未指定状况') + '</option>';
      }).join('');
      return '<div class="tooth-row"><b>' + code + '</b>'
        + '<select onchange="setToothCondition(\'' + code + '\', this.value)">' + opts + '</select>'
        + '<input value="' + esc(t.note || '') + '" placeholder="备注（如：咬合面深龋）"'
        + ' oninput="setToothNote(\'' + code + '\', this.value)">'
        + '<button type="button" class="btn btn-ghost btn-sm" onclick="toggleTooth(\'' + code + '\')">移除</button></div>';
    }).join('');
  }

  window.toggleTooth = function (code) {
    if (state.teeth[code]) {
      delete state.teeth[code];
    } else {
      state.teeth[code] = { condition: '', note: '' };
    }
    const cell = document.querySelector('.tooth-cell[data-tooth="' + code + '"]');
    if (cell) cell.classList.toggle('on', !!state.teeth[code]);
    renderToothList();
  };

  window.setToothCondition = function (code, value) {
    if (state.teeth[code]) state.teeth[code].condition = value || '';
  };

  window.setToothNote = function (code, value) {
    if (state.teeth[code]) state.teeth[code].note = value || '';
  };

  window.onRecPatientChange = function (value) {
    const next = value || null;
    if (String(next) === String(state.recPatientId || null)) return;
    state.recPatientId = next;
    // 患者手机号随选择带出，避免医生还要回到档案页查
    const phoneBox = document.getElementById('rcPatientPhone');
    if (phoneBox) {
      const p = (CLINIC.patients || []).find(function (x) { return String(x.id) === String(next); });
      phoneBox.textContent = p ? (p.phoneMasked || p.phone || '—') : '—';
    }
    // 切换患者必须清掉上一例的影像与缓存标记，否则旧图片会留在表单里
    state.recAttachments = [];
    const list = document.getElementById('rcImgList');
    if (list) list.innerHTML = '<div class="field-hint">'
      + (next ? '正在加载影像…' : '还没有影像。根尖片、全景片、CBCT、口内照都可以在这里归档。')
      + '</div>';
    renderAttachments();
  };

  function fmtSize(n) {
    const size = Number(n) || 0;
    if (size >= 1048576) return (size / 1048576).toFixed(1) + 'MB';
    return Math.max(1, Math.round(size / 1024)) + 'KB';
  }

  /**
   * 影像列表按患者维度展示（医生看诊要看到该患者历史所有片子）。
   * 但病历详情接口会随详情带回「本次病历」的影像，先用它立即渲染，
   * 不必等第二次请求回来才有图 —— 这就是「病历详情没把图片带过来」的修复点。
   * 之后再异步拉全量按 id 合并；接口失败时至少保留详情带回的那一批。
   */
  async function renderAttachments() {
    const box = document.getElementById('rcImgList');
    if (!box) return;
    const preloaded = state.recAttachments || [];
    const paint = function (list, hint) {
      if (!list.length) {
        box.innerHTML = '<div class="field-hint">' + (hint
          || '还没有影像。根尖片、全景片、CBCT、口内照都可以在这里归档。') + '</div>';
        return;
      }
      list.forEach(function (a) { ATTACH_CACHE[a.id] = a; });
      box.innerHTML = list.map(function (a) {
        const cat = ATTACH_CATEGORIES.filter(function (c) { return c[0] === a.category; });
        const label = cat.length ? cat[0][1] : '其他';
        const when = (a.uploadedAt || '').slice(0, 10);
        const mine = state.recId && String(a.recordId || '') === String(state.recId);
        // id 是字符串，必须加引号传，否则 19 位雪花 id 会被 JS 当数字截断
        let acts = '<button type="button" onclick="viewAttachment(\'' + a.id + '\')">'
          + (a.previewable ? '查看' : '下载') + '</button>';
        if (has('clinic:record:manage')) {
          acts += '<button type="button" class="danger" onclick="deleteAttachment(\'' + a.id + '\')">删除</button>';
        }
        return '<div class="attach-row">'
          + (a.previewable ? '<img class="attach-thumb" data-attach-thumb="' + a.id + '" alt="">'
            : '<span class="attach-thumb attach-thumb-doc">文件</span>')
          + '<span class="attach-cat">' + label + '</span>'
          + '<span class="attach-name">' + esc(a.fileName) + '</span>'
          + '<span class="attach-meta">' + fmtSize(a.sizeBytes) + ' · ' + esc(when || '—')
          + (mine ? ' · 本次病历' : '') + '</span>'
          + '<span class="row-actions">' + acts + '</span></div>';
      }).join('');
      loadAttachmentThumbs(box);
    };
    // 详情带回的影像先落地，不等网络
    paint(preloaded, state.recPatientId ? '加载中…' : '请先选择患者');
    if (!state.recPatientId) return;
    try {
      const list = await api('/api/v1/clinic/attachments?patientId=' + state.recPatientId);
      const merged = list.slice();
      const seen = {};
      merged.forEach(function (a) { seen[a.id] = true; });
      preloaded.forEach(function (a) {
        if (!seen[a.id]) { merged.push(a); seen[a.id] = true; }
      });
      paint(merged);
    } catch (e) {
      // 全量拉取失败也要把详情带回的影像显示出来，不能让详情看起来「没图片」
      paint(preloaded, '影像加载失败：' + esc(e.message) + '（已显示本病历附件）');
    }
  }

  /** 缩略图走鉴权接口取流，前 6 张即可，避免一次弹窗打出几十个请求。 */
  function loadAttachmentThumbs(box) {
    const headers = {};
    if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
    if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
    Array.prototype.slice.call(box.querySelectorAll('[data-attach-thumb]'), 0, 6)
      .forEach(function (img) {
        const id = img.getAttribute('data-attach-thumb');
        fetch(API + '/api/v1/clinic/attachments/' + id + '/file', { headers: headers })
          .then(function (res) { return res.ok ? res.blob() : null; })
          .then(function (blob) {
            if (!blob) { img.remove(); return; }
            const url = URL.createObjectURL(blob);
            img.src = url;
            img.onload = function () { URL.revokeObjectURL(url); };
            img.onerror = function () { img.remove(); URL.revokeObjectURL(url); };
          })
          .catch(function () { img.remove(); });
      });
  }

  /** 与后端 chiyu.storage.max-bytes 保持一致；真正的拦截仍以后端为准，这里只是少跑一趟 */
  const ATTACH_MAX_BYTES = 20 * 1024 * 1024;
  const ATTACH_MAX_FILES = 10;

  window.uploadAttachment = async function (input) {
    const files = Array.prototype.slice.call(input.files || []);
    if (!files.length) return;
    if (!state.recPatientId) {
      cFail(new Error('请先选择患者')); input.value = ''; return;
    }
    if (files.length > ATTACH_MAX_FILES) {
      cFail(new Error('一次最多上传 ' + ATTACH_MAX_FILES + ' 个文件，请分几次传'));
      input.value = '';
      return;
    }
    // 先在本地挡掉明显超限的，避免整批请求被后端整体拒绝
    const local = [];
    const send = [];
    files.forEach(function (f) {
      if (f.size > ATTACH_MAX_BYTES) local.push(f.name + ' 超过 20MB');
      else send.push(f);
    });
    if (!send.length) {
      cFail(new Error(local.join('；')));
      input.value = '';
      return;
    }

    const fd = new FormData();
    send.forEach(function (f) { fd.append('files', f); });
    fd.append('patientId', state.recPatientId);
    if (state.recId) fd.append('recordId', state.recId);
    fd.append('category', cval('rcImgCat') || 'OTHER');

    input.disabled = true;
    banner('info', '正在上传 ' + send.length + ' 个影像…');
    try {
      const r = await uploadApi('/api/v1/clinic/attachments/batch', fd);
      const parts = [];
      if (r.success) parts.push('已上传 ' + r.success + ' 个');
      if (r.duplicated) parts.push(r.duplicated + ' 个与已有影像重复，已跳过');
      (r.failures || []).forEach(function (f) { parts.push((f.fileName || '文件') + '：' + f.message); });
      local.forEach(function (m) { parts.push(m); });
      const bad = (r.failed || 0) + local.length;
      banner(bad ? 'warn' : 'info', parts.join('；') || '影像已上传');
      await renderAttachments();
    } catch (e) {
      cFail(e);
    } finally {
      input.disabled = false;
      input.value = '';
    }
  };

  /**
   * 影像查看：在页面内开预览层，不再 window.open。
   * 原实现是 fetch 完再开新窗口，此时已脱离用户手势，浏览器一律判定为弹窗并拦截，
   * 表现就是「点了没反应」。预览层同步挂载，图片加载完填进去，绕开弹窗策略。
   */
  window.viewAttachment = async function (id) {
    const meta = ATTACH_CACHE[id] || {};
    const name = meta.fileName || '影像';
    const mask = document.createElement('div');
    mask.className = 'modal-mask show img-viewer-mask';
    mask.innerHTML = '<div class="img-viewer">'
      + '<div class="img-viewer-head"><b>' + esc(name) + '</b>'
      + '<span class="img-viewer-tools">'
      + '<button type="button" class="btn btn-ghost" data-dl>下载</button>'
      + '<button type="button" class="close" data-close title="关闭（Esc）">×</button>'
      + '</span></div>'
      + '<div class="img-viewer-body"><div class="field-hint">加载中…</div></div></div>';
    document.body.appendChild(mask);

    const body = mask.querySelector('.img-viewer-body');
    let objectUrl = null;
    let closed = false;

    const close = function () {
      if (closed) return;
      closed = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
      mask.remove();
      document.removeEventListener('keydown', onKey);
    };
    const onKey = function (ev) { if (ev.key === 'Escape') close(); };
    document.addEventListener('keydown', onKey);
    mask.addEventListener('click', function (ev) {
      if (ev.target === mask || ev.target.hasAttribute('data-close')) close();
    });

    const download = function () {
      if (!objectUrl) return;
      const a = document.createElement('a');
      a.href = objectUrl;
      a.download = name;
      document.body.appendChild(a);
      a.click();
      a.remove();
    };
    mask.querySelector('[data-dl]').onclick = download;

    try {
      const headers = {};
      if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
      if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
      const res = await fetch(API + '/api/v1/clinic/attachments/' + id + '/file', { headers: headers });
      if (res.status === 401) {
        close();
        clearSession();
        showLogin('登录已失效，请重新登录');
        return;
      }
      if (!res.ok) {
        let msg = '影像读取失败（HTTP ' + res.status + '）';
        try {
          const p = await res.json();
          if (p && p.message) msg = p.message;
        } catch (e) { /* 非 JSON 错误体，用默认提示 */ }
        throw new Error(msg);
      }
      const type = (res.headers.get('content-type') || meta.contentType || '').toLowerCase();
      objectUrl = URL.createObjectURL(await res.blob());
      if (closed) return;

      if (type.indexOf('image/') === 0) {
        const img = document.createElement('img');
        img.src = objectUrl;
        img.alt = name;
        body.innerHTML = '';
        body.appendChild(img);
      } else if (type.indexOf('application/pdf') === 0) {
        body.innerHTML = '<iframe class="img-viewer-pdf" src="' + objectUrl + '" title="' + esc(name) + '"></iframe>';
      } else {
        // DICOM 等专业格式浏览器无法直接渲染，只能下载后用阅片软件打开
        body.innerHTML = '<div class="field-hint">该格式（' + esc(type || '未知')
          + '）浏览器无法直接预览。请点击右上「下载」，用专业软件打开。</div>';
      }
    } catch (e) {
      body.innerHTML = '<div class="field-hint">' + esc(e.message) + '</div>';
    }
  };

  window.deleteAttachment = async function (id) {
    if (!confirm('删除该影像？医疗影像删除会留痕，文件不会立即物理清除。')) return;
    try {
      await api('/api/v1/clinic/attachments/' + id, { method: 'DELETE' });
      cOk('影像已删除');
      await renderAttachments();
    } catch (e) { cFail(e); }
  };

  window.openRecordModal = async function (id) {
    try {
      await ensurePatients();
      await Promise.all([
        loadRecordPhrases(true),
        loadDoctors(true).catch(function () { return []; }),
        ensureChargeItems()
      ]);
      if (!CLINIC.patients.length) { cFail(new Error('请先建立患者档案')); return; }
      let d = null;
      if (id) d = await api('/api/v1/clinic/records/' + id);
      const r = d ? d.record : {};
      const items = d ? d.items : [];
      const teeth = (d && d.teeth) ? d.teeth : [];
      const attachments = (d && d.attachments) ? d.attachments : [];
      const locked = r.status && r.status !== 'DRAFT';
      const val = function (k) { return r[k] ? esc(r[k]) : ''; };

      state.recLocked = !!locked;
      state.teeth = {};
      state.recAttachments = attachments;
      teeth.forEach(function (t) {
        state.teeth[t.toothCode] = { condition: t.toothCondition || '', note: t.note || '' };
      });
      // ID 一律保留后端的原始形态（雪花 ID 是字符串），Number() 会丢精度
      state.recId = id || null;
      state.recPatientId = r.clinicPatientId || (CLINIC.patients[0] ? CLINIC.patients[0].id : null);

      const patient = CLINIC.patients.find(function (x) {
        return String(x.id) === String(state.recPatientId);
      }) || {};
      const patientLine = (patient.name || '未选患者')
        + (patient.chartNo ? ' · ' + patient.chartNo : '')
        + (patient.phoneMasked || patient.phone ? ' · ' + (patient.phoneMasked || patient.phone) : '');
      const statusText = { DRAFT: '草稿', FINAL: '已定稿', VOID: '已作废' }[r.status] || '草稿';

      // 编辑态：一行 = 项目（价目选择）/ 数量 / 单价 / 删除
      const rows = (items.length ? items : [{ itemName: '', quantity: 1, unitPrice: 0 }])
        .map(function (it) { return chargeItemRowHtml(it); }).join('');
      // 详情态：处置明细是一张只读小表，合计按服务端金额优先
      let itemsTotal = 0;
      const itemRowsRo = items.length ? items.map(function (it) {
        const qty = Number(it.quantity || 0);
        const price = Number(it.unitPrice || 0);
        const amount = it.amount === null || it.amount === undefined ? qty * price : Number(it.amount);
        itemsTotal += amount;
        return '<tr><td>' + esc(it.itemName || '—') + '</td>'
          + '<td class="num">' + qty + '</td>'
          + '<td class="num">' + money(price) + '</td>'
          + '<td class="num">' + money(amount) + '</td></tr>';
      }).join('') : '<tr><td colspan="4" class="empty">未记录处置明细</td></tr>';

      // 状态颜色按语义给：草稿是"还在写"（琥珀），定稿才是"完成"（绿），作废灰掉。
      // 沿用 statusTag() 会把草稿也染成绿色，看上去像已生效。
      const stateCls = { DRAFT: 'tag-amber', FINAL: 'tag-green', VOID: 'tag-gray' }[r.status] || 'tag-gray';
      const hero = '<div class="rec-hero">'
        + '<div><div class="rec-hero-no"><span>病历号</span>'
        + (locked ? esc(r.recordNo || '—') : '保存后自动生成') + '</div>'
        + '<div class="rec-hero-meta" id="recHeroMeta">' + esc(patientLine) + '</div></div>'
        + '<div class="rec-hero-r"><span class="tag ' + stateCls + '">' + esc(statusText) + '</span></div></div>';

      const basicBlock = '<div class="rec-block"><div id="rcAllergy"></div><div class="rec-block-h"><b>基本信息</b>'
        + '<span class="rec-block-sub">这份病历记在谁名下、由谁接诊</span></div>'
        + (locked
          ? '<div class="rec-ro-grid">'
            + recRo('患者', patientLine)
            + recRo('就诊日期', r.visitDate)
            + recRo('医生', r.doctorName)
            + recRo('关联就诊', r.visitId ? '#' + r.visitId : '未关联')
            + '</div>'
          : '<div class="rec-grid2">'
            + '<div class="field"><label>患者 *</label><select id="rcPatient"'
            + ' onchange="onRecPatientChange(this.value)">' + patientOptions(r.clinicPatientId) + '</select>'
            + '<div class="field-hint">手机号：<span id="rcPatientPhone">'
            + esc(patient.phoneMasked || patient.phone || '—') + '</span></div></div>'
            + '<div class="field"><label>就诊日期</label><input id="rcDate" type="date" value="'
            + val('visitDate') + '"></div>'
            + '<div class="field"><label>医生</label>' + doctorSelectHtml('rcDoctor') + '</div>'
            + '<div class="field"><label>关联就诊（可选）</label><select id="rcVisit"><option value="">不关联就诊</option></select>'
            + '<div class="field-hint">从今日到诊的患者中选择，自动带出医生与日期</div></div>'
            + '</div>')
        + '</div>';

      const historyBlock = '<div class="rec-block"><div class="rec-block-h"><b>病史与检查</b>'
        + '<span class="rec-block-sub">主诉记患者原话，检查记客观所见</span></div>'
        + (locked
          ? recRoText('主诉', r.chiefComplaint)
            + recRoText('现病史', r.presentIllness)
            + recRoText('口腔检查', r.oralExam)
          : '<div class="field"><label>主诉</label><input id="rcChief" list="dl-rcChief" value="'
            + val('chiefComplaint') + '" placeholder="可下拉选择常用语，也可手输"></div>'
            + '<div class="field"><label>现病史</label><textarea id="rcIllness" rows="3">'
            + val('presentIllness') + '</textarea></div>'
            + phrasePicker('presentIllness', 'rcIllness')
            + '<div class="field"><label>口腔检查</label><textarea id="rcExam" rows="3">'
            + val('oralExam') + '</textarea></div>'
            + phrasePicker('oralExam', 'rcExam'))
        + '</div>';

      const toothBlock = '<div class="rec-block"><div class="rec-block-h"><b>牙位（FDI）</b>'
        + '<span class="rec-block-sub">上颌 18→11 | 21→28 · 下颌 48→41 | 31→38</span></div>'
        + '<div class="tooth-chart">' + toothChartHtml(locked) + '</div>'
        + '<div id="rcToothList" class="tooth-list"></div></div>';

      const diagnoseBlock = '<div class="rec-block"><div class="rec-block-h"><b>诊断与处置</b>'
        + '<span class="rec-block-sub">处置明细会生成账单，金额由服务端按项目重算</span></div>'
        + (locked
          ? recRoText('诊断', r.diagnosis)
            + recRoText('处置', r.treatment)
            + recRoText('医嘱', r.advice)
          : '<div class="field"><label>诊断</label><input id="rcDiagnosis" list="dl-rcDiagnosis" value="'
            + val('diagnosis') + '" placeholder="可下拉选择，也可手输"></div>'
            + '<div class="field"><label>处置</label><textarea id="rcTreatment" rows="3">'
            + val('treatment') + '</textarea></div>'
            + phrasePicker('treatment', 'rcTreatment')
            + '<div class="field"><label>医嘱</label><textarea id="rcAdvice" rows="2">'
            + val('advice') + '</textarea></div>'
            + phrasePicker('advice', 'rcAdvice'))
        + '</div>';

      const itemsBlock = '<div class="rec-block"><div class="rec-block-h"><b>处置明细</b>'
        + '<span class="rec-block-sub">'
        + (locked ? '已随病历锁定，不可修改' : '保存后生成账单，金额以服务端重算为准')
        + '</span></div>'
        + (locked
          ? '<table class="rec-items-ro"><thead><tr><th>项目</th><th class="num">数量</th>'
            + '<th class="num">单价</th><th class="num">小计</th></tr></thead>'
            + '<tbody>' + itemRowsRo + '</tbody></table>'
            + '<div class="rec-items-total"><span>合计</span><b>' + money(itemsTotal) + '</b></div>'
          : chargeDatalistHtml()
            + '<div class="rec-items-head"><span>处置 / 材料名称（可从价目表选择）</span><span>数量</span>'
            + '<span>单价（元）</span><span></span></div>'
            + '<div id="rcItems">' + rows + '</div>'
            + '<button class="btn btn-ghost btn-sm" onclick="addClinicItem(\'rcItems\')">+ 添加一行</button>'
            + '<div class="field-hint">选择价目表项目会自动带出标准价且单价锁定；未匹配的名称按手工项登记，改价需审批</div>')
        + '</div>';

      const imageBlock = '<div class="rec-block"><div class="rec-block-h"><b>影像资料</b>'
        + '<span class="rec-block-sub">'
        + (locked ? '病历已定稿只读，影像仍可补传' : '根尖片 / 全景片 / CBCT / 口内照，单个 ≤20MB，一次最多 10 个')
        + '</span></div>'
        + '<div class="rec-grid2">'
        + '<div class="field"><label>影像类型</label><select id="rcImgCat">'
        + ATTACH_CATEGORIES.map(function (c) {
          return '<option value="' + c[0] + '">' + c[1] + '</option>';
        }).join('') + '</select></div>'
        + '<div class="field"><label>上传文件</label>'
        + '<input id="rcImgFile" type="file" multiple'
        + ' accept=".jpg,.jpeg,.png,.webp,.bmp,.pdf,.dcm,image/jpeg,image/png,image/webp,image/bmp,application/pdf,application/dicom"'
        + ' onchange="uploadAttachment(this)"></div></div>'
        + '<div id="rcImgList" class="field-hint">加载中…</div></div>';

      const body = '<div id="mErr" class="login-error"></div>'
        + phraseDataLists()
        + hero
        + basicBlock
        + historyBlock
        + toothBlock
        + diagnoseBlock
        + itemsBlock
        + imageBlock;
      openModal(id ? '病历详情' : '书写病历', body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + (!locked && has('clinic:record:manage')
          ? '<button class="btn btn-primary" onclick="submitRecord(\'' + (id || '') + '\')">保存</button>' : ''),
        'wide');
      bindRecHero();
      renderToothList();
      renderAttachments();
      if (!locked) {
        fillDoctorSelect('rcDoctor', val('doctorName'));
        fillVisitSelect('rcVisit', val('visitId'), 'rcDoctor');
        uxBindAllergyBanner('rcPatient', 'rcAllergy');
      }
    } catch (e) { cFail(e); }
  };

  window.addClinicItem = function (containerId) {
    const el = document.getElementById(containerId);
    el.insertAdjacentHTML('beforeend', itemRow());
  };

  window.submitRecord = async function (id) {
    if (uxAllergyGate()) { cFail(new Error(uxAllergyGate())); return; }
    const cmd = {
      clinicPatientId: cval('rcPatient'),
      visitId: cval('rcVisit') || null,
      visitDate: cval('rcDate') || null,
      doctorName: cval('rcDoctor'), doctorId: doctorIdByName(cval('rcDoctor')), chiefComplaint: cval('rcChief'),
      presentIllness: cval('rcIllness'), oralExam: cval('rcExam'),
      diagnosis: cval('rcDiagnosis'), treatment: cval('rcTreatment'), advice: cval('rcAdvice'),
      items: readItems('rcItems'),
      teeth: Object.keys(state.teeth)
        .sort(function (a, b) { return Number(a) - Number(b); })
        .map(function (code) {
          return {
            toothCode: code,
            toothCondition: state.teeth[code].condition || null,
            note: state.teeth[code].note || null
          };
        })
    };
    try {
      await api(id ? '/api/v1/clinic/records/' + id : '/api/v1/clinic/records',
        { method: id ? 'PUT' : 'POST', body: cmd });
      closeModal(); cOk('病历已保存'); loadRecords(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.recFinalize = async function (id) {
    if (!confirm('定稿后病历将锁定且不可修改，确认？')) return;
    try {
      await api('/api/v1/clinic/records/' + id + '/finalize', { method: 'POST' });
      cOk('病历已定稿'); loadRecords(true);
    } catch (e) { cFail(e); }
  };

  window.recVoid = async function (id) {
    if (!confirm('作废该病历？此操作会留痕。')) return;
    try {
      await api('/api/v1/clinic/records/' + id + '/void', { method: 'POST' });
      cOk('病历已作废'); loadRecords(true);
    } catch (e) { cFail(e); }
  };

  window.recToBill = async function (id) {
    if (!confirm('按该病历的处置明细生成收费单？')) return;
    try {
      await api('/api/v1/clinic/bills/from-record/' + id + '?discount=0', { method: 'POST' });
      cOk('账单已生成，请到「收费管理」收款');
    } catch (e) { cFail(e); }
  };

  // ---------------- 收费管理 ----------------
  async function loadBills(force) {
    if (!force && !beginLoad('bills')) return;
    const body = document.getElementById('billBody');
    body.innerHTML = '<tr><td colspan="9" class="empty">加载中…</td></tr>';
    try {
      await ensurePatients();
      const q = new URLSearchParams();
      if (cval('billStatus')) q.set('status', cval('billStatus'));
      if (document.getElementById('billUnpaid').checked) q.set('unpaidOnly', 'true');
      const list = await api('/api/v1/clinic/bills?' + q.toString());
      CLINIC.bills = list;
      body.innerHTML = list.length ? list.map(function (b) {
        let acts = '<button onclick="billDetail(\'' + b.id + '\')">明细</button>';
        if (has('clinic:bill:manage') && b.status !== 'VOID') {
          const remain = Number(b.receivable) - (Number(b.paidAmount) - Number(b.refundedAmount));
          const netPaid = Number(b.paidAmount) - Number(b.refundedAmount);
          if (remain > 0) acts += '<button onclick="billPay(\'' + b.id + '\',' + remain + ')">收款</button>'
            + '<button onclick="uxBalancePay(\'' + b.id + '\',\'' + b.clinicPatientId + '\',' + remain + ')" title="用患者预交余额抵扣">余额支付</button>';
          if (netPaid > 0) {
            acts += '<button onclick="billRefund(\'' + b.id + '\',' + netPaid + ')">退款</button>';
          } else {
            acts += '<button class="danger" onclick="billVoid(\'' + b.id + '\')">作废</button>';
          }
        }
        return '<tr><td><b>' + esc(b.billNo) + '</b></td>'
          + '<td>' + esc(pname(b.clinicPatientId)) + '</td>'
          + '<td class="num">' + money(b.receivable) + '</td>'
          + '<td class="num">' + money(b.paidAmount) + '</td>'
          + '<td class="num">' + money(b.refundedAmount) + '</td>'
          + '<td>' + clinicStatusTag(b.status) + '</td>'
          + '<td>' + esc(cdate(b.createdAt)) + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="8" class="empty">还没有收费单，可用「手工开单」或在病历页生成</td></tr>';
      // 合计行：筛选之后最常问的就是"这几单总共多少"，让用户不用自己加
      if (list.length > 1) {
        const sum = function (k) {
          return list.reduce(function (a, b) { return a + Number(b[k] || 0); }, 0);
        };
        body.innerHTML += '<tr class="sum-row"><td colspan="2">合计 ' + list.length + ' 单</td>'
          + '<td class="num">' + money(sum('receivable')) + '</td>'
          + '<td class="num">' + money(sum('paidAmount')) + '</td>'
          + '<td class="num">' + money(sum('refundedAmount')) + '</td>'
          + '<td colspan="3"></td></tr>';
      }
    } catch (e) { cFail(e); body.innerHTML = '<tr><td colspan="8" class="empty">加载失败</td></tr>'; }
  }
  window.loadBills = loadBills;

  window.openBillModal = async function () {
    try {
      await ensurePatients();
      await ensureChargeItems();
      if (!CLINIC.patients.length) { cFail(new Error('请先建立患者档案')); return; }
      state.billPoints = null;
      const body = '<div id="mErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="blPatient" onchange="resetBillCoupons();resetBillPoints()">'
        + patientOptions() + '</select><div id="blAllergy"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>优惠金额</label><input id="blDiscount" type="number" value="0" min="0" step="0.01" oninput="updatePointsHint()"></div>'
        + '<div class="field"><label>备注</label><input id="blRemark"></div></div>'
        + (has('marketing:view')
          ? '<div class="field"><label>代金券（可选）</label>'
            + '<div style="display:flex;gap:8px">'
            + '<input id="blCouponCode" placeholder="选择可用券，或输入/扫描券码" style="flex:1">'
            + '<button class="btn btn-ghost" onclick="loadBillCoupons()">查询可用券</button></div>'
            + '<select id="blCoupon" style="margin-top:8px" onchange="document.getElementById(\'blCouponCode\').value=this.value">'
            + '<option value="">请选择可用代金券</option></select>'
            + '<div class="field-hint" id="blCouponHint">填写收费明细后查询；一单一券，结清后自动核销</div></div>'
          : '')
        + (has('marketing:view')
          ? '<div class="field"><label>积分抵扣（可选）</label>'
            + '<div style="display:flex;gap:8px">'
            + '<input id="blPoints" type="number" value="0" min="0" step="1" placeholder="使用积分数" style="flex:1" oninput="updatePointsHint()">'
            + '<button class="btn btn-ghost" onclick="loadBillPoints()">查询积分</button></div>'
            + '<div class="field-hint" id="blPointsHint">选择患者后查询可用积分；按门店兑换比例抵扣，先扣代金券再扣积分</div></div>'
          : '')
        + '<div class="section-title">收费明细</div>'
        + chargeDatalistHtml()
        + '<div id="blItems">' + itemRow() + '</div>'
        + '<button class="btn btn-ghost" onclick="addClinicItem(\'blItems\')">+ 添加一行</button>'
        + '<div class="field-hint">从价目表选择项目会自动带出标准价且单价锁定；未匹配的名称按手工项登记，改价需审批</div>';
      openModal('手工开单', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitBill(this)">生成账单</button>');
      uxBindAllergyBanner('blPatient', 'blAllergy');
    } catch (e) { cFail(e); }
  };

  window.resetBillCoupons = function () {
    const code = document.getElementById('blCouponCode');
    const select = document.getElementById('blCoupon');
    const hint = document.getElementById('blCouponHint');
    if (code) code.value = '';
    if (select) select.innerHTML = '<option value="">请选择可用代金券</option>';
    if (hint) hint.textContent = '填写收费明细后查询；一单一券，结清后自动核销';
  };

  window.loadBillCoupons = async function () {
    const items = readItems('blItems');
    if (!items.length) { modalError('mErr', '请先填写收费明细，再查询可用券'); return; }
    const total = items.reduce(function (sum, x) { return sum + Number(x.quantity) * Number(x.unitPrice); }, 0);
    const amount = Math.max(0, total - Number(cval('blDiscount') || 0));
    try {
      const q = new URLSearchParams({ clinicPatientId: cval('blPatient'), amount: String(amount) });
      const coupons = await api('/api/v1/admin/marketing/coupons/available?' + q.toString());
      const select = document.getElementById('blCoupon');
      select.innerHTML = '<option value="">请选择可用代金券</option>' + (coupons || []).map(function (x) {
        const text = x.rewardName + '｜' + x.rewardCode + '｜满 ' + Number(x.minSpend || 0) + ' 元可用';
        return '<option value="' + esc(x.rewardCode) + '">' + esc(text) + '</option>';
      }).join('');
      document.getElementById('blCouponHint').textContent = coupons && coupons.length
        ? '共 ' + coupons.length + ' 张可用；选择后自动填入券码，也可手工输入其他券码'
        : '该患者当前无满足金额和有效期的代金券；未关联小程序的档案不能使用线上券';
      updatePointsHint();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.resetBillPoints = function () {
    state.billPoints = null;
    const input = document.getElementById('blPoints');
    const hint = document.getElementById('blPointsHint');
    if (input) input.value = '0';
    if (hint) hint.textContent = '选择患者后查询可用积分；按门店兑换比例抵扣，先扣代金券再扣积分';
  };

  window.loadBillPoints = async function () {
    const patientId = cval('blPatient');
    if (!patientId) { modalError('mErr', '请先选择患者'); return; }
    try {
      state.billPoints = await api('/api/v1/admin/marketing/points?clinicPatientId=' + patientId);
      updatePointsHint();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.updatePointsHint = function () {
    const hint = document.getElementById('blPointsHint');
    if (!hint) return;
    const account = state.billPoints;
    if (!account) {
      hint.textContent = '选择患者后查询可用积分；按门店兑换比例抵扣，先扣代金券再扣积分';
      return;
    }
    const items = readItems('blItems');
    const total = items.reduce(function (sum, x) { return sum + Number(x.quantity) * Number(x.unitPrice); }, 0);
    const amount = Math.max(0, total - Number(cval('blDiscount') || 0));
    const rate = Number(account.pointsPerYuan || 100);
    const maxPoints = Math.min(Number(account.balance || 0), Math.floor(amount * rate));
    const points = Number(cval('blPoints') || 0);
    const discount = Math.min(amount, Math.floor(points / rate * 100) / 100);
    hint.textContent = '可用 ' + (account.balance || 0) + ' 分（' + rate + ' 分 = 1 元），本单最多可用 '
      + maxPoints + ' 分' + (points > 0 ? '，预计抵扣 ¥' + discount.toFixed(2) : '');
  };

  var billSubmitting = false;
  window.submitBill = async function (btn) {
    if (uxAllergyGate()) { modalError('mErr', uxAllergyGate()); return; }
    const items = readItems('blItems');
    if (!items.length) { modalError('mErr', '至少填写一条收费明细'); return; }
    // 模块级锁 + DOM 锁双保险：双击/连点只可能成功一次
    if (billSubmitting || (btn && btn.disabled)) return;
    billSubmitting = true;
    if (btn) lockBtn(btn, '生成中…');
    try {
      await api('/api/v1/clinic/bills', {
        method: 'POST',
        body: {
          clinicPatientId: cval('blPatient'),
          discountAmount: Number(cval('blDiscount') || 0),
          couponCode: cval('blCouponCode') || null,
          pointsUsed: Number(cval('blPoints') || 0),
          remark: cval('blRemark'), items: items
        }
      });
      closeModal(); cOk('账单已生成'); loadBills(true);
    } catch (e) { modalError('mErr', e.message); unlockBtn(btn); }
    finally { billSubmitting = false; }
  };

  window.billPay = function (id, remain) {
    state.billRemain = Number(remain || 0);
    openModal('收款',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>收款金额 *（剩余应收 ' + esc(money(remain)) + '）</label>'
      + '<input id="bpAmount" type="number" value="' + remain + '" min="0.01" step="0.01"></div>'
      + '<div class="field"><label>支付方式</label><select id="bpMethod">'
      + '<option value="WECHAT">微信</option><option value="ALIPAY">支付宝</option>'
      + '<option value="CASH">现金</option><option value="CARD">银行卡</option>'
      + '<option value="MEDICAID">医保统筹</option><option value="MEDICAID_ACCOUNT">医保个人账户</option>'
      + '<option value="OTHER">其他</option></select></div>'
      + '<div class="field"><label>交易号 / 备注</label><input id="bpRemark"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitPay(\'' + id + '\', this)">确认收款</button>');
  };

  window.submitPay = async function (id, btn) {
    if (btn && btn.disabled) return;
    const amount = Number(cval('bpAmount') || 0);
    // 前端先挡一次明显错误，避免提交后才发现金额越界
    if (!(amount > 0)) { modalError('mErr', '收款金额必须大于 0'); return; }
    if (amount > Number(state.billRemain || 0) + 0.001) {
      modalError('mErr', '收款金额不能超过剩余应收 ' + money(state.billRemain));
      return;
    }
    if (btn) lockBtn(btn, '入账中…');
    try {
      await api('/api/v1/clinic/bills/' + id + '/pay', {
        method: 'POST',
        body: { amount: amount, method: cval('bpMethod'), remark: cval('bpRemark') }
      });
      closeModal(); cOk('收款已入账'); loadBills(true);
    } catch (e) { modalError('mErr', e.message); unlockBtn(btn); }
  };

  window.billRefund = function (id, maxRefund) {
    state.billRefundable = Number(maxRefund || 0);
    openModal('退款',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>退款金额 *（最多可退 ' + esc(money(maxRefund)) + '）</label>'
      + '<input id="brAmount" type="number" min="0.01" step="0.01" max="' + Number(maxRefund || 0) + '"></div>'
      + '<div class="field"><label>退款方式</label><select id="brMethod">'
      + '<option value="WECHAT">微信</option><option value="CASH">现金</option>'
      + '<option value="MEDICAID">医保统筹</option><option value="MEDICAID_ACCOUNT">医保个人账户</option>'
      + '<option value="OTHER">其他</option></select></div>'
      + '<div class="field"><label>原因</label><input id="brRemark"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitRefund(\'' + id + '\', this)">确认退款</button>');
  };

  window.submitRefund = async function (id, btn) {
    if (btn && btn.disabled) return;
    const amount = Number(cval('brAmount') || 0);
    if (!(amount > 0)) { modalError('mErr', '退款金额必须大于 0'); return; }
    if (amount > Number(state.billRefundable || 0) + 0.001) {
      modalError('mErr', '退款金额不能超过净已收 ' + money(state.billRefundable));
      return;
    }
    if (btn) lockBtn(btn, '退款中…');
    try {
      await api('/api/v1/clinic/bills/' + id + '/refund', {
        method: 'POST',
        body: { amount: amount, method: cval('brMethod'), remark: cval('brRemark') }
      });
      closeModal(); cOk('退款已入账'); loadBills(true);
    } catch (e) { modalError('mErr', e.message); unlockBtn(btn); }
  };

  window.billVoid = async function (id) {
    if (!confirm('作废该账单？')) return;
    try {
      await api('/api/v1/clinic/bills/' + id + '/void', { method: 'POST' });
      cOk('账单已作废'); loadBills(true);
    } catch (e) { cFail(e); }
  };

  window.billDetail = async function (id) {
    try {
      const d = await api('/api/v1/clinic/bills/' + id);
      const b = d.bill;
      const rows = (d.items || []).map(function (it) {
        // 明细带价目编码 / 医保类别 / 手工标记：对账时不用再回价目表查一遍
        const tag = Number(it.manualItem) === 1
          ? ' <span class="tag tag-amber">手工项</span>' : '';
        const meta = [it.itemCode, it.insuranceType, it.billingUnit].filter(Boolean).join(' · ');
        const metaHtml = meta ? '<div class="field-hint">' + esc(meta) + '</div>' : '';
        const std = Number(it.standardPrice || 0);
        const priceCell = std > 0 && std !== Number(it.unitPrice || 0)
          ? '<span style="text-decoration:line-through;color:#9ca3af">' + money(std) + '</span> '
            + money(it.unitPrice)
          : money(it.unitPrice);
        return '<tr><td>' + esc(it.itemName) + tag + metaHtml + '</td><td>' + esc(it.quantity) + '</td>'
          + '<td>' + priceCell + '</td><td>' + money(it.amount) + '</td></tr>';
      }).join('');
      const pays = (d.payments || []).map(function (p) {
        return '<tr><td>' + labelOf(p.direction) + '</td>'
          + '<td>' + money(p.amount) + '</td><td>' + labelOf(p.method) + '</td>'
          + '<td>' + esc(cdate(p.occurredAt)) + '</td></tr>';
      }).join('');
      openModal('账单明细 · ' + b.billNo,
        '<div class="section-title">基本信息</div>'
        + '<div class="field-hint">患者：' + esc(pname(b.clinicPatientId))
        + '　状态：' + clinicStatusTag(b.status) + '</div>'
        + '<div class="field-hint">合计 ' + money(b.totalAmount) + '　优惠 ' + money(b.discountAmount)
        + '　应收 ' + money(b.receivable) + '　已收 ' + money(b.paidAmount)
        + '　已退 ' + money(b.refundedAmount) + '</div>'
        + (b.couponClaimId ? '<div class="field-hint">其中代金券抵扣 <b>' + money(b.couponDiscount)
          + '</b>　<button onclick="couponLogs(null,\'' + b.id + '\')">查看核销记录</button></div>' : '')
        + (b.pointsUsed ? '<div class="field-hint">其中积分抵扣 <b>' + money(b.pointsDiscount)
          + '</b>（' + b.pointsUsed + ' 分）</div>' : '')
        + '<div class="section-title">收费明细</div>'
        + '<table class="compact"><thead><tr><th>项目</th><th>数量</th><th>单价</th><th>金额</th></tr></thead>'
        + '<tbody>' + (rows || '<tr><td colspan="4" class="empty">无</td></tr>') + '</tbody></table>'
        + '<div class="section-title">资金流水</div>'
        + '<table class="compact"><thead><tr><th>方向</th><th>金额</th><th>方式</th><th>时间</th></tr></thead>'
        + '<tbody>' + (pays || '<tr><td colspan="4" class="empty">无</td></tr>') + '</tbody></table>',
        '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
    } catch (e) { cFail(e); }
  };

  // ==================== v7：预约排班 ====================
  function todayStr() {
    const d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0')
      + '-' + String(d.getDate()).padStart(2, '0');
  }

  /** YYYY-MM-DD 可直接按字符串比较；用于阻止把预约写到历史日期。 */
  function isPastDate(value) {
    return !!value && value < todayStr();
  }

  /**
   * 医生档案缓存。排班页筛选、新增排班、手工预约、医生管理四处共用，
   * 每处各打一次接口既慢又容易出现"弹窗里还是旧名单"。
   */
  let OPS_DOCTORS = [];

  async function loadDoctors(force) {
    if (OPS_DOCTORS.length && !force) return OPS_DOCTORS;
    OPS_DOCTORS = await api('/api/v1/ops/doctors');
    return OPS_DOCTORS;
  }

  /** 界面上一律「D001 李主任」，绝不出现 19 位雪花 ID。 */
  function doctorLabel(d) {
    return (d.code ? d.code + ' ' : '') + (d.name || '');
  }

  /**
   * R8-E5：单据上的医生统一从「医生管理」里选，不再手填（手填会把业绩记到不存在的人头上）。
   * 历史单据里的手填名字保留为选项并标注，编辑旧单时不会把名字弄丢。
   */
  function doctorSelectHtml(id, extraAttrs) {
    return '<select id="' + id + '" ' + (extraAttrs || '') + '><option value="">未指定</option></select>';
  }

  async function fillDoctorSelect(id, value) {
    const el = document.getElementById(id);
    if (!el) return;
    let list = [];
    try { list = (await loadDoctors()) || []; } catch (e) { list = null; }
    if (list === null) {
      // 医生列表取不到时退回手输，不能让登记卡死
      const input = document.createElement('input');
      input.id = id;
      input.value = value || '';
      input.placeholder = '医生列表加载失败，可手填';
      el.parentNode.replaceChild(input, el);
      return;
    }
    const v = value || '';
    const active = list.filter(function (d) { return d.status === 1 || d.name === v; });
    let html = '<option value="">未指定</option>' + active.map(function (d) {
      return '<option value="' + esc(d.name) + '">' + esc(doctorLabel(d)) + '</option>';
    }).join('');
    if (v && !active.some(function (d) { return d.name === v; })) {
      html += '<option value="' + esc(v) + '">' + esc(v) + '（历史手填）</option>';
    }
    el.innerHTML = html;
    el.value = v;
  }

  function doctorIdByName(name) {
    return (OPS_DOCTORS || []).find(function (d) { return d.name === name; })?.id || null;
  }

  /**
   * R8-E7：过敏史 / 用药史 / 既往史 / 备注提醒，在登记到诊、病历、处置单、开单、口腔检查界面醒目提示，
   * 有需要关注的信息时必须勾选「已阅」才能提交。
   */
  /** R8-E3：医生 / 椅位 / 排班还没准备好时，直接告诉老板该先做什么 */
  async function uxScheduleGuide() {
    var host = document.getElementById('schedGuide');
    if (!host) return;
    var doctors = [];
    try { doctors = ((await loadDoctors()) || []).filter(function (d) { return d.status === 1; }); } catch (e) { doctors = []; }
    var chairs = await loadChairs();
    var todo = [];
    if (!doctors.length) todo.push('在「医生管理」添加医生');
    if (!chairs.length) todo.push('在排班页「椅位」里添加至少一个椅位');
    if (!SCHED.shifts || !SCHED.shifts.length) todo.push('在「排班模板」里给医生排好出诊时间');
    host.innerHTML = todo.length
      ? ' <span style="color:#b54708">预约前请先完成准备（' + todo.length + ' 步）：' + esc(todo.join(' → ')) + '</span>'
      : '';
  }

  var PAY_METHOD_LABELS = {
    WECHAT: '微信', ALIPAY: '支付宝', CASH: '现金', CARD: '银行卡', OTHER: '其他',
    BALANCE: '预交余额', MEDICAID: '医保统筹', MEDICAID_ACCOUNT: '医保个人账户'
  };
  function methodName(code) { return PAY_METHOD_LABELS[code] || code || '其他'; }

  function uxAllergyHtml(p) {
    if (!p) return '';
    const items = [];
    const truthy = function (v) { return v && String(v).trim() && !/^(无|否认|none|-)$/i.test(String(v).trim()); };
    if (truthy(p.allergyHistory)) items.push(['过敏史', p.allergyHistory, '#b42318', '#fef3f2']);
    if (truthy(p.medicationHistory)) items.push(['用药史', p.medicationHistory, '#b54708', '#fffaeb']);
    if (truthy(p.pastHistory)) items.push(['既往史', p.pastHistory, '#b54708', '#fffaeb']);
    if (truthy(p.remark)) items.push(['备注提醒', p.remark, '#175cd3', '#eff8ff']);
    if (!items.length) {
      return '<div style="margin:4px 0 10px;padding:8px 12px;border-radius:8px;background:#ecfdf3;border:1px solid #abefc6;color:#067647;font-size:12.5px">安全信息：档案未记录过敏史与特殊病史</div>';
    }
    return '<div class="ux-alert-banner" style="margin:4px 0 10px;padding:10px 12px;border-radius:8px;background:#fef3f2;border:1px solid #fda29b;color:#b42318;font-size:12.5px">'
      + '<b style="font-size:13px">⚠ 请先确认患者安全信息</b>'
      + items.map(function (it) {
        return '<div style="margin-top:4px;color:' + it[2] + '"><b>' + esc(it[0]) + '：</b>' + esc(it[1]) + '</div>';
      }).join('')
      + '<label style="display:flex;align-items:center;gap:6px;margin-top:8px;font-weight:600;color:#b42318;cursor:pointer">'
      + '<input type="checkbox" id="uxAllergyAck" style="width:16px;height:16px"> 我已阅知上述过敏史 / 用药史 / 提醒</label></div>';
  }

  function uxBindAllergyBanner(patientSelId, hostId) {
    const sel = document.getElementById(patientSelId);
    const host = document.getElementById(hostId);
    if (!sel || !host) return;
    const render = async function () {
      const pid = sel.value;
      if (!pid) { host.innerHTML = ''; return; }
      let p = null;
      try { p = await api('/api/v1/clinic/patients/' + pid); }
      catch (e) { p = (CLINIC.patients || []).find(function (x) { return String(x.id) === String(pid); }) || null; }
      if (sel.value !== pid) return;
      host.innerHTML = uxAllergyHtml(p);
    };
    sel.addEventListener('change', render);
    render();
  }

  function uxAllergyGate() {
    const ack = document.getElementById('uxAllergyAck');
    if (ack && !ack.checked) return '请先勾选「已阅知过敏史 / 用药史 / 提醒」再提交';
    return '';
  }

  /**
   * R8-E6：病历的「关联就诊」改为从当日到诊列表里选患者，不再让员工手输内部编号；
   * 选中后自动带出医生与就诊日期。
   */
  async function fillVisitSelect(id, visitId, doctorFieldId) {
    const el = document.getElementById(id);
    if (!el) return;
    let visits = [];
    try { visits = ((await api('/api/v1/clinic/workbench')) || {}).queue || []; } catch (e) { visits = []; }
    const current = visitId ? String(visitId) : '';
    const active = visits.filter(function (q) { return q.visit && q.visit.status !== 'CANCELLED'; });
    let html = '<option value="">不关联就诊</option>' + active.map(function (q) {
      const v = q.visit;
      return '<option value="' + esc(v.id) + '">' + esc(q.patientName || '患者') + ' · '
        + esc(v.visitDate || '') + ' ' + esc(v.queueNo != null ? v.queueNo + ' 号' : '') + '</option>';
    }).join('');
    if (current && !active.some(function (q) { return String(q.visit.id) === current; })) {
      html += '<option value="' + esc(current) + '">历史就诊 #' + esc(current) + '</option>';
    }
    el.innerHTML = html;
    el.value = current;
    if (!el.dataset.bound) {
      el.dataset.bound = '1';
      el.addEventListener('change', function () {
        const q = active.find(function (x) { return String(x.visit.id) === el.value; });
        if (!q) return;
        const doc = document.getElementById(doctorFieldId);
        if (doc && q.visit.doctorName && !doc.value) doc.value = q.visit.doctorName;
        const d = document.getElementById('rcDate');
        if (d && q.visit.visitDate && !d.value) d.value = q.visit.visitDate;
      });
    }
  }

  /** R8-E15：患者预交账户入口（充值 / 余额抵扣），后端接口早已存在，只是没有入口。 */
  window.uxOpenDeposit = async function (patientId) {
    try {
      const acct = await api('/api/v1/ops/finance/account/' + patientId);
      const name = acct.patientName || acct.name || '患者';
      const body = '<div id="mErr" class="login-error"></div>'
        + '<div class="ux-p360-stat" style="margin-bottom:12px"><div class="k">当前预交余额</div><div class="v">'
        + money(acct.balance == null ? 0 : acct.balance) + '</div></div>'
        + '<div class="field"><label>充值金额 *</label><input id="dpAmount" type="number" min="0.01" step="0.01" placeholder="预交金额"></div>'
        + '<div class="field"><label>收款方式</label><select id="dpMethod">'
        + '<option value="WECHAT">微信</option><option value="ALIPAY">支付宝</option>'
        + '<option value="CASH">现金</option><option value="CARD">银行卡</option>'
        + '<option value="MEDICAID_ACCOUNT">医保个人账户</option><option value="OTHER">其他</option></select></div>'
        + '<div class="field"><label>备注</label><input id="dpRemark" placeholder="选填"></div>'
        + '<div class="field-hint">预交款计入「预收余额」，不算当月实收；后续可用「余额支付」抵扣账单。</div>';
      openModal('预交充值 · ' + name, body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + '<button class="btn btn-primary" onclick="uxSubmitDeposit(' + esc(patientId) + ')">确认充值</button>');
    } catch (e) { cFail(e); }
  };

  window.uxSubmitDeposit = async function (patientId) {
    try {
      const amount = Number(cval('dpAmount') || 0);
      if (!(amount > 0)) { modalError('mErr', '请输入大于 0 的充值金额'); return; }
      await api('/api/v1/ops/finance/account/' + patientId + '/recharge', {
        method: 'POST',
        body: { amount: amount, method: cval('dpMethod'), remark: cval('dpRemark') || null }
      });
      closeModal(); cOk('预交充值已登记');
      if (typeof loadFinance === 'function') loadFinance(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  /** 用预交余额支付账单 */
  window.uxBalancePay = async function (billId, patientId, remain) {
    try {
      const acct = await api('/api/v1/ops/finance/account/' + patientId);
      const max = Math.min(Number(remain || 0), Number(acct.balance || 0));
      const body = '<div id="mErr" class="login-error"></div>'
        + '<div class="field-hint">预交余额 ' + money(acct.balance == null ? 0 : acct.balance)
        + ' · 账单剩余应收 ' + money(remain) + '</div>'
        + '<div class="field"><label>抵扣金额 *</label><input id="bpAmount" type="number" value="'
        + max.toFixed(2) + '" min="0.01" step="0.01"></div>'
        + '<div class="field"><label>备注</label><input id="bpRemark"></div>';
      openModal('余额支付', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="uxSubmitBalancePay(' + esc(billId) + ',' + esc(patientId)
        + ')">确认抵扣</button>');
    } catch (e) { cFail(e); }
  };

  window.uxSubmitBalancePay = async function (billId, patientId) {
    try {
      const amount = Number(cval('bpAmount') || 0);
      if (!(amount > 0)) { modalError('mErr', '请输入大于 0 的抵扣金额'); return; }
      await api('/api/v1/ops/finance/account/' + patientId + '/pay', {
        method: 'POST', body: { billId: billId, amount: amount, remark: cval('bpRemark') || null }
      });
      closeModal(); cOk('已用预交余额抵扣'); loadBills(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  function doctorOptions(list, selectedId, withAll) {
    let html = withAll ? '<option value="">全部医生</option>' : '';
    return html + list.map(function (d) {
      const suffix = d.status === 1 ? '' : '（已停用）';
      return '<option value="' + d.id + '"'
        + (String(d.id) === String(selectedId) ? ' selected' : '') + '>'
        + esc(doctorLabel(d) + suffix) + '</option>';
    }).join('');
  }

  /** 填充顶部「医生」筛选框：以前靠日历代填，当天没排班的医生就选不到，是个真 bug。 */
  async function loadDoctorOptions(force) {
    const sel = document.getElementById('schedDoctor');
    if (!sel) return;
    let list;
    try { list = await loadDoctors(force); } catch (e) { return; }
    const current = sel.value;
    sel.innerHTML = doctorOptions(list, current, true);
    if (current && Array.from(sel.options).some(function (o) { return o.value === current; })) {
      sel.value = current;
    }
  }

  /**
   * 椅位字典缓存（v41）。
   * <p>
   * 排班弹窗、预约弹窗、椅位号格三处都要用；每处各打一次接口既慢，
   * 又容易出现「刚加的椅位在弹窗里选不到」。接口失败时退回空数组，
   * 页面其余部分照常可用，不因为椅位拉取失败整页报错。
   */
  async function loadChairs(force) {
    if (SCHED.chairs.length && !force) return SCHED.chairs;
    try {
      SCHED.chairs = await api('/api/v1/ops/schedule/chairs') || [];
    } catch (e) {
      SCHED.chairs = [];
    }
    return SCHED.chairs;
  }

  /** 椅位 id → 「C1 一诊室1号椅」；空的显示「未指定」，不显示空字符串 */
  function chairLabelOf(id) {
    if (id === null || id === undefined || id === '') return '未指定';
    const c = SCHED.chairs.filter(function (x) { return String(x.id) === String(id); })[0];
    if (!c) return '未指定';
    return c.code + (c.name ? ' ' + c.name : '');
  }

  function chairOptions(selected, withEmpty) {
    let html = withEmpty ? '<option value="">未指定椅位</option>' : '';
    return html + SCHED.chairs.map(function (c) {
      return '<option value="' + c.id + '"'
        + (String(c.id) === String(selected) ? ' selected' : '') + '>'
        + esc(c.code + (c.name ? ' ' + c.name : '')) + (c.room ? '（' + esc(c.room) + '）' : '')
        + '</option>';
    }).join('');
  }

  /** 现场新加椅位后：重拉字典并刷新依赖它的下拉与号格 */
  async function refreshChairs() {
    await loadChairs(true);
    loadSchedule(true);
  }

  function weekdayText(days) {    const w = { 1: '周一', 2: '周二', 3: '周三', 4: '周四', 5: '周五', 6: '周六', 7: '周日' };
    if (!days) return '—';
    return days.split(',').map(function (k) { return w[k.trim()] || k.trim(); }).join(' ');
  }

  // ---- 统一枚举字典：所有后台 code 都在这里转中文，禁止把 code 直接显示给运营 ----
  var ENUM_LABELS = {
    // 支付方式
    WECHAT: '微信', ALIPAY: '支付宝', CASH: '现金', CARD: '银行卡',
    BANK_TRANSFER: '银行转账', BALANCE: '余额', OTHER: '其他',
    // 资金方向
    IN: '收款', OUT: '退款',
    // 出入库类型
    PURCHASE: '采购入库', RETURN: '退货入库', USE: '领用出库',
    WASTE: '报损出库', ADJUST: '盘点调整',
    // 回访渠道
    PHONE: '电话', AI_CALL: 'AI 外呼', WECHAT_MSG: '微信', VISIT: '到店', SMS: '短信',
    // 业务状态
    CONFIRMED: '已确认', ARRIVED: '已到店', COMPLETED: '已完成',
    PENDING: '待处理', PARTIAL: '部分完成', EXPIRING: '临期', LOW: '库存偏低',
    RESCHEDULED: '已改约', CANCELLED: '已取消', NO_SHOW: '未到店', OFF: '停诊',
    BOOKED: '已预约', AVAILABLE: '可约',
    DONE: '已完成', OPEN: '进行中', OVERDUE: '已逾期',
    // 耗材状态
    NORMAL: '正常', DISABLED: '已停用',
    // 就诊类型与登记方式
    FIRST: '初诊', REVISIT: '复诊', DESIGNATED: '点诊',
    APPOINTMENT: '预约', WALK_IN: '到店登记'
  };

  /** code 转中文；未登记的 code 原样返回，避免改坏未知枚举 */
  function labelOf(code) {
    if (code === null || code === undefined || code === '') return '—';
    const s = String(code);
    return ENUM_LABELS[s] || (ENUM_LABELS[s.toUpperCase()] || s);
  }

  function opsTag(text) {
    const map = {
      CONFIRMED: 'tag-green', ARRIVED: 'tag-green', COMPLETED: 'tag-green', DONE: 'tag-green',
      PENDING: 'tag-amber', PARTIAL: 'tag-amber', EXPIRING: 'tag-amber', LOW: 'tag-amber',
      RESCHEDULED: 'tag-gray', CANCELLED: 'tag-gray', NO_SHOW: 'tag-red', OFF: 'tag-red',
      OVERDUE: 'tag-red', DISABLED: 'tag-gray'
    };
    return '<span class="tag ' + (map[text] || 'tag-gray') + '">' + esc(labelOf(text)) + '</span>';
  }

  // ---------- 预约排班：日视图（月历 + 时间轴）/ 列表 / 号格排班 ----------
  // v41：chairs 椅位字典、grid 号格维度（doctor 医生 / chair 椅位）、chairView 椅位号格数据
  const SCHED = {
    view: 'day', date: '', month: '', appts: [], monthAppts: [], shifts: [], cal: [],
    chairs: [], chairView: null, grid: 'doctor', templates: []
  };
  const SCHED_START = 8 * 60;    // 时间轴 08:00 起
  const SCHED_END = 20 * 60;     // 到 20:00
  const SCHED_STEP = 30;         // 30 分钟一格，纵向 1px = 1 分钟

  function schedPad(n) { return (n < 10 ? '0' : '') + n; }
  function schedDaysInMonth(ym) { const p = ym.split('-'); return new Date(+p[0], +p[1], 0).getDate(); }
  function schedFirstDow(ym) { const p = ym.split('-'); return new Date(+p[0], +p[1] - 1, 1).getDay(); }
  function schedMinutes(t) { const p = String(t || '09:00').split(':'); return (+p[0]) * 60 + (+(p[1] || 0)); }
  function schedClosed(status) { return status === 'CANCELLED' || status === 'NO_SHOW'; }
  function schedWeekday(ds) {
    const p = ds.split('-');
    const w = new Date(+p[0], +p[1] - 1, +p[2]).getDay();
    return '周' + '日一二三四五六'.charAt(w);
  }

  function renderSchedStats() {
    const c = { all: SCHED.appts.length, booked: 0, arrived: 0, done: 0, cancel: 0 };
    SCHED.appts.forEach(function (a) {
      if (a.status === 'CONFIRMED') c.booked++;
      else if (a.status === 'ARRIVED') c.arrived++;
      else if (a.status === 'COMPLETED') c.done++;
      else if (schedClosed(a.status)) c.cancel++;
    });
    const set = function (id, v) { const el = document.getElementById(id); if (el) el.textContent = v; };
    set('statAll', c.all); set('statBooked', c.booked); set('statArrived', c.arrived);
    set('statDone', c.done); set('statCancel', c.cancel);
  }

  function renderSchedCalendar() {
    const grid = document.getElementById('schedCalGrid');
    if (!grid) return;
    const ym = SCHED.month;
    const p = ym.split('-');
    const label = document.getElementById('schedMonthLabel');
    if (label) label.textContent = p[0] + '年' + (+p[1]) + '月';
    const counts = {};
    let total = 0;
    SCHED.monthAppts.forEach(function (a) {
      if (schedClosed(a.status)) return;
      const d = a.appointDate;
      if (!d || d.slice(0, 7) !== ym) return;
      counts[d] = (counts[d] || 0) + 1;
      total++;
    });
    const days = schedDaysInMonth(ym);
    const first = schedFirstDow(ym);
    const today = todayStr();
    let html = '';
    for (let i = 0; i < first; i++) html += '<div class="sched-day-cell dim"></div>';
    for (let d = 1; d <= days; d++) {
      const ds = ym + '-' + schedPad(d);
      const cls = ['sched-day-cell'];
      if (ds === today) cls.push('today');
      if (ds === SCHED.date) cls.push('sel');
      html += '<div class="' + cls.join(' ') + '"' + (counts[ds] ? ' title="' + counts[ds] + ' 条预约"' : '')
        + ' onclick="schedPickDate(\'' + ds + '\')"><span>' + d + '</span>'
        + (counts[ds] ? '<span class="cnt">' + counts[ds] + '</span>' : '')
        + '</div>';
    }
    grid.innerHTML = html;
    const mc = document.getElementById('schedMonthCount');
    if (mc) mc.textContent = total;
    const md = document.getElementById('schedMonthDays');
    if (md) md.textContent = '共 ' + days + ' 天';
  }

  function renderSchedTimeline() {
    const box = document.getElementById('schedTimeline');
    if (!box) return;
    const title = document.getElementById('schedDayTitle');
    if (title) title.textContent = SCHED.date + ' ' + schedWeekday(SCHED.date);
    const tag = document.getElementById('schedTodayTag');
    if (tag) tag.style.display = SCHED.date === todayStr() ? '' : 'none';

    const doctor = (document.getElementById('schedDoctor') || {}).value || '';
    let rows = '';
    for (let m = SCHED_START; m < SCHED_END; m += SCHED_STEP) {
      const hour = m % 60 === 0;
      rows += '<div class="sched-tl-row' + (hour ? ' hour' : '') + '">'
        + '<div class="tm">' + (hour ? schedPad(m / 60) + ':00' : '') + '</div>'
        + '<div class="slot" onclick="schedSlotClick(this)" data-time="'
        + schedPad(Math.floor(m / 60)) + ':' + schedPad(m % 60) + '"></div></div>';
    }
    // 今天：画一条"现在"基准线，并把视口滚到当前时刻附近（不要每次都从 08:00 开始翻）
    const isToday = SCHED.date === todayStr();
    const nowObj = new Date();
    const nowMin = nowObj.getHours() * 60 + nowObj.getMinutes();
    let nowLine = '';
    if (isToday && nowMin >= SCHED_START && nowMin <= SCHED_END) {
      nowLine = '<div class="sched-now" style="top:' + (10 + nowMin - SCHED_START) + 'px">'
        + '<i></i><span>' + schedPad(nowObj.getHours()) + ':' + schedPad(nowObj.getMinutes()) + '</span></div>';
    }
    function schedScrollToNow() {
      if (isToday && nowMin > SCHED_START + 60) {
        setTimeout(function () { box.scrollTop = Math.max(0, nowMin - SCHED_START - 120); }, 0);
      }
    }
    const items = SCHED.appts.filter(function (a) {
      return !doctor || String(a.doctorId) === String(doctor);
    });
    if (!items.length) {
      box.innerHTML = rows + nowLine
        + '<div class="sched-empty"><b>当日暂无预约</b>点空白时段即可建单，或到「号格与排班」放出医生时段</div>';
      schedScrollToNow();
      return;
    }
    const lanes = {};
    let cards = '';
    items.slice().sort(function (a, b) { return schedMinutes(a.appointTime) - schedMinutes(b.appointTime); })
      .forEach(function (a) {
        const s = Math.min(SCHED_END - SCHED_STEP, Math.max(SCHED_START, schedMinutes(a.appointTime)));
        const key = String(s);
        lanes[key] = (lanes[key] || 0) + 1;
        const lane = Math.min(lanes[key] - 1, 3);
        cards += '<div class="sched-appt st-' + esc(a.status) + '" style="top:' + (10 + s - SCHED_START)
          + 'px;height:28px;left:' + (66 + lane * 12) + 'px;z-index:' + (lane + 2)
          + '" title="' + esc(a.patientName || '') + ' ' + esc(a.serviceName || '')
          + ' ' + esc(a.patientPhoneMasked || '') + '"'
          + ' onclick="showApptDetail(\'' + a.id + '\')">'
          + '<span class="nm">' + esc(a.appointTime) + ' ' + esc(a.patientName || '患者') + '</span>'
          + '<span class="mt">' + esc(a.serviceName || '未填项目')
          + (a.doctorName ? ' · ' + esc(a.doctorName) : '') + '</span></div>';
      });
    box.innerHTML = rows + cards + nowLine;
    schedScrollToNow();
  }

  function renderSchedList() {
    const body = document.getElementById('scheduleApptBody');
    if (!body) return;
    const names = {};
    SCHED.cal.forEach(function (row) { names[row.doctorId] = row.doctorName; });
    body.innerHTML = SCHED.appts.length ? SCHED.appts.map(function (a) {
      let acts = '';
      if (can('ops:schedule:manage')) {
        acts += '<button onclick="showAppointmentLogs(\'' + a.id + '\')">轨迹</button>';
        if (a.status === 'CONFIRMED') {
          acts += '<button onclick="rescheduleAppointment(\'' + a.id + '\',\'' + esc(a.appointDate)
            + '\',\'' + esc(a.appointTime) + '\')">改约</button>';
          acts += '<button onclick="scheduleCheckIn(\'' + a.id + '\')">到诊</button>';
          acts += '<button class="danger" onclick="cancelAppointment(\'' + a.id + '\')">取消</button>';
        }
        if (a.status === 'ARRIVED') {
          acts += '<button onclick="advanceAppointment(\'' + a.id + '\',\'COMPLETED\')">完成</button>';
        }
      }
      return '<tr><td>' + esc(a.appointTime) + '</td><td>' + esc(a.patientName || '—')
        + '</td><td>' + esc(a.patientPhoneMasked || '—') + '</td>'
        + '<td>' + esc(a.doctorName || names[a.doctorId] || '—') + '</td>'
        + '<td>' + esc(a.serviceName || '—') + '</td>'
        + '<td>' + opsTag(a.status)
        + '</td><td><div class="row-actions">' + acts + '</div></td></tr>';
    }).join('') : '<tr><td colspan="7" class="empty"><b>当日暂无预约</b>点右上「新增预约」登记，患者到店后可一键签到</td></tr>';
  }

  function renderSchedShift() {
    const calBody = document.getElementById('scheduleCalBody');
    const shiftBody = document.getElementById('shiftListBody');
    if (shiftBody) {
      shiftBody.innerHTML = SCHED.shifts.length ? SCHED.shifts.map(function (s) {
        return '<tr><td>' + esc(s.shiftDate) + '</td><td>' + esc(s.doctorName || '—')
          + '</td><td>' + esc(s.startTime) + '–' + esc(s.endTime || '') + '</td>'
          + '<td>' + esc(s.slotMinutes) + ' 分钟</td>'
          + '<td>' + esc(chairLabelOf(s.chairId)) + '</td>'
          + '<td>' + (s.templateId
            ? '<span class="tag tag-blue">模板生成</span>'
            : '<span class="subtitle">手工</span>') + '</td>'
          + '<td>' + opsTag(s.status || 'NORMAL') + '</td>'
          // P1-11：班次列表补删除入口（后端 DELETE 已存在且校验了已有预约）。
          + '<td><div class="row-actions">'
          + (can('ops:schedule:manage')
            ? '<button class="danger" onclick="deleteSchedShift(\'' + s.id + '\')">删除</button>'
            : '—')
          + '</div></td></tr>';
      }).join('') : '<tr><td colspan="8" class="empty"><b>该日期暂无排班</b>点右上「新增排班」把医生时段放出来</td></tr>';
    }
    if (!calBody) return;
    calBody.innerHTML = SCHED.cal.length ? SCHED.cal.map(function (row) {
      let cells = (row.slots || []).map(function (s) {
        if (s.status === 'BOOKED') {
          return '<span class="tag tag-gray" title="' + esc(s.patientName) + '">'
            + esc(s.time) + ' 已约</span>';
        }
        return can('ops:schedule:manage')
          ? '<button onclick="openAppointmentModal(\'' + row.doctorId + '\',\'' + esc(s.time)
            + '\',\'' + esc(SCHED.date) + '\',\'' + (s.chairId == null ? '' : s.chairId) + '\')">' + esc(s.time) + '</button>'
          : '<span class="tag tag-green">' + esc(s.time) + '</span>';
      }).join(' ');
      return '<tr><td><b>' + esc(row.doctorCode ? row.doctorCode + ' ' : '')
        + esc(row.doctorName || '') + '</b>'
        + (row.title ? ' <span class="subtitle">' + esc(row.title) + '</span>' : '')
        + (row.chairId ? '<br><span class="subtitle">椅位 ' + esc(chairLabelOf(row.chairId)) + '</span>' : '')
        + '</td>'
        + '<td>' + (row.off ? '<span class="tag tag-red">停诊</span>' : (cells || '<span class="subtitle">无可约时段</span>'))
        + '</td></tr>';
    }).join('') : '<tr><td colspan="2" class="empty">当日没有排班，点「新增排班」开始</td></tr>';
  }

  /**
   * 椅位号格（v41）：列 = 椅位、行 = 时段。
   * <p>
   * 单元格三种状态要区分清楚，否则前台会以为「没班次 = 可约」：
   * BOOKED 已约（点开详情）、FREE 有班次可约（点开建单）、NONE 无班次（只显示横线）。
   */
  function renderSchedChairGrid() {
    const head = document.getElementById('schedChairHead');
    const body = document.getElementById('schedChairBody');
    const hint = document.getElementById('schedChairUnassigned');
    if (!head || !body) return;
    const view = SCHED.chairView;
    if (!view) { head.innerHTML = ''; body.innerHTML = ''; return; }
    const chairs = view.chairs || [];
    const rows = view.rows || [];
    if (!chairs.length) {
      head.innerHTML = '<tr><th>椅位</th></tr>';
      body.innerHTML = '<tr><td class="empty"><b>还没有启用中的椅位</b>'
        + (can('ops:schedule:chair')
          ? '点右上「椅位管理」添加第一把牙椅，椅位号格才有列' : '请让管理员在「椅位管理」里添加牙椅')
        + '</td></tr>';
      if (hint) hint.textContent = '';
      return;
    }
    head.innerHTML = '<tr><th class="chair-time-col">时段</th>' + chairs.map(function (c) {
      return '<th>' + esc(c.code) + (c.name ? '<br><span class="subtitle">' + esc(c.name) + '</span>' : '')
        + (c.room ? '<br><span class="subtitle">' + esc(c.room) + '</span>' : '') + '</th>';
    }).join('') + '</tr>';

    if (!rows.length) {
      body.innerHTML = '<tr><td colspan="' + (chairs.length + 1) + '" class="empty">'
        + '<b>当日没有可排班的时段</b>先按椅位新增排班，椅位号格才会出现行</td></tr>';
    } else {
      body.innerHTML = rows.map(function (r) {
        const tds = (r.cells || []).map(function (cell) {
          if (cell.status === 'BOOKED') {
            return '<td class="chair-cell booked" title="' + esc(cell.patientName || '') + '">'
              + '<b>' + esc(cell.patientName || '患者') + '</b>'
              + '<span class="sub">' + esc(cell.doctorName || '') + '</span>'
              + (cell.queueNo ? '<span class="sub">号票 ' + esc(cell.queueNo) + '</span>' : '')
              + '<button class="mini" onclick="showApptDetail(\'' + cell.appointmentId + '\')">详情</button></td>';
          }
          if (cell.status === 'FREE') {
            return can('ops:schedule:manage')
              ? '<td class="chair-cell free"><button class="mini primary" onclick="openAppointmentModal(\'\',\''
                + esc(r.time) + '\',\'' + esc(SCHED.date) + '\',\'' + cell.chairId + '\')">'
                + esc(r.time) + ' 可约</button></td>'
              : '<td class="chair-cell free"><span class="tag tag-green">可约</span></td>';
          }
          return '<td class="chair-cell none"><span class="subtitle">—</span></td>';
        }).join('');
        return '<tr><td class="chair-time-col"><b>' + esc(r.time) + '</b></td>' + tds + '</tr>';
      }).join('');
    }
    if (hint) {
      hint.innerHTML = view.unassigned
        ? '另有 <b>' + esc(view.unassigned) + '</b> 条预约未指定椅位，未在上表展示；'
          + '可在预约详情里补椅位，之后才会出现在对应列。'
        : '';
    }
  }

  async function loadSchedule(force) {
    if (!force && !beginLoad('schedule')) return;
    const dateInput = document.getElementById('schedDate');
    if (dateInput && !dateInput.value) dateInput.value = todayStr();
    if (dateInput) {
      markDatePh(dateInput);
      SCHED.date = dateInput.value;
      SCHED.month = SCHED.date.slice(0, 7);
    }
    if (!SCHED.date) { SCHED.date = todayStr(); SCHED.month = SCHED.date.slice(0, 7); }
    const tl = document.getElementById('schedTimeline');
    if (tl) tl.innerHTML = '<div class="sched-empty">加载中…</div>';
    try {
      await loadDoctorOptions();
      await loadChairs();
      const doctor = document.getElementById('schedDoctor').value;
      const q = new URLSearchParams({ date: SCHED.date });
      if (doctor) q.set('doctorId', doctor);
      const monthFrom = SCHED.month + '-01';
      const monthTo = SCHED.month + '-' + schedPad(schedDaysInMonth(SCHED.month));
      // 椅位号格只在切到该维度时才拉：多一次透视查询没必要，默认视图保持 v40 的三个请求
      const needChairView = SCHED.grid === 'chair';
      const chairQ = new URLSearchParams({ view: 'chair', date: SCHED.date });
      const res = await Promise.all([
        api('/api/v1/ops/schedule?' + q.toString()),
        api('/api/v1/ops/schedule/appointments?from=' + SCHED.date + '&to=' + SCHED.date),
        api('/api/v1/ops/schedule/shifts?' + q.toString()),
        api('/api/v1/ops/schedule/appointments?from=' + monthFrom + '&to=' + monthTo),
        needChairView ? api('/api/v1/ops/schedule?' + chairQ.toString()) : Promise.resolve(null)
      ]);
      SCHED.cal = res[0] || [];
      SCHED.appts = res[1] || [];
      SCHED.shifts = res[2] || [];
      SCHED.monthAppts = res[3] || [];
      SCHED.chairView = res[4];
      renderSchedStats();
      renderSchedCalendar();
      renderSchedTimeline();
      renderSchedList();
      renderSchedShift();
      if (needChairView) renderSchedChairGrid();
      uxScheduleGuide();
    } catch (e) {
      cFail(e);
      if (tl) tl.innerHTML = '<div class="sched-empty"><b>加载失败</b>请点右上「刷新」重试</div>';
    }
  }
  window.loadSchedule = loadSchedule;

  window.switchSchedView = function (v) {
    SCHED.view = v;
    const map = { day: 'Day', list: 'List', shift: 'Shift' };
    Object.keys(map).forEach(function (k) {
      const el = document.getElementById('sched' + map[k] + 'View');
      if (el) el.style.display = (k === v) ? '' : 'none';
      const tab = document.getElementById('schedTab' + map[k]);
      if (tab) tab.classList.toggle('active', k === v);
    });
    if (v === 'day') renderSchedTimeline();
  };

  window.schedPickDate = function (ds) {
    SCHED.date = ds;
    SCHED.month = ds.slice(0, 7);
    const input = document.getElementById('schedDate');
    if (input) input.value = ds;
    loadSchedule(true);
  };

  window.schedToday = function () { schedPickDate(todayStr()); };

  window.schedMonth = async function (delta) {
    const p = SCHED.month.split('-');
    const d = new Date(+p[0], +p[1] - 1 + delta, 1);
    SCHED.month = d.getFullYear() + '-' + schedPad(d.getMonth() + 1);
    const from = SCHED.month + '-01';
    const to = SCHED.month + '-' + schedPad(schedDaysInMonth(SCHED.month));
    try {
      SCHED.monthAppts = await api('/api/v1/ops/schedule/appointments?from=' + from + '&to=' + to) || [];
      renderSchedCalendar();
    } catch (e) { cFail(e); }
  };

  // 点时间轴空白：带上时间直接开单，医生可在弹窗里改
  window.schedSlotClick = function (el) {
    if (!can('ops:schedule:manage')) { cFail({ message: '没有预约管理权限' }); return; }
    const doctor = (document.getElementById('schedDoctor') || {}).value || '';
    openAppointmentModal(doctor, el.getAttribute('data-time'), SCHED.date);
  };

  // 点时间轴卡片：详情 + 一步到位的常用操作
  window.showApptDetail = function (id) {
    // 先查当日列表；椅位号格拉的是独立视图，极端情况下当日数组可能尚未加载完，
    // 再退回月历数组，避免出现"点了详情没反应"
    const a = SCHED.appts.filter(function (x) { return String(x.id) === String(id); })[0]
      || SCHED.monthAppts.filter(function (x) { return String(x.id) === String(id); })[0];
    if (!a) { cFail({ message: '预约数据已变化，请刷新后重试' }); return; }
    let acts = '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>';
    if (can('ops:schedule:manage')) {
      if (a.status === 'CONFIRMED') {
        acts += '<button class="btn btn-primary" onclick="closeModal();scheduleCheckIn(\'' + a.id + '\')">登记到诊</button>';
        acts += '<button class="btn btn-ghost" onclick="closeModal();rescheduleAppointment(\''
          + a.id + '\',\'' + esc(a.appointDate) + '\',\'' + esc(a.appointTime) + '\')">改约</button>';
      } else if (a.status === 'ARRIVED') {
        acts += '<button class="btn btn-primary" onclick="closeModal();advanceAppointment(\'' + a.id + '\',\'COMPLETED\')">标记完成</button>';
      }
      // 已确认 / 已到店才能叫号，与后端 QueueService.call 的准入一致
      if (a.status === 'CONFIRMED' || a.status === 'ARRIVED') {
        acts += '<button class="btn btn-ghost" onclick="callAppointment(\'' + a.id + '\')">'
          + (a.queueNo ? '重新叫号' : '叫号') + '</button>';
      }
      if (a.status !== 'CANCELLED' && a.status !== 'COMPLETED' && a.status !== 'NO_SHOW') {
        acts += '<button class="btn btn-ghost" onclick="openApptProfile(\'' + a.id + '\')">改就诊属性</button>';
      }
    }
    openModal('预约详情',
      '<div class="field-row"><div class="field"><label>患者</label><div><b>' + esc(a.patientName || '—') + '</b></div></div>'
      + '<div class="field"><label>电话</label><div>' + esc(a.patientPhoneMasked || '—') + '</div></div></div>'
      + '<div class="field-row"><div class="field"><label>日期</label><div>' + esc(a.appointDate || '—') + '</div></div>'
      + '<div class="field"><label>时间</label><div>' + esc(a.appointTime || '—') + '</div></div></div>'
      + '<div class="field-row"><div class="field"><label>医生</label><div>' + esc(a.doctorName || '—') + '</div></div>'
      + '<div class="field"><label>项目</label><div>' + esc(a.serviceName || '—') + '</div></div></div>'
      + '<div class="field-row"><div class="field"><label>就诊类型</label><div>'
      + esc(labelOf(a.visitType)) + '</div></div>'
      + '<div class="field"><label>预计时长</label><div>'
      + (a.estMinutes ? esc(a.estMinutes) + ' 分钟' : '<span class="subtitle">按号长</span>') + '</div></div></div>'
      + '<div class="field-row"><div class="field"><label>椅位</label><div>' + esc(chairLabelOf(a.chairId)) + '</div></div>'
      + '<div class="field"><label>号票</label><div>'
      + (a.queueNo ? '<b class="queue-no">' + esc(a.queueNo) + '</b>' : '<span class="subtitle">未发号</span>')
      + '</div></div></div>'
      + '<div class="field-row"><div class="field"><label>状态</label><div>' + opsTag(a.status) + '</div></div>'
      + '<div class="field"><label>来源</label><div>' + esc(labelOf(a.source)) + '</div></div></div>',
      acts);
  };

  /**
   * 改就诊属性（v41）：初诊/复诊、预计时长、椅位。
   * <p>
   * 与改约分开：改的是「这次就诊怎么安排」，不动日期时间，所以不产生新单，
   * 只在预约轨迹里留一条 PROFILE，成本比改约低得多，前台可以随手补。
   */
  window.openApptProfile = async function (id) {
    const a = SCHED.appts.filter(function (x) { return String(x.id) === String(id); })[0]
      || SCHED.monthAppts.filter(function (x) { return String(x.id) === String(id); })[0];
    if (!a) { cFail({ message: '预约数据已变化，请刷新后重试' }); return; }
    await loadChairs();
    openModal('改就诊属性',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-hint" style="margin-bottom:10px">'
      + esc(a.appointDate || '') + ' ' + esc(a.appointTime || '') + ' · ' + esc(a.patientName || '')
      + '<br>只调整本次就诊的类型、时长与椅位，不改日期时间，因此不会生成新单。</div>'
      + '<div class="field-row"><div class="field"><label>就诊类型</label><select id="pfVisitType">'
      + '<option value="FIRST"' + (a.visitType === 'REVISIT' ? '' : ' selected') + '>初诊</option>'
      + '<option value="REVISIT"' + (a.visitType === 'REVISIT' ? ' selected' : '') + '>复诊</option></select></div>'
      + '<div class="field"><label>预计时长（分钟）</label>'
      + '<input id="pfEstMinutes" type="number" min="5" max="480" step="5" value="'
      + (a.estMinutes == null ? '' : esc(a.estMinutes)) + '" placeholder="不填按号长"></div></div>'
      + '<div class="field"><label>椅位</label><select id="pfChair">'
      + chairOptions(a.chairId, true) + '</select></div>',
      '<button class="btn btn-ghost" onclick="showApptDetail(\'' + a.id + '\')">返回详情</button>'
      + '<button class="btn btn-primary" onclick="submitApptProfile(\'' + a.id + '\')">保存</button>');
  };

  window.submitApptProfile = async function (id) {
    const est = cval('pfEstMinutes');
    if (est !== '' && (Number(est) < 5 || Number(est) > 480)) {
      modalError('mErr', '预计时长需在 5–480 分钟之间');
      return;
    }
    try {
      await api('/api/v1/ops/schedule/appointments/' + id + '/profile', {
        method: 'PUT',
        body: {
          visitType: cval('pfVisitType') || null,
          estMinutes: est === '' ? null : Number(est),
          // 0 是「显式清空」，null 是「不改」——两者语义不同，不能混用
          chairId: cval('pfChair') === '' ? 0 : cval('pfChair')
        }
      });
      closeModal(); cOk('就诊属性已更新');
      loadSchedule(true);
      if (SCHED.grid === 'chair') loadChairView();
    } catch (e) { modalError('mErr', e.message); }
  };

  // 导出当日预约为 CSV（含 BOM，Excel 直接打开不乱码）
  window.exportSchedCsv = function () {
    if (!SCHED.appts.length) { cFail({ message: '当日没有可导出的预约' }); return; }
    const head = ['时间', '患者', '电话', '医生', '项目', '状态', '来源'];
    const lines = [head.join(',')];
    SCHED.appts.forEach(function (a) {
      lines.push([a.appointTime, a.patientName || '', a.patientPhoneMasked || '',
        a.doctorName || '', a.serviceName || '', labelOf(a.status), labelOf(a.source)]
        .map(function (v) { return '"' + String(v == null ? '' : v).replace(/"/g, '""') + '"'; }).join(','));
    });
    const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = '预约-' + SCHED.date + '.csv';
    document.body.appendChild(a); a.click();
    document.body.removeChild(a); URL.revokeObjectURL(url);
    cOk('已导出 ' + SCHED.appts.length + ' 条预约');
  };

  function can(perm) { return has(perm); }

  // ---------- v41 号格维度切换：医生行 / 椅位列 ----------
  /**
   * 切换号格维度。
   * <p>
   * 椅位视图是需要透视的额外查询，只在真正切过去时才拉：
   * 默认的医生号格保持 v40 的三个请求不变，避免排班页一进来就多打一次接口。
   */
  window.switchShiftGrid = function (v) {
    SCHED.grid = v === 'chair' ? 'chair' : 'doctor';
    const isChair = SCHED.grid === 'chair';
    const doctorBox = document.getElementById('schedDoctorGridView');
    if (doctorBox) doctorBox.style.display = isChair ? 'none' : '';
    const chairBox = document.getElementById('schedChairGridView');
    if (chairBox) chairBox.style.display = isChair ? '' : 'none';
    const tabDoctor = document.getElementById('schedGridDoctor');
    if (tabDoctor) tabDoctor.classList.toggle('active', !isChair);
    const tabChair = document.getElementById('schedGridChair');
    if (tabChair) tabChair.classList.toggle('active', isChair);
    const hint = document.getElementById('schedGridHint');
    if (hint) {
      hint.textContent = isChair
        ? '椅位号格：一列一把椅位、一行一个时段；已约格显示患者与号票'
        : '医生号格：一行一位医生，绿色为可约时段';
    }
    if (isChair) loadChairView();
  };

  /** 只拉椅位号格并渲染：切维度、改完椅位、改完预约属性后复用 */
  async function loadChairView() {
    try {
      if (!SCHED.chairs.length) await loadChairs(true);
      const q = new URLSearchParams({ view: 'chair', date: SCHED.date });
      SCHED.chairView = await api('/api/v1/ops/schedule?' + q.toString());
      renderSchedChairGrid();
    } catch (e) { cFail(e); }
  }

  // ---------- v41 椅位字典维护 ----------
  window.openChairManager = async function () {
    try { await loadChairs(true); } catch (e) { cFail(e); return; }
    openModal('椅位管理',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-hint" style="margin-bottom:10px">'
      + '椅位是号源的物理维度：排班时指定椅位后，「椅位号格」才会出现该列。'
      + '停用椅位不影响历史预约，但不能再被新排班选用。</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>椅位编号</label>'
      + '<input id="chCode" placeholder="留空自动生成，如 C1" maxlength="16"></div>'
      + '<div class="field"><label>名称 *</label><input id="chName" placeholder="1 号牙椅"></div></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>诊室</label><input id="chRoom" placeholder="一诊室"></div>'
      + '<div class="field"><label>排序</label><input id="chSort" type="number" min="0" placeholder="越小越靠前"></div></div>'
      + '<button class="btn btn-primary" type="button" onclick="submitChair()">添加椅位</button>'
      + '<div class="card-title" style="margin-top:14px">启用中的椅位</div>'
      + '<div class="tbl-wrap" style="max-height:40vh;overflow:auto">'
      + '<table class="compact"><thead><tr><th>编号</th><th>名称</th><th>诊室</th>'
      + '<th>排序</th><th>状态</th><th>操作</th></tr></thead><tbody id="chairBody"></tbody></table></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
    renderChairList();
  };

  window.renderChairList = function () {
    const body = document.getElementById('chairBody');
    if (!body) return;
    body.innerHTML = SCHED.chairs.length ? SCHED.chairs.map(function (c) {
      return '<tr><td><b>' + esc(c.code) + '</b></td><td>' + esc(c.name || '—') + '</td>'
        + '<td>' + esc(c.room || '—') + '</td><td>' + esc(c.sortNo == null ? '—' : c.sortNo) + '</td>'
        + '<td>' + (c.status === 1
          ? '<span class="tag tag-green">启用</span>'
          : '<span class="tag tag-gray">已停用</span>') + '</td>'
        + '<td><div class="row-actions">'
        + '<button onclick="toggleChair(\'' + c.id + '\',' + (c.status === 1 ? 0 : 1) + ')">'
        + (c.status === 1 ? '停用' : '启用') + '</button>'
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="6" class="empty">还没有椅位，先在上方添加第一把牙椅</td></tr>';
  };

  window.submitChair = async function (id) {
    if (!cval('chName')) { modalError('mErr', '请填写椅位名称'); return; }
    const body = {
      code: cval('chCode') || null, name: cval('chName'),
      room: cval('chRoom') || null,
      sortNo: cval('chSort') === '' ? null : Number(cval('chSort'))
    };
    try {
      if (id) {
        await api('/api/v1/ops/schedule/chairs/' + id, { method: 'PUT', body: body });
      } else {
        await api('/api/v1/ops/schedule/chairs', { method: 'POST', body: body });
      }
      await loadChairs(true);
      cOk(id ? '椅位已更新' : '椅位已添加');
      ['chCode', 'chName', 'chRoom', 'chSort'].forEach(function (k) {
        const el = document.getElementById(k);
        if (el) el.value = '';
      });
      renderChairList();
      loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.toggleChair = async function (id, status) {
    try {
      await api('/api/v1/ops/schedule/chairs/' + id + '/status?status=' + status, { method: 'PUT' });
      await loadChairs(true);
      cOk(status === 1 ? '椅位已启用' : '椅位已停用');
      renderChairList();
      loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  // ---------- v41 周期性排班模板 ----------
  const WEEKDAYS = [[1, '周一'], [2, '周二'], [3, '周三'], [4, '周四'], [5, '周五'], [6, '周六'], [7, '周日']];

  window.openTemplateList = async function () {
    try { await loadChairs(); } catch (e) { /* 椅位拉不到不影响模板读写 */ }
    try {
      SCHED.templates = await api('/api/v1/ops/schedule/templates') || [];
    } catch (e) { cFail(e); return; }
    openModal('排班模板',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-hint" style="margin-bottom:10px">'
      + '模板只描述「每周固定的出诊安排」，本身不是号源。生成班次时：'
      + '目标日已存在同一医生同一开始时间的班次一律跳过——所以停诊日不会被模板覆盖。</div>'
      + (can('ops:schedule:template')
        ? '<button class="btn btn-primary" type="button" onclick="openTemplateForm()">新增模板</button>' : '')
      + '<div class="tbl-wrap" style="max-height:52vh;overflow:auto;margin-top:12px">'
      + '<table class="compact"><thead><tr><th>医生</th><th>星期</th><th>时段</th><th>号长</th>'
      + '<th>椅位</th><th>状态</th><th>生效区间</th><th>操作</th></tr></thead>'
      + '<tbody id="tplBody"></tbody></table></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
    renderTemplateList();
  };

  window.renderTemplateList = function () {
    const body = document.getElementById('tplBody');
    if (!body) return;
    body.innerHTML = SCHED.templates.length ? SCHED.templates.map(function (t) {
      const acts = can('ops:schedule:template')
        ? '<button onclick="openTemplateForm(\'' + t.id + '\')">编辑</button>'
          + '<button onclick="openTemplateApply(\'' + t.id + '\')">生成班次</button>'
          + '<button class="danger" onclick="deleteShiftTemplate(\'' + t.id + '\')">删除</button>'
        : '—';
      return '<tr><td><b>' + esc(t.doctorName || '—') + '</b></td>'
        + '<td>' + esc(weekdayText(String(t.weekday))) + '</td>'
        + '<td>' + esc(t.startTime) + '–' + esc(t.endTime || '') + '</td>'
        + '<td>' + esc(t.slotMinutes) + ' 分钟</td>'
        + '<td>' + esc(chairLabelOf(t.chairId)) + '</td>'
        + '<td>' + (t.status === 'OFF'
          ? '<span class="tag tag-red">停诊</span>'
          : '<span class="tag tag-green">正常出诊</span>') + '</td>'
        + '<td>' + esc(t.effectiveFrom || '即日') + ' ~ ' + esc(t.effectiveTo || '长期') + '</td>'
        + '<td><div class="row-actions">' + acts + '</div></td></tr>';
    }).join('') : '<tr><td colspan="8" class="empty">还没有排班模板。</td></tr>';
  };

  window.openTemplateForm = async function (id) {
    let list;
    try { list = await loadDoctors(true); } catch (e) { cFail(e); return; }
    const active = list.filter(function (d) { return d.status === 1; });
    if (!active.length) { cFail({ message: '当前门店还没有在职医生，请先点「医生管理」添加' }); return; }
    await loadChairs();
    const t = id ? SCHED.templates.filter(function (x) { return String(x.id) === String(id); })[0] : null;
    function val(k) { return t && t[k] != null ? String(t[k]) : ''; }
    const dayOptions = WEEKDAYS.map(function (w) {
      const sel = t && t.weekday === w[0] ? ' selected' : (!t && w[0] === 1 ? ' selected' : '');
      return '<option value="' + w[0] + '"' + sel + '>' + w[1] + '</option>';
    }).join('');
    const stepOptions = [15, 20, 30, 60].map(function (m) {
      const sel = t && Number(t.slotMinutes) === m ? ' selected' : (!t && m === 30 ? ' selected' : '');
      return '<option value="' + m + '"' + sel + '>' + m + ' 分钟</option>';
    }).join('');
    openModal(id ? '编辑排班模板' : '新增排班模板',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>医生 *</label><select id="tplDoctor">'
      + doctorOptions(active, val('doctorId'), false) + '</select></div>'
      + '<div class="field"><label>星期 *</label><select id="tplWeekday">' + dayOptions + '</select></div></div>'
      + '<div class="field-row"><div class="field"><label>开始时间</label>'
      + '<input id="tplStart" value="' + esc(val('startTime') || '09:00') + '"></div>'
      + '<div class="field"><label>结束时间</label>'
      + '<input id="tplEnd" value="' + esc(val('endTime') || '12:00') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>号源粒度</label>'
      + '<select id="tplStep">' + stepOptions + '</select></div>'
      + '<div class="field"><label>椅位</label><select id="tplChair">'
      + chairOptions(val('chairId'), true) + '</select></div></div>'
      + '<div class="field-row"><div class="field"><label>生效开始</label>'
      + '<input id="tplFrom" type="date" value="' + esc(val('effectiveFrom')) + '"></div>'
      + '<div class="field"><label>生效结束</label>'
      + '<input id="tplTo" type="date" value="' + esc(val('effectiveTo')) + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>状态</label><select id="tplStatus">'
      + '<option value="NORMAL"' + (val('status') === 'OFF' ? '' : ' selected') + '>正常出诊</option>'
      + '<option value="OFF"' + (val('status') === 'OFF' ? ' selected' : '') + '>停诊</option></select></div>'
      + '<div class="field"><label>备注</label><input id="tplRemark" value="' + esc(val('remark')) + '"></div></div>',
      '<button class="btn btn-ghost" onclick="openTemplateList()">返回列表</button>'
      + '<button class="btn btn-primary" onclick="submitShiftTemplate(\'' + (id || '') + '\')">保存模板</button>', 'mid');
  };

  window.submitShiftTemplate = async function (id) {
    const body = {
      id: id || null,
      doctorId: cval('tplDoctor'),
      weekday: Number(cval('tplWeekday')),
      startTime: cval('tplStart'), endTime: cval('tplEnd') || null,
      slotMinutes: Number(cval('tplStep')),
      chairId: cval('tplChair') || null,
      status: cval('tplStatus'),
      effectiveFrom: cval('tplFrom') || null,
      effectiveTo: cval('tplTo') || null,
      remark: cval('tplRemark') || null
    };
    try {
      await api('/api/v1/ops/schedule/templates', { method: 'POST', body: body });
      cOk(id ? '模板已更新' : '模板已保存');
      await openTemplateList();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.deleteShiftTemplate = async function (id) {
    if (!confirm('删除该模板？已生成的班次不受影响，需要单独在排班列表里删。')) return;
    try {
      await api('/api/v1/ops/schedule/templates/' + id, { method: 'DELETE' });
      cOk('模板已删除');
      await openTemplateList();
    } catch (e) { modalError('mErr', e.message); }
  };

  // P1-11：删除单条排班班次（后端会校验该时段是否已有有效预约）。
  window.deleteSchedShift = async function (id) {
    if (!confirm('删除该班次？已有有效预约的时段不能删除。')) return;
    try {
      await api('/api/v1/ops/schedule/shifts/' + id, { method: 'DELETE' });
      cOk('班次已删除');
      await loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  /**
   * 生成班次向导：必须先预演。
   * 直接应用最容易出的事故是「区间填错把整季排出垃圾班次」，
   * 预演给出「将生成 / 将跳过 / 停诊跳过」三个数，前台确认后才落库。
   */
  window.openTemplateApply = function (id) {
    const t = SCHED.templates.filter(function (x) { return String(x.id) === String(id); })[0];
    if (!t) return;
    const today = todayStr();
    const to = new Date(today + 'T00:00:00');
    to.setDate(to.getDate() + 27);
    const toStr = to.toISOString().slice(0, 10);
    openModal('生成班次 · ' + (t.doctorName || ''),
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-hint" style="margin-bottom:10px">'
      + esc(weekdayText(String(t.weekday))) + ' ' + esc(t.startTime) + '–' + esc(t.endTime || '')
      + ' · 号长 ' + esc(t.slotMinutes) + ' 分钟 · 椅位 ' + esc(chairLabelOf(t.chairId))
      + '<br>单次最多生成 92 天；已存在同一时段班次（含停诊）一律跳过，不覆盖。</div>'
      + '<div class="field-row"><div class="field"><label>从</label>'
      + '<input id="apFrom" type="date" value="' + today + '"></div>'
      + '<div class="field"><label>到</label>'
      + '<input id="apTo" type="date" value="' + toStr + '"></div></div>'
      + '<div id="tplApplyResult" class="field-hint" style="margin-top:8px"></div>',
      '<button class="btn btn-ghost" onclick="openTemplateList()">返回列表</button>'
      + '<button class="btn btn-ghost" onclick="runTemplateApply(\'' + id + '\',true)">预演</button>'
      + '<button class="btn btn-primary" id="tplApplyBtn" onclick="runTemplateApply(\'' + id + '\',false)">确认生成</button>', 'mid');
    const btn = document.getElementById('tplApplyBtn');
    if (btn) btn.disabled = true;   // 没预演过不允许直接落库
  };

  window.runTemplateApply = async function (id, dryRun) {
    if (dryRun) modalError('mErr', '');
    const from = cval('apFrom');
    const to = cval('apTo');
    if (!from || !to) { modalError('mErr', '请填写起止日期'); return; }
    const box = document.getElementById('tplApplyResult');
    const btn = document.getElementById('tplApplyBtn');
    if (box) box.innerHTML = dryRun ? '预演中…' : '生成中，请勿关闭…';
    if (btn) btn.disabled = true;
    try {
      const r = await api('/api/v1/ops/schedule/templates/' + id + '/apply?from=' + from
        + '&to=' + to + '&dryRun=' + (dryRun ? 'true' : 'false'), { method: 'POST' });
      const text = (dryRun ? '预演结果：' : '已生成：')
        + '符合星期 <b>' + esc(r.candidates) + '</b> 天，'
        + (dryRun ? '将生成' : '生成') + ' <b>' + esc(r.created) + '</b> 条；'
        + '跳过已存在 <b>' + esc(r.skipped) + '</b> 条，停诊跳过 <b>' + esc(r.offSkipped) + '</b> 条。';
      if (box) box.innerHTML = text;
      if (dryRun) {
        if (btn) btn.disabled = r.created === 0;
        if (r.created === 0) modalError('mErr', '该区间没有可生成的班次（已全部存在或都已停诊）');
      } else {
        cOk('已生成 ' + r.created + ' 条班次');
        loadSchedule(true);
        if (SCHED.grid === 'chair') loadChairView();
      }
    } catch (e) {
      if (box) box.innerHTML = '';
      modalError('mErr', e.message);
      if (!dryRun && btn) btn.disabled = false;
    }
  };

  // ---------- 医生管理：门店内医生档案的唯一维护入口 ----------
  window.openDoctorManager = async function () {
    try { await loadDoctors(true); } catch (e) { cFail(e); return; }
    openModal('医生管理',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="toolbar" style="margin:0 0 12px">'
      + '<input id="docKw" class="store-select" style="min-width:200px" placeholder="按编号或姓名搜索" oninput="renderDoctorList()">'
      + '<select id="docFilter" class="store-select" onchange="renderDoctorList()">'
      + '<option value="">全部状态</option><option value="1">在职</option><option value="0">已停用</option></select>'
      + '<span class="subtitle" id="docCount"></span>'
      + '</div>'
      + '<div class="tbl-wrap" style="max-height:46vh;overflow:auto">'
      + '<table class="compact"><thead><tr><th>编号</th><th>姓名</th><th>职称</th>'
      + '<th>擅长</th><th>出诊日</th><th>状态</th><th>操作</th></tr></thead>'
      + '<tbody id="docBody"></tbody></table></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + (can('ops:schedule:manage')
        ? '<button class="btn btn-primary" onclick="openDoctorForm()">新增医生</button>' : ''));
    renderDoctorList();
  };

  window.renderDoctorList = function () {
    const kwEl = document.getElementById('docKw');
    const fEl = document.getElementById('docFilter');
    if (!kwEl || !fEl) return;
    const kw = kwEl.value.trim().toLowerCase();
    const filter = fEl.value;
    const rows = OPS_DOCTORS.filter(function (d) {
      if (filter !== '' && String(d.status) !== filter) return false;
      if (!kw) return true;
      return (d.code || '').toLowerCase().indexOf(kw) >= 0
        || (d.name || '').toLowerCase().indexOf(kw) >= 0;
    });
    const cnt = document.getElementById('docCount');
    if (cnt) cnt.textContent = '共 ' + rows.length + ' 位';
    document.getElementById('docBody').innerHTML = rows.length ? rows.map(function (d) {
      let acts = '';
      if (can('ops:schedule:manage')) {
        acts += '<button onclick="openDoctorForm(\'' + d.id + '\')">编辑</button>';
        acts += d.status === 1
          ? '<button onclick="toggleDoctor(\'' + d.id + '\',0)">停用</button>'
          : '<button onclick="toggleDoctor(\'' + d.id + '\',1)">启用</button>';
        acts += '<button class="danger" onclick="deleteDoctor(\'' + d.id + '\')">删除</button>';
      }
      return '<tr><td><b>' + esc(d.code || '—') + '</b></td><td>' + esc(d.name || '')
        + '</td><td>' + esc(d.title || '—') + '</td><td>' + esc(d.specialty || '—')
        + '</td><td>' + esc(weekdayText(d.scheduleDays)) + '</td><td>'
        + (d.status === 1
          ? '<span class="tag tag-green">在职</span>'
          : '<span class="tag tag-gray">已停用</span>')
        + '</td><td><div class="row-actions">' + acts + '</div></td></tr>';
    }).join('') : '<tr><td colspan="7" class="empty">没有符合条件的医生</td></tr>';
  };

  window.openDoctorForm = function (id) {
    const d = id ? OPS_DOCTORS.filter(function (x) { return String(x.id) === String(id); })[0] : null;
    function val(k) { return d && d[k] != null ? String(d[k]) : ''; }
    const picked = val('scheduleDays').split(',');
    const days = [1, 2, 3, 4, 5, 6, 7].map(function (n) {
      return '<label style="display:inline-flex;align-items:center;gap:4px;margin:0 14px 6px 0">'
        + '<input type="checkbox" value="' + n + '"'
        + (picked.indexOf(String(n)) >= 0 ? ' checked' : '') + '>' + weekdayText(String(n)) + '</label>';
    }).join('');
    openModal(id ? '编辑医生' : '新增医生',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>医生编号</label>'
      + '<input id="docCode" value="' + esc(val('code')) + '" placeholder="留空自动生成，如 D005"></div>'
      + '<div class="field"><label>姓名 *</label><input id="docName" value="' + esc(val('name')) + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>职称</label>'
      + '<input id="docTitle" value="' + esc(val('title')) + '" placeholder="主任医师 / 主治医师"></div>'
      + '<div class="field"><label>擅长</label>'
      + '<input id="docSpecialty" value="' + esc(val('specialty')) + '" placeholder="种植修复、牙周治疗"></div></div>'
      + '<div class="field"><label>出诊日</label><div id="docDays">' + days + '</div></div>'
      + '<div class="field"><label>时段池（逗号分隔；无显式排班时用作回退号源）</label>'
      + '<input id="docSlots" value="' + esc(val('scheduleSlots')) + '" placeholder="09:00,10:00,14:00"></div>'
      + '<div class="field"><label>状态</label><select id="docStatusSel">'
      + '<option value="1"' + (val('status') === '0' ? '' : ' selected') + '>在职</option>'
      + '<option value="0"' + (val('status') === '0' ? ' selected' : '') + '>停用</option></select></div>',
      '<button class="btn btn-ghost" onclick="openDoctorManager()">返回列表</button>'
      + '<button class="btn btn-primary" onclick="submitDoctor(\'' + (id || '') + '\')">保存</button>');
  };

  window.submitDoctor = async function (id) {
    const boxes = document.querySelectorAll('#docDays input[type=checkbox]');
    const days = [];
    for (let i = 0; i < boxes.length; i++) if (boxes[i].checked) days.push(boxes[i].value);
    const body = {
      code: cval('docCode'), name: cval('docName'), title: cval('docTitle'),
      specialty: cval('docSpecialty'), scheduleDays: days.join(','),
      scheduleSlots: cval('docSlots'), status: Number(cval('docStatusSel'))
    };
    try {
      if (id) {
        await api('/api/v1/ops/doctors/' + id, { method: 'PUT', body: body });
      } else {
        await api('/api/v1/ops/doctors', { method: 'POST', body: body });
      }
      OPS_DOCTORS = [];
      cOk(id ? '医生档案已更新' : '医生已添加');
      await openDoctorManager();
      loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.toggleDoctor = async function (id, status) {
    try {
      await api('/api/v1/ops/doctors/' + id + '/status?status=' + status, { method: 'PUT' });
      OPS_DOCTORS = [];
      cOk(status === 1 ? '医生已启用' : '医生已停用');
      await openDoctorManager();
      loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.deleteDoctor = async function (id) {
    const d = OPS_DOCTORS.filter(function (x) { return String(x.id) === String(id); })[0];
    if (!d) return;
    if (!confirm('确定删除医生「' + doctorLabel(d) + '」？\n已有排班或预约的医生不允许删除，请改用停用。')) return;
    try {
      await api('/api/v1/ops/doctors/' + id, { method: 'DELETE' });
      OPS_DOCTORS = [];
      cOk('医生已删除');
      await openDoctorManager();
      loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.openShiftModal = async function () {
    let list;
    try { list = await loadDoctors(true); } catch (e) { cFail(e); return; }
    const active = list.filter(function (d) { return d.status === 1; });
    if (!active.length) {
      cFail({ message: '当前门店还没有在职医生，请先点「医生管理」添加' });
      return;
    }
    await loadChairs();
    openModal('新增排班',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>医生 *</label><select id="shDoctor">'
      + doctorOptions(active, null, false) + '</select></div>'
      + '<div class="field"><label>日期</label><input id="shDate" type="date" value="' + todayStr() + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>开始时间</label><input id="shStart" value="09:00"></div>'
      + '<div class="field"><label>结束时间</label><input id="shEnd" value="12:00"></div></div>'
      + '<div class="field-row"><div class="field"><label>号源粒度</label><select id="shStep">'
      + '<option>15</option><option>20</option><option selected>30</option><option>60</option></select></div>'
      + '<div class="field"><label>状态</label><select id="shStatus">'
      + '<option value="NORMAL">正常出诊</option><option value="OFF">停诊</option></select></div></div>'
      + '<div class="field"><label>椅位</label><select id="shChair">'
      + chairOptions(null, true) + '</select></div>'
      + '<div class="field"><label>原因（停诊时填写）</label><input id="shReason"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitShift()">保存排班</button>');
  };

  window.submitShift = async function () {
    try {
      await api('/api/v1/ops/schedule/shifts', { method: 'POST', body: {
        // 雪花 ID 可能是 19 位字符串，Number() 会静默丢精度，原样传给后端（Jackson 能把数字串转回 Long）
        doctorId: cval('shDoctor'), date: cval('shDate'), startTime: cval('shStart'),
        endTime: cval('shEnd'), slotMinutes: Number(cval('shStep')),
        status: cval('shStatus'), reason: cval('shReason'),
        chairId: cval('shChair') || null
      }});
      closeModal(); cOk('排班已保存'); loadSchedule(true);
      if (SCHED.grid === 'chair') loadChairView();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.openAppointmentModal = async function (doctorId, time, date, chairId) {
    let list;
    try { list = await loadDoctors(true); } catch (e) { cFail(e); return; }
    const active = list.filter(function (d) { return d.status === 1; });
    if (!active.length) {
      cFail({ message: '当前门店还没有在职医生，请先点「医生管理」添加' });
      return;
    }
    // 椅位字典失败不该挡住建单：拉不到就只显示「未指定椅位」
    await loadChairs();
    openModal('手工预约',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>医生 *</label><select id="apDoctor">'
      + doctorOptions(active, doctorId, false) + '</select></div>'
      + '<div class="field"><label>患者姓名 *</label><input id="apName"></div></div>'
      + '<div class="field-row"><div class="field"><label>日期</label><input id="apDate" type="date" value="' + (date || todayStr()) + '"></div>'
      + '<div class="field"><label>时间</label><input id="apTime" value="' + (time || '09:00') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>手机号</label><input id="apPhone" inputmode="numeric" maxlength="11"></div>'
      + '<div class="field"><label>项目</label><input id="apService" value="口腔检查"></div></div>'
      + '<div class="field-row"><div class="field"><label>就诊类型</label><select id="apVisitType">'
      + '<option value="FIRST">初诊</option><option value="REVISIT">复诊</option></select></div>'
      + '<div class="field"><label>预计时长（分钟）</label>'
      + '<input id="apEstMinutes" type="number" min="5" max="480" step="5" placeholder="不填按号长"></div></div>'
      + '<div class="field"><label>椅位</label><select id="apChair">'
      + chairOptions(chairId, true) + '</select></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitAppointment()">确认预约</button>');
  };

  window.submitAppointment = async function () {
    const phoneErr = phoneError('apPhone', false);
    if (phoneErr) { modalError('mErr', phoneErr); return; }
    const est = cval('apEstMinutes');
    if (est !== '' && (Number(est) < 5 || Number(est) > 480)) {
      modalError('mErr', '预计时长需在 5–480 分钟之间');
      return;
    }
    if (isPastDate(cval('apDate'))) {
      modalError('mErr', '就诊日期不能早于今天');
      return;
    }
    try {
      await api('/api/v1/ops/schedule/appointments', { method: 'POST', body: {
        doctorId: cval('apDoctor'), patientName: cval('apName'), phone: cval('apPhone'),
        date: cval('apDate'), time: cval('apTime'), serviceName: cval('apService'), source: 'CONSOLE',
        visitType: cval('apVisitType') || null,
        estMinutes: est === '' ? null : Number(est),
        chairId: cval('apChair') || null
      }});
      closeModal(); cOk('预约成功'); loadSchedule(true);
      if (SCHED.grid === 'chair') loadChairView();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.rescheduleAppointment = function (id, date, time) {
    openModal('改约',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>新日期</label><input id="rsDate" type="date" value="' + esc(date) + '"></div>'
      + '<div class="field"><label>新时间</label><input id="rsTime" value="' + esc(time) + '"></div></div>'
      + '<div class="field"><label>原因</label><input id="rsReason"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitReschedule(\'' + id + '\')">确认改约</button>');
  };

  window.submitReschedule = async function (id) {
    if (isPastDate(cval('rsDate'))) {
      modalError('mErr', '新就诊日期不能早于今天');
      return;
    }
    try {
      await api('/api/v1/ops/schedule/appointments/' + id + '/reschedule', {
        method: 'POST', body: { date: cval('rsDate'), time: cval('rsTime'), reason: cval('rsReason') }
      });
      closeModal(); cOk('改约完成，原单已留痕'); loadSchedule(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.cancelAppointment = async function (id) {
    if (!confirm('取消该预约？')) return;
    try {
      await api('/api/v1/ops/schedule/appointments/' + id + '/cancel?reason=' + encodeURIComponent('前台取消'),
        { method: 'POST' });
      cOk('预约已取消'); loadSchedule(true);
    } catch (e) { cFail(e); }
  };

  // 排班列表的「到诊」等同于一键签到：生成候诊队列，并把预约置为已到店
  window.scheduleCheckIn = async function (id) {
    try {
      await api('/api/v1/clinic/workbench/appointments/' + id + '/check-in', { method: 'POST' });
      cOk('已登记到诊，候诊队列已生成');
      loadSchedule(true);
    } catch (e) { cFail(e); }
  };

  window.advanceAppointment = async function (id, status) {
    try {
      await api('/api/v1/ops/schedule/appointments/' + id + '/status',
        { method: 'PUT', body: { status: status } });
      cOk('状态已更新'); loadSchedule(true);
    } catch (e) { cFail(e); }
  };

  // 预约轨迹动作码 → 中文，避免表格直接暴露 CREATE/STATUS 这类内部枚举值
  const APPT_ACTION_TEXT = { CREATE: '创建', RESCHEDULE: '改约', CANCEL: '取消', STATUS: '状态变更', LINK: '关联档案' };

  window.showAppointmentLogs = async function (id) {
    try {
      const logs = await api('/api/v1/ops/schedule/appointments/' + id + '/logs');
      const rows = logs.map(function (l) {
        return '<tr><td>' + esc(APPT_ACTION_TEXT[l.action] || l.action) + '</td><td>' + esc(l.fromDate || '—') + ' '
          + esc(l.fromTime || '') + '</td><td>' + esc(l.toDate || '—') + ' ' + esc(l.toTime || '')
          + '</td><td>' + esc(l.reason || '—') + '</td><td>' + esc(l.operator) + '</td></tr>';
      }).join('');
      openModal('预约轨迹 · ' + id,
        '<table class="compact"><thead><tr><th>动作</th><th>原时段</th><th>新时段</th><th>原因</th><th>操作人</th></tr></thead>'
        + '<tbody>' + (rows || '<tr><td colspan="5" class="empty">无</td></tr>') + '</tbody></table>',
        '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
    } catch (e) { cFail(e); }
  };

  // ==================== v7：回访随访 ====================
  async function loadFollowups(force) {
    if (!force && !beginLoad('followups')) return;
    const body = document.getElementById('followupBody');
    body.innerHTML = '<tr><td colspan="6" class="empty">加载中…</td></tr>';
    try {
      const q = new URLSearchParams();
      if (cval('fuStatus')) q.set('status', cval('fuStatus'));
      if (cval('fuChannel')) q.set('channel', cval('fuChannel'));
      const [pageRes, rules] = await Promise.all([
        // 回访页一次看全量（服务端单页上限 100），计数副标题会说明是否被截断
        api('/api/v1/ops/followups?' + q.toString() + '&limit=100'), api('/api/v1/ops/followups/rules')
      ]);
      // R6-P1-14：接口返回 { items, total, page, limit }，兼容旧数组结构
      const tasks = Array.isArray(pageRes) ? pageRes : (pageRes && pageRes.items) || [];
      const total = Array.isArray(pageRes) ? tasks.length : Number((pageRes && pageRes.total) || tasks.length);
      const subTitle = document.getElementById('followupSub');
      if (subTitle) subTitle.textContent = '共 ' + total + ' 条任务（当前显示 ' + tasks.length + ' 条）';
      body.innerHTML = tasks.length ? tasks.map(function (t) {
        let acts = '<button onclick="showFollowUpDetail(\'' + t.id + '\')">详情</button>';
        if (has('ops:followup:manage') && t.status === 'PENDING') {
          acts += '<button onclick="completeFollowUp(\'' + t.id + '\')">完成</button>'
            + '<button class="danger" onclick="cancelFollowUp(\'' + t.id + '\')">取消</button>';
        }
        return '<tr><td>' + esc(t.patientName || '—') + '</td><td>' + esc(t.projectName || '—')
          + '</td><td>' + esc(t.dueDate) + '</td><td>' + labelOf(t.channel) + '</td><td>' + opsTag(t.status)
          + '</td><td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="6" class="empty">暂无回访任务</td></tr>';
      document.getElementById('followupRuleBody').innerHTML = rules.length ? rules.map(function (r) {
        const acts = has('ops:followup:manage')
          ? '<button class="danger" onclick="deleteRule(\'' + r.id + '\')">删除</button>' : '';
        return '<tr><td>' + esc(r.projectKeyword) + '</td><td>' + esc(r.offsetDays) + ' 天</td>'
          + '<td>' + labelOf(r.channel) + '</td><td>' + esc(r.template || '—') + '</td>'
          + '<td>' + acts + '</td></tr>';
      }).join('') : '<tr><td colspan="5" class="empty">暂无规则</td></tr>';
    } catch (e) { cFail(e); body.innerHTML = '<tr><td colspan="6" class="empty">加载失败</td></tr>'; }
  }
  window.loadFollowups = loadFollowups;

  window.showFollowUpDetail = async function (id) {
    openModal('回访任务详情', '<div class="empty">加载中…</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>');
    try {
      const t = await api('/api/v1/ops/followups/' + id);
      document.getElementById('modalBody').innerHTML =
        '<div class="field-hint">患者：<b>' + esc(t.patientName || '—') + '</b>'
        + '　项目：' + esc(t.projectName || '—') + '</div>'
        + '<div class="field-hint">应回访日：' + esc(t.dueDate || '—')
        + '　渠道：' + labelOf(t.channel) + '　状态：' + opsTag(t.status) + '</div>'
        + '<div class="field-hint">负责人：' + esc(t.assignee || '—') + '</div>'
        + '<div class="section-title">回访结果</div>'
        + '<div class="field-hint">' + esc(t.result || '尚未填写') + '</div>'
        + '<div class="field-hint">备注：' + esc(t.remark || '—') + '</div>'
        + '<div class="field-hint">完成时间：' + esc(cdate(t.completedAt) || '—') + '</div>'
        + '<div class="field-hint">生成来源：' + esc(t.sourceKey || '手工创建') + '</div>';
    } catch (e) {
      document.getElementById('modalBody').innerHTML = '<div class="form-error">'
        + esc(e.message || '加载失败') + '</div>';
    }
  };

  window.openFollowUpModal = async function () {
    try {
      await ensurePatients();
      if (!CLINIC.patients.length) { cFail(new Error('请先建立患者档案')); return; }
      openModal('新建回访',
        '<div id="mErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="fuPatient">' + patientOptions() + '</select></div>'
        + '<div class="field-row"><div class="field"><label>治疗项目</label><input id="fuProject" value="种植"></div>'
        + '<div class="field"><label>应回访日</label><input id="fuDue" type="date" value="' + todayStr() + '"></div></div>'
        + '<div class="field-row"><div class="field"><label>类型</label><select id="fuType">'
        + '<option value="POSTOP">术后</option><option value="RECALL">复诊提醒</option>'
        + '<option value="PROJECT">项目回访</option></select></div>'
        + '<div class="field"><label>渠道</label><select id="fuNewChannel">'
        + '<option value="PHONE">人工电话</option><option value="AI_CALL">AI 外呼</option>'
        + '<option value="WECHAT">微信</option></select></div></div>',
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitFollowUp()">创建</button>'
        + '<button class="btn btn-ghost" onclick="openRuleModal()">管理规则</button>');
    } catch (e) { cFail(e); }
  };

  window.submitFollowUp = async function () {
    try {
      await api('/api/v1/ops/followups', { method: 'POST', body: {
        clinicPatientId: cval('fuPatient'), projectName: cval('fuProject'),
        dueDate: cval('fuDue'), type: cval('fuType'), channel: cval('fuNewChannel')
      }});
      closeModal(); cOk('回访任务已创建'); loadFollowups(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.completeFollowUp = function (id) {
    openModal('完成回访',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field"><label>回访结果 *</label><input id="fuResult"></div>'
      + '<div class="field"><label>备注</label><input id="fuRemark"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitFollowUpComplete(\'' + id + '\')">确认完成</button>');
  };

  window.submitFollowUpComplete = async function (id) {
    try {
      await api('/api/v1/ops/followups/' + id + '/complete', { method: 'POST',
        body: { result: cval('fuResult'), remark: cval('fuRemark') } });
      closeModal(); cOk('回访已完成'); loadFollowups(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.cancelFollowUp = async function (id) {
    if (!confirm('取消该回访任务？')) return;
    try {
      await api('/api/v1/ops/followups/' + id + '/cancel?reason=' + encodeURIComponent('前台取消'),
        { method: 'POST' });
      cOk('已取消'); loadFollowups(true);
    } catch (e) { cFail(e); }
  };

  window.openRuleModal = function () {
    openModal('回访规则',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>项目关键字 *</label><input id="ruKeyword"></div>'
      + '<div class="field"><label>就诊后天数</label><input id="ruOffset" type="number" value="7"></div></div>'
      + '<div class="field"><label>渠道</label><select id="ruChannel">'
      + '<option value="PHONE">人工电话</option><option value="AI_CALL">AI 外呼</option></select></div>'
      + '<div class="field"><label>话术模板</label><input id="ruTemplate"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitRule()">保存规则</button>');
  };

  window.submitRule = async function () {
    try {
      await api('/api/v1/ops/followups/rules', { method: 'POST', body: {
        projectKeyword: cval('ruKeyword'), offsetDays: Number(cval('ruOffset')),
        channel: cval('ruChannel'), template: cval('ruTemplate'), status: 1
      }});
      closeModal(); cOk('规则已保存'); loadFollowups(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.deleteRule = async function (id) {
    if (!confirm('删除该规则？')) return;
    try {
      await api('/api/v1/ops/followups/rules/' + id, { method: 'DELETE' });
      cOk('规则已删除'); loadFollowups(true);
    } catch (e) { cFail(e); }
  };

  window.showPopup = async function () {
    try {
      const d = await api('/api/v1/ops/followups/popup?phone=' + encodeURIComponent(cval('popupPhone')));
      const box = document.getElementById('popupResult');
      if (!d.found) { box.innerHTML = '<div class="banner banner-info">未找到匹配患者，可能是新号码</div>'; return; }
      const p = d.patient;
      const visits = (d.visits || []).map(function (v) {
        return '<tr><td>' + esc(v.visitDate) + '</td><td>' + esc(v.doctorName || '—')
          + '</td><td>' + esc(v.status) + '</td></tr>';
      }).join('');
      box.innerHTML = '<div class="card" style="margin:12px 0">'
        + '<div class="card-title">来电弹屏 · ' + esc(p.name) + ' · ' + esc(p.chartNo)
        + '　' + money(d.outstanding) + ' 未结</div>'
        + '<div class="field-hint">过敏史：' + esc(p.allergyHistory || '无') + '　标签：' + esc(p.tags || '—')
        + '　来源：' + esc(p.source || '—') + '</div>'
        + '<div class="field-hint">待回访 ' + (d.tasks || []).length + ' 条</div>'
        + '<table class="compact"><thead><tr><th>就诊日期</th><th>医生</th><th>状态</th></tr></thead><tbody>'
        + (visits || '<tr><td colspan="3" class="empty">无就诊记录</td></tr>') + '</tbody></table></div>';
    } catch (e) { cFail(e); }
  };

  // ==================== v7：对账报表 ====================
  async function loadFinance(force) {
    if (!force && !beginLoad('finance')) return;
    try {
      const from = document.getElementById('finFrom').value || todayStr().slice(0, 8) + '01';
      const to = document.getElementById('finTo').value || todayStr();
      document.getElementById('finFrom').value = from;
      document.getElementById('finTo').value = to;
      markDatePh(document.getElementById('finFrom'));
      markDatePh(document.getElementById('finTo'));
      const month = from.slice(0, 7);
      const sameMonth = to.slice(0, 7) === month && from.endsWith('-01');
      const includeVoid = !!state.financeIncludeVoid;
      const [daily, ov, out, metricsRes] = await Promise.all([
        api('/api/v1/ops/finance/daily' + (includeVoid ? '?includeVoid=true' : '')),
        api('/api/v1/ops/finance/overview?from=' + from + '&to=' + to),
        api('/api/v1/ops/finance/outstanding'),
        api('/api/v1/ops/overview-metrics?month=' + encodeURIComponent(month)).catch(function () { return null; })
      ]);
      const metrics = metricsRes && metricsRes.current ? metricsRes : null;
      state.financeData = { from: from, to: to, daily: daily, ov: ov, out: out, metrics: metrics };
      const cur = metrics ? metrics.current : null;
      const now = new Date().toLocaleTimeString('zh-CN', { hour12: false });
      const metaEl = document.getElementById('financeMeta');
      if (metaEl) {
        metaEl.innerHTML = '<span class="ux-meta-chip">统计区间 ' + esc(from) + ' 至 ' + esc(to) + '</span>'
          + '<span class="ux-meta-chip">更新于 ' + esc(now) + '</span>'
          + '<span class="ux-meta-chip">本月 KPI 与门店概览、AI 助理同源'
          + (sameMonth ? '' : '（当前为跨区间，KPI 取所选区间口径）') + '</span>'
          + '<span class="ux-meta-chip">今日收款/退款/客单价口径：客单价 = 实收 ÷ 已收款账单数</span>'
          + '<span class="ux-meta-chip">用量为 T+1 快照，经营指标实时聚合</span>'
          + '<button type="button" class="ux-meta-link" onclick="toggleFinanceVoid()">'
          + (includeVoid ? '当前：含作废单（点击切换为不含）' : '当前：不含作废单（点击切换为含）') + '</button>'
          + (metrics ? '<button type="button" class="ux-meta-link" onclick="uxShowCaliber()">查看口径说明</button>' : '');
      }
      if (metrics) state.overviewMetrics = metrics;
      // 同一月份时直接展示统一口径视图，避免对账页与概览页各算一套数
      const useMetrics = sameMonth && cur;
      const kpi = useMetrics ? [
        ['本月实收', money(cur.money ? cur.money.received : 0)],
        ['客单价', money(cur.money ? cur.money.avgTicket : 0)],
        ['复诊率', (cur.revisitRate == null ? '—' : cur.revisitRate + '%')],
        ['账单数', numOr0(cur.billCount)],
        ['就诊人数', numOr0(cur.visitPatients) + ' 人'],
        ['欠费', money(cur.money ? cur.money.outstanding : 0)],
        ['今日净收', money(daily.net)],
        ['全部欠费', money(out.total)]
      ] : [
        ['今日净收', money(daily.net)], ['今日收款', money(daily.income)],
        ['今日退款', money(daily.refund)], ['预交充值', money(daily.recharge)],
        ['全部欠费', money(out.total)], ['客单价', money(ov.avgTicket)],
        ['复诊率', esc(ov.revisitRate)], ['账单数', esc(ov.billCount)]
      ];
      document.getElementById('financeKpi').innerHTML = kpi.map(function (kv) {
        return '<div class="usage-card"><div class="k">' + kv[0] + '</div>'
          + '<div class="v">' + kv[1] + '</div></div>';
      }).join('');
      // R6-P0-2 / P1-13：收款与退款分列（不再把收/退绝对值混成「收款 · XXX」），
      // 作废账单关联流水默认排除、单列「已冲销」；提供含/不含作废单切换。
      const methodRows = [];
      Object.keys(daily.methods || {}).forEach(function (m) {
        methodRows.push('<tr><td>收款 · ' + esc(methodName(m)) + '</td><td class="num">' + money(daily.methods[m]) + '</td></tr>');
      });
      Object.keys(daily.refundMethods || {}).forEach(function (m) {
        methodRows.push('<tr><td>退款 · ' + esc(methodName(m)) + '</td><td class="num">-' + money(daily.refundMethods[m]) + '</td></tr>');
      });
      if (!includeVoid && Number(daily.reversedIncome || 0) + Number(daily.reversedRefund || 0) > 0) {
        methodRows.push('<tr><td><span style="color:var(--text-sub)">已冲销（作废单流水，已排除）</span></td>'
          + '<td class="num"><span style="color:var(--text-sub)">收 ' + money(daily.reversedIncome)
          + ' / 退 ' + money(daily.reversedRefund) + '</span></td></tr>');
      }
      const methods = methodRows.join('');
      document.getElementById('financeDaily').innerHTML =
        '<table class="compact"><thead><tr><th>项目</th><th class="num">金额 / 数量</th></tr></thead><tbody>'
        + '<tr><td>当日预约</td><td class="num">' + esc(daily.appointments) + '</td></tr>'
        + '<tr><td>当日到诊</td><td class="num">' + esc(daily.visits) + '</td></tr>'
        + '<tr><td>当日开单' + (includeVoid ? '（含作废 ' + numOr0(daily.voidBillCount) + ' 张）' : '（不含作废）')
        + '</td><td class="num">' + esc(daily.bills) + '</td></tr>'
        + '<tr><td>当日收款 / 退款 / 净收</td><td class="num">' + money(daily.income) + ' / '
        + money(daily.refund) + ' / <b>' + money(daily.net) + '</b></td></tr>'
        + (methods || '<tr><td>收退款流水（按方式）</td><td class="num">无</td></tr>')
        + '</tbody></table>';
      const table = function (obj) {
        const rows = Object.keys(obj || {}).map(function (k) {
          return '<tr><td>' + esc(k) + '</td><td class="num">' + money(obj[k]) + '</td></tr>';
        }).join('');
        return '<table class="compact"><thead><tr><th>名称</th><th class="num">金额</th></tr></thead><tbody>'
          + (rows || '<tr><td colspan="2" class="empty">本期还没有数据</td></tr>') + '</tbody></table>';
      };
      document.getElementById('financeDoctor').innerHTML = '<div class="sub-title">医生业绩</div>' + table(ov.doctorPerformance);
      document.getElementById('financeItems').innerHTML = '<div class="sub-title">项目结构</div>' + table(ov.itemMix);
      document.getElementById('financeOutstanding').innerHTML = (out.rows || []).map(function (r) {
        return '<tr><td>' + esc(r.billNo) + '</td><td>' + esc(r.patientName || '—') + '</td>'
          + '<td class="num">' + money(r.receivable) + '</td><td class="num">' + money(r.paid) + '</td>'
          + '<td class="num">' + money(r.outstanding) + '</td></tr>';
      }).join('') || '<tr><td colspan="5" class="empty">没有欠费</td></tr>';
    } catch (e) {
      cFail(e);
      banner('danger', '对账报表加载失败：' + (e.message || '请稍后重试'), {
        actionLabel: '重试', onAction: function () { loadFinance(true); }
      });
    }
  }
  window.loadFinance = loadFinance;
  window.toggleFinanceVoid = function () {
    state.financeIncludeVoid = !state.financeIncludeVoid;
    loadFinance(true);
  };

  // ==================== v7：库房耗材 ====================
  async function loadInventory(force) {
    if (!force && !beginLoad('inventory')) return;
    try {
      const [items, alerts, txns] = await Promise.all([
        api('/api/v1/ops/inventory/items'), api('/api/v1/ops/inventory/alerts'),
        api('/api/v1/ops/inventory/txns')
      ]);
      state.inventoryItems = items;
      document.getElementById('inventoryAlerts').innerHTML = alerts.length
        ? '<div class="banner banner-warn">' + alerts.map(function (a) {
            return esc(a.name) + '：' + (a.reasons || []).map(esc).join('；');
          }).join('　|　') + '</div>' : '';
      document.getElementById('inventoryBody').innerHTML = items.length ? items.map(function (row) {
        const it = row.item;
        const batches = (row.batches || []).map(function (b) {
          return esc(b.batchNo) + ' ' + esc(b.quantity) + (b.expiryDate ? '（' + esc(b.expiryDate) + '到期）' : '');
        }).join('；');
        return '<tr><td>' + esc(it.sku) + '</td><td>' + esc(it.name) + '</td>'
          + '<td>' + labelOf(it.category) + '</td>'
          + '<td>' + esc(row.quantity) + '</td><td>' + esc(it.safetyStock) + '</td>'
          + '<td>' + opsTag(row.warning || (it.status === 0 ? 'DISABLED' : 'NORMAL')) + '</td>'
          + '<td>' + (batches || '—') + '</td></tr>';
      }).join('') : '<tr><td colspan="7" class="empty"><b>还没有耗材档案</b>点右上「新增耗材」建档，入库后自动按效期先进先出</td></tr>';
      document.getElementById('inventoryTxns').innerHTML = txns.length ? txns.map(function (t) {
        return '<tr><td>' + esc(t.itemName || t.itemId) + '</td><td>' + labelOf(t.type) + '</td>'
          + '<td>' + esc(t.quantity) + '</td><td>' + esc(t.beforeQty) + '</td>'
          + '<td>' + esc(t.afterQty) + '</td><td>' + esc(t.operator || '—') + '</td>'
          + '<td>' + esc(cdate(t.createdAt)) + '</td></tr>';
      }).join('') : '<tr><td colspan="7" class="empty"><b>暂无出入库记录</b>入库、领用、盘点都会在这里留痕</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadInventory = loadInventory;

  function inventoryOptions() {
    return (state.inventoryItems || []).map(function (row) {
      return '<option value="' + row.item.id + '">' + esc(row.item.name) + '</option>';
    }).join('');
  }

  window.openItemModal = function () {
    openModal('新增耗材',
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>编码 *</label><input id="ivSku"></div>'
      + '<div class="field"><label>名称 *</label><input id="ivName"></div></div>'
      + '<div class="field-row"><div class="field"><label>分类</label><input id="ivCategory"></div>'
      + '<div class="field"><label>规格</label><input id="ivSpec"></div></div>'
      + '<div class="field-row"><div class="field"><label>单位</label><input id="ivUnit" value="支"></div>'
      + '<div class="field"><label>安全库存</label><input id="ivSafety" type="number" value="5"></div></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitItem()">保存</button>');
  };

  window.submitItem = async function () {
    try {
      await api('/api/v1/ops/inventory/items', { method: 'POST', body: {
        sku: cval('ivSku'), name: cval('ivName'), category: cval('ivCategory'),
        spec: cval('ivSpec'), unit: cval('ivUnit'), safetyStock: Number(cval('ivSafety')), status: 1
      }});
      closeModal(); cOk('耗材已保存'); loadInventory(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  window.openStockModal = function (type) {
    const options = inventoryOptions();
    if (!options) { cFail(new Error('请先新增耗材档案')); return; }
    let body = '<div id="mErr" class="login-error"></div><div class="field"><label>耗材 *</label><select id="stItem">'
      + options + '</select></div>';
    let title = '入库';
    if (type === 'inbound') {
      body += '<div class="field-row"><div class="field"><label>批号 *</label><input id="stBatch"></div>'
        + '<div class="field"><label>数量 *</label><input id="stQty" type="number" value="10"></div></div>'
        + '<div class="field-row"><div class="field"><label>单位成本</label><input id="stCost" type="number" value="0"></div>'
        + '<div class="field"><label>有效期至</label><input id="stExpiry" type="date"></div></div>';
    } else if (type === 'consume') {
      title = '领用';
      let doctorSelect = '<input id="stDoctor" placeholder="填写领用医生">';
      const active = (OPS_DOCTORS || []).filter(function (d) { return d.status === 1; });
      if (active.length) {
        doctorSelect = '<select id="stDoctor"><option value="">不指定</option>'
          + active.map(function (d) {
              return '<option value="' + esc(d.name) + '">' + esc(d.name) + '</option>';
            }).join('') + '</select>';
      }
      body += '<div class="field"><label>领用医生</label>' + doctorSelect + '</div>'
        + '<div class="field"><label>数量 *</label><input id="stQty" type="number" value="1"></div>'
        + '<div class="field"><label>备注</label><input id="stRemark"></div>';
    } else {
      title = '盘点';
      let batches = '';
      (state.inventoryItems || []).forEach(function (row) {
        (row.batches || []).forEach(function (b) {
          batches += '<option value="' + b.id + '">' + esc(row.item.name) + ' · ' + esc(b.batchNo)
            + '（现 ' + esc(b.quantity) + '）</option>';
        });
      });
      if (!batches) { cFail(new Error('还没有批次，请先入库')); return; }
      body = '<div id="mErr" class="login-error"></div>'
        + '<div class="field"><label>批次 *</label><select id="stBatchId">' + batches + '</select></div>'
        + '<div class="field"><label>盘点后数量 *</label><input id="stQty" type="number" value="0"></div>'
        + '<div class="field"><label>备注</label><input id="stRemark"></div>';
    }
    openModal(title, body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitStock(\'' + type + '\')">确认' + title + '</button>');
  };

  window.submitStock = async function (type) {
    try {
      let path, payload;
      if (type === 'inbound') {
        path = '/api/v1/ops/inventory/inbound';
        payload = { itemId: cval('stItem'), batchNo: cval('stBatch'),
          quantity: Number(cval('stQty')), unitCost: Number(cval('stCost') || 0), expiryDate: cval('stExpiry') };
      } else if (type === 'consume') {
        path = '/api/v1/ops/inventory/consume';
        payload = { itemId: cval('stItem'), quantity: Number(cval('stQty')), remark: cval('stRemark'),
          doctorName: cval('stDoctor') || null };
      } else {
        path = '/api/v1/ops/inventory/adjust';
        payload = { batchId: cval('stBatchId'), quantity: Number(cval('stQty')), remark: cval('stRemark') };
      }
      await api(path, { method: 'POST', body: payload });
      closeModal(); cOk('操作成功'); loadInventory(true);
    } catch (e) { modalError('mErr', e.message); }
  };

  // ==================== v19 治疗计划 ====================
  // 方案结构（阶段/项目/分期）只在草稿期可改；启用后这里只提供推进与核销动作。
  // 与后端同一口径：总价由项目算，分期合计必须等于总价，核销必须挂真实收费单。

  let PLAN_UID = 0;
  let PLAN_DETAIL = null;
  const PLAN_STAGE_STATUS = [
    ['PENDING', '待开始'], ['IN_PROGRESS', '进行中'], ['DONE', '已完成'], ['SKIPPED', '已跳过']
  ];

  function planMoney(v) {
    return Number(v || 0).toFixed(2);
  }

  function planStatusTag(s) {
    const map = {
      DRAFT: ['草稿', 'tag-amber'], ACTIVE: ['进行中', 'tag-blue'],
      COMPLETED: ['已完成', 'tag-green'], CANCELLED: ['已取消', 'tag-gray'],
      PENDING: ['待收款', 'tag-amber'], PAID: ['已核销', 'tag-green'], WAIVED: ['已豁免', 'tag-gray']
    };
    const m = map[s] || [s || '—', 'tag-gray'];
    return `<span class="tag ${m[1]}">${esc(m[0])}</span>`;
  }

  async function loadPlans(force) {
    if (!force && !beginLoad('plans')) return;
    const body = document.getElementById('planBody');
    if (!body) return;
    body.innerHTML = '<tr><td colspan="9" class="empty">加载中…</td></tr>';
    try {
      await ensurePatients();
      const q = new URLSearchParams();
      if (cval('planPatient')) q.set('patientId', cval('planPatient'));
      if (cval('planStatus')) q.set('status', cval('planStatus'));
      const list = await api('/api/v1/clinic/plans?' + q.toString());
      const sel = document.getElementById('planPatient');
      const keep = sel.value;
      sel.innerHTML = '<option value="">全部患者</option>' + patientOptions();
      sel.value = keep;
      body.innerHTML = list.length ? list.map(function (p) {
        const canManage = has('clinic:plan:manage');
        let acts = `<button onclick="openPlanDetail('${p.id}')">查看</button>`;
        if (canManage && p.status === 'DRAFT') {
          acts += `<button onclick="openPlanModal('${p.id}')">编辑</button>`;
          acts += `<button onclick="planSetStatus('${p.id}','ACTIVE')">启用</button>`;
        }
        if (canManage && p.status === 'ACTIVE') {
          acts += `<button onclick="planSetStatus('${p.id}','COMPLETED')">完成</button>`;
        }
        if (canManage && (p.status === 'DRAFT' || p.status === 'ACTIVE')) {
          acts += `<button class="danger" onclick="planSetStatus('${p.id}','CANCELLED')">取消</button>`;
        }
        return '<tr>'
          + `<td><b>${esc(p.planNo)}</b></td>`
          + `<td>${esc(pname(p.clinicPatientId))}</td>`
          + `<td>${esc(p.title)}</td>`
          + `<td>${p.toothPositions ? p.toothPositions.split(',').map(function (c) {
              return `<span class="tooth-tag">${esc(c)}</span>`;
            }).join('') : '—'}</td>`
          + `<td>${planMoney(p.totalAmount)}</td>`
          + `<td>${planMoney(p.paidAmount)}</td>`
          + `<td>${esc(p.endDate || '—')}</td>`
          + `<td>${planStatusTag(p.status)}</td>`
          + `<td><div class="row-actions">${acts}</div></td></tr>`;
      }).join('') : '<tr><td colspan="9" class="empty">还没有方案，点右上角「新建方案」创建</td></tr>';
    } catch (e) {
      cFail(e);
      body.innerHTML = '<tr><td colspan="9" class="empty">加载失败</td></tr>';
    }
  }
  window.loadPlans = loadPlans;

  function planItemRowHtml(item) {
    const i = item || {};
    return '<div data-plan-item class="plan-row" style="display:grid;grid-template-columns:2fr 1fr 1fr 1fr auto;gap:8px;margin-bottom:8px">'
      + `<input class="pi-name" value="${esc(i.itemName || '')}" placeholder="处置项目，如种植体植入">`
      + `<input class="pi-tooth" value="${esc(i.toothCode || '')}" maxlength="12" placeholder="牙位 36，可用逗号">`
      + `<input class="pi-qty" type="number" min="0.01" step="0.01" value="${i.quantity || 1}">`
      + `<input class="pi-price" type="number" min="0" step="0.01" value="${i.unitPrice || 0}">`
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="this.closest(\'[data-plan-item]\').remove();refreshPlanTotals()">删除</button>'
      + '</div>';
  }

  function planStageHtml(stage) {
    const s = stage || {};
    const items = (s.items && s.items.length ? s.items : [null]).map(planItemRowHtml).join('');
    return '<div data-plan-stage class="card" style="margin-bottom:10px;padding:12px">'
      + '<div class="field-row">'
      + `<div class="field"><label>阶段名称 *</label><input class="ps-name" value="${esc(s.name || '')}" placeholder="如：一期植入"></div>`
      + `<div class="field"><label>计划日期</label><input class="ps-date" type="date" value="${esc(s.plannedDate || '')}"></div>`
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="this.closest(\'[data-plan-stage]\').remove();refreshPlanTotals()">删除阶段</button>'
      + '</div>'
      + '<div data-plan-items>' + items + '</div>'
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="addPlanItem(this)">+ 处置项目</button>'
      + '</div>';
  }

  function planPayRowHtml(pay) {
    const p = pay || {};
    return '<div data-plan-pay class="plan-row" style="display:grid;grid-template-columns:2fr 1fr 1fr auto;gap:8px;margin-bottom:8px">'
      + `<input class="pp-name" value="${esc(p.name || '')}" placeholder="如：定金 / 二期款 / 尾款">`
      + `<input class="pp-date" type="date" value="${esc(p.dueDate || '')}">`
      + `<input class="pp-amount" type="number" min="0.01" step="0.01" value="${p.amount || 0}">`
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="this.closest(\'[data-plan-pay]\').remove();refreshPlanTotals()">删除</button>'
      + '</div>';
  }

  window.addPlanStage = function () {
    document.getElementById('planStages').insertAdjacentHTML('beforeend', planStageHtml(null));
    refreshPlanTotals();
  };
  window.addPlanItem = function (btn) {
    btn.closest('[data-plan-stage]').querySelector('[data-plan-items]')
      .insertAdjacentHTML('beforeend', planItemRowHtml(null));
    refreshPlanTotals();
  };
  window.addPlanPay = function () {
    document.getElementById('planPays').insertAdjacentHTML('beforeend', planPayRowHtml(null));
    refreshPlanTotals();
  };

  window.refreshPlanTotals = function () {
    const el = document.getElementById('planTotals');
    if (!el) return;
    let total = 0, installments = 0;
    document.querySelectorAll('[data-plan-item]').forEach(function (row) {
      total += (Number(row.querySelector('.pi-qty').value) || 0) * (Number(row.querySelector('.pi-price').value) || 0);
    });
    document.querySelectorAll('[data-plan-pay]').forEach(function (row) {
      installments += Number(row.querySelector('.pp-amount').value) || 0;
    });
    const diff = Math.round((installments - total) * 100) / 100;
    el.innerHTML = `项目合计 <b>${total.toFixed(2)}</b>　分期合计 <b>${installments.toFixed(2)}</b>　`
      + (Math.abs(diff) < 0.005
        ? '<span class="tag tag-green">对账一致</span>'
        : `<span class="tag tag-red">差额 ${diff.toFixed(2)}，保存会被拒绝</span>`);
  };

  window.openPlanModal = async function (id) {
    await ensurePatients();
    let p = null;
    if (id) {
      try {
        const d = await api('/api/v1/clinic/plans/' + id);
        if (d.plan.status !== 'DRAFT') {
          cOk('已启用的方案不能改结构，已为你打开详情');
          return openPlanDetail(id);
        }
        p = d;
      } catch (e) { return cFail(e); }
    }
    const stages = p ? p.stages.map(function (s) {
      return { name: s.name, plannedDate: s.plannedDate, remark: s.remark,
        items: p.items.filter(function (i) { return i.stageId === s.id; }) };
    }) : [null];
    const pays = p ? p.payments : [null];
    const body = '<div id="planErr" class="login-error"></div>'
      + '<div class="section-title">方案信息</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>患者 *</label><select id="planPatientSel">'
      + '<option value="">请选择患者</option>' + patientOptions(p ? p.plan.clinicPatientId : null) + '</select></div>'
      + '<div class="field"><label>方案名称 *</label><input id="planTitle" value="' + esc(p ? p.plan.title : '') + '" placeholder="如：36 种植修复"></div>'
      + '</div>'
      + '<div class="field"><label>诊断 / 方案概述</label><input id="planDiagnosis" value="' + esc(p ? p.plan.diagnosis || '' : '') + '"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>主诊医生</label>' + doctorSelectHtml('planDoctor') + '</div>'
      + '<div class="field"><label>开始日期</label><input id="planStart" type="date" value="' + esc(p ? p.plan.startDate || '' : '') + '"></div>'
      + '<div class="field"><label>预计完成</label><input id="planEnd" type="date" value="' + esc(p ? p.plan.endDate || '' : '') + '"></div>'
      + '</div>'
      + '<div class="field"><label>备注</label><input id="planRemark" value="' + esc(p ? p.plan.remark || '' : '') + '"></div>'
      + '<div class="section-title">治疗阶段与处置项目</div>'
      + '<div id="planStages" oninput="refreshPlanTotals()" onchange="refreshPlanTotals()">'
      + stages.map(planStageHtml).join('') + '</div>'
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="addPlanStage()">+ 增加阶段</button>'
      + '<div class="section-title">分期收款计划</div>'
      + '<div id="planPays" oninput="refreshPlanTotals()" onchange="refreshPlanTotals()">'
      + pays.map(planPayRowHtml).join('') + '</div>'
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="addPlanPay()">+ 增加一期</button>'
      + '<div id="planTotals" style="margin-top:14px"></div>';
    openModal(id ? '编辑治疗计划（草稿）' : '新建治疗计划', body,
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + `<button class="btn btn-primary" onclick="submitPlan('${id || ''}')">保存方案</button>`);
    refreshPlanTotals();
    fillDoctorSelect('planDoctor', p ? p.plan.doctorName : '');
  };

  window.submitPlan = async function (id) {
    const stages = [];
    document.querySelectorAll('#planStages [data-plan-stage]').forEach(function (sec) {
      const items = [];
      sec.querySelectorAll('[data-plan-item]').forEach(function (row) {
        const name = row.querySelector('.pi-name').value.trim();
        if (!name) return;
        const raw = row.querySelector('.pi-tooth').value.trim();
        const codes = raw ? raw.split(/[,，\s]+/).filter(Boolean) : [''];
        codes.forEach(function (code) {
          items.push({
            itemName: name, toothCode: code,
            quantity: Number(row.querySelector('.pi-qty').value || 0),
            unitPrice: Number(row.querySelector('.pi-price').value || 0)
          });
        });
      });
      stages.push({
        name: sec.querySelector('.ps-name').value.trim(),
        plannedDate: sec.querySelector('.ps-date').value || null,
        items: items
      });
    });
    const payments = [];
    document.querySelectorAll('#planPays [data-plan-pay]').forEach(function (row) {
      payments.push({
        name: row.querySelector('.pp-name').value.trim(),
        dueDate: row.querySelector('.pp-date').value || null,
        amount: Number(row.querySelector('.pp-amount').value || 0)
      });
    });
    const body = {
      clinicPatientId: cval('planPatientSel') || null,
      title: cval('planTitle'),
      diagnosis: cval('planDiagnosis') || null,
      doctorName: cval('planDoctor') || null,
      startDate: cval('planStart') || null,
      endDate: cval('planEnd') || null,
      remark: cval('planRemark') || null,
      stages: stages, payments: payments
    };
    try {
      if (id) await api('/api/v1/clinic/plans/' + id, { method: 'PUT', body: body });
      else await api('/api/v1/clinic/plans', { method: 'POST', body: body });
      closeModal();
      cOk(id ? '方案已更新' : '方案已创建，启用后即可推进与核销');
      loadPlans(true);
    } catch (e) { modalError('planErr', e.message); }
  };

  window.openPlanDetail = async function (id) {
    let d;
    try { d = await api('/api/v1/clinic/plans/' + id); } catch (e) { return cFail(e); }
    PLAN_DETAIL = d;
    const p = d.plan;
    const canManage = has('clinic:plan:manage');
    let html = '<div id="planErr" class="login-error"></div>'
      + `<div class="section-title">${esc(p.planNo)} · ${esc(p.title)} ${planStatusTag(p.status)}</div>`
      + `<div>患者：<b>${esc(pname(p.clinicPatientId))}</b>　医生：${esc(p.doctorName || '—')}　`
      + `周期：${esc(p.startDate || '—')} → ${esc(p.endDate || '—')}</div>`
      + `<div style="margin-top:6px">总价 <b>${planMoney(p.totalAmount)}</b>　已收 <b>${planMoney(p.paidAmount)}</b>　患牙 ${esc(p.toothPositions || '—')}</div>`
      + (p.diagnosis ? `<div class="field-hint" style="margin-top:6px">${esc(p.diagnosis)}</div>` : '')
      + '<div class="section-title">治疗阶段</div>';

    d.stages.forEach(function (s) {
      const items = d.items.filter(function (i) { return i.stageId === s.id; });
      const stageStatus = PLAN_STAGE_STATUS.filter(function (x) { return x[0] === s.status; })[0];
      let selector = esc(stageStatus ? stageStatus[1] : s.status);
      if (canManage && p.status === 'ACTIVE') {
        selector = '<select onchange="planSetStageStatus(\'' + p.id + '\',\'' + s.id + '\',this.value)">'
          + PLAN_STAGE_STATUS.map(function (x) {
            return `<option value="${x[0]}"${x[0] === s.status ? ' selected' : ''}>${x[1]}</option>`;
          }).join('') + '</select>';
      }
      html += '<div class="card" style="margin-bottom:8px;padding:10px">'
        + `<div><b>${s.seq}. ${esc(s.name)}</b>　${selector}</div>`
        + '<div class="field-hint">' + (items.length ? items.map(function (i) {
          return `${esc(i.itemName)}${i.toothCode ? '（' + esc(i.toothCode) + '）' : ''} × ${i.quantity} @ ${planMoney(i.unitPrice)} = ${planMoney(i.amount)}`;
        }).join('；') : '没有处置项目') + '</div></div>';
    });

    html += '<div class="section-title">分期收款</div>';
    d.payments.forEach(function (pay) {
      let acts = '';
      if (canManage && p.status === 'ACTIVE') {
        if (pay.status === 'PENDING') {
          acts = `<button onclick="openPlanPayModal('${p.id}','${pay.id}','${p.clinicPatientId}')">核销</button>`
            + `<button onclick="openPlanWaiveModal('${p.id}','${pay.id}')">豁免</button>`;
        } else if (pay.status === 'PAID') {
          acts = `<button class="danger" onclick="planUnpay('${p.id}','${pay.id}')">撤销核销</button>`;
        }
      }
      html += '<div class="card" style="margin-bottom:8px;padding:10px;display:flex;justify-content:space-between;align-items:center">'
        + `<div><b>${pay.seq}. ${esc(pay.name)}</b>　${planMoney(pay.amount)}　`
        + `${esc(pay.dueDate || '未设日期')}　${planStatusTag(pay.status)}`
        + (pay.billId ? `<div class="field-hint">已核销收费单 ${esc(pay.billId)}</div>` : '')
        + (pay.remark ? `<div class="field-hint">${esc(pay.remark)}</div>` : '')
        + '</div><div class="row-actions">' + acts + '</div></div>';
    });

    let foot = '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>';
    if (canManage && p.status === 'DRAFT') {
      foot += `<button class="btn btn-primary" onclick="planSetStatus('${p.id}','ACTIVE')">启用方案</button>`;
    } else if (canManage && p.status === 'ACTIVE') {
      foot += `<button class="btn btn-primary" onclick="planSetStatus('${p.id}','COMPLETED')">完成方案</button>`;
    }
    openModal('治疗计划详情', html, foot);
  };

  window.planSetStatus = async function (id, status) {
    if ((status === 'CANCELLED' || status === 'COMPLETED') && !confirm('确认将方案改为「' + planStatusText(status) + '」？')) return;
    try {
      await api('/api/v1/clinic/plans/' + id + '/status', { method: 'POST', body: { status: status } });
      closeModal(); cOk('方案状态已更新'); loadPlans(true);
    } catch (e) { cFail(e); modalError('planErr', e.message); }
  };

  window.planSetStageStatus = async function (planId, stageId, status) {
    try {
      await api(`/api/v1/clinic/plans/${planId}/stages/${stageId}/status`,
        { method: 'POST', body: { status: status } });
      await openPlanDetail(planId);
    } catch (e) { modalError('planErr', e.message); }
  };

  window.openPlanPayModal = async function (planId, paymentId, patientId) {
    let bills = [];
    try {
      bills = await api('/api/v1/clinic/bills?patientId=' + patientId);
    } catch (e) { return cFail(e); }
    const options = bills.filter(function (b) { return b.status !== 'VOID' && Number(b.paidAmount) > 0; })
      .map(function (b) {
        return `<option value="${b.id}">${esc(b.billNo)} · 已收 ${planMoney(b.paidAmount)} · ${esc(billStatusText(b.status))}</option>`;
      }).join('');
    openModal('核销分期到收费单', '<div id="planErr" class="login-error"></div>'
      + '<div class="field"><label>选择收费单 *</label><select id="planBill">'
      + (options || '<option value="">该患者暂无已收款的收费单</option>') + '</select></div>'
      + '<div class="field-hint">核销金额以本方案分期金额为准；同一收费单可分摊多期，但不能超过其已收金额。</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + `<button class="btn btn-primary" onclick="planConfirmPay('${planId}','${paymentId}')">确认核销</button>`);
  };

  window.planConfirmPay = async function (planId, paymentId) {
    const billId = cval('planBill');
    if (!billId) return modalError('planErr', '请先选择收费单');
    try {
      await api(`/api/v1/clinic/plans/${planId}/payments/${paymentId}/pay`,
        { method: 'POST', body: { billId: billId } });
      closeModal(); cOk('分期已核销'); await openPlanDetail(planId); loadPlans(true);
    } catch (e) { modalError('planErr', e.message); }
  };

  window.planUnpay = async function (planId, paymentId) {
    if (!confirm('撤销后该期回到待收款，方案已收金额会同步回落。确认撤销？')) return;
    try {
      await api(`/api/v1/clinic/plans/${planId}/payments/${paymentId}/unpay`, { method: 'POST' });
      cOk('已撤销核销'); await openPlanDetail(planId); loadPlans(true);
    } catch (e) { cFail(e); modalError('planErr', e.message); }
  };

  window.openPlanWaiveModal = function (planId, paymentId) {
    openModal('豁免这一期', '<div id="planErr" class="login-error"></div>'
      + '<div class="field"><label>豁免原因 *</label><input id="planWaiveReason" placeholder="如：老客户减免 / 疗程调整"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + `<button class="btn btn-primary" onclick="planConfirmWaive('${planId}','${paymentId}')">确认豁免</button>`);
  };

  window.planConfirmWaive = async function (planId, paymentId) {
    const reason = cval('planWaiveReason');
    if (!reason) return modalError('planErr', '请填写豁免原因');
    try {
      await api(`/api/v1/clinic/plans/${planId}/payments/${paymentId}/waive`,
        { method: 'POST', body: { reason: reason } });
      closeModal(); cOk('该期已豁免'); await openPlanDetail(planId); loadPlans(true);
    } catch (e) { modalError('planErr', e.message); }
  };

  // ==================== v44 会员等级 ====================
  // 等级按累计实收自动升级（只升不降）；折扣只给「建议值」，真正落单由收银确认，
  // 金额一旦落到账单就固化，后续改规则不影响历史单。

  function memberDiscountText(rate) {
    const r = Number(rate == null ? 1 : rate);
    if (r >= 1) return '无折扣';
    const tenths = Math.round(r * 100) / 10;
    return (Number.isInteger(tenths) ? tenths : tenths.toFixed(1)) + ' 折';
  }

  async function loadMembers(force) {
    if (!force && !beginLoad('members')) return;
    const body = document.getElementById('memberRulesBody');
    if (!body) return;
    try {
      await ensurePatients();
      const sel = document.getElementById('memberPatient');
      if (sel) {
        const keep = sel.value;
        sel.innerHTML = '<option value="">选择患者</option>' + patientOptions();
        sel.value = keep;
      }
      const rules = await api('/api/v1/clinic/members/rules') || [];
      body.innerHTML = rules.length ? rules.map(memberRuleRow).join('')
        : '<tr><td colspan="7" class="empty">还没有会员规则，点右上角「新增等级」</td></tr>';
    } catch (e) {
      body.innerHTML = '<tr><td colspan="7" class="empty">' + esc(e.message || '加载失败') + '</td></tr>';
    }
  }

  function memberRuleRow(r) {
    const manage = has('clinic:member:manage');
    let acts = manage ? `<button onclick="openMemberRuleModal('${r.id}')">编辑</button>` : '';
    if (manage && r.status === 1) {
      acts += `<button class="danger" onclick="disableMemberRule('${r.id}')">停用</button>`;
    }
    return '<tr>'
      + '<td><b>' + esc(r.levelName) + '</b></td>'
      + '<td>' + esc(r.levelCode) + '</td>'
      + '<td class="num">' + Number(r.thresholdAmount || 0).toFixed(2) + '</td>'
      + '<td class="num">' + memberDiscountText(r.discountRate) + '</td>'
      + '<td class="num">' + Number(r.pointsRate == null ? 1 : r.pointsRate).toFixed(2) + ' 倍</td>'
      + '<td>' + (r.status === 1 ? '<span class="tag tag-green">启用</span>'
        : '<span class="tag tag-gray">停用</span>') + '</td>'
      + '<td><div class="row-actions">' + (acts || '—') + '</div></td></tr>';
  }

  window.openMemberRuleModal = async function (id) {
    let rule = null;
    if (id) {
      const rules = await api('/api/v1/clinic/members/rules') || [];
      rule = rules.find(function (r) { return String(r.id) === String(id); });
    }
    const r = rule || {};
    const body = '<div id="memberErr" class="login-error"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>等级编码 *</label><input id="memberCode" value="'
      + esc(r.levelCode || '') + '" placeholder="如 PLATINUM（大写字母/数字/下划线）"></div>'
      + '<div class="field"><label>等级名称 *</label><input id="memberName" value="'
      + esc(r.levelName || '') + '" placeholder="如 铂金会员"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>累计实收门槛（元）</label><input id="memberThreshold" type="number"'
      + ' min="0" step="0.01" value="' + (r.thresholdAmount == null ? 0 : r.thresholdAmount) + '"></div>'
      + '<div class="field"><label>折扣率</label><input id="memberRate" type="number"'
      + ' min="0.01" max="1" step="0.01" value="' + (r.discountRate == null ? 1 : r.discountRate)
      + '" placeholder="0.9 = 9 折"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>积分倍率</label><input id="memberPoints" type="number" min="0.1"'
      + ' step="0.1" value="' + (r.pointsRate == null ? 1 : r.pointsRate) + '"></div>'
      + '<div class="field"><label>排序</label><input id="memberSort" type="number" step="1" value="'
      + (r.sortNo == null ? 0 : r.sortNo) + '"></div>'
      + '</div>'
      + '<div class="field"><label>备注</label><input id="memberRemark" value="' + esc(r.remark || '') + '"></div>'
      + '<div class="field-hint">折扣率填 0.9 表示 9 折；门槛含本数。改规则会按新门槛重算已有会员（只升不降）。</div>';
    openModal(id ? '编辑会员等级' : '新增会员等级', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + `<button class="btn btn-primary" onclick="submitMemberRule('${id || ''}')">保存</button>`);
  };

  window.submitMemberRule = async function (id) {
    const body = {
      levelCode: cval('memberCode'),
      levelName: cval('memberName'),
      thresholdAmount: Number(cval('memberThreshold') || 0),
      discountRate: Number(cval('memberRate') || 1),
      pointsRate: Number(cval('memberPoints') || 1),
      sortNo: Number(cval('memberSort') || 0),
      remark: cval('memberRemark') || null
    };
    try {
      if (id) await api('/api/v1/clinic/members/rules/' + id, { method: 'PUT', body: body });
      else await api('/api/v1/clinic/members/rules', { method: 'POST', body: body });
      closeModal();
      cOk(id ? '等级已更新' : '等级已新增');
      loadMembers(true);
    } catch (e) { modalError('memberErr', e.message); }
  };

  window.disableMemberRule = async function (id) {
    if (!confirm('停用后新患者不再升到该等级；已有会员的等级与历史折扣不受影响，确认停用？')) return;
    try {
      await api('/api/v1/clinic/members/rules/' + id + '/disable', { method: 'POST' });
      loadMembers(true);
    } catch (e) { cFail(e); }
  };

  window.memberLookup = async function () {
    const pid = cval('memberPatient');
    const box = document.getElementById('memberResult');
    if (!pid) return cOk('请先选择患者');
    const amount = cval('memberAmount');
    try {
      const p = await api('/api/v1/clinic/members/patients/' + pid
        + (amount ? '?amount=' + encodeURIComponent(amount) : ''));
      box.innerHTML = '<div style="line-height:1.9">'
        + '等级 <b>' + esc(p.levelName || '未评级') + '</b>（' + memberDiscountText(p.discountRate) + '）　'
        + '累计实收 <b>' + Number(p.totalSpent || 0).toFixed(2) + '</b> 元'
        + (p.nextLevelName ? '　距「' + esc(p.nextLevelName) + '」还差 <b>'
          + Number(p.amountToNext || 0).toFixed(2) + '</b> 元' : '　已是最高等级')
        + (p.suggestedDiscount != null ? '<br>本次 ' + Number(p.amount || 0).toFixed(2)
          + ' 元建议优惠 <b>' + Number(p.suggestedDiscount).toFixed(2) + '</b> 元' : '')
        + '</div>';
    } catch (e) {
      box.innerHTML = '<span style="color:#dc2626">' + esc(e.message || '查询失败') + '</span>';
    }
  };

  window.loadMembers = loadMembers;

  // ==================== v43 分诊叫号 ====================
  // 队列就是 clinic_visit，号票由服务端统一分配。前端只负责叫号动作与展示，
  // 「同诊室只能有一位叫号中」「重复点击不跳号」这两条规则在服务端强制。

  const TRIAGE_STATUS = {
    WAITING: ['候诊', 'tag-amber'], CALLED: ['叫号中', 'tag-blue'],
    IN_TREATMENT: ['接诊中', 'tag-green'], SKIPPED: ['已过号', 'tag-gray'],
    DONE: ['已完成', 'tag-green'], CANCELLED: ['已取消', 'tag-gray']
  };
  const TRIAGE_PRIORITY = { NORMAL: '普通', URGENT: '紧急', VIP: 'VIP' };

  function triageTag(s) {
    const m = TRIAGE_STATUS[s] || [s || '—', 'tag-gray'];
    return '<span class="tag ' + m[1] + '">' + esc(m[0]) + '</span>';
  }

  function triagePriorityTag(p) {
    const label = TRIAGE_PRIORITY[p] || '普通';
    const cls = p === 'URGENT' ? 'tag-red' : (p === 'VIP' ? 'tag-amber' : 'tag-gray');
    return '<span class="tag ' + cls + '">' + esc(label) + '</span>';
  }

  async function loadTriage(force) {
    if (!force && !beginLoad('triage')) return;
    const now = document.getElementById('triageNow');
    const body = document.getElementById('triageBody');
    if (!now || !body) return;
    try {
      const b = await api('/api/v1/clinic/triage');
      now.innerHTML = triageNowHtml(b);
      if (!b.items || !b.items.length) {
        body.innerHTML = '<tr><td colspan="9" class="empty"><b>今天还没有患者到诊</b>'
          + '前台登记到诊后会自动入队并分配号票</td></tr>';
      } else {
        body.innerHTML = b.items.map(triageRowHtml).join('');
      }
      const hint = document.getElementById('triageHint');
      if (hint) {
        hint.textContent = '候诊 ' + b.waiting + ' · 叫号 ' + b.called + ' · 接诊 ' + b.treating
          + ' · 过号 ' + b.skipped + ' · 已完成 ' + b.done;
      }
    } catch (e) {
      now.innerHTML = '<div class="empty">' + esc(e.message || '队列加载失败') + '</div>';
      body.innerHTML = '';
    }
  }

  function triageNowHtml(b) {
    const cur = b.current;
    const next = b.next;
    let html = '<div class="section-title">当前叫号</div>';
    if (!cur) {
      html += '<div class="empty" style="padding:6px 0">还没开始叫号，点右上角「叫下一位」</div>';
    } else {
      html += '<div style="display:flex;align-items:baseline;gap:14px;flex-wrap:wrap">'
        + '<span style="font-size:34px;font-weight:700;color:var(--primary)">'
        + (cur.queueNo == null ? '—' : cur.queueNo) + ' 号</span>'
        + '<span style="font-size:18px;font-weight:600">' + esc(cur.patientName) + '</span>'
        + '<span class="field-hint">'
        + esc([cur.room, cur.doctorName].filter(Boolean).join(' · ') || '未指定诊室') + '</span>'
        + '<span class="field-hint">叫号于 ' + esc(cdate(cur.calledAt)) + '</span>'
        + '</div>';
    }
    if (next) {
      html += '<div class="field-hint" style="margin-top:10px">下一位：'
        + (next.queueNo == null ? '未入队' : next.queueNo + ' 号') + ' '
        + esc(next.patientName) + '（' + esc(TRIAGE_PRIORITY[next.priority] || '普通') + '）</div>';
    }
    return html;
  }

  function triageRowHtml(i) {
    const manage = has('clinic:triage:manage');
    let acts = '';
    if (manage) {
      if (!i.queueNo) {
        acts += `<button onclick="triageEnqueue('${i.visitId}')">补入队</button>`;
      }
      if (i.status === 'WAITING') {
        acts += `<button onclick="triageCall('${i.visitId}')">叫号</button>`;
        acts += `<button onclick="triageStatus('${i.visitId}','IN_TREATMENT')">接诊</button>`;
        acts += `<button onclick="triagePriority('${i.visitId}','URGENT')">转紧急</button>`;
        acts += `<button class="danger" onclick="triageStatus('${i.visitId}','CANCELLED')">取消</button>`;
      } else if (i.status === 'CALLED') {
        acts += `<button onclick="triageStatus('${i.visitId}','IN_TREATMENT')">接诊</button>`;
        acts += `<button onclick="triageStatus('${i.visitId}','SKIPPED')">过号</button>`;
        acts += `<button onclick="triagePriority('${i.visitId}','VIP')">转 VIP</button>`;
      } else if (i.status === 'SKIPPED') {
        acts += `<button onclick="triageStatus('${i.visitId}','CALLED')">重呼</button>`;
        acts += `<button class="danger" onclick="triageStatus('${i.visitId}','CANCELLED')">取消</button>`;
      } else if (i.status === 'IN_TREATMENT') {
        acts += `<button onclick="triageStatus('${i.visitId}','DONE')">完成</button>`;
      }
    }
    return '<tr>'
      + '<td><b>' + (i.queueNo == null ? '—' : i.queueNo) + '</b></td>'
      + '<td>' + esc(i.patientName) + (i.chartNo ? ' <span class="field-hint">' + esc(i.chartNo) + '</span>' : '') + '</td>'
      + '<td>' + esc(i.doctorName || '—') + '</td>'
      + '<td>' + esc(i.room || '—') + '</td>'
      + '<td>' + triagePriorityTag(i.priority) + '</td>'
      + '<td>' + triageTag(i.status)
      + (i.skipCount ? ' <span class="field-hint">过号 ' + i.skipCount + ' 次</span>' : '') + '</td>'
      + '<td>' + esc(cdate(i.checkInAt)) + '</td>'
      + '<td>' + esc(cdate(i.calledAt)) + '</td>'
      + '<td><div class="row-actions">' + (acts || '—') + '</div></td></tr>';
  }

  window.triageCallNext = async function () {
    try {
      const item = await api('/api/v1/clinic/triage/call-next', { method: 'POST' });
      if (!item) {
        cOk('队列已空，没有候诊患者');
      } else {
        cOk('请 ' + (item.queueNo == null ? '' : item.queueNo + ' 号 ') + item.patientName + ' 就诊');
      }
      loadTriage(true);
    } catch (e) { cFail(e); }
  };

  window.triageCall = async function (id) {
    try {
      const item = await api('/api/v1/clinic/triage/visits/' + id + '/status',
        { method: 'POST', body: { status: 'CALLED' } });
      cOk('已叫号：' + (item.queueNo == null ? '' : item.queueNo + ' 号 ') + item.patientName);
      loadTriage(true);
    } catch (e) { cFail(e); }
  };

  window.triageStatus = async function (id, status) {
    if (status === 'CANCELLED' && !confirm('取消后该患者不再出现在叫号队列里，确认取消？')) return;
    try {
      await api('/api/v1/clinic/triage/visits/' + id + '/status',
        { method: 'POST', body: { status: status } });
      loadTriage(true);
    } catch (e) { cFail(e); }
  };

  window.triagePriority = async function (id, priority) {
    try {
      await api('/api/v1/clinic/triage/visits/' + id + '/priority',
        { method: 'POST', body: { priority: priority } });
      cOk('已调整为' + (TRIAGE_PRIORITY[priority] || priority) + '，下次叫号优先');
      loadTriage(true);
    } catch (e) { cFail(e); }
  };

  window.triageEnqueue = async function (id) {
    try {
      const item = await api('/api/v1/clinic/triage/visits/' + id + '/enqueue', { method: 'POST' });
      cOk('已补入队：' + item.queueNo + ' 号');
      loadTriage(true);
    } catch (e) { cFail(e); }
  };

  window.loadTriage = loadTriage;

  // ==================== v42 处置单 ====================
  // 处置单 = 本次就诊「实际做了什么 + 该收多少钱」。金额与技耗拆分一律以服务端为准：
  // 前端只做本地预览，保存/收费时由后端重算并校验，避免价目调价或手填数字导致的错账。

  const TREAT_STATUS = {
    DRAFT: ['草稿', 'tag-gray'], CONFIRMED: ['已确认', 'tag-blue'],
    IN_PROGRESS: ['处置中', 'tag-amber'], COMPLETED: ['已完成', 'tag-green'],
    CHARGED: ['已收费', 'tag-green'], VOID: ['已作废', 'tag-gray']
  };

  function treatStatusTag(s) {
    const m = TREAT_STATUS[s] || [s || '—', 'tag-gray'];
    return '<span class="tag ' + m[1] + '">' + esc(m[0]) + '</span>';
  }

  function treatStatusText(s) {
    return (TREAT_STATUS[s] || [s || '—'])[0];
  }

  function treatMoney(v) { return Number(v || 0).toFixed(2); }

  function treatBillTag(s) {
    const map = {
      UNPAID: ['未收款', 'tag-red'], PARTIAL: ['部分收款', 'tag-amber'],
      PAID: ['已结清', 'tag-green'], REFUNDED: ['已退款', 'tag-blue'], VOID: ['已作废', 'tag-gray']
    };
    const m = map[s] || [s || '—', 'tag-gray'];
    return '<span class="tag ' + m[1] + '">' + esc(m[0]) + '</span>';
  }

  async function loadTreatmentOrders(force) {
    if (!force && !beginLoad('treatments')) return;
    const body = document.getElementById('treatBody');
    if (!body) return;
    body.innerHTML = '<tr><td colspan="9" class="empty">加载中…</td></tr>';
    try {
      await ensurePatients();
      const q = new URLSearchParams();
      if (cval('treatPatient')) q.set('patientId', cval('treatPatient'));
      if (cval('treatStatus')) q.set('status', cval('treatStatus'));
      const list = await api('/api/v1/clinic/treatment-orders?' + q.toString()) || [];
      const sel = document.getElementById('treatPatient');
      if (sel) {
        const keep = sel.value;
        sel.innerHTML = '<option value="">全部患者</option>' + patientOptions();
        sel.value = keep;
      }
      body.innerHTML = list.length ? list.map(treatRowHtml).join('')
        : '<tr><td colspan="9" class="empty"><b>还没有处置单</b>'
          + '点右上角「新建处置单」，把这次做了什么和该收多少钱一次记清</td></tr>';
    } catch (e) {
      body.innerHTML = '<tr><td colspan="9" class="empty">' + esc(e.message || '加载失败') + '</td></tr>';
    }
  }

  function treatRowHtml(o) {
    const canManage = has('clinic:treatment:manage');
    let acts = `<button onclick="openTreatmentOrderDetail('${o.id}')">查看</button>`;
    if (canManage) {
      if (o.status === 'DRAFT') {
        acts += `<button onclick="openTreatmentOrderModal('${o.id}')">编辑</button>`;
        acts += `<button onclick="treatSetStatus('${o.id}','CONFIRMED')">确认</button>`;
      } else if (o.status === 'CONFIRMED') {
        acts += `<button onclick="openTreatmentOrderModal('${o.id}')">编辑</button>`;
        acts += `<button onclick="treatSetStatus('${o.id}','IN_PROGRESS')">开始处置</button>`;
      } else if (o.status === 'IN_PROGRESS') {
        acts += `<button onclick="openTreatmentOrderModal('${o.id}')">编辑</button>`;
        acts += `<button onclick="treatSetStatus('${o.id}','COMPLETED')">完成</button>`;
      } else if (o.status === 'COMPLETED') {
        acts += `<button onclick="openTreatChargeModal('${o.id}')">收费</button>`;
      }
      if (o.status !== 'VOID') {
        acts += `<button class="danger" onclick="treatVoid('${o.id}')">作废</button>`;
      }
    }
    return '<tr>'
      + '<td><b>' + esc(o.orderNo) + '</b></td>'
      + '<td>' + esc(pname(o.clinicPatientId)) + '</td>'
      + '<td>' + esc(o.title || '—') + '</td>'
      + '<td class="num">' + treatMoney(o.totalAmount) + '</td>'
      + '<td class="num">' + treatMoney(o.techAmount) + '</td>'
      + '<td class="num">' + treatMoney(o.materialAmount) + '</td>'
      + '<td class="num">' + treatMoney(o.receivable) + '</td>'
      + '<td>' + treatStatusTag(o.status) + '</td>'
      + '<td><div class="row-actions">' + acts + '</div></td></tr>';
  }

  // ---- 开单 / 改单弹窗 ----

  window.loadTreatmentOrders = loadTreatmentOrders;

  function treatDatalistHtml() {
    const list = state.chargeItems || [];
    if (!list.length) return '';
    return '<datalist id="dl-treatItems">' + list.map(function (c) {
      return '<option value="' + esc(c.name) + '" data-id="' + esc(String(c.id)) + '"'
        + ' data-price="' + esc(String(c.outpatientPrice == null ? 0 : c.outpatientPrice)) + '"'
        + ' data-tech="' + esc(String(c.techFee == null ? 0 : c.techFee)) + '"'
        + ' data-mat="' + esc(String(c.materialFee == null ? 0 : c.materialFee)) + '"'
        + ' data-kind="' + esc(c.itemKind || '') + '"'
        + ' data-unit="' + esc(c.billingUnit || '') + '"></option>';
    }).join('') + '</datalist>';
  }

  function treatItemRowHtml(it) {
    it = it || {};
    const id = it.chargeItemId ? String(it.chargeItemId) : '';
    const price = it.unitPrice == null ? 0 : it.unitPrice;
    const locked = id ? ' readonly style="background:#f3f4f6" title="按价目表计价，单价不可修改"' : '';
    const lockedSplit = id ? ' readonly style="background:#f3f4f6" title="按价目拆分自动计算"' : '';
    return '<div data-treat-item class="treat-item-row"' + (id ? ' data-charge-item-id="' + esc(id) + '"' : '') + '>'
      + '<input class="ti-name" list="dl-treatItems" oninput="onTreatItemPick(this)"'
      + ' value="' + esc(it.itemName || '') + '" placeholder="输入或选择价目项目">'
      + '<input class="ti-tooth" value="' + esc(it.toothCode || '') + '" placeholder="牙位">'
      + '<input class="ti-qty" type="number" value="' + (it.quantity || 1) + '" min="0.01" step="0.01" placeholder="数量">'
      + '<input class="ti-price" type="number" value="' + price + '" min="0" step="0.01" placeholder="单价"' + locked + '>'
      + '<input class="ti-tech" type="number" min="0" step="0.01" placeholder="技术费"'
      + ' title="手工项可填本行技术费；引用价目时按价目拆分自动计算"'
      + (id ? '' : ' value="' + (it.techFee == null || it.techFee === '' ? '' : it.techFee) + '"') + lockedSplit + '>'
      + '<input class="ti-mat" type="number" min="0" step="0.01" placeholder="材料费"'
      + (id ? '' : ' value="' + (it.materialFee == null || it.materialFee === '' ? '' : it.materialFee) + '"') + lockedSplit + '>'
      + '<button type="button" class="rm" title="删除该行"'
      + ' onclick="this.closest(\'[data-treat-item]\').remove();refreshTreatPreview()">&times;</button>'
      + '</div>';
  }

  window.onTreatItemPick = function (input) {
    const row = input.closest('[data-treat-item]');
    if (!row) return;
    const name = input.value.trim();
    const options = document.querySelectorAll('#dl-treatItems option');
    let hit = null;
    for (let i = 0; i < options.length; i++) {
      if (options[i].value === name) { hit = options[i]; break; }
    }
    const price = row.querySelector('.ti-price');
    const tech = row.querySelector('.ti-tech');
    const mat = row.querySelector('.ti-mat');
    if (hit) {
      row.dataset.chargeItemId = hit.getAttribute('data-id') || '';
      price.value = hit.getAttribute('data-price') || '0';
      price.readOnly = true;
      price.style.background = '#f3f4f6';
      price.title = '按价目表计价，单价不可修改';
      // 引用价目后技耗由服务端按价目拆分，这里锁定输入避免两套数字打架
      [tech, mat].forEach(function (el) {
        el.value = '';
        el.readOnly = true;
        el.style.background = '#f3f4f6';
      });
    } else {
      delete row.dataset.chargeItemId;
      price.readOnly = false;
      price.style.background = '';
      price.title = '';
      [tech, mat].forEach(function (el) {
        el.readOnly = false;
        el.style.background = '';
      });
    }
    refreshTreatPreview();
  };

  function collectTreatItems() {
    const out = [];
    document.querySelectorAll('#treatItems [data-treat-item]').forEach(function (row) {
      const name = row.querySelector('.ti-name').value.trim();
      const chargeItemId = row.dataset.chargeItemId || null;
      if (!name && !chargeItemId) return;
      const item = {
        chargeItemId: chargeItemId,
        toothCode: row.querySelector('.ti-tooth').value.trim() || null,
        itemName: chargeItemId ? null : name,
        quantity: Number(row.querySelector('.ti-qty').value || 0),
        unitPrice: Number(row.querySelector('.ti-price').value || 0)
      };
      if (!chargeItemId) {
        const t = row.querySelector('.ti-tech').value;
        const m = row.querySelector('.ti-mat').value;
        if (t !== '') item.techFee = Number(t);
        if (m !== '') item.materialFee = Number(m);
      }
      out.push(item);
    });
    return out;
  }

  /** 本地金额预估：与后端口径一致（价目的技耗拆分 × 数量；手工项不填拆分则全额计技术费）。 */
  function treatLocalAmounts() {
    let total = 0, tech = 0, mat = 0;
    document.querySelectorAll('#treatItems [data-treat-item]').forEach(function (row) {
      const qty = Number(row.querySelector('.ti-qty').value || 0);
      const price = Number(row.querySelector('.ti-price').value || 0);
      const amount = Math.round(qty * price * 100) / 100;
      total += amount;
      const id = row.dataset.chargeItemId;
      if (id) {
        const opt = document.querySelector('#dl-treatItems option[data-id="' + id + '"]');
        const ut = opt ? Number(opt.getAttribute('data-tech') || 0) : 0;
        const um = opt ? Number(opt.getAttribute('data-mat') || 0) : 0;
        if (ut + um > 0 && Math.abs(ut + um - price) < 0.005) {
          tech += ut * qty;
          mat += um * qty;
        } else {
          tech += amount;
        }
      } else {
        const t = Number(row.querySelector('.ti-tech').value || 0);
        const m = Number(row.querySelector('.ti-mat').value || 0);
        if (t || m) { tech += t; mat += m; } else { tech += amount; }
      }
    });
    return { total: total, tech: tech, mat: mat };
  }

  window.refreshTreatPreview = function (server) {
    const el = document.getElementById('treatTotals');
    if (!el) return;
    let total, tech, mat;
    if (server) {
      total = Number(server.totalAmount || 0);
      tech = Number(server.techAmount || 0);
      mat = Number(server.materialAmount || 0);
    } else {
      const amounts = treatLocalAmounts();
      total = amounts.total;
      tech = amounts.tech;
      mat = amounts.mat;
    }
    const discount = Number(cval('treatDiscount') || 0);
    const receivable = Math.max(total - discount, 0);
    el.innerHTML = '合计 <b>' + treatMoney(total) + '</b>　技术费 <b>' + treatMoney(tech)
      + '</b>　材料费 <b>' + treatMoney(mat) + '</b>　应收 <b>' + treatMoney(receivable) + '</b>'
      + (server ? ' <span class="tag tag-green">服务端已核对</span>'
        : ' <span class="field-hint">本地预估，保存时以服务端为准</span>');
  };

  /** 选患者后按会员等级给建议折扣；只是建议，仍由前台确认后写进优惠金额。 */
  window.loadTreatMemberHint = async function () {
    const box = document.getElementById('treatMemberHint');
    if (!box) return;
    const pid = cval('treatPatientSel');
    if (!pid) { box.textContent = ''; return; }
    const amounts = treatLocalAmounts();
    try {
      const p = await api('/api/v1/clinic/members/patients/' + pid
        + (amounts.total > 0 ? '?amount=' + amounts.total.toFixed(2) : ''));
      if (!p.levelCode) { box.textContent = ''; return; }
      const suggest = Number(p.suggestedDiscount || 0);
      box.innerHTML = '会员 <b>' + esc(p.levelName) + '</b>（' + memberDiscountText(p.discountRate)
        + '）　累计实收 ' + Number(p.totalSpent || 0).toFixed(2) + ' 元'
        + (suggest > 0 ? '　建议优惠 <b>' + suggest.toFixed(2) + '</b> 元 '
          + `<button type="button" class="btn btn-ghost" onclick="applyMemberDiscount(${suggest})">应用</button>` : '');
    } catch (e) { box.textContent = ''; }
  };

  window.applyMemberDiscount = function (amount) {
    const el = document.getElementById('treatDiscount');
    if (!el) return;
    el.value = Number(amount).toFixed(2);
    refreshTreatPreview();
    loadTreatMemberHint();
  };

  window.addTreatItem = function () {
    const box = document.getElementById('treatItems');
    if (!box) return;
    box.insertAdjacentHTML('beforeend', treatItemRowHtml({}));
    refreshTreatPreview();
  };

  window.treatQuote = async function () {
    const items = collectTreatItems();
    if (!items.length) return modalError('treatErr', '请先添加至少一条处置明细');
    try {
      const q = await api('/api/v1/clinic/treatment-orders/quote', {
        method: 'POST',
        body: { discountAmount: Number(cval('treatDiscount') || 0), items: items }
      });
      refreshTreatPreview(q);
      modalError('treatErr', '');
    } catch (e) { modalError('treatErr', e.message); }
  };

  window.openTreatmentOrderModal = async function (id) {
    await ensurePatients();
    await ensureChargeItems();
    let d = null;
    if (id) {
      try {
        d = await api('/api/v1/clinic/treatment-orders/' + id);
        const o = d.order;
        if (o.status === 'COMPLETED' || o.status === 'VOID'
          || (o.status === 'CHARGED' && d.bill && d.bill.status !== 'VOID')) {
          cOk('该处置单已进入' + treatStatusText(o.status) + '，只能查看');
          return openTreatmentOrderDetail(id);
        }
      } catch (e) { return cFail(e); }
    }
    const o = d ? d.order : {};
    const rows = d ? d.records.map(function (r) {
      return {
        chargeItemId: r.chargeItemId, itemName: r.itemName, toothCode: r.toothCode,
        quantity: r.quantity, unitPrice: r.unitPrice,
        // 手工项带上原拆分，引用价目的行由服务端按价目重算
        techFee: r.chargeItemId ? null : r.techFee,
        materialFee: r.chargeItemId ? null : r.materialFee
      };
    }) : [{}];
    const body = '<div id="treatErr" class="login-error"></div>'
      + '<div class="section-title">单据信息</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>患者 *</label><select id="treatPatientSel" onchange="loadTreatMemberHint()">'
      + '<option value="">请选择患者</option>' + patientOptions(o.clinicPatientId) + '</select>'
      + '<div id="treatAllergy"></div></div>'
      + '<div class="field"><label>处置摘要</label><input id="treatTitle"'
      + ' value="' + esc(o.title || '') + '" placeholder="留空自动取前几个项目名"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>执行医生</label>' + doctorSelectHtml('treatDoctor') + '</div>'
      + '<div class="field"><label>优惠金额</label><input id="treatDiscount" type="number" min="0"'
      + ' step="0.01" value="' + (o.discountAmount == null ? 0 : o.discountAmount) + '"></div>'
      + '</div>'
      + '<div class="field"><label>备注</label><input id="treatRemark"'
      + ' value="' + esc(o.remark || '') + '"></div>'
      + '<div class="section-title">处置明细（技耗分离）</div>'
      + '<div class="field-hint">引用价目时按价目拆分技术费/材料费；手工项不填拆分则全额计入技术费，'
      + '填了就必须与「数量 × 单价」一致。</div>'
      + '<div class="treat-items-head"><span>项目</span><span>牙位</span><span>数量</span>'
      + '<span>单价</span><span>技术费</span><span>材料费</span><span></span></div>'
      + '<div id="treatItems" oninput="refreshTreatPreview()" onchange="refreshTreatPreview()">'
      + rows.map(treatItemRowHtml).join('') + '</div>'
      + '<button type="button" class="btn btn-ghost btn-sm" onclick="addTreatItem()">+ 增加一行</button>'
      + '<div id="treatTotals" style="margin-top:14px;font-size:13px"></div>'
      + '<div id="treatMemberHint" class="field-hint" style="margin-top:8px"></div>'
      + treatDatalistHtml();
    openModal(id ? '编辑处置单' : '新建处置单', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-ghost" onclick="treatQuote()">服务端报价</button>'
      + `<button class="btn btn-primary" onclick="submitTreatmentOrder('${id || ''}')">保存</button>`,
      'wide');
    refreshTreatPreview();
    loadTreatMemberHint();
    fillDoctorSelect('treatDoctor', o.doctorName || '');
    uxBindAllergyBanner('treatPatientSel', 'treatAllergy');
  };

  window.submitTreatmentOrder = async function (id) {
    if (uxAllergyGate()) return modalError('treatErr', uxAllergyGate());
    const items = collectTreatItems();
    if (!items.length) return modalError('treatErr', '请至少添加一条处置明细');
    const body = {
      clinicPatientId: cval('treatPatientSel') || null,
      title: cval('treatTitle') || null,
      doctorName: cval('treatDoctor') || null,
      discountAmount: Number(cval('treatDiscount') || 0),
      remark: cval('treatRemark') || null,
      items: items
    };
    try {
      if (id) await api('/api/v1/clinic/treatment-orders/' + id, { method: 'PUT', body: body });
      else await api('/api/v1/clinic/treatment-orders', { method: 'POST', body: body });
      closeModal();
      cOk(id ? '处置单已更新' : '处置单已创建，确认后即可开始处置');
      loadTreatmentOrders(true);
    } catch (e) { modalError('treatErr', e.message); }
  };

  // ---- 详情 ----

  window.openTreatmentOrderDetail = async function (id) {
    await ensurePatients();
    let d;
    try { d = await api('/api/v1/clinic/treatment-orders/' + id); } catch (e) { return cFail(e); }
    const o = d.order;
    const canManage = has('clinic:treatment:manage');
    let html = '<div id="treatErr" class="login-error"></div>'
      + `<div class="section-title">${esc(o.orderNo)} · ${esc(o.title || '处置单')} ${treatStatusTag(o.status)}</div>`
      + `<div>患者：<b>${esc(pname(o.clinicPatientId))}</b>　医生：${esc(o.doctorName || '—')}　`
      + `创建：${esc(cdate(o.createdAt))}</div>`
      + `<div style="margin-top:6px">合计 <b>${treatMoney(o.totalAmount)}</b>　`
      + `技术费 <b>${treatMoney(o.techAmount)}</b>　材料费 <b>${treatMoney(o.materialAmount)}</b>　`
      + `优惠 ${treatMoney(o.discountAmount)}　应收 <b>${treatMoney(o.receivable)}</b></div>`
      + (o.remark ? `<div class="field-hint" style="margin-top:6px">${esc(o.remark)}</div>` : '')
      + '<div class="section-title">处置明细</div>'
      + '<div class="tbl-wrap"><table class="compact"><thead><tr><th>牙位</th><th>项目</th>'
      + '<th>类型</th><th class="num">数量</th><th class="num">单价</th><th class="num">技术费</th>'
      + '<th class="num">材料费</th><th class="num">金额</th><th>执行时间</th></tr></thead><tbody>'
      + (d.records.length ? d.records.map(function (r) {
        return '<tr><td>' + esc(r.toothCode || '—') + '</td>'
          + '<td>' + esc(r.itemName) + '</td>'
          + '<td>' + esc(treatKindText(r.itemKind)) + '</td>'
          + '<td class="num">' + r.quantity + '</td>'
          + '<td class="num">' + treatMoney(r.unitPrice) + '</td>'
          + '<td class="num">' + treatMoney(r.techFee) + '</td>'
          + '<td class="num">' + treatMoney(r.materialFee) + '</td>'
          + '<td class="num">' + treatMoney(r.amount) + '</td>'
          + '<td>' + esc(cdate(r.executedAt)) + '</td></tr>';
      }).join('') : '<tr><td colspan="9" class="empty">没有明细</td></tr>')
      + '</tbody></table></div>';
    if (d.bill) {
      html += '<div class="section-title">收费单</div>'
        + `<div>${esc(d.bill.billNo)}　${treatBillTag(d.bill.status)}　`
        + `应收 ${treatMoney(d.bill.receivable)}　已收 ${treatMoney(d.bill.paidAmount)}　`
        + `已退 ${treatMoney(d.bill.refundedAmount)}</div>`
        + '<div class="field-hint">账单作废后可回到「已完成」重收；已收款的账单需先退款再作废。</div>';
    }
    let foot = '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>';
    if (canManage) {
      if (o.status === 'DRAFT') foot += `<button class="btn btn-primary" onclick="treatSetStatus('${o.id}','CONFIRMED')">确认</button>`;
      if (o.status === 'CONFIRMED') foot += `<button class="btn btn-primary" onclick="treatSetStatus('${o.id}','IN_PROGRESS')">开始处置</button>`;
      if (o.status === 'IN_PROGRESS') foot += `<button class="btn btn-primary" onclick="treatSetStatus('${o.id}','COMPLETED')">完成处置</button>`;
      if (o.status === 'COMPLETED') foot += `<button class="btn btn-primary" onclick="openTreatChargeModal('${o.id}')">收费</button>`;
      if (o.status !== 'VOID') foot += `<button class="btn btn-ghost" onclick="treatVoid('${o.id}')">作废</button>`;
    }
    openModal('处置单详情', html, foot, 'wide');
  };

  function treatKindText(k) {
    const map = { SERVICE: '诊疗', TECH: '技工', MATERIAL: '耗材' };
    return map[k] || k || '—';
  }

  window.treatSetStatus = async function (id, status) {
    if (status === 'COMPLETED' && !confirm('确认本次处置已完成？完成后明细将锁定，只能收费或作废。')) return;
    try {
      await api('/api/v1/clinic/treatment-orders/' + id + '/status',
        { method: 'POST', body: { status: status } });
      closeModal();
      cOk('状态已更新为「' + treatStatusText(status) + '」');
      loadTreatmentOrders(true);
    } catch (e) { cFail(e); modalError('treatErr', e.message); }
  };

  window.treatVoid = async function (id) {
    if (!confirm('作废只改状态、不删数据，确认作废这张处置单？')) return;
    try {
      await api('/api/v1/clinic/treatment-orders/' + id + '/void', { method: 'POST' });
      closeModal(); cOk('处置单已作废'); loadTreatmentOrders(true);
    } catch (e) { cFail(e); modalError('treatErr', e.message); }
  };

  // ---- 收费 ----

  window.openTreatChargeModal = async function (id) {
    let d;
    try { d = await api('/api/v1/clinic/treatment-orders/' + id); } catch (e) { return cFail(e); }
    const o = d.order;
    openModal('处置单收费', '<div id="treatErr" class="login-error"></div>'
      + `<div>患者：<b>${esc(pname(o.clinicPatientId))}</b>　合计 ${treatMoney(o.totalAmount)}　`
      + `技术费 ${treatMoney(o.techAmount)} / 材料费 ${treatMoney(o.materialAmount)}</div>`
      + '<div class="field-row" style="margin-top:10px">'
      + '<div class="field"><label>优惠金额</label><input id="treatChargeDiscount" type="number"'
      + ' min="0" step="0.01" value="' + (o.discountAmount == null ? 0 : o.discountAmount) + '"></div>'
      + '<div class="field"><label>代金券码（可选）</label><input id="treatChargeCoupon"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>使用积分（可选）</label><input id="treatChargePoints" type="number" min="0" step="1"></div>'
      + '<div class="field"><label>备注</label><input id="treatChargeRemark" placeholder="默认记处置单号"></div>'
      + '</div>'
      + '<div class="field-hint">确认后金额固化并生成收费单；重复点击不会重复收费。'
      + '需要改结构时先退款并作废收费单，再回来重收。</div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + `<button class="btn btn-primary" onclick="treatConfirmCharge('${id}')">确认收费</button>`);
  };

  window.treatConfirmCharge = async function (id) {
    const body = { discountAmount: Number(cval('treatChargeDiscount') || 0) };
    if (cval('treatChargeCoupon')) body.couponCode = cval('treatChargeCoupon');
    if (cval('treatChargePoints')) body.pointsUsed = Number(cval('treatChargePoints'));
    if (cval('treatChargeRemark')) body.remark = cval('treatChargeRemark');
    try {
      const r = await api('/api/v1/clinic/treatment-orders/' + id + '/charge',
        { method: 'POST', body: body });
      closeModal();
      cOk('已生成收费单 ' + r.bill.billNo + '，应收 ' + treatMoney(r.bill.receivable));
      loadTreatmentOrders(true);
    } catch (e) { modalError('treatErr', e.message); }
  };

  // ---------------- 患者档案 / 电子病历批量导入 ----------------
  const IMPORT_SPECS = {
    patients: {
      title: '批量导入患者档案',
      api: '/api/v1/clinic/patients/import',
      columns: ['姓名', '手机', '性别', '出生日期', '来源', '过敏史', '既往史', '标签', '备注'],
      keys: ['name', 'phone', 'sex', 'birthday', 'source', 'allergyHistory', 'pastHistory', 'tags', 'remark'],
      sample: '张三|13800138000|男|1990-05-12|朋友介绍|青霉素过敏|无|老患者|',
      hint: '姓名必填；手机填了必须是 11 位，已存在的手机号会跳过（不覆盖已有资料）；'
        + '性别可填 男/女/未知；日期用 yyyy-MM-dd；来源留空会自动标为「批量导入」。',
      headerHints: ['姓名'],
      reload: function () { loadPatients(true); }
    },
    records: {
      title: '批量导入电子病历',
      api: '/api/v1/clinic/records/import',
      columns: ['患者手机', '患者姓名', '就诊日期', '医生', '主诉', '诊断', '处置', '医嘱', '现病史', '口腔检查', '牙位'],
      keys: ['patientPhone', 'patientName', 'visitDate', 'doctorName', 'chiefComplaint',
        'diagnosis', 'treatment', 'advice', 'presentIllness', 'oralExam', 'toothCodes'],
      sample: '13800138000|张三|2026-12-01|王医生|左上后牙冷热痛 3 天|36 深龋|树脂充填|一周后复查|||36',
      hint: '按患者手机匹配已有档案，匹配不到或姓名对不上会报错（不会自动建档）；'
        + '牙位多个用空格或逗号分隔，如 36 37；导入为草稿，不含收费明细。',
      headerHints: ['患者手机', '患者姓名'],
      reload: function () { loadRecords(true); }
    }
  };

  /** 解析 CSV / Excel 粘贴(Tab) / 竖线文本，支持双引号包裹的逗号与换行。 */
  function parseImportText(text) {
    const lines = String(text || '').replace(/^\ufeff/, '').split(/\r?\n/);
    const first = lines.find(function (l) { return l.trim(); }) || '';
    const sep = first.indexOf('\t') >= 0 ? '\t' : (first.indexOf(',') >= 0 ? ',' : '|');
    const rows = [];
    let row = [], cur = '', quoted = false;
    const src = String(text || '').replace(/^\ufeff/, '');
    for (let i = 0; i < src.length; i++) {
      const ch = src[i];
      if (quoted) {
        if (ch === '"') {
          if (src[i + 1] === '"') { cur += '"'; i++; } else quoted = false;
        } else cur += ch;
      } else if (ch === '"') {
        quoted = true;
      } else if (ch === sep) {
        row.push(cur); cur = '';
      } else if (ch === '\n' || ch === '\r') {
        if (ch === '\r' && src[i + 1] === '\n') i++;
        row.push(cur); cur = '';
        if (row.some(function (c) { return c.trim(); })) rows.push(row);
        row = [];
      } else {
        cur += ch;
      }
    }
    row.push(cur);
    if (row.some(function (c) { return c.trim(); })) rows.push(row);
    return rows.map(function (r) { return r.map(function (c) { return c.trim(); }); });
  }

  function importCsvText(spec) {
    const cell = function (v) {
      return /[",\n\r]/.test(v) ? '"' + v.replace(/"/g, '""') + '"' : v;
    };
    return '\ufeff' + spec.columns.map(cell).join(',') + '\n'
      + spec.sample.split('|').map(cell).join(',') + '\n';
  }

  function importRows(spec, rows) {
    return rows.map(function (cells) {
      const o = {};
      spec.keys.forEach(function (k, i) { o[k] = cells[i] || ''; });
      return o;
    });
  }

  function renderImportResult(r, dryRun) {
    const box = document.getElementById('ciResult');
    if (!box) return;
    let html = '<div class="import-summary' + (r.skipped ? ' has-error' : '') + '">'
      + (dryRun ? '校验结果：' : '导入结果：')
      + '<b>' + r.created + '</b> 行' + (dryRun ? '可导入' : '已导入') + '，'
      + '<b>' + r.skipped + '</b> 行' + (dryRun ? '会被跳过' : '已跳过')
      + (dryRun && !r.skipped ? '。全部通过，可点「确认导入」。' : '')
      + '</div>';
    if (r.errors && r.errors.length) {
      html += '<div class="import-errors">' + r.errors.map(function (e) {
        return '<div><span class="import-row-no">第 ' + e.row + ' 行</span>'
          + esc(e.name || '') + '：' + esc(e.message) + '</div>';
      }).join('') + '</div>'
        + '<div class="field-hint" style="margin-top:6px">最多显示前 50 条错误；修正后重新校验即可。</div>';
    }
    box.innerHTML = html;
  }

  window.openClinicImport = function (kind) {
    const spec = IMPORT_SPECS[kind];
    if (!spec) return;
    state.importKind = kind;
    state.importChecked = false;
    const body = '<div id="ciErr" class="login-error"></div>'
      + '<div class="import-help">'
      + '<div>列顺序：<b>' + spec.columns.join(' / ') + '</b></div>'
      + '<div style="margin-top:6px">' + spec.hint + '</div>'
      + '<div style="margin-top:6px">可直接粘贴 Excel 表格、上传 CSV 文件，或用竖线分隔的文本；'
      + '首行表头会自动跳过。单次最多 200 行。</div></div>'
      + '<div class="field-row"><div class="field"><label>选择 CSV 文件</label>'
      + '<input id="ciFile" type="file" accept=".csv,.txt,text/csv,text/plain"'
      + ' onchange="clinicImportFile(this)"></div>'
      + '<div class="field"><label>&nbsp;</label>'
      + '<button type="button" class="btn btn-ghost" onclick="clinicImportTemplate()">下载 CSV 模板</button>'
      + '</div></div>'
      + '<div class="field"><label>导入内容（每行一条）</label>'
      + '<textarea id="ciText" rows="9" placeholder="' + esc(spec.sample) + '"'
      + ' oninput="state.importChecked=false"></textarea></div>'
      + '<div id="ciResult"></div>';
    openModal(spec.title, body,
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + '<button class="btn btn-ghost" onclick="clinicImportGo(true)">校验</button>'
      + '<button class="btn btn-primary" id="ciConfirm" onclick="clinicImportGo(false)">确认导入</button>');
  };

  window.clinicImportTemplate = function () {
    const spec = IMPORT_SPECS[state.importKind];
    if (!spec) return;
    const url = URL.createObjectURL(new Blob([importCsvText(spec)], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = spec.title + '模板.csv';
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
  };

  window.clinicImportFile = function (input) {
    const f = input.files && input.files[0];
    if (!f) return;
    const reader = new FileReader();
    reader.onload = function () {
      const el = document.getElementById('ciText');
      if (el) el.value = String(reader.result || '').replace(/^\ufeff/, '');
      state.importChecked = false;
    };
    reader.readAsText(f, 'UTF-8');
    input.value = '';
  };

  window.clinicImportGo = async function (dryRun) {
    const spec = IMPORT_SPECS[state.importKind];
    const textEl = document.getElementById('ciText');
    if (!spec || !textEl) return;
    const rows = parseImportText(textEl.value);
    if (!rows.length) { modalError('ciErr', '请先粘贴数据或选择 CSV 文件'); return; }
    const head = rows[0].join('');
    if (spec.headerHints.some(function (h) { return head.indexOf(h) >= 0; })) rows.shift();
    if (!rows.length) { modalError('ciErr', '只有表头，没有数据行'); return; }
    if (rows.length > 200) {
      modalError('ciErr', '单次最多 200 行，当前 ' + rows.length + ' 行，请分批导入');
      return;
    }
    // 强制「先校验后导入」：避免运营把整批脏数据直接写进库再逐条改
    if (!dryRun && !state.importChecked) {
      modalError('ciErr', '请先点「校验」确认数据无误，再执行导入');
      return;
    }
    modalError('ciErr', '');
    const box = document.getElementById('ciResult');
    if (box) box.innerHTML = '<div class="field-hint">'
      + (dryRun ? '正在校验…' : '正在导入，请勿关闭页面…') + '</div>';
    const btn = document.getElementById('ciConfirm');
    if (btn) btn.disabled = true;
    try {
      const payload = importRows(spec, rows);
      const r = await api(spec.api + '?dryRun=' + (dryRun ? 'true' : 'false'),
        { method: 'POST', body: payload });
      renderImportResult(r, dryRun);
      if (dryRun) {
        state.importChecked = true;
      } else {
        state.importChecked = false;
        // 新建患者后清缓存，否则病历/收费页的下拉还是旧名单
        CLINIC.patients = [];
        spec.reload();
        banner('info', '已导入 ' + r.created + ' 行'
          + (r.skipped ? '，跳过 ' + r.skipped + ' 行' : ''));
      }
    } catch (e) {
      modalError('ciErr', e.message);
      if (box) box.innerHTML = '';
    } finally {
      if (btn) btn.disabled = false;
    }
  };

  // ==================== v22 口腔专科检查与知情同意（借鉴单店版 DentOS） ====================
  const CLINIC_V22 = { templates: [] };

  async function fillPatientSelect(id, selected, placeholder) {
    await ensurePatients();
    const el = document.getElementById(id);
    if (el) el.innerHTML = '<option value="">' + esc(placeholder || '请选择患者') + '</option>'
      + patientOptions(selected);
  }

  async function loadOralExams() {
    try {
      // onchange 会回调到这里，而 fillPatientSelect 会重建整个 select。
      // 必须把当前选中值传回去，否则重建后 value 被重置为占位项，表现为“选了没反应”。
      const sel = document.getElementById('oePatient');
      await fillPatientSelect('oePatient', sel ? sel.value : '', '全部患者');
      const pid = cval('oePatient');
      const tooth = cval('oeTooth');
      const body = document.getElementById('oeBody');
      if (!body) return;
      // 默认「全部患者」：不传 patientId 即查询当前门店全部检查记录
      const q = new URLSearchParams();
      if (pid) q.set('patientId', pid);
      if (tooth) q.set('tooth', tooth);
      const list = await api('/api/v1/clinic/oral-exams?' + q.toString());
      body.innerHTML = list.length ? list.map(function (it) {
        const e = it.exam || {};
        const findings = it.findings || [];
        const detail = findings.map(function (f) {
          return esc(f.toothCode) + ' ' + esc(f.symptom)
            + (f.severity ? '（' + esc(f.severity) + '）' : '')
            + (f.suggestTime ? ' · ' + esc(f.suggestTime) : '');
        }).join('；');
        // 牙周风险读时计算、不落库：每次查看都按当前指标重算，历史记录不会带着旧分
        const risk = examRisk(findings);
        const lv = perioLevel(risk);
        const riskChip = lv
          ? '<span class="tag ' + lv.cls + '" title="牙周风险指数 ' + esc(risk) + '">'
            + esc(lv.text) + ' ' + esc(risk) + '</span> '
          : '';
        return '<tr><td>' + esc(pname(e.clinicPatientId)) + '</td>'
          + '<td>' + esc(e.examDate || '—') + '</td>'
          + '<td>' + esc(e.doctorName || '—') + '</td>'
          + '<td>' + esc(e.healthLevel || '—') + '</td>'
          + '<td>' + esc(e.nextFollowup || '—') + '</td>'
          + '<td>' + riskChip + esc(detail || '—') + '</td>'
          + '<td>' + esc(e.note || '—') + '</td>'
          + '<td><button onclick="openOralExamDetail(\'' + e.id + '\')">详情</button></td></tr>';
      }).join('') : '<tr><td colspan="8" class="empty">暂无口腔检查记录</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadOralExams = loadOralExams;

  window.openOralExamModal = async function () {
    try {
      const today = new Date().toISOString().slice(0, 10);
      const body = '<div id="oeErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="oeFormPatient"></select><div id="oeAllergy"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>检查日期 *</label><input id="oeDate" type="date" value="' + today + '"></div>'
        + '<div class="field"><label>口腔健康程度 *</label><select id="oeHealth">'
        + '<option value="良好">良好</option>'
        + '<option value="一般">一般</option><option value="不佳">不佳</option>'
        + '</select></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>医生</label>' + doctorSelectHtml('oeDoctor') + '</div>'
        + '<div class="field"><label>下次复查</label><input id="oeFollowup" type="date"></div></div>'
        + '<div class="field"><label>备注</label><input id="oeNote" placeholder="总体检查结论"></div>'
        + '<div class="card-title" style="margin-top:12px">逐牙发现（FDI 牙位）</div>'
        + '<div id="oeFindings"></div>'
        + '<button class="btn btn-ghost" type="button" onclick="addOralFindingRow()">+ 添加牙位</button>';
      openModal('新增口腔检查', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitOralExam()">保存检查</button>', 'mid');
      // 一进来先给一行空牙位：否则"逐牙发现"是一片空白，用户不知道这块要填什么
      addOralFindingRow();
      // 患者下拉必须在弹窗挂到 DOM 之后再填充：提前填 getElementById 拿到 null，
      // 下拉只剩空壳（这就是"新增口腔检查患者下拉为空"那个 bug 的根因，两边都改过，别又丢掉）
      await fillPatientSelect('oeFormPatient');
      fillDoctorSelect('oeDoctor', '');
      uxBindAllergyBanner('oeFormPatient', 'oeAllergy');
    } catch (e) { cFail(e); }
  };

  window.addOralFindingRow = function (row) {
    const box = document.getElementById('oeFindings');
    if (!box) return;
    const div = document.createElement('div');
    div.setAttribute('data-finding', '');
    div.className = 'finding-row';
    // 牙周五项：PD（袋深）/ 松动度 / 探诊出血 / 附着丧失 / 根分叉。
    // 只有填了这一组才计牙周风险，缺省留空即按未检查处理，不会把空值当 0 分。
    div.innerHTML = '<input class="f-tooth" placeholder="36" value="' + esc((row && row.toothCode) || '') + '">'
      + '<input class="f-symptom" placeholder="检查所见，如：深龋近髓" value="' + esc((row && row.symptom) || '') + '">'
      + '<select class="f-severity"><option value="">程度</option><option value="较轻">较轻</option>'
      + '<option value="中等">中等</option><option value="严重">严重</option></select>'
      + '<input class="f-suggest" placeholder="建议时间" value="' + esc((row && row.suggestTime) || '') + '">'
      + (has('clinic:oralexam:perio')
        ? '<span class="perio-group" title="牙周指标：不填按未检查处理，填了才计入风险指数">'
          + '<input class="f-pd" type="number" min="0" max="15" placeholder="PD"'
          + ' value="' + (row && row.pocketDepth != null ? esc(row.pocketDepth) : '') + '">'
          + '<input class="f-mob" type="number" min="0" max="3" placeholder="松动"'
          + ' value="' + (row && row.mobility != null ? esc(row.mobility) : '') + '">'
          + '<input class="f-bleed" type="number" min="0" max="1" placeholder="BOP"'
          + ' value="' + (row && row.bleeding != null ? esc(row.bleeding) : '') + '">'
          + '<input class="f-al" type="number" min="0" max="15" placeholder="附着"'
          + ' value="' + (row && row.attachmentLoss != null ? esc(row.attachmentLoss) : '') + '">'
          + '<input class="f-fur" type="number" min="0" max="3" placeholder="根分叉"'
          + ' value="' + (row && row.furcation != null ? esc(row.furcation) : '') + '">'
          + '</span>'
        // 无牙周权限时整组不渲染：不然填完才发现 403，白填一遍
        : '<span class="subtitle" title="需要「牙周检查记录」权限">牙周指标无权限</span>')
      // 加错一行要能删掉，否则只能关掉弹窗重填
      + '<button type="button" class="finding-del" title="删除这一行"'
      + ' onclick="this.parentNode.remove()">&times;</button>';
    const sev = div.querySelector('.f-severity');
    if (row && row.severity) sev.value = row.severity;
    box.appendChild(div);
  };

  /** 牙周风险分 → 等级文案；与后端 PerioRisk.level 同一口径（≥60 高危 / ≥30 中危 / 低危） */
  function perioLevel(score) {
    if (score == null) return null;
    if (score >= 60) return { text: '牙周高危', cls: 'tag-red' };
    if (score >= 30) return { text: '牙周中危', cls: 'tag-amber' };
    return { text: '牙周低危', cls: 'tag-green' };
  }

  /** 从逐牙发现里取最高风险分：整次检查的风险等级按最重的那颗牙算 */
  function examRisk(findings) {
    let max = null;
    (findings || []).forEach(function (f) {
      if (f && f.perioRisk != null && (max == null || f.perioRisk > max)) max = f.perioRisk;
    });
    return max;
  }

  window.submitOralExam = async function () {
    try {
      if (uxAllergyGate()) { modalError('oeErr', uxAllergyGate()); return; }
      const patientId = cval('oeFormPatient');
      if (!patientId) { modalError('oeErr', '请选择患者'); return; }
      const findings = [];
      document.querySelectorAll('#oeFindings [data-finding]').forEach(function (r) {
        const tooth = String(r.querySelector('.f-tooth').value || '').trim();
        const symptom = String(r.querySelector('.f-symptom').value || '').trim();
        const perio = {};
        [['pocketDepth', '.f-pd'], ['mobility', '.f-mob'], ['bleeding', '.f-bleed'],
          ['attachmentLoss', '.f-al'], ['furcation', '.f-fur']].forEach(function (pair) {
            const el = r.querySelector(pair[1]);
            const v = el ? String(el.value || '').trim() : '';
            // 空即「未检查」，不能当 0 提交：0 在牙周口径里是正常值，会摊薄风险
            if (v !== '') perio[pair[0]] = Number(v);
          });
        const hasPerio = Object.keys(perio).length > 0;
        if (!tooth && !symptom && !hasPerio) return;
        findings.push(Object.assign({
          toothCode: tooth,
          symptom: symptom,
          severity: r.querySelector('.f-severity').value || null,
          suggestTime: String(r.querySelector('.f-suggest').value || '').trim() || null
        }, perio));
      });
      const q = new URLSearchParams({ patientId: patientId });
      await api('/api/v1/clinic/oral-exams?' + q.toString(), {
        method: 'POST',
        body: {
          examDate: cval('oeDate') || null,
          healthLevel: cval('oeHealth'),
          doctorName: cval('oeDoctor') || null,
          doctorId: doctorIdByName(cval('oeDoctor')),
          nextFollowup: cval('oeFollowup') || null,
          note: cval('oeNote') || null,
          findings: findings
        }
      });
      closeModal(); cOk('口腔检查已保存'); loadOralExams(true);
    } catch (e) { modalError('oeErr', e.message); }
  };

  window.openOralExamDetail = async function (id) {
    try {
      const d = await api('/api/v1/clinic/oral-exams/' + id);
      const e = d.exam || {};
      const findings = d.findings || [];
      const rows = findings.map(function (f) {
        const lv = perioLevel(f.perioRisk);
        return '<tr><td>' + esc(f.toothCode) + '</td><td>' + esc(f.symptom) + '</td>'
          + '<td>' + esc(f.severity || '—') + '</td><td>' + esc(f.suggestTime || '—') + '</td>'
          + '<td>' + (f.pocketDepth == null ? '—' : esc(f.pocketDepth)) + '</td>'
          + '<td>' + (f.mobility == null ? '—' : esc(f.mobility)) + '</td>'
          + '<td>' + (f.bleeding == null ? '—' : (f.bleeding ? '出血' : '不出血')) + '</td>'
          + '<td>' + (f.attachmentLoss == null ? '—' : esc(f.attachmentLoss)) + '</td>'
          + '<td>' + (f.furcation == null ? '—' : esc(f.furcation)) + '</td>'
          + '<td>' + (lv ? '<span class="tag ' + lv.cls + '">' + esc(f.perioRisk) + '</span>'
            : '<span class="subtitle">—</span>') + '</td>'
          + '<td>' + esc(f.note || '—') + '</td></tr>';
      }).join('');
      const risk = examRisk(findings);
      const lv = perioLevel(risk);
      openModal('口腔检查详情',
        '<div class="field"><label>检查日期</label><input value="' + esc(e.examDate || '') + '" disabled></div>'
        + '<div class="field"><label>健康程度</label><input value="' + esc(e.healthLevel || '') + '" disabled></div>'
        + '<div class="field"><label>牙周风险</label><div>'
        + (lv ? '<span class="tag ' + lv.cls + '">' + esc(lv.text) + ' ' + esc(risk) + ' 分</span>'
          + ' <span class="subtitle">按 PD / BOP / 松动 / 附着丧失 / 根分叉 综合计算，读时计算不落库</span>'
          : '<span class="subtitle">本次未记录牙周指标</span>') + '</div></div>'
        + '<div class="field"><label>备注</label><input value="' + esc(e.note || '') + '" disabled></div>'
        + '<div class="tbl-wrap"><table class="compact"><thead><tr><th>牙位</th><th>所见</th>'
        + '<th>程度</th><th>建议时间</th><th>PD</th><th>松动</th><th>BOP</th>'
        + '<th>附着丧失</th><th>根分叉</th><th>风险分</th><th>备注</th></tr></thead><tbody>'
        + (rows || '<tr><td colspan="11" class="empty">未记录逐牙发现</td></tr>') + '</tbody></table></div>',
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
    } catch (e) { cFail(e); }
  };

  // ==================== v30 影像中心（迁移自智齿云影像模块） ====================
  const IM_TYPES = {
    PANORAMIC: '全景片', CEPH: '头颅侧位片', INTRAORAL: '口内照',
    PERIAPICAL: '根尖片', CBCT: 'CBCT', OTHER: '其他'
  };
  const IM = {
    study: null, annos: [], report: null, tool: '', pending: [],
    zoom: 1, rotate: 0, bright: 100, contrast: 100, baseW: 0, imageUrl: null,
    aiRows: []
  };

  function imTypeLabel(t) { return IM_TYPES[t] || t || '—'; }

  async function loadImaging() {
    try {
      // 与口腔检查同理：重建下拉前把当前选中值传回去，否则「选了没反应」
      const sel = document.getElementById('imPatient');
      await fillPatientSelect('imPatient', sel ? sel.value : '', '全部患者');
      const body = document.getElementById('imBody');
      if (!body) return;
      const q = new URLSearchParams();
      if (cval('imPatient')) q.set('patientId', cval('imPatient'));
      if (cval('imType')) q.set('type', cval('imType'));
      if (cval('imStatus')) q.set('status', cval('imStatus'));
      if (cval('imKeyword')) q.set('keyword', cval('imKeyword'));

      const stats = await api('/api/v1/clinic/imaging/stats');
      document.getElementById('imagingStats').innerHTML = [
        ['影像总数', stats.total], ['已出报告', stats.reported],
        ['待出报告', stats.waiting], ['本月新增', stats.monthNew]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');

      const list = await api('/api/v1/clinic/imaging/studies?' + q.toString());
      const canManage = has('imaging:manage');
      body.innerHTML = list.length ? list.map(function (s) {
        const st = s.reportFinal
          ? '<span class="tag tag-green">已出报告</span>'
          : '<span class="tag tag-blue">待出报告</span>';
        const acts = '<button onclick="openImagingViewer(\'' + s.id + '\')">阅片/报告</button>'
          + (canManage
            ? '<button class="danger" onclick="deleteImagingStudy(\'' + s.id + '\')">删除</button>'
            : '');
        return '<tr><td><img class="attach-thumb" data-im-thumb="' + s.attachmentId + '" alt=""></td>'
          + '<td><b>' + esc(s.patientName || '—') + '</b></td>'
          + '<td>' + esc(s.chartNo || '—') + '</td>'
          + '<td>' + esc(imTypeLabel(s.imageType)) + '</td>'
          + '<td>' + esc(s.shotDate || '—') + '</td>'
          + '<td>' + esc(s.bodyPart || '—') + '</td>'
          + '<td>' + esc(s.fileName || '—')
          + '<br><span style="color:var(--text-sub);font-size:11.5px">'
          + (s.sizeBytes ? fmtSize(s.sizeBytes) : '—') + '</span></td>'
          + '<td>' + st + (s.reportDoctor ? '<br><span style="color:var(--text-sub);font-size:11.5px">'
            + esc(s.reportDoctor) + '</span>' : '') + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="9" class="empty">还没有影像。点右上角「上传影像」把全景片、口内照归档进来。</td></tr>';
      imLoadThumbs(body);
    } catch (e) { cFail(e); }
  }
  window.loadImaging = loadImaging;

  /** 缩略图同样走鉴权接口取流，一次最多 12 张，避免列表页打出几十个请求 */
  function imLoadThumbs(box) {
    const headers = {};
    if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
    if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
    Array.prototype.slice.call(box.querySelectorAll('[data-im-thumb]'), 0, 12)
      .forEach(function (img) {
        const id = img.getAttribute('data-im-thumb');
        if (!id) { img.remove(); return; }
        fetch(API + '/api/v1/clinic/attachments/' + id + '/file', { headers: headers })
          .then(function (res) { return res.ok ? res.blob() : null; })
          .then(function (blob) {
            if (!blob) { img.remove(); return; }
            const url = URL.createObjectURL(blob);
            img.src = url;
            img.onload = function () { URL.revokeObjectURL(url); };
            img.onerror = function () { img.remove(); URL.revokeObjectURL(url); };
          })
          .catch(function () { img.remove(); });
      });
  }

  window.openImagingUploadModal = async function () {
    try {
      const today = new Date().toISOString().slice(0, 10);
      const typeOptions = Object.keys(IM_TYPES).map(function (k) {
        return '<option value="' + k + '"' + (k === 'PANORAMIC' ? ' selected' : '') + '>'
          + IM_TYPES[k] + '</option>';
      }).join('');
      const body = '<div id="imUpErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="imUpPatient"></select></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>影像类型 *</label><select id="imUpType">' + typeOptions + '</select></div>'
        + '<div class="field"><label>拍摄日期</label><input id="imUpDate" type="date" value="' + today + '"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>拍摄部位</label><input id="imUpPart" placeholder="如：全口 / 上颌 / 36 区"></div>'
        + '<div class="field"><label>设备</label><input id="imUpDevice" placeholder="如：Planmeca ProMax"></div>'
        + '</div>'
        + '<div class="field"><label>备注</label><input id="imUpRemark" placeholder="拍摄说明"></div>'
        + '<div class="field"><label>影像文件 *</label>'
        + '<input id="imUpFile" type="file" accept="image/*,.pdf,.dcm"></div>'
        + '<div class="field-hint">支持 JPG / PNG / WEBP / BMP / PDF / DICOM，单个文件不超过 20MB</div>';
      openModal('上传影像', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitImagingUpload()">上传并归档</button>', 'mid');
      // 弹窗挂到 DOM 后再填患者下拉，否则拿到 null，下拉只剩空壳
      await fillPatientSelect('imUpPatient');
    } catch (e) { cFail(e); }
  };

  window.submitImagingUpload = async function () {
    try {
      const patientId = cval('imUpPatient');
      if (!patientId) { modalError('imUpErr', '请选择患者'); return; }
      const input = document.getElementById('imUpFile');
      const file = input && input.files && input.files[0];
      if (!file) { modalError('imUpErr', '请选择要上传的影像文件'); return; }
      if (file.size > 20 * 1024 * 1024) {
        modalError('imUpErr', '文件超过 20MB，请压缩后重试');
        return;
      }
      const fd = new FormData();
      fd.append('file', file);
      fd.append('patientId', patientId);
      fd.append('type', cval('imUpType') || 'OTHER');
      if (cval('imUpDate')) fd.append('shotDate', cval('imUpDate'));
      if (cval('imUpPart')) fd.append('bodyPart', cval('imUpPart'));
      if (cval('imUpDevice')) fd.append('device', cval('imUpDevice'));
      if (cval('imUpRemark')) fd.append('remark', cval('imUpRemark'));
      modalError('imUpErr', '');
      await uploadApi('/api/v1/clinic/imaging/studies', fd);
      closeModal();
      cOk('影像已归档');
      loadImaging();
    } catch (e) { modalError('imUpErr', e.message); }
  };

  window.deleteImagingStudy = async function (id) {
    if (!window.confirm('删除后影像与检查单一起移入回收站（标注与报告留痕），确认删除？')) return;
    try {
      await api('/api/v1/clinic/imaging/studies/' + id, { method: 'DELETE' });
      cOk('影像已删除');
      loadImaging();
    } catch (e) { cFail(e); }
  };

  function imParseAnnos(rows) {
    return (rows || []).map(function (a) {
      let pts = [];
      try { pts = (JSON.parse(a.dataJson || '{}').points) || []; } catch (e) { pts = []; }
      return { annoType: a.annoType, label: a.label, color: a.color || '#f04438', points: pts };
    }).filter(function (a) { return a.points && a.points.length; });
  }

  window.openImagingViewer = async function (id) {
    try {
      if (IM.imageUrl) { URL.revokeObjectURL(IM.imageUrl); IM.imageUrl = null; }
      const d = await api('/api/v1/clinic/imaging/studies/' + id);
      IM.study = d.study;
      IM.annos = imParseAnnos(d.annotations);
      IM.report = d.report || {};
      IM.tool = ''; IM.pending = []; IM.zoom = 1; IM.rotate = 0;
      IM.bright = 100; IM.contrast = 100; IM.baseW = 0;
      const s = d.study;
      const r = IM.report;
      const canManage = has('imaging:manage');
      const body = '<div style="display:flex;gap:14px;align-items:stretch">'
        + '<div style="flex:1 1 auto;min-width:0">'
        + '<div class="field-hint" style="margin-bottom:6px">'
        + esc(s.patientName || '未知患者') + ' · ' + esc(s.chartNo || '无病历号')
        + ' · ' + esc(imTypeLabel(s.imageType)) + ' · ' + esc(s.shotDate || '—')
        + (s.bodyPart ? ' · ' + esc(s.bodyPart) : '')
        + (s.device ? ' · ' + esc(s.device) : '') + '</div>'
        + '<div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:8px;align-items:center">'
        + '<button type="button" class="btn btn-ghost" onclick="imZoom(-0.2)">缩小</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imZoom(0.2)">放大</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imRotate(-90)">左转</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imRotate(90)">右转</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imResetView()">复位</button>'
        + '<span class="filter-label">亮度</span>'
        + '<input type="range" min="30" max="200" value="100" style="width:90px"'
        + ' oninput="imSetFilter(\'bright\',this.value)">'
        + '<span class="filter-label">对比度</span>'
        + '<input type="range" min="30" max="200" value="100" style="width:90px"'
        + ' oninput="imSetFilter(\'contrast\',this.value)">'
        + '</div>'
        + '<div id="imStage" style="position:relative;height:58vh;overflow:auto;background:#0b1220;'
        + 'border-radius:8px;display:flex;align-items:center;justify-content:center">'
        + '<div id="imWrap" style="position:relative;display:inline-block">'
        + '<img id="imImage" alt="" style="display:block;width:100%;max-width:none">'
        + '<svg id="imOverlay" style="position:absolute;inset:0;width:100%;height:100%;pointer-events:none"></svg>'
        + '</div></div>'
        + '<div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:8px;align-items:center">'
        + '<span class="filter-label">标注</span>'
        + '<button type="button" class="btn btn-ghost" onclick="imPickTool(\'TEXT\')">文字</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imPickTool(\'DISTANCE\')">测距</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imPickTool(\'RECT\')">矩形</button>'
        + '<button type="button" class="btn btn-ghost" onclick="imPickTool(\'\')">退出标注</button>'
        + '<span class="field-hint" id="imToolHint" style="margin:0">选择工具后在片上点击</span>'
        + '</div>'
        + '</div>'
        + '<div style="flex:0 0 320px;max-width:320px;overflow:auto">'
        + '<div class="card-title" style="margin-top:0">诊断报告</div>'
        + '<div class="field"><label>报告医生</label><input id="imDoctor" value="'
        + esc(r.reportDoctor || '') + '"' + (canManage ? '' : ' disabled') + '></div>'
        + '<div class="field"><label>检查所见</label><textarea id="imFindings" rows="4"' + (canManage ? '' : ' disabled')
        + '>' + esc(r.findings || '') + '</textarea></div>'
        + '<div class="field"><label>诊断意见</label><textarea id="imConclusion" rows="4"' + (canManage ? '' : ' disabled')
        + '>' + esc(r.conclusion || '') + '</textarea></div>'
        + '<div class="field"><label>处理建议</label><textarea id="imSuggestion" rows="3"' + (canManage ? '' : ' disabled')
        + '>' + esc(r.suggestion || '') + '</textarea></div>'
        + '<div class="card-title" style="margin-top:12px">AI 辅助分析</div>'
        + '<div class="field-hint" id="imAiHint">AI 仅作辅助，最终以医生诊断为准；边车未接入时不生成结论。</div>'
        + (canManage ? '<div style="margin-top:6px"><button type="button" class="btn btn-ghost"'
          + ' onclick="imRunAi()">AI 推理</button></div>' : '')
        + '<div id="imAiList" style="margin-top:6px"></div>'
        + '<div class="card-title" style="margin-top:12px">标注（<span id="imAnnoCount">'
        + IM.annos.length + '</span> 条）</div>'
        + '<div id="imAnnoList"></div>'
        + (canManage ? '<button type="button" class="btn btn-ghost" style="margin-top:8px"'
          + ' onclick="imSaveAnnos()">保存标注</button>' : '')
        + '</div></div>';
      openModal('影像阅片 · ' + esc(s.patientName || '未知患者'), body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + '<button class="btn btn-ghost" onclick="imPrintReport()">打印报告</button>'
        + (canManage
          ? '<button class="btn btn-ghost" onclick="imSaveReport(false)">保存草稿</button>'
            + '<button class="btn btn-primary" onclick="imSaveReport(true)">定稿</button>'
          : ''), 'wide');

      document.getElementById('imWrap').onclick = imStageClick;
      imRenderAnnos();
      imRenderAnnoList();
      imLoadAi();

      const headers = {};
      if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
      if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
      const res = await fetch(API + '/api/v1/clinic/attachments/' + s.attachmentId + '/file', { headers: headers });
      if (!res.ok) throw new Error('影像文件加载失败（HTTP ' + res.status + '）');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      IM.imageUrl = url;
      const img = document.getElementById('imImage');
      if (!img) return;
      img.onload = function () { imFit(); };
      img.src = url;
    } catch (e) { cFail(e); }
  };

  function imFit() {
    const stage = document.getElementById('imStage');
    const img = document.getElementById('imImage');
    if (!stage || !img || !img.naturalWidth) return;
    const maxW = Math.max(160, stage.clientWidth - 18);
    const maxH = Math.max(160, stage.clientHeight - 18);
    const ratio = img.naturalWidth / img.naturalHeight;
    let w = maxW;
    let h = w / ratio;
    if (h > maxH) { h = maxH; w = h * ratio; }
    IM.baseW = w;
    imApplyZoom();
  }

  function imApplyZoom() {
    const wrap = document.getElementById('imWrap');
    if (!wrap || !IM.baseW) return;
    wrap.style.width = Math.round(IM.baseW * IM.zoom) + 'px';
  }

  window.imZoom = function (delta) {
    IM.zoom = Math.min(6, Math.max(0.2, IM.zoom + delta));
    imApplyZoom();
  };

  window.imRotate = function (deg) {
    IM.rotate = (IM.rotate + deg + 360) % 360;
    const wrap = document.getElementById('imWrap');
    if (wrap) wrap.style.transform = IM.rotate ? 'rotate(' + IM.rotate + 'deg)' : '';
    if (IM.tool && IM.rotate) {
      // 旋转后按包围盒取坐标会错位，标注期间先退出工具
      imPickTool('');
      cFail(new Error('已退出标注：旋转状态下坐标会偏移，请先复位再标注'));
    }
  };

  window.imResetView = function () {
    IM.zoom = 1; IM.rotate = 0; IM.bright = 100; IM.contrast = 100;
    const wrap = document.getElementById('imWrap');
    if (wrap) wrap.style.transform = '';
    const img = document.getElementById('imImage');
    if (img) img.style.filter = '';
    document.querySelectorAll('#imStage input[type="range"]').forEach(function (el) { el.value = 100; });
    imApplyZoom();
  };

  window.imSetFilter = function (key, value) {
    IM[key] = Number(value) || 100;
    const img = document.getElementById('imImage');
    if (img) {
      img.style.filter = 'brightness(' + IM.bright + '%) contrast(' + IM.contrast + '%)';
    }
  };

  window.imPickTool = function (tool) {
    IM.tool = tool || '';
    IM.pending = [];
    const hint = document.getElementById('imToolHint');
    const tips = { TEXT: '文字：在片上点击放置标注', DISTANCE: '测距：点击两个点量距离（像素）', RECT: '矩形：点击对角两点' };
    if (hint) hint.textContent = tips[IM.tool] || '选择工具后在片上点击';
    const wrap = document.getElementById('imWrap');
    if (wrap) wrap.style.cursor = IM.tool ? 'crosshair' : '';
    imRenderAnnos();
  };

  function imPct(v) { return (Math.max(0, Math.min(1, v)) * 100).toFixed(3) + '%'; }

  /** 标注坐标是 0~1 的相对位置，用百分比渲染：缩放、换分辨率都不跑位 */
  function imRenderAnnos() {
    const svg = document.getElementById('imOverlay');
    if (!svg) return;
    let html = '';
    const draw = IM.annos.map(function (a) {
      const c = a.color || '#f04438';
      const pts = a.points || [];
      if (!pts.length) return '';
      if (a.annoType === 'DISTANCE' && pts.length >= 2) {
        return '<line x1="' + imPct(pts[0].x) + '" y1="' + imPct(pts[0].y) + '" x2="'
          + imPct(pts[1].x) + '" y2="' + imPct(pts[1].y) + '" stroke="' + c + '" stroke-width="2"/>'
          + '<text x="' + imPct((pts[0].x + pts[1].x) / 2) + '" y="'
          + imPct((pts[0].y + pts[1].y) / 2) + '" fill="' + c + '" font-size="13">'
          + esc(a.label || '') + '</text>';
      }
      if (a.annoType === 'RECT' && pts.length >= 2) {
        const x = Math.min(pts[0].x, pts[1].x);
        const y = Math.min(pts[0].y, pts[1].y);
        const w = Math.abs(pts[0].x - pts[1].x);
        const h = Math.abs(pts[0].y - pts[1].y);
        return '<rect x="' + imPct(x) + '" y="' + imPct(y) + '" width="' + imPct(w) + '" height="'
          + imPct(h) + '" fill="none" stroke="' + c + '" stroke-width="2"/>'
          + (a.label ? '<text x="' + imPct(x) + '" y="' + imPct(y) + '" fill="' + c
            + '" font-size="13">' + esc(a.label) + '</text>' : '');
      }
      return '<circle cx="' + imPct(pts[0].x) + '" cy="' + imPct(pts[0].y) + '" r="3" fill="' + c + '"/>'
        + '<text x="' + imPct(pts[0].x) + '" y="' + imPct(pts[0].y) + '" fill="' + c
        + '" font-size="13" dx="6" dy="-6">' + esc(a.label || '') + '</text>';
    }).join('');
    IM.pending.forEach(function (p) {
      html += '<circle cx="' + imPct(p.x) + '" cy="' + imPct(p.y) + '" r="3" fill="#fbbf24"/>';
    });
    svg.innerHTML = draw + html;
  }

  function imRenderAnnoList() {
    const box = document.getElementById('imAnnoList');
    const cnt = document.getElementById('imAnnoCount');
    if (cnt) cnt.textContent = IM.annos.length;
    if (!box) return;
    box.innerHTML = IM.annos.length ? IM.annos.map(function (a, i) {
      const label = { TEXT: '文字', DISTANCE: '测距', RECT: '矩形' }[a.annoType] || a.annoType;
      return '<div class="field-hint" style="display:flex;justify-content:space-between;gap:8px">'
        + '<span>' + label + '：' + esc(a.label || '—') + '</span>'
        + (has('imaging:manage')
          ? '<a href="javascript:void(0)" onclick="imRemoveAnno(' + i + ')">删除</a>' : '')
        + '</div>';
    }).join('') : '<div class="field-hint">还没有标注</div>';
  }

  window.imRemoveAnno = function (index) {
    IM.annos.splice(index, 1);
    imRenderAnnos();
    imRenderAnnoList();
  };

  function imStageClick(ev) {
    if (!IM.tool || IM.rotate) return;
    const wrap = document.getElementById('imWrap');
    if (!wrap) return;
    const rect = wrap.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    const p = {
      x: Math.max(0, Math.min(1, (ev.clientX - rect.left) / rect.width)),
      y: Math.max(0, Math.min(1, (ev.clientY - rect.top) / rect.height))
    };
    if (IM.tool === 'TEXT') {
      const text = window.prompt('标注文字（如：36 牙根尖阴影）');
      if (!text) return;
      IM.annos.push({ annoType: 'TEXT', label: text, color: '#f04438', points: [p] });
      imRenderAnnos(); imRenderAnnoList();
      return;
    }
    IM.pending.push(p);
    imRenderAnnos();
    if (IM.pending.length < 2) return;
    const p1 = IM.pending[0];
    const p2 = IM.pending[1];
    const dist = Math.round(Math.hypot((p2.x - p1.x) * rect.width, (p2.y - p1.y) * rect.height));
    const label = IM.tool === 'DISTANCE'
      ? dist + ' px'
      : (window.prompt('矩形说明（可留空）', '') || '');
    IM.annos.push({ annoType: IM.tool, label: label, color: '#f04438', points: [p1, p2] });
    IM.pending = [];
    imRenderAnnos(); imRenderAnnoList();
  }

  window.imSaveAnnos = async function () {
    try {
      const annos = IM.annos.map(function (a) {
        return {
          annoType: a.annoType,
          label: a.label || null,
          color: a.color || '#f04438',
          dataJson: JSON.stringify({ points: a.points })
        };
      });
      await api('/api/v1/clinic/imaging/studies/' + IM.study.id + '/annotations',
        { method: 'PUT', body: { annos: annos } });
      cOk('标注已保存（' + annos.length + ' 条）');
    } catch (e) { cFail(e); }
  };

  window.imSaveReport = async function (finalize) {
    if (!IM.study) return;
    try {
      const payload = {
        findings: cval('imFindings') || null,
        conclusion: cval('imConclusion') || null,
        suggestion: cval('imSuggestion') || null,
        reportDoctor: cval('imDoctor') || null,
        finalized: !!finalize
      };
      if (finalize && !payload.conclusion) {
        cFail(new Error('定稿前必须填写诊断意见'));
        return;
      }
      const saved = await api('/api/v1/clinic/imaging/studies/' + IM.study.id + '/report',
        { method: 'PUT', body: payload });
      IM.report = saved || {};
      if (finalize) {
        closeModal();
        cOk('报告已定稿');
      } else {
        cOk('草稿已保存');
      }
      loadImaging();
    } catch (e) { cFail(e); }
  };

  window.imPrintReport = function () {
    if (!IM.study) return;
    const s = IM.study;
    const r = IM.report || {};
    const val = function (id) {
      const el = document.getElementById(id);
      return el ? String(el.value || '') : '';
    };
    const findings = val('imFindings') || r.findings || '';
    const conclusion = val('imConclusion') || r.conclusion || '';
    const suggestion = val('imSuggestion') || r.suggestion || '';
    const doctor = val('imDoctor') || r.reportDoctor || '';
    const escHtml = function (v) {
      return String(v == null ? '' : v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    };
    const win = window.open('', '_blank');
    if (!win) { cFail(new Error('浏览器拦截了新窗口，请允许弹窗后重试')); return; }
    const img = IM.imageUrl
      ? '<div style="text-align:center;margin:12px 0"><img src="' + IM.imageUrl
        + '" style="max-width:100%;max-height:420px"></div>' : '';
    win.document.write('<html><head><meta charset="utf-8"><title>影像诊断报告</title>'
      + '<style>body{font-family:"Microsoft YaHei",sans-serif;padding:28px;color:#111}'
      + 'h1{font-size:20px;text-align:center}table{width:100%;border-collapse:collapse;margin:10px 0}'
      + 'td{border:1px solid #999;padding:6px 8px;font-size:13px}'
      + '.sec{margin:14px 0}.sec h3{font-size:14px;margin:0 0 6px}'
      + '.sec p{font-size:13px;line-height:1.8;white-space:pre-wrap;margin:0;min-height:36px}'
      + '</style></head><body>'
      + '<h1>影像诊断报告</h1>'
      + '<table><tr><td>患者：' + escHtml(s.patientName || '—') + '</td>'
      + '<td>病历号：' + escHtml(s.chartNo || '—') + '</td></tr>'
      + '<tr><td>影像类型：' + escHtml(imTypeLabel(s.imageType)) + '</td>'
      + '<td>拍摄日期：' + escHtml(s.shotDate || '—') + '</td></tr>'
      + '<tr><td>拍摄部位：' + escHtml(s.bodyPart || '—') + '</td>'
      + '<td>报告医生：' + escHtml(doctor || '—') + '</td></tr></table>'
      + img
      + '<div class="sec"><h3>检查所见</h3><p>' + escHtml(findings) + '</p></div>'
      + '<div class="sec"><h3>诊断意见</h3><p>' + escHtml(conclusion) + '</p></div>'
      + '<div class="sec"><h3>处理建议</h3><p>' + escHtml(suggestion) + '</p></div>'
      + '<p style="text-align:right;font-size:12px;color:#666">打印时间：'
      + new Date().toLocaleString('zh-CN', { hour12: false }) + '</p>'
      + '</body></html>');
    win.document.close();
    win.focus();
    win.print();
  };

  // ==================== v46 影像 AI 推理与纠错（可选边车，未接入不影响人工阅片） ====================
  const IM_AI_STATUS = {
    PENDING: ['推理中', 'tag-blue'], SUCCESS: ['已完成', 'tag-green'],
    FAILED: ['失败', 'tag-red'], UNAVAILABLE: ['未接入', 'tag-gray']
  };
  const IM_AI_MODALITIES = ['PANORAMIC', 'CEPH', 'INTRAORAL', 'PERIAPICAL', 'CBCT', 'OTHER'];

  function imPrettyJson(text) {
    if (!text) return '';
    try { return JSON.stringify(JSON.parse(text), null, 2); } catch (e) { return String(text); }
  }

  async function imLoadAi() {
    const box = document.getElementById('imAiList');
    const hint = document.getElementById('imAiHint');
    if (!box || !IM.study) return;
    try {
      const st = await api('/api/v1/clinic/imaging/ai/status');
      if (hint) {
        hint.textContent = st && st.sidecarConfigured
          ? 'AI 结论仅供参考，最终以医生诊断为准；纠错只追加留痕。'
          : '影像 AI 边车未接入：人工阅片不受影响，发起推理会记录为「未接入」。';
      }
      IM.aiRows = await api('/api/v1/clinic/imaging/ai/studies/' + IM.study.id + '/inferences') || [];
      imRenderAi();
    } catch (e) {
      if (hint) hint.textContent = 'AI 记录加载失败：' + e.message;
    }
  }
  window.imLoadAi = imLoadAi;

  function imRenderAi() {
    const box = document.getElementById('imAiList');
    if (!box) return;
    const rows = IM.aiRows || [];
    if (!rows.length) {
      box.innerHTML = '<div class="field-hint">还没有 AI 推理记录。</div>';
      return;
    }
    const canManage = has('imaging:manage');
    const canExport = has('clinic:imaging:ai:export');
    box.innerHTML = rows.map(function (r) {
      const st = IM_AI_STATUS[r.status] || [r.status || '—', 'tag-gray'];
      const head = '<div style="display:flex;justify-content:space-between;gap:8px">'
        + '<span><b>' + esc(r.modelCode || '自动匹配') + '</b>'
        + (r.modelVersion ? ' · ' + esc(r.modelVersion) : '') + '</span>'
        + '<span class="tag ' + st[1] + '">' + esc(st[0]) + '</span></div>';
      const meta = '<div class="field-hint">' + esc(r.createdAt || '—')
        + (r.latencyMs != null ? ' · ' + esc(r.latencyMs) + ' ms' : '')
        + (r.confidence != null ? ' · 置信度 ' + esc(Number(r.confidence).toFixed(2)) : '')
        + (r.errorMessage ? ' · ' + esc(r.errorMessage) : '') + '</div>';
      const findings = r.findingsJson
        ? '<div class="field-hint" style="white-space:pre-wrap;word-break:break-all">'
          + esc(imPrettyJson(r.findingsJson)) + '</div>' : '';
      const acts = '<div class="row-actions" style="margin-top:2px">'
        + (canManage ? '<button type="button" onclick="imOpenCorrect(\'' + r.id + '\')">纠正</button>' : '')
        + '<button type="button" onclick="imShowCorrections(\'' + r.id + '\')">纠错记录</button>'
        + (r.status === 'SUCCESS' && canExport
          ? '<button type="button" onclick="imExportAi(\'' + r.id + '\')">导出样本</button>' : '')
        + '</div>';
      return '<div style="padding:8px 0;border-bottom:1px solid var(--border)">'
        + head + meta + findings + acts + '</div>';
    }).join('');
  }

  window.imRunAi = async function () {
    if (!IM.study) return;
    if (!window.confirm('对当前影像发起 AI 推理？边车未接入时会记录为「未接入」，不会生成结论。')) return;
    try {
      const r = await api('/api/v1/clinic/imaging/ai/studies/' + IM.study.id + '/infer', { method: 'POST' });
      if (r && r.status === 'SUCCESS') {
        cOk('AI 推理完成');
      } else {
        cFail(new Error((r && (r.errorMessage || r.errorCode)) || 'AI 推理未完成'));
      }
      imLoadAi();
    } catch (e) { cFail(e); }
  };

  window.imOpenCorrect = async function (inferenceId) {
    try {
      const row = (IM.aiRows || []).filter(function (r) {
        return String(r.id) === String(inferenceId);
      })[0];
      const history = await api('/api/v1/clinic/imaging/ai/inferences/' + inferenceId + '/corrections');
      const current = history && history.length
        ? history[history.length - 1].afterJson : (row ? row.findingsJson : '');
      const body = '<div id="imAiErr" class="login-error"></div>'
        + '<div class="field"><label>当前结论（JSON）</label>'
        + '<textarea id="imAiAfter" rows="10">' + esc(imPrettyJson(current)) + '</textarea></div>'
        + '<div class="field"><label>纠正原因</label>'
        + '<input id="imAiReason" placeholder="如：AI 误报，36 为已修复牙"></div>'
        + '<div class="field-hint">纠正只追加留痕，不会改写 AI 原始结论；导出训练集时取最近一次纠正。</div>';
      openModal('纠正 AI 结论', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="imSubmitCorrect(\'' + inferenceId + '\')">保存纠正</button>',
        'mid');
    } catch (e) { cFail(e); }
  };

  window.imSubmitCorrect = async function (inferenceId) {
    const after = cval('imAiAfter');
    if (!after) { modalError('imAiErr', '请填写纠正后的结论'); return; }
    try { JSON.parse(after); } catch (e) { modalError('imAiErr', '结论必须是合法 JSON'); return; }
    try {
      await api('/api/v1/clinic/imaging/ai/inferences/' + inferenceId + '/corrections',
        { method: 'POST', body: { afterJson: after, reason: cval('imAiReason') || null } });
      closeModal();
      cOk('纠正已记录');
      imLoadAi();
    } catch (e) { modalError('imAiErr', e.message); }
  };

  window.imShowCorrections = async function (inferenceId) {
    try {
      const rows = await api('/api/v1/clinic/imaging/ai/inferences/' + inferenceId + '/corrections') || [];
      const body = rows.length ? rows.map(function (c, i) {
        return '<div class="card-title" style="margin-top:' + (i ? '14px' : '0') + '">第 ' + (i + 1)
          + ' 次纠正 <span class="subtitle">' + esc(c.operator || '—') + ' · ' + esc(c.createdAt || '—')
          + '</span></div>'
          + (c.reason ? '<div class="field-hint">原因：' + esc(c.reason) + '</div>' : '')
          + '<div class="field-row"><div class="field"><label>纠正前</label>'
          + '<textarea rows="6" disabled>' + esc(imPrettyJson(c.beforeJson)) + '</textarea></div>'
          + '<div class="field"><label>纠正后</label>'
          + '<textarea rows="6" disabled>' + esc(imPrettyJson(c.afterJson)) + '</textarea></div></div>';
      }).join('') : '<div class="field-hint">还没有纠正记录。</div>';
      openModal('AI 纠错记录', body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'wide');
    } catch (e) { cFail(e); }
  };

  window.imExportAi = async function (inferenceId) {
    const note = window.prompt('导出说明（可留空）', 'v46 训练集');
    if (note === null) return;
    try {
      const rows = await api('/api/v1/clinic/imaging/ai/train-samples/export',
        { method: 'POST', body: { inferenceIds: [inferenceId], note: note || null } });
      cOk('已导出 ' + ((rows && rows.length) || 0) + ' 条训练样本快照');
    } catch (e) { cFail(e); }
  };

  window.openImagingAiModels = async function () {
    try {
      const st = await api('/api/v1/clinic/imaging/ai/status');
      const models = await api('/api/v1/clinic/imaging/ai/models') || [];
      const rows = models.map(function (m) {
        return '<tr><td><b>' + esc(m.modelCode) + '</b></td>'
          + '<td>' + esc(m.modelName || '—') + '</td>'
          + '<td>' + esc(m.version || '—') + '</td>'
          + '<td>' + esc(imTypeLabel(m.modality)) + '</td>'
          + '<td>' + esc(m.endpointPath || '/v1/infer') + '</td>'
          + '<td>' + (m.status === 1
            ? '<span class="tag tag-green">启用</span>' : '<span class="tag tag-gray">停用</span>') + '</td>'
          + '<td><div class="row-actions">' + (m.status === 1
            ? '<button class="danger" onclick="imDisableModel(\'' + m.id + '\')">停用</button>' : '')
          + '</div></td></tr>';
      }).join('');
      const modOptions = IM_AI_MODALITIES.map(function (k) {
        return '<option value="' + k + '"' + (k === 'PANORAMIC' ? ' selected' : '') + '>'
          + IM_TYPES[k] + '</option>';
      }).join('');
      const body = '<div class="field-hint">边车状态：'
        + (st && st.sidecarConfigured ? '已接入' : '未接入（推理记为「未接入」，人工阅片不受影响）') + '</div>'
        + '<div class="tbl-wrap"><table class="compact"><thead><tr><th>编码</th><th>名称</th><th>版本</th>'
        + '<th>模态</th><th>边车路径</th><th>状态</th><th>操作</th></tr></thead><tbody>'
        + (rows || '<tr><td colspan="7" class="empty">还没有登记模型</td></tr>')
        + '</tbody></table></div>'
        + '<div class="card-title" style="margin-top:14px">登记新模型</div>'
        + '<div id="imMErr" class="login-error"></div>'
        + '<div class="field-row"><div class="field"><label>模型编码 *</label>'
        + '<input id="imMCode" placeholder="PANO_CARIES"></div>'
        + '<div class="field"><label>版本 *</label><input id="imMVer" placeholder="1.0.0"></div></div>'
        + '<div class="field-row"><div class="field"><label>模型名称 *</label>'
        + '<input id="imMName" placeholder="全景片龋齿检测"></div>'
        + '<div class="field"><label>模态 *</label><select id="imMModality">' + modOptions + '</select></div></div>'
        + '<div class="field"><label>边车路径</label>'
        + '<input id="imMPath" placeholder="/v1/pano/caries（留空用 /v1/infer）"></div>'
        + '<div class="field"><label>阈值配置（JSON）</label>'
        + '<textarea id="imMConfig" rows="2" placeholder=\'{"threshold":0.3}\'></textarea></div>'
        + '<div class="field"><label>备注</label><input id="imMRemark"></div>'
        + '<div class="field-hint">模型文件与密钥在边车侧配置，业务库只存编码、版本与阈值。</div>';
      openModal('影像 AI 模型', body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + '<button class="btn btn-primary" onclick="imCreateModel()">登记模型</button>', 'wide');
    } catch (e) { cFail(e); }
  };

  window.imCreateModel = async function () {
    const code = cval('imMCode');
    const name = cval('imMName');
    const version = cval('imMVer');
    if (!code || !name || !version) { modalError('imMErr', '模型编码、名称与版本都不能为空'); return; }
    const config = cval('imMConfig');
    if (config) {
      try { JSON.parse(config); } catch (e) { modalError('imMErr', '阈值配置必须是合法 JSON'); return; }
    }
    try {
      await api('/api/v1/clinic/imaging/ai/models', {
        method: 'POST',
        body: {
          modelCode: code, modelName: name, version: version,
          modality: cval('imMModality') || 'PANORAMIC',
          endpointPath: cval('imMPath') || null,
          configJson: config || null,
          remark: cval('imMRemark') || null
        }
      });
      cOk('模型已登记');
      openImagingAiModels();
    } catch (e) { modalError('imMErr', e.message); }
  };

  window.imDisableModel = async function (id) {
    if (!window.confirm('停用后该模型不再参与推理，历史记录不受影响，确认停用？')) return;
    try {
      await api('/api/v1/clinic/imaging/ai/models/' + id + '/disable', { method: 'POST' });
      cOk('模型已停用');
      openImagingAiModels();
    } catch (e) { cFail(e); }
  };

  // ==================== v31 技工加工 / 义齿追踪（迁移自智齿云技加工模块） ====================
  const DT_STATUS = {
    ORDERED: '已下单', PROCESSING: '制作中', QC: '质检中', SHIPPING: '物流中',
    ARRIVED: '已到货', TRIED: '已试戴', COMPLETED: '已完成', CANCELLED: '已取消'
  };
  const DT_STATUS_TAG = {
    ORDERED: 'tag-blue', PROCESSING: 'tag-blue', QC: 'tag-blue', SHIPPING: 'tag-amber',
    ARRIVED: 'tag-amber', TRIED: 'tag-amber', COMPLETED: 'tag-green', CANCELLED: 'tag-gray'
  };
  /** 与后端状态机一一对应：前端只出合法按钮，避免用户点了才被拒 */
  const DT_FLOW = {
    ORDERED: [['PROCESSING', '开始制作'], ['CANCELLED', '取消']],
    PROCESSING: [['QC', '送质检'], ['CANCELLED', '取消']],
    QC: [['SHIPPING', '发货'], ['CANCELLED', '取消']],
    SHIPPING: [['ARRIVED', '到货登记']],
    ARRIVED: [['TRIED', '试戴登记'], ['COMPLETED', '完成']],
    TRIED: [['COMPLETED', '完成']]
  };
  const DT = { vendors: [], presets: [], orders: [] };

  // v41 生产节点：与后端 DentureService.STAGE_FLOW 严格一致，不可跳级
  const DT_STAGE = {
    ORDER_SENT: '已下单', RETURNED: '已回件', TRY_IN: '已试戴', REWORK: '返工中', DONE: '已完成'
  };
  const DT_STAGE_TAG = {
    ORDER_SENT: 'tag-blue', RETURNED: 'tag-amber', TRY_IN: 'tag-amber',
    REWORK: 'tag-red', DONE: 'tag-green'
  };
  /** 只出合法下一节点：前端不猜顺序，错了也会被后端拒 */
  const DT_STAGE_FLOW = {
    ORDER_SENT: ['RETURNED', 'REWORK'],
    RETURNED: ['TRY_IN', 'REWORK'],
    TRY_IN: ['DONE', 'REWORK'],
    REWORK: ['RETURNED'],
    DONE: []
  };

  function dtDatePlus(dateStr, days) {
    const d = new Date((dateStr || new Date().toISOString().slice(0, 10)) + 'T00:00:00');
    d.setDate(d.getDate() + Number(days || 0));
    return d.toISOString().slice(0, 10);
  }

  async function loadDenture() {
    try {
      const sel = document.getElementById('dtPatient');
      await fillPatientSelect('dtPatient', sel ? sel.value : '', '全部患者');
      const body = document.getElementById('dtBody');
      if (!body) return;

      const vendors = await api('/api/v1/clinic/denture/vendors');
      DT.vendors = vendors || [];
      const vsel = document.getElementById('dtVendor');
      if (vsel) {
        const cur = vsel.value;
        vsel.innerHTML = '<option value="">全部加工厂</option>' + DT.vendors.map(function (v) {
          return '<option value="' + v.id + '">' + esc(v.name)
            + (v.status === 0 ? '（停用）' : '') + '</option>';
        }).join('');
        vsel.value = cur;
      }

      const stats = await api('/api/v1/clinic/denture/stats');
      document.getElementById('dentureStats').innerHTML = [
        ['制作中', stats.processing], ['待到货', stats.arrived],
        ['已逾期', stats.overdue], ['本月完成', stats.monthCompleted],
        ['本月加工额', money(stats.monthAmount)]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');

      const q = new URLSearchParams();
      if (cval('dtPatient')) q.set('patientId', cval('dtPatient'));
      if (cval('dtStatus')) q.set('status', cval('dtStatus'));
      if (cval('dtVendor')) q.set('vendorId', cval('dtVendor'));
      if (cval('dtKeyword')) q.set('keyword', cval('dtKeyword'));
      const list = await api('/api/v1/clinic/denture/orders?' + q.toString());
      DT.orders = list || [];
      const canManage = has('clinic:denture:manage');
      body.innerHTML = list.length ? list.map(function (o) {
        const flow = canManage ? (DT_FLOW[o.status] || []) : [];
        const acts = flow.map(function (f) {
          return '<button' + (f[0] === 'CANCELLED' ? ' class="danger"' : '')
            + ' onclick="dentureStatus(\'' + o.id + '\',\'' + f[0] + '\')">' + f[1] + '</button>';
        }).join('')
          + (canManage ? '<button class="danger" onclick="deleteDentureOrder(\'' + o.id + '\')">删除</button>' : '');
        // 生产节点的下一步按钮：只出当前节点的合法后继，返工单只能回「回件」
        const stage = o.stage || 'ORDER_SENT';
        const nextStages = (canManage && o.status !== 'CANCELLED') ? (DT_STAGE_FLOW[stage] || []) : [];
        const stageActs = nextStages.map(function (s) {
          return '<button onclick="dentureStage(\'' + o.id + '\',\'' + s + '\')">→ ' + esc(DT_STAGE[s]) + '</button>';
        }).join('');
        const margin = o.margin == null ? null : Number(o.margin);
        return '<tr' + (o.slaOverdue ? ' class="row-overdue"' : '') + '>'
          + '<td>' + esc(o.orderNo) + '</td>'
          + '<td><b>' + esc(o.patientName || '—') + '</b><br><span style="color:var(--text-sub);font-size:11.5px">'
          + esc(o.chartNo || '') + '</span></td>'
          + '<td>' + esc(o.productType || '—')
          + (o.shade ? '<br><span style="color:var(--text-sub);font-size:11.5px">色号 ' + esc(o.shade) + '</span>' : '')
          + '</td>'
          + '<td>' + esc(o.toothCodes || '—') + '</td>'
          + '<td>' + esc(o.quantity) + '</td>'
          + '<td>' + esc(o.vendorName || '—') + '</td>'
          + '<td>' + esc(o.orderDate || '—') + '</td>'
          + '<td>' + esc(o.slaDue || o.expectedDate || '—')
          + (o.slaOverdue ? '<br><span class="tag tag-red">SLA 超期</span>'
            : (o.overdue ? '<br><span class="tag tag-red">已逾期</span>' : '')) + '</td>'
          + '<td><span class="tag ' + (DT_STAGE_TAG[stage] || 'tag-gray') + '">'
          + esc(DT_STAGE[stage] || stage) + '</span>'
          + (stageActs ? '<div class="row-actions" style="margin-top:4px">' + stageActs + '</div>' : '') + '</td>'
          + '<td>' + money(o.amount) + '</td>'
          + '<td>' + (margin == null
            ? '<span class="subtitle">—</span>'
            : '<b class="' + (margin < 0 ? 'text-danger' : 'text-ok') + '">' + money(margin) + '</b>') + '</td>'
          + '<td><span class="tag ' + (DT_STATUS_TAG[o.status] || 'tag-gray') + '">'
          + esc(DT_STATUS[o.status] || o.status) + '</span></td>'
          + '<td><div class="row-actions">' + (acts || '—') + '</div></td></tr>';
      }).join('') : '<tr><td colspan="13" class="empty">还没有加工单。点右上角「新建加工单」下第一单。</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadDenture = loadDenture;

  window.dentureStatus = async function (id, status) {
    if (status === 'CANCELLED' && !window.confirm('取消后该加工单不再计入进行中，确认取消？')) return;
    try {
      await api('/api/v1/clinic/denture/orders/' + id + '/status',
        { method: 'PUT', body: { status: status } });
      cOk('已更新为「' + (DT_STATUS[status] || status) + '」');
      loadDenture();
    } catch (e) { cFail(e); }
  };

  /**
   * 推进生产节点（v41）。
   * <p>
   * 弹窗里同时给「SLA 交期 / 材料成本 / 人工成本」：这三项经常是在回件、返工时
   * 才拿到的真实数字，集中在同一个动作里填，比另开一个编辑页少一半点击。
   * 只提交用户真正改过的字段，未填的一律传 null，后端按「不改」处理。
   */
  window.dentureStage = async function (id, stage) {
    const o = DT.orders.filter(function (x) { return String(x.id) === String(id); })[0] || {};
    const label = DT_STAGE[stage] || stage;
    if (stage === 'REWORK' && !window.confirm('标记为返工？返工后必须重新「回件」才能继续试戴。')) return;
    openModal('推进节点 · ' + label,
      '<div id="mErr" class="login-error"></div>'
      + '<div class="field-hint" style="margin-bottom:10px">'
      + esc(o.orderNo || '') + ' · ' + esc(o.patientName || '') + ' · ' + esc(o.productType || '')
      + '<br>当前节点：' + esc(DT_STAGE[o.stage || 'ORDER_SENT'] || '—') + ' → <b>' + esc(label) + '</b>'
      + '<br>节点只能按「下单 → 回件 → 试戴 → 完成」推进，不能跳级。</div>'
      + '<div class="field"><label>SLA 交期</label>'
      + '<input id="dsSla" type="date" value="' + esc(o.slaDue || '') + '"></div>'
      + '<div class="field-row"><div class="field"><label>材料成本（元）</label>'
      + '<input id="dsMaterial" type="number" min="0" step="0.01" placeholder="'
      + (o.costMaterial == null ? '0.00' : esc(o.costMaterial)) + '"></div>'
      + '<div class="field"><label>人工成本（元）</label>'
      + '<input id="dsLabor" type="number" min="0" step="0.01" placeholder="'
      + (o.costLabor == null ? '0.00' : esc(o.costLabor)) + '"></div></div>'
      + '<div class="field"><label>备注</label><input id="dsNote" placeholder="可不填"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitDentureStage(\'' + id + '\',\'' + stage + '\')">'
      + '确认推进到「' + esc(label) + '」</button>', 'mid');
  };

  window.submitDentureStage = async function (id, stage) {
    const num = function (key) {
      const v = cval(key);
      return v === '' || v == null ? null : Number(v);
    };
    const material = num('dsMaterial');
    const labor = num('dsLabor');
    if ((material != null && material < 0) || (labor != null && labor < 0)) {
      modalError('mErr', '成本不能为负数');
      return;
    }
    try {
      await api('/api/v1/clinic/denture/orders/' + id + '/stage', {
        method: 'PUT',
        body: {
          stage: stage,
          slaDue: cval('dsSla') || null,
          costMaterial: material,
          costLabor: labor,
          note: cval('dsNote') || null
        }
      });
      closeModal();
      cOk('已推进到「' + (DT_STAGE[stage] || stage) + '」');
      loadDenture();
    } catch (e) { modalError('mErr', e.message); }
  };

  window.deleteDentureOrder = async function (id) {
    if (!window.confirm('删除后该加工单进入回收站，确认删除？')) return;
    try {
      await api('/api/v1/clinic/denture/orders/' + id, { method: 'DELETE' });
      cOk('加工单已删除');
      loadDenture();
    } catch (e) { cFail(e); }
  };

  window.openDentureOrderModal = async function () {
    try {
      const presets = await api('/api/v1/clinic/denture/presets');
      DT.presets = presets || [];
      if (!DT.vendors.length) {
        DT.vendors = await api('/api/v1/clinic/denture/vendors') || [];
      }
      const listOf = function (type) {
        return DT.presets.filter(function (p) { return p.presetType === type; })
          .map(function (p) { return '<option value="' + esc(p.presetValue) + '"></option>'; }).join('');
      };
      const vendorOptions = DT.vendors.filter(function (v) { return v.status !== 0; })
        .map(function (v) {
          return '<option value="' + v.id + '">' + esc(v.name)
            + (v.cycleDays ? '（' + v.cycleDays + ' 天）' : '') + '</option>';
        }).join('');
      const today = new Date().toISOString().slice(0, 10);
      const body = '<div id="dtErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="dtFormPatient"></select></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>产品 *</label><input id="dtFormProduct" list="dtProductList"'
        + ' placeholder="全瓷冠"><datalist id="dtProductList">' + listOf('PRODUCT') + '</datalist></div>'
        + '<div class="field"><label>色号</label><input id="dtFormShade" list="dtShadeList"'
        + ' placeholder="A2"><datalist id="dtShadeList">' + listOf('SHADE') + '</datalist></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>牙位</label><input id="dtFormTeeth" placeholder="36,37"></div>'
        + '<div class="field"><label>数量 *</label><input id="dtFormQty" type="number" min="1" value="1"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>单价（元）</label><input id="dtFormPrice" type="number" min="0" step="0.01" value="0"></div>'
        + '<div class="field"><label>材料 / 品牌</label><input id="dtFormMaterial" placeholder="二氧化锆 / 威兰德"></div>'
        + '</div>'
        + '<div class="field"><label>加工厂 *</label><select id="dtFormVendor" onchange="dtVendorChanged()">'
        + '<option value="">请选择加工厂</option>' + vendorOptions + '</select>'
        + '<div style="display:flex;gap:6px;margin-top:6px"><input id="dtFormVendorNew" placeholder="没有可选的加工厂？在这里输入名称"'
        + ' style="flex:1"><button type="button" class="btn btn-ghost btn-sm" onclick="dtQuickAddVendor()">新增并选中</button></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>下单日期</label><input id="dtFormOrderDate" type="date" value="' + today
        + '" onchange="dtVendorChanged()"></div>'
        + '<div class="field"><label>预计交付</label><input id="dtFormExpected" type="date"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>SLA 交期</label><input id="dtFormSla" type="date"'
        + ' title="不填则与预计交付一致；超期会在列表里标红并进 SLA 提醒"></div>'
        + '<div class="field"><label>材料成本（元）</label>'
        + '<input id="dtFormCostMaterial" type="number" min="0" step="0.01" value="0"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>人工成本（元）</label>'
        + '<input id="dtFormCostLabor" type="number" min="0" step="0.01" value="0"'
        + ' title="毛利 = 金额 − 材料成本 − 人工成本"></div>'
        + '<div class="field"><label>备注</label><input id="dtFormNote" placeholder="咬合记录、特殊要求"></div>'
        + '</div>';
      openModal('新建加工单', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitDentureOrder()">创建</button>', 'mid');
      // 弹窗挂载后再填患者下拉，避免拿到 null
      await fillPatientSelect('dtFormPatient');
    } catch (e) { cFail(e); }
  };

  window.dtVendorChanged = function () {
    const vid = cval('dtFormVendor');
    const vendor = DT.vendors.filter(function (v) { return String(v.id) === vid; })[0];
    const el = document.getElementById('dtFormExpected');
    if (vendor && el && vendor.cycleDays) {
      el.value = dtDatePlus(cval('dtFormOrderDate'), vendor.cycleDays);
    }
  };

  window.submitDentureOrder = async function () {
    try {
      const patientId = cval('dtFormPatient');
      if (!patientId) { modalError('dtErr', '请选择患者'); return; }
      if (!cval('dtFormProduct')) { modalError('dtErr', '请填写产品类型'); return; }
      if (!cval('dtFormVendor')) { modalError('dtErr', '请选择加工厂'); return; }
      const qty = Number(cval('dtFormQty')) || 1;
      if (qty < 1) { modalError('dtErr', '数量至少为 1'); return; }
      const costMaterial = Number(cval('dtFormCostMaterial') || 0);
      const costLabor = Number(cval('dtFormCostLabor') || 0);
      if (costMaterial < 0 || costLabor < 0) { modalError('dtErr', '成本不能为负数'); return; }
      modalError('dtErr', '');
      await api('/api/v1/clinic/denture/orders', {
        method: 'POST',
        body: {
          clinicPatientId: patientId,
          vendorId: cval('dtFormVendor'),
          productType: cval('dtFormProduct'),
          toothCodes: cval('dtFormTeeth') || null,
          shade: cval('dtFormShade') || null,
          material: cval('dtFormMaterial') || null,
          quantity: qty,
          unitPrice: Number(cval('dtFormPrice')) || 0,
          orderDate: cval('dtFormOrderDate') || null,
          expectedDate: cval('dtFormExpected') || null,
          slaDue: cval('dtFormSla') || null,
          costMaterial: costMaterial,
          costLabor: costLabor,
          note: cval('dtFormNote') || null
        }
      });
      closeModal();
      cOk('加工单已创建');
      loadDenture();
    } catch (e) { modalError('dtErr', e.message); }
  };

  window.openVendorManager = async function () {
    try {
      DT.vendors = await api('/api/v1/clinic/denture/vendors') || [];
      const body = '<div id="dtvErr" class="login-error"></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>名称 *</label><input id="dtvName" placeholder="如：康泰义齿"></div>'
        + '<div class="field"><label>联系人</label><input id="dtvContact"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>电话</label><input id="dtvPhone"></div>'
        + '<div class="field"><label>加工周期（天）</label><input id="dtvCycle" type="number" min="1" value="7"></div>'
        + '</div>'
        + '<div class="field-row" style="align-items:flex-end">'
        + '<div class="field" style="flex:2"><label>地址</label><input id="dtvAddress"></div>'
        + '<button class="btn btn-primary" type="button" style="margin-bottom:14px"'
        + ' onclick="saveVendorForm()">保存加工厂</button>'
        + '</div>'
        + '<div class="card-title" style="margin-top:8px">合作加工厂</div>'
        + '<div id="dtVendorList"></div>';
      openModal('加工厂管理', body, '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
      renderVendorManagerList();
    } catch (e) { cFail(e); }
  };

  function renderVendorManagerList() {
    const box = document.getElementById('dtVendorList');
    if (!box) return;
    box.innerHTML = DT.vendors.length ? DT.vendors.map(function (v) {
      return '<div class="field-hint" style="display:flex;justify-content:space-between;gap:10px;align-items:center">'
        + '<span><b>' + esc(v.name) + '</b> · ' + esc(v.contact || '无联系人')
        + ' · ' + esc(v.phone || '无电话') + ' · ' + (v.cycleDays || 7) + ' 天'
        + (v.status === 0 ? ' <span class="tag tag-gray">停用</span>' : '') + '</span>'
        + '<a href="javascript:void(0)" onclick="toggleVendor(' + v.id + ',' + (v.status === 0 ? 1 : 0) + ')">'
        + (v.status === 0 ? '启用' : '停用') + '</a></div>';
    }).join('') : '<div class="field-hint">还没有加工厂，先在上方新增一个。</div>';
  }

  /** R8-E18：不必离开新建加工单弹窗就能新增加工厂 */
  window.dtQuickAddVendor = async function () {
    var name = (cval('dtFormVendorNew') || '').trim();
    var err = document.getElementById('dtErr');
    if (!name) { if (err) modalError('dtErr', '请先填写加工厂名称'); return; }
    try {
      await api('/api/v1/clinic/denture/vendors', { method: 'POST', body: { name: name, cycleDays: 7 } });
      DT.vendors = await api('/api/v1/clinic/denture/vendors') || [];
      var sel = document.getElementById('dtFormVendor');
      sel.innerHTML = '<option value="">请选择加工厂</option>' + DT.vendors.filter(function (v) { return v.status !== 0; }).map(function (v) {
        return '<option value="' + v.id + '">' + esc(v.name) + '</option>';
      }).join('');
      var added = DT.vendors.find(function (v) { return v.name === name; });
      if (added) sel.value = String(added.id);
      document.getElementById('dtFormVendorNew').value = '';
      if (err) modalError('dtErr', '');
      if (window.dtVendorChanged) dtVendorChanged();
    } catch (e) { if (err) modalError('dtErr', e.message); else cFail(e); }
  };

  window.saveVendorForm = async function () {
    try {
      if (!cval('dtvName')) { modalError('dtvErr', '请填写加工厂名称'); return; }
      modalError('dtvErr', '');
      await api('/api/v1/clinic/denture/vendors', {
        method: 'POST',
        body: {
          name: cval('dtvName'),
          contact: cval('dtvContact') || null,
          phone: cval('dtvPhone') || null,
          address: cval('dtvAddress') || null,
          cycleDays: Number(cval('dtvCycle')) || 7
        }
      });
      DT.vendors = await api('/api/v1/clinic/denture/vendors') || [];
      renderVendorManagerList();
      cOk('加工厂已保存');
      loadDenture();
    } catch (e) { modalError('dtvErr', e.message); }
  };

  window.toggleVendor = async function (id, status) {
    try {
      await api('/api/v1/clinic/denture/vendors/' + id + '/status',
        { method: 'PUT', body: { status: status } });
      DT.vendors = await api('/api/v1/clinic/denture/vendors') || [];
      renderVendorManagerList();
    } catch (e) { cFail(e); }
  };

  window.openPresetManager = async function () {
    try {
      DT.presets = await api('/api/v1/clinic/denture/presets') || [];
      const body = '<div id="dtpErr" class="login-error"></div>'
        + '<div class="field-row" style="align-items:flex-end">'
        + '<div class="field"><label>类型</label><select id="dtpType">'
        + '<option value="PRODUCT">产品</option><option value="SHADE">色号</option>'
        + '<option value="STAGE">阶段</option></select></div>'
        + '<div class="field" style="flex:2"><label>选项值</label><input id="dtpValue" placeholder="如：嵌体"></div>'
        + '<button class="btn btn-primary" type="button" style="margin-bottom:14px"'
        + ' onclick="addPresetForm()">添加</button></div>'
        + '<div id="dtPresetList"></div>';
      openModal('产品预设', body, '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
      renderPresetList();
    } catch (e) { cFail(e); }
  };

  function renderPresetList() {
    const box = document.getElementById('dtPresetList');
    if (!box) return;
    const groups = [['PRODUCT', '产品'], ['SHADE', '色号'], ['STAGE', '阶段']];
    box.innerHTML = groups.map(function (g) {
      const items = DT.presets.filter(function (p) { return p.presetType === g[0]; });
      return '<div class="card-title" style="margin-top:10px">' + g[1] + '</div>'
        + (items.length ? items.map(function (p) {
          return '<div class="field-hint" style="display:flex;justify-content:space-between">'
            + '<span>' + esc(p.presetValue) + (p.builtin === 1
              ? ' <span class="tag tag-blue">内置</span>' : '') + '</span>'
            + (p.builtin === 1 ? '' : '<a href="javascript:void(0)" onclick="disablePreset('
              + p.id + ')">停用</a>') + '</div>';
        }).join('') : '<div class="field-hint">暂无</div>');
    }).join('');
  }

  window.addPresetForm = async function () {
    try {
      if (!cval('dtpValue')) { modalError('dtpErr', '请填写选项值'); return; }
      modalError('dtpErr', '');
      await api('/api/v1/clinic/denture/presets', {
        method: 'POST', body: { type: cval('dtpType'), value: cval('dtpValue') }
      });
      DT.presets = await api('/api/v1/clinic/denture/presets') || [];
      document.getElementById('dtpValue').value = '';
      renderPresetList();
    } catch (e) { modalError('dtpErr', e.message); }
  };

  window.disablePreset = async function (id) {
    try {
      await api('/api/v1/clinic/denture/presets/' + id, { method: 'DELETE' });
      DT.presets = await api('/api/v1/clinic/denture/presets') || [];
      renderPresetList();
    } catch (e) { cFail(e); }
  };

  // ==================== v32 感控与设备（迁移自智齿云消毒/医废/设备模块） ====================
  const INF_METHOD = { STEAM: '高压蒸汽灭菌', PLASMA: '低温等离子灭菌', CHEMICAL: '化学浸泡（属消毒）', UV: '紫外线（属消毒）' };
  const INF_MONITOR = { PENDING: '待判读', PASS: '合格', FAIL: '不合格' };
  const INF_MONITOR_TAG = { PENDING: 'tag-amber', PASS: 'tag-green', FAIL: 'tag-red' };
  const INF_WASTE = {
    INFECTIOUS: '感染性', INJURIOUS: '损伤性', PATHOLOGICAL: '病理性',
    PHARMACEUTICAL: '药物性', CHEMICAL: '化学性'
  };
  const INF_EQUIP_STATUS = { NORMAL: '正常', REPAIR: '维修中', OFFLINE: '停用', SCRAPPED: '报废' };
  const INF_EQUIP_TAG = { NORMAL: 'tag-green', REPAIR: 'tag-red', OFFLINE: 'tag-gray', SCRAPPED: 'tag-gray' };
  const INF_MAINT = { MAINTENANCE: '保养', REPAIR: '维修', CALIBRATION: '校准' };
  const INF = { tab: 'disinfection', equipment: [] };

  window.switchInfTab = function (tab) {
    INF.tab = tab;
    const map = { disinfection: 'infPanelDisinfection', waste: 'infPanelWaste', equipment: 'infPanelEquipment' };
    Object.keys(map).forEach(function (k) {
      const el = document.getElementById(map[k]);
      if (el) el.style.display = k === tab ? '' : 'none';
    });
    const tabs = { disinfection: 'infTabDisinfection', waste: 'infTabWaste', equipment: 'infTabEquipment' };
    Object.keys(tabs).forEach(function (k) {
      const el = document.getElementById(tabs[k]);
      if (el) el.className = 'btn ' + (k === tab ? 'btn-primary' : 'btn-ghost');
    });
  };

  async function loadInfection() {
    try {
      const stats = await api('/api/v1/clinic/infection/stats');
      document.getElementById('infectionStats').innerHTML = [
        ['设备总数', stats.equipmentTotal], ['30 天内待保养', stats.maintenanceDue],
        ['保修将到期', stats.warrantyDue], ['维修中设备', stats.repairCount],
        ['本月消毒批次', stats.monthBatches], ['本月监测不合格', stats.monthFail],
        ['本月医废(kg)', stats.monthWasteKg]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');

      const canManage = has('clinic:infection:manage');
      const [disinfections, wastes, equipment] = await Promise.all([
        api('/api/v1/clinic/infection/disinfection'),
        api('/api/v1/clinic/infection/waste'),
        api('/api/v1/clinic/infection/equipment')
      ]);
      INF.equipment = equipment || [];

      document.getElementById('infDisinfectionBody').innerHTML = disinfections.length
        ? disinfections.map(function (r) {
          const judge = canManage && r.monitorResult === 'PENDING'
            ? '<button onclick="judgeMonitor(\'' + r.id + '\',\'PASS\')">判合格</button>'
              + '<button class="danger" onclick="judgeMonitor(\'' + r.id + '\',\'FAIL\')">判不合格</button>'
            : '—';
          return '<tr><td>' + esc(r.batchNo) + '</td>'
            + '<td>' + esc(INF_METHOD[r.method] || r.method) + '</td>'
            + '<td>' + esc(r.equipmentName || '—') + '</td>'
            + '<td>' + esc((r.startedAt || '').replace('T', ' ').slice(0, 16)) + '</td>'
            + '<td>' + esc(r.durationMin || '—') + (r.durationMin ? ' 分' : '') + '</td>'
            + '<td>' + esc(r.packCount || 0) + '</td>'
            + '<td>' + esc(r.temperature || '—') + '</td>'
            + '<td><span class="tag ' + (INF_MONITOR_TAG[r.monitorResult] || 'tag-gray') + '">'
            + esc(INF_MONITOR[r.monitorResult] || r.monitorResult) + '</span></td>'
            + '<td>' + esc(r.operator || '—') + '</td>'
            + '<td><div class="row-actions">' + judge + '</div></td></tr>';
        }).join('') : '<tr><td colspan="10" class="empty">还没有消毒批次。点右上角「消毒登记」。</td></tr>';

      document.getElementById('infWasteBody').innerHTML = wastes.length
        ? wastes.map(function (w) {
          return '<tr><td>' + esc(w.recordDate) + '</td>'
            + '<td>' + esc(INF_WASTE[w.category] || w.category) + '</td>'
            + '<td>' + esc(w.weightKg) + '</td><td>' + esc(w.bagCount || 0) + '</td>'
            + '<td>' + esc(w.boxCount || 0) + '</td>'
            + '<td>' + esc(w.handoverPerson || '—') + '</td>'
            + '<td>' + esc(w.receiverOrg || '—') + '</td>'
            + '<td>' + esc(w.manifestNo || '—') + '</td>'
            + '<td><div class="row-actions">' + (canManage
              ? '<button class="danger" onclick="deleteWaste(\'' + w.id + '\')">删除</button>' : '—')
            + '</div></td></tr>';
        }).join('') : '<tr><td colspan="9" class="empty">还没有医废记录。点右上角「医废登记」。</td></tr>';

      document.getElementById('infEquipmentBody').innerHTML = equipment.length
        ? equipment.map(function (e) {
          const acts = canManage
            ? (e.status === 'NORMAL'
              ? '<button onclick="equipmentStatus(\'' + e.id + '\',\'REPAIR\')">报修</button>'
                + '<button onclick="equipmentStatus(\'' + e.id + '\',\'OFFLINE\')">停用</button>'
              : '<button onclick="equipmentStatus(\'' + e.id + '\',\'NORMAL\')">恢复</button>')
              + '<button onclick="openMaintenanceModal(\'' + e.id + '\')">维护</button>'
              + '<button class="danger" onclick="deleteEquipment(\'' + e.id + '\')">删除</button>'
            : '—';
          return '<tr><td><b>' + esc(e.name) + '</b>'
            + (e.brand ? '<br><span style="color:var(--text-sub);font-size:11.5px">' + esc(e.brand) + '</span>' : '')
            + '</td>'
            + '<td>' + esc(e.category || '—') + '</td>'
            + '<td>' + esc(e.model || '—') + '</td>'
            + '<td>' + esc(e.serialNo || '—') + '</td>'
            + '<td>' + esc(e.location || '—') + '</td>'
            + '<td>' + esc(e.owner || '—') + '</td>'
            + '<td>' + esc(e.warrantyUntil || '—')
            + (e.warrantySoon ? '<br><span class="tag tag-amber">将到期</span>' : '') + '</td>'
            + '<td>' + esc(e.nextDueDate || '—')
            + (e.maintenanceDue ? '<br><span class="tag tag-amber">待保养</span>' : '') + '</td>'
            + '<td><span class="tag ' + (INF_EQUIP_TAG[e.status] || 'tag-gray') + '">'
            + esc(INF_EQUIP_STATUS[e.status] || e.status) + '</span></td>'
            + '<td><div class="row-actions">' + acts + '</div></td></tr>';
        }).join('') : '<tr><td colspan="10" class="empty">还没有设备。点右上角「登记设备」。</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadInfection = loadInfection;

  window.openEquipmentModal = function () {
    const body = '<div id="infEqErr" class="login-error"></div>'
      + '<div class="field"><label>设备名称 *</label><input id="eqName" placeholder="如：口腔 CBCT"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>分类</label><input id="eqCategory" list="eqCatList" placeholder="影像设备">'
      + '<datalist id="eqCatList"><option value="影像设备"><option value="消毒设备">'
      + '<option value="治疗设备"><option value="技工设备"><option value="其他"></datalist></div>'
      + '<div class="field"><label>品牌</label><input id="eqBrand" placeholder="Planmeca"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>型号</label><input id="eqModel"></div>'
      + '<div class="field"><label>机身编号</label><input id="eqSerial"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>存放位置</label><input id="eqLocation" placeholder="一楼影像室"></div>'
      + '<div class="field"><label>责任人</label><input id="eqOwner"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>购入日期</label><input id="eqPurchase" type="date"></div>'
      + '<div class="field"><label>保修到期</label><input id="eqWarranty" type="date"></div>'
      + '</div>'
      + '<div class="field"><label>备注</label><input id="eqRemark"></div>';
    openModal('登记设备', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitEquipment()">保存</button>', 'mid');
  };

  window.submitEquipment = async function () {
    try {
      if (!cval('eqName')) { modalError('infEqErr', '请填写设备名称'); return; }
      modalError('infEqErr', '');
      await api('/api/v1/clinic/infection/equipment', {
        method: 'POST',
        body: {
          name: cval('eqName'), category: cval('eqCategory') || null,
          brand: cval('eqBrand') || null, model: cval('eqModel') || null,
          serialNo: cval('eqSerial') || null, location: cval('eqLocation') || null,
          owner: cval('eqOwner') || null, purchaseDate: cval('eqPurchase') || null,
          warrantyUntil: cval('eqWarranty') || null, remark: cval('eqRemark') || null
        }
      });
      closeModal();
      cOk('设备已登记');
      loadInfection();
    } catch (e) { modalError('infEqErr', e.message); }
  };

  window.openMaintenanceModal = function (equipmentId) {
    const options = INF.equipment.map(function (e) {
      return '<option value="' + e.id + '"' + (String(e.id) === String(equipmentId) ? ' selected' : '')
        + '>' + esc(e.name) + '</option>';
    }).join('');
    const body = '<div id="infMtErr" class="login-error"></div>'
      + '<div class="field"><label>设备 *</label><select id="mtEquip">' + options + '</select></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>类型</label><select id="mtType">'
      + '<option value="MAINTENANCE">保养</option><option value="REPAIR">维修</option>'
      + '<option value="CALIBRATION">校准</option></select></div>'
      + '<div class="field"><label>结果</label><select id="mtResult">'
      + '<option value="OK">合格</option><option value="NG">不合格</option></select></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>维护日期</label><input id="mtDate" type="date" value="'
      + new Date().toISOString().slice(0, 10) + '"></div>'
      + '<div class="field"><label>下次到期</label><input id="mtNext" type="date"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>费用（元）</label><input id="mtCost" type="number" min="0" step="0.01" value="0"></div>'
      + '<div class="field"><label>服务商 / 工程师</label><input id="mtVendor"></div>'
      + '</div>'
      + '<div class="field"><label>维护内容</label><input id="mtContent" placeholder="更换滤芯、校准球管…"></div>';
    openModal('维护登记', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitMaintenance()">保存</button>', 'mid');
  };

  window.submitMaintenance = async function () {
    try {
      if (!cval('mtEquip')) { modalError('infMtErr', '请选择设备'); return; }
      modalError('infMtErr', '');
      await api('/api/v1/clinic/infection/maintenance', {
        method: 'POST',
        body: {
          equipmentId: cval('mtEquip'), maintType: cval('mtType'), doneDate: cval('mtDate') || null,
          nextDueDate: cval('mtNext') || null, cost: Number(cval('mtCost')) || 0,
          vendor: cval('mtVendor') || null, content: cval('mtContent') || null,
          result: cval('mtResult')
        }
      });
      closeModal();
      cOk('维护记录已保存');
      loadInfection();
    } catch (e) { modalError('infMtErr', e.message); }
  };

  window.equipmentStatus = async function (id, status) {
    try {
      await api('/api/v1/clinic/infection/equipment/' + id + '/status',
        { method: 'PUT', body: { status: status } });
      cOk('设备状态已更新');
      loadInfection();
    } catch (e) { cFail(e); }
  };

  window.deleteEquipment = async function (id) {
    if (!window.confirm('删除后设备从台账移除，确认删除？')) return;
    try {
      await api('/api/v1/clinic/infection/equipment/' + id, { method: 'DELETE' });
      cOk('设备已删除');
      loadInfection();
    } catch (e) { cFail(e); }
  };

  window.openDisinfectionModal = function () {
    const now = new Date();
    const local = new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    const body = '<div id="infDsErr" class="login-error"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>批次号</label><input id="dsBatch" placeholder="留空自动生成"></div>'
      + '<div class="field"><label>灭菌方式 *</label><select id="dsMethod">'
      + '<option value="STEAM">高压蒸汽灭菌</option><option value="PLASMA">低温等离子灭菌</option>'
      + '<option value="CHEMICAL">化学浸泡（消毒，非灭菌）</option><option value="UV">紫外线（消毒，非灭菌）</option></select></div>'
      + '</div>'
      + '<div class="field"><label>灭菌设备</label><input id="dsEquip" placeholder="如：脉动真空灭菌器 1 号"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>开始时间</label><input id="dsStart" type="datetime-local" value="' + local + '"></div>'
      + '<div class="field"><label>结束时间</label><input id="dsEnd" type="datetime-local"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>温度（℃）</label><input id="dsTemp" type="number" step="0.1"></div>'
      + '<div class="field"><label>时长（分钟）</label><input id="dsMin" type="number" min="0"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>灭菌包数</label><input id="dsPacks" type="number" min="0" value="0"></div>'
      + '<div class="field"><label>操作人</label><input id="dsOperator"></div>'
      + '</div>'
      + '<div class="field"><label>备注</label><input id="dsRemark"></div>'
      + '<div class="field-hint">登记后为「待判读」，生物监测判读合格才可放行器械。</div>';
    openModal('消毒登记', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitDisinfection()">保存</button>', 'mid');
  };

  window.submitDisinfection = async function () {
    try {
      modalError('infDsErr', '');
      await api('/api/v1/clinic/infection/disinfection', {
        method: 'POST',
        body: {
          batchNo: cval('dsBatch') || null, method: cval('dsMethod'),
          equipmentName: cval('dsEquip') || null,
          startedAt: cval('dsStart') ? cval('dsStart') + ':00' : null,
          endedAt: cval('dsEnd') ? cval('dsEnd') + ':00' : null,
          temperature: cval('dsTemp') ? Number(cval('dsTemp')) : null,
          durationMin: cval('dsMin') ? Number(cval('dsMin')) : null,
          packCount: Number(cval('dsPacks')) || 0,
          operator: cval('dsOperator') || null, remark: cval('dsRemark') || null
        }
      });
      closeModal();
      cOk('消毒批次已登记，待监测判读');
      loadInfection();
    } catch (e) { modalError('infDsErr', e.message); }
  };

  window.judgeMonitor = async function (id, result) {
    const label = result === 'PASS' ? '合格' : '不合格';
    if (!window.confirm('确认该批次生物监测判读为「' + label + '」？判读后不可修改。')) return;
    try {
      await api('/api/v1/clinic/infection/disinfection/' + id + '/monitor',
        { method: 'PUT', body: { monitorResult: result } });
      cOk('已判读为' + label);
      loadInfection();
    } catch (e) { cFail(e); }
  };

  window.openWasteModal = function () {
    const body = '<div id="infWsErr" class="login-error"></div>'
      + '<div class="field-row">'
      + '<div class="field"><label>日期</label><input id="wsDate" type="date" value="'
      + new Date().toISOString().slice(0, 10) + '"></div>'
      + '<div class="field"><label>类别 *</label><select id="wsCategory">'
      + '<option value="INFECTIOUS">感染性</option><option value="INJURIOUS">损伤性</option>'
      + '<option value="PATHOLOGICAL">病理性</option><option value="PHARMACEUTICAL">药物性</option>'
      + '<option value="CHEMICAL">化学性</option></select></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>重量（kg）</label><input id="wsWeight" type="number" min="0" step="0.01" value="0"></div>'
      + '<div class="field"><label>袋数</label><input id="wsBags" type="number" min="0" value="0"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>锐器盒数</label><input id="wsBoxes" type="number" min="0" value="0"></div>'
      + '<div class="field"><label>交接人</label><input id="wsHandover"></div>'
      + '</div>'
      + '<div class="field-row">'
      + '<div class="field"><label>回收单位</label><input id="wsReceiver"></div>'
      + '<div class="field"><label>转移联单号</label><input id="wsManifest"></div>'
      + '</div>'
      + '<div class="field"><label>处理方式</label><input id="wsMethod" placeholder="焚烧 / 高温蒸煮"></div>'
      + '<div class="field"><label>备注</label><input id="wsRemark"></div>';
    openModal('医废登记', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitWaste()">保存</button>', 'mid');
  };

  window.submitWaste = async function () {
    try {
      modalError('infWsErr', '');
      await api('/api/v1/clinic/infection/waste', {
        method: 'POST',
        body: {
          recordDate: cval('wsDate') || null, category: cval('wsCategory'),
          weightKg: Number(cval('wsWeight')) || 0,
          bagCount: Number(cval('wsBags')) || 0, boxCount: Number(cval('wsBoxes')) || 0,
          handoverPerson: cval('wsHandover') || null, receiverOrg: cval('wsReceiver') || null,
          manifestNo: cval('wsManifest') || null, disposalMethod: cval('wsMethod') || null,
          remark: cval('wsRemark') || null
        }
      });
      closeModal();
      cOk('医废记录已保存');
      loadInfection();
    } catch (e) { modalError('infWsErr', e.message); }
  };

  window.deleteWaste = async function (id) {
    if (!window.confirm('删除该条医废记录？')) return;
    try {
      await api('/api/v1/clinic/infection/waste/' + id, { method: 'DELETE' });
      cOk('已删除');
      loadInfection();
    } catch (e) { cFail(e); }
  };

  // ==================== v33 消息触达（迁移自智齿云短信/微信/站内信模块） ====================
  const MSG_CHANNEL = { SMS: '短信', WECHAT: '微信', INAPP: '站内信' };
  const MSG_STATUS = { PENDING: '待发送', SENT: '已发送', FAILED: '发送失败', READ: '已读' };
  const MSG_STATUS_TAG = { PENDING: 'tag-amber', SENT: 'tag-blue', FAILED: 'tag-red', READ: 'tag-green' };
  const MSG_SCENE = {
    APPOINT_REMIND: '预约提醒', RECALL: '复查提醒', PAYMENT: '收费通知',
    BIRTHDAY: '生日关怀', FOLLOWUP: '术后随访', CUSTOM: '自定义'
  };
  const MSG = { templates: [] };

  async function loadMessages() {
    try {
      const sel = document.getElementById('msgPatient');
      await fillPatientSelect('msgPatient', sel ? sel.value : '', '全部患者');
      const body = document.getElementById('msgBody');
      if (!body) return;
      const stats = await api('/api/v1/clinic/message/stats');
      document.getElementById('messageStats').innerHTML = [
        ['本月已发', stats.monthSent], ['本月失败', stats.monthFailed],
        ['待发送', stats.pending], ['今日发送', stats.todayCount],
        ['站内信未读', stats.inappUnread]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');

      const q = new URLSearchParams();
      if (cval('msgPatient')) q.set('patientId', cval('msgPatient'));
      if (cval('msgChannel')) q.set('channel', cval('msgChannel'));
      if (cval('msgStatus')) q.set('status', cval('msgStatus'));
      if (cval('msgKeyword')) q.set('keyword', cval('msgKeyword'));
      const list = await api('/api/v1/clinic/message/records?' + q.toString());
      const canManage = has('clinic:message:manage');
      body.innerHTML = list.length ? list.map(function (r) {
        const acts = canManage
          ? '<button onclick="resendMessage(\'' + r.id + '\')">重发</button>'
            + (r.channel === 'INAPP' && r.status !== 'READ'
              ? '<button onclick="markMessageRead(\'' + r.id + '\')">标已读</button>' : '')
          : '—';
        return '<tr><td>' + esc((r.createdAt || '').replace('T', ' ').slice(0, 16)) + '</td>'
          + '<td>' + esc(r.patientName || '—') + '</td>'
          + '<td>' + esc(r.phone || '—') + '</td>'
          + '<td>' + esc(MSG_CHANNEL[r.channel] || r.channel) + '</td>'
          + '<td>' + esc(r.title || '—') + '</td>'
          + '<td style="max-width:320px">' + esc(r.content) + '</td>'
          + '<td><span class="tag ' + (MSG_STATUS_TAG[r.status] || 'tag-gray') + '">'
          + esc(MSG_STATUS[r.status] || r.status) + '</span></td>'
          + '<td style="max-width:220px">' + esc(r.remark || '—') + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="9" class="empty">还没有发送记录。点右上角「发送消息」。</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadMessages = loadMessages;

  window.openSendMessageModal = async function () {
    try {
      MSG.templates = await api('/api/v1/clinic/message/templates') || [];
      await ensurePatients();
      const patients = (state.patients || []).slice(0, 300);
      const options = patients.map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name)
          + (p.phone ? ' · ' + esc(p.phone) : '') + '</option>';
      }).join('');
      const body = '<div id="msgErr" class="login-error"></div>'
        + '<div class="field"><label>接收患者 *（可多选，按住 Ctrl）</label>'
        + '<select id="msgPatients" multiple size="7" style="width:100%">' + options + '</select></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>渠道 *</label><select id="msgFormChannel" onchange="msgChannelChanged()">'
        + '<option value="SMS">短信</option><option value="WECHAT">微信</option>'
        + '<option value="INAPP">站内信</option></select></div>'
        + '<div class="field"><label>模板</label><select id="msgFormTemplate" onchange="msgApplyTemplate()">'
        + '<option value="">不用模板（手写）</option></select></div>'
        + '</div>'
        + '<div class="field"><label>标题</label><input id="msgFormTitle" placeholder="如：预约提醒"></div>'
        + '<div class="field"><label>内容 *</label><textarea id="msgFormContent" rows="4"'
        + ' placeholder="支持 {patient} / {date} / {time} 变量"></textarea></div>'
        + '<div class="field-hint">未接入短信/微信网关时按模拟发送登记，记录里会写明「未真实下发」，避免误判已送达。</div>';
      openModal('发送消息', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="submitMessage()">发送</button>', 'mid');
      msgChannelChanged();
    } catch (e) { cFail(e); }
  };

  window.msgChannelChanged = function () {
    const channel = cval('msgFormChannel');
    const sel = document.getElementById('msgFormTemplate');
    if (!sel) return;
    const list = MSG.templates.filter(function (t) { return t.channel === channel; });
    sel.innerHTML = '<option value="">不用模板（手写）</option>' + list.map(function (t) {
      return '<option value="' + t.id + '">' + esc(MSG_SCENE[t.scene] || t.scene)
        + ' · ' + esc(t.title) + (t.builtin === 1 ? '（内置）' : '') + '</option>';
    }).join('');
  };

  window.msgApplyTemplate = function () {
    const id = cval('msgFormTemplate');
    const t = MSG.templates.filter(function (x) { return String(x.id) === id; })[0];
    const titleEl = document.getElementById('msgFormTitle');
    const contentEl = document.getElementById('msgFormContent');
    if (!t || !titleEl || !contentEl) return;
    titleEl.value = t.title || '';
    contentEl.value = t.content || '';
  };

  window.submitMessage = async function () {
    try {
      const sel = document.getElementById('msgPatients');
      const ids = sel ? Array.prototype.slice.call(sel.selectedOptions).map(function (o) { return o.value; }) : [];
      if (!ids.length) { modalError('msgErr', '请选择至少一位接收患者'); return; }
      const templateId = cval('msgFormTemplate');
      if (!templateId && !cval('msgFormContent')) {
        modalError('msgErr', '请填写消息内容或选择模板');
        return;
      }
      const channel = cval('msgFormChannel');
      const t = MSG.templates.filter(function (x) { return String(x.id) === templateId; })[0];
      modalError('msgErr', '');
      await api('/api/v1/clinic/message/send', {
        method: 'POST',
        body: {
          patientIds: ids,
          channel: channel,
          scene: t ? t.scene : 'CUSTOM',
          templateId: templateId || null,
          title: cval('msgFormTitle') || null,
          content: cval('msgFormContent') || null
        }
      });
      closeModal();
      cOk('已提交 ' + ids.length + ' 条消息');
      loadMessages();
    } catch (e) { modalError('msgErr', e.message); }
  };

  window.openMessageTemplateManager = async function () {
    try {
      MSG.templates = await api('/api/v1/clinic/message/templates') || [];
      const body = '<div id="msgTplErr" class="login-error"></div>'
        + '<div class="field-row" style="align-items:flex-end">'
        + '<div class="field"><label>场景</label><select id="tplScene">'
        + Object.keys(MSG_SCENE).filter(function (k) { return k !== 'CUSTOM'; }).map(function (k) {
          return '<option value="' + k + '">' + MSG_SCENE[k] + '</option>';
        }).join('') + '</select></div>'
        + '<div class="field"><label>渠道</label><select id="tplChannel">'
        + '<option value="INAPP">站内信</option><option value="SMS">短信</option>'
        + '<option value="WECHAT">微信</option></select></div>'
        + '<button class="btn btn-primary" type="button" style="margin-bottom:14px"'
        + ' onclick="openTemplateEditorFromManager()">新增模板</button>'
        + '</div>'
        + '<div id="msgTplList"></div>';
      openModal('模板管理', body, '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
      renderMessageTemplates();
    } catch (e) { cFail(e); }
  };

  function renderMessageTemplates() {
    const box = document.getElementById('msgTplList');
    if (!box) return;
    box.innerHTML = MSG.templates.map(function (t) {
      return '<div class="field-hint" style="display:flex;justify-content:space-between;gap:10px;align-items:flex-start">'
        + '<span><b>' + esc(MSG_SCENE[t.scene] || t.scene) + ' · ' + esc(MSG_CHANNEL[t.channel] || t.channel)
        + '</b>' + (t.builtin === 1 ? ' <span class="tag tag-blue">内置</span>' : '')
        + '<br>' + esc(t.content) + '</span>'
        + '<span style="white-space:nowrap">'
        + '<a href="javascript:void(0)" onclick="openTemplateEditor(' + t.id + ')">编辑</a>'
        + (t.builtin === 1 ? '' : ' · <a href="javascript:void(0)" onclick="disableMessageTemplate('
          + t.id + ')">停用</a>')
        + '</span></div>';
    }).join('');
  }

  window.openTemplateEditorFromManager = function () {
    openTemplateEditor(null, cval('tplScene'), cval('tplChannel'));
  };

  window.openTemplateEditor = function (id, scene, channel) {
    const t = id ? MSG.templates.filter(function (x) { return x.id === id; })[0] : null;
    const sceneValue = t ? t.scene : (scene || 'CUSTOM');
    const channelValue = t ? t.channel : (channel || 'INAPP');
    const body = '<div id="tplEditErr" class="login-error"></div>'
      + '<div class="field-hint">场景：' + esc(MSG_SCENE[sceneValue] || sceneValue)
      + ' · 渠道：' + esc(MSG_CHANNEL[channelValue] || channelValue) + '</div>'
      + '<input type="hidden" id="tplSceneHidden" value="' + esc(sceneValue) + '">'
      + '<input type="hidden" id="tplChannelHidden" value="' + esc(channelValue) + '">'
      + '<div class="field"><label>标题 *</label><input id="tplTitle" value="' + esc(t ? t.title : '') + '"></div>'
      + '<div class="field"><label>内容 *</label><textarea id="tplContent" rows="4">'
      + esc(t ? t.content : '') + '</textarea></div>'
      + '<div class="field-hint">支持变量 {patient} {date} {time}</div>';
    openModal(t ? '编辑模板' : '新增模板', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="saveMessageTemplate(' + (t ? t.id : 'null') + ')">保存</button>', 'mid');
  };

  window.saveMessageTemplate = async function (id) {
    try {
      if (!cval('tplTitle') || !cval('tplContent')) {
        modalError('tplEditErr', '标题与内容都不能为空');
        return;
      }
      const payload = {
        scene: cval('tplSceneHidden'),
        channel: cval('tplChannelHidden'),
        title: cval('tplTitle'),
        content: cval('tplContent')
      };
      await api('/api/v1/clinic/message/templates' + (id ? '/' + id : ''),
        { method: id ? 'PUT' : 'POST', body: payload });
      MSG.templates = await api('/api/v1/clinic/message/templates') || [];
      await openMessageTemplateManager();
      cOk('模板已保存');
    } catch (e) { modalError('tplEditErr', e.message); }
  };

  window.disableMessageTemplate = async function (id) {
    try {
      await api('/api/v1/clinic/message/templates/' + id, { method: 'DELETE' });
      MSG.templates = await api('/api/v1/clinic/message/templates') || [];
      openMessageTemplateManager();
    } catch (e) { cFail(e); }
  };

  window.resendMessage = async function (id) {
    try {
      await api('/api/v1/clinic/message/records/' + id + '/resend', { method: 'POST' });
      cOk('已重发');
      loadMessages();
    } catch (e) { cFail(e); }
  };

  window.markMessageRead = async function (id) {
    try {
      await api('/api/v1/clinic/message/records/' + id + '/read', { method: 'PUT' });
      loadMessages();
    } catch (e) { cFail(e); }
  };

  // ==================== v34 备份中心（迁移自智齿云 backup_config / backup_records） ====================
  const BACKUP_MODE = { MANUAL: '手动', AUTO: '自动', PRE_RESTORE: '还原前自动' };
  const BK = { cfg: null };

  // P2-5：原与影像附件的 fmtSize 重名，提升后覆盖前者，导致附件大小显示成备份中心的
  // "703.0 KB" 格式而非预期的 "720KB"。重命名为备份中心专用，互不覆盖。
  function backupFmtSize(bytes) {
    const n = Number(bytes || 0);
    if (n >= 1024 * 1024) return (n / 1024 / 1024).toFixed(1) + ' MB';
    if (n >= 1024) return (n / 1024).toFixed(1) + ' KB';
    return n + ' B';
  }

  async function loadBackup() {
    try {
      const stats = await api('/api/v1/clinic/backup/stats');
      document.getElementById('backupStats').innerHTML = [
        ['最近备份', stats.lastBackupAt ? stats.lastBackupAt.replace('T', ' ').slice(0, 16) : '从未备份'],
        ['成功 / 失败', stats.successCount + ' / ' + stats.failedCount],
        ['占用空间', backupFmtSize(stats.totalSizeBytes)],
        ['保留天数', stats.keepDays === 0 ? '永久' : stats.keepDays + ' 天'],
        ['自动备份', stats.autoBeforeRestore ? '还原前开启' : '已关闭']
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0])
          + '</div><div class="v">' + esc(c[1]) + '</div></div>';
      }).join('');
      const dirEl = document.getElementById('bkDirHint');
      if (dirEl) {
        dirEl.innerHTML = '当前实际目录：<b>' + esc(stats.dir || '—') + '</b>'
          + (stats.customDir ? '' : '（默认目录，可在上面改成任意本地盘）');
      }

      BK.cfg = await api('/api/v1/clinic/backup/config');
      const dir = document.getElementById('bkDir');
      const keep = document.getElementById('bkKeep');
      const auto = document.getElementById('bkAuto');
      const autoDaily = document.getElementById('bkAutoDaily');
      if (dir) dir.value = BK.cfg.dir || '';
      if (keep) keep.value = BK.cfg.keepDays === null || BK.cfg.keepDays === undefined
        ? 30 : BK.cfg.keepDays;
      if (auto) auto.checked = BK.cfg.autoBeforeRestore !== 0;
      if (autoDaily) autoDaily.checked = BK.cfg.autoBackup !== 0;

      const list = await api('/api/v1/clinic/backup/records');
      const body = document.getElementById('bkBody');
      if (!body) return;
      const canManage = has('clinic:backup:manage');
      body.innerHTML = list.length ? list.map(function (r) {
        const ok = r.status === 'SUCCESS';
        const acts = ok
          ? '<a href="javascript:void(0)" onclick="downloadBackup(\'' + r.id + '\')">下载</a>'
            + (canManage ? ' · <a href="javascript:void(0)" onclick="deleteBackup(\''
              + r.id + '\')">删除</a>' : '')
          : (canManage ? '<a href="javascript:void(0)" onclick="deleteBackup(\''
            + r.id + '\')">删除</a>' : '—');
        return '<tr><td>' + esc((r.createdAt || '').replace('T', ' ').slice(0, 16)) + '</td>'
          + '<td>' + esc(r.backupNo) + '</td>'
          + '<td>' + esc(BACKUP_MODE[r.mode] || r.mode) + '</td>'
          + '<td style="max-width:220px;word-break:break-all">' + esc(r.fileName || '—') + '</td>'
          + '<td>' + esc(backupFmtSize(r.sizeBytes)) + '</td>'
          + '<td>' + esc(r.tableCount) + '</td>'
          + '<td>' + esc(r.rowCount) + '</td>'
          + '<td><span class="tag ' + (ok ? 'tag-green' : 'tag-red') + '">'
          + (ok ? '成功' : '失败') + '</span></td>'
          + '<td style="max-width:260px">' + esc(r.remark || '—') + '</td>'
          + '<td><div class="row-actions">' + acts + '</div></td></tr>';
      }).join('') : '<tr><td colspan="10" class="empty">还没有备份。点右上角「立即备份」生成第一份。</td></tr>';
    } catch (e) { cFail(e); }
  }
  window.loadBackup = loadBackup;

  window.runBackup = async function () {
    try {
      banner('info', '正在生成备份…');
      const r = await api('/api/v1/clinic/backup/records', { method: 'POST' });
      banner('info', '备份完成：' + r.tableCount + ' 张表 ' + r.rowCount + ' 行，' + backupFmtSize(r.sizeBytes));
      loadBackup();
    } catch (e) { cFail(e); }
  };

  window.saveBackupConfig = async function () {
    try {
      await api('/api/v1/clinic/backup/config', {
        method: 'PUT',
        body: {
          dir: cval('bkDir') || '',
          keepDays: Number(cval('bkKeep') || 0),
          autoBeforeRestore: !!document.getElementById('bkAuto').checked,
          autoBackup: !!document.getElementById('bkAutoDaily').checked
        }
      });
      cOk('备份配置已保存');
      loadBackup();
    } catch (e) { cFail(e); }
  };

  window.downloadBackup = async function (id) {
    try {
      const headers = {};
      if (state.token) headers['Authorization'] = 'Bearer ' + state.token;
      if (state.tenantId) headers['X-Tenant-Id'] = String(state.tenantId);
      const res = await fetch(API + '/api/v1/clinic/backup/records/' + id + '/download',
        { headers: headers });
      if (!res.ok) throw new Error('下载失败（HTTP ' + res.status + '）');
      const blob = await res.blob();
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = 'chiyu-backup-' + id + '.json';
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(function () { URL.revokeObjectURL(a.href); }, 3000);
    } catch (e) { cFail(e); }
  };

  window.deleteBackup = async function (id) {
    if (!window.confirm('删除这份备份？删除后文件不可恢复。')) return;
    try {
      await api('/api/v1/clinic/backup/records/' + id, { method: 'DELETE' });
      cOk('备份已删除');
      loadBackup();
    } catch (e) { cFail(e); }
  };

  window.openRestoreModal = function () {
    const body = '<div id="bkRestoreErr" class="login-error"></div>'
      + '<div class="field"><label>选择备份文件（.json） *</label>'
      + '<input type="file" id="bkRestoreFile" accept=".json,application/json"></div>'
      + '<div class="field"><label>确认口令 *</label>'
      + '<input id="bkRestoreConfirm" placeholder="输入 RESTORE 以确认覆盖"></div>'
      + '<div class="field-hint">还原会用备份里的数据<b>覆盖本门店全部业务数据</b>。'
      + '系统会先自动生成一份「还原前备份」，若发现不对可立即用那份退回。</div>';
    openModal('从备份还原', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-danger" onclick="submitRestore()">开始还原</button>', 'mid');
  };

  window.submitRestore = async function () {
    try {
      const input = document.getElementById('bkRestoreFile');
      const file = input && input.files && input.files[0];
      if (!file) { modalError('bkRestoreErr', '请选择备份文件'); return; }
      const confirm = cval('bkRestoreConfirm');
      if (confirm !== 'RESTORE') {
        modalError('bkRestoreErr', '请完整输入 RESTORE 确认');
        return;
      }
      const fd = new FormData();
      fd.append('file', file);
      fd.append('confirm', confirm);
      modalError('bkRestoreErr', '');
      banner('info', '正在还原，请勿关闭页面…');
      const r = await uploadApi('/api/v1/clinic/backup/restore', fd);
      closeModal();
      const skipped = (r.skippedTables || []).join('；');
      banner('info', '还原完成：' + r.tableCount + ' 张表 ' + r.rowCount + ' 行'
        + (skipped ? '；已跳过：' + skipped : ''));
      loadBackup();
    } catch (e) { modalError('bkRestoreErr', e.message); }
  };

  // ==================== v35 咨询与转介（迁移自智齿云 online_consults / patient_referrals） ====================
  const CS_STATUS = { NEW: '待接待', CLAIMED: '接待中', CONVERTED: '已转化', CLOSED: '已关闭', INVALID: '无效' };
  const CS_TAG = { NEW: 'tag-red', CLAIMED: 'tag-amber', CONVERTED: 'tag-green', CLOSED: 'tag-gray', INVALID: 'tag-gray' };
  const CS_CHANNEL = { WECHAT: '微信', WEB: '网页', PHONE: '电话', INAPP: '站内' };
  const RF_STATUS = { PENDING: '待跟进', ARRIVED: '已到店', CONVERTED: '已成交', EXPIRED: '已过期', CANCELLED: '已取消' };
  const RF_TAG = { PENDING: 'tag-amber', ARRIVED: 'tag-blue', CONVERTED: 'tag-green', EXPIRED: 'tag-gray', CANCELLED: 'tag-gray' };
  const RF_TYPE = { NEW: '老带新', BRANCH: '门店转诊' };
  const RF_REWARD = { NONE: '无', PENDING: '待发放', GRANTED: '已发放' };
  const CS = { tab: 'session', sessions: [], referrals: [] };

  async function loadConsult() {
    try {
      const stats = await api('/api/v1/clinic/consult/stats');
      document.getElementById('consultStats').innerHTML = [
        ['待接待', stats.newCount], ['接待中', stats.claimedCount],
        ['今日新咨询', stats.todayNew], ['本月转化到店', stats.convertedThisMonth],
        ['转介待跟进', stats.referralPending], ['奖励待发放', stats.rewardPending]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0]) + '</div><div class="v">'
          + esc(c[1]) + '</div></div>';
      }).join('');

      if (CS.tab === 'session') {
        const q = new URLSearchParams();
        if (cval('csStatus')) q.set('status', cval('csStatus'));
        if (cval('csKeyword')) q.set('keyword', cval('csKeyword'));
        CS.sessions = await api('/api/v1/clinic/consult/sessions?' + q.toString()) || [];
        renderConsultSessions();
      } else {
        const q = new URLSearchParams();
        if (cval('rfStatus')) q.set('status', cval('rfStatus'));
        if (cval('rfKeyword')) q.set('keyword', cval('rfKeyword'));
        CS.referrals = await api('/api/v1/clinic/consult/referrals?' + q.toString()) || [];
        renderReferrals();
      }
    } catch (e) { cFail(e); }
  }
  window.loadConsult = loadConsult;

  window.switchConsultTab = function (tab) {
    CS.tab = tab;
    document.getElementById('consultPanelSession').style.display = tab === 'session' ? '' : 'none';
    document.getElementById('consultPanelReferral').style.display = tab === 'referral' ? '' : 'none';
    document.getElementById('consultTabSession').className = 'btn ' + (tab === 'session' ? 'btn-primary' : 'btn-ghost');
    document.getElementById('consultTabReferral').className = 'btn ' + (tab === 'referral' ? 'btn-primary' : 'btn-ghost');
    loadConsult();
  };

  function renderConsultSessions() {
    const body = document.getElementById('consultBody');
    if (!body) return;
    const can = has('clinic:consult:manage');
    body.innerHTML = CS.sessions.length ? CS.sessions.map(function (s) {
      let acts = '';
      if (can && (s.status === 'NEW' || s.status === 'CLAIMED')) {
        acts = '<a href="javascript:void(0)" onclick="openConsultReply(\'' + s.id + '\')">回复</a>'
          + ' · <a href="javascript:void(0)" onclick="openConsultConvert(\'' + s.id + '\')">转化到店</a>'
          + ' · <a href="javascript:void(0)" onclick="closeConsult(\'' + s.id + '\')">关闭</a>'
          + ' · <a href="javascript:void(0)" onclick="invalidConsult(\'' + s.id + '\')">无效</a>';
      } else if (can) {
        acts = '<a href="javascript:void(0)" onclick="openConsultReply(\'' + s.id + '\')">查看</a>';
      } else {
        acts = '—';
      }
      return '<tr><td>' + esc((s.createdAt || '').replace('T', ' ').slice(0, 16)) + '</td>'
        + '<td>' + esc(s.patientName || '—') + '</td><td>' + esc(s.phone || '—') + '</td>'
        + '<td>' + esc(CS_CHANNEL[s.channel] || s.channel) + '</td>'
        + '<td>' + esc(s.intentItem || '—') + '</td>'
        + '<td style="max-width:300px">' + esc(s.content) + '</td>'
        + '<td><span class="tag ' + (CS_TAG[s.status] || 'tag-gray') + '">'
        + esc(CS_STATUS[s.status] || s.status) + '</span></td>'
        + '<td>' + esc(s.assignedTo || '—') + '</td>'
        + '<td><div class="row-actions">' + acts + '</div></td></tr>';
    }).join('') : '<tr><td colspan="9" class="empty">暂无咨询记录</td></tr>';
  }

  function renderReferrals() {
    const body = document.getElementById('referralBody');
    if (!body) return;
    const can = has('clinic:consult:manage');
    body.innerHTML = CS.referrals.length ? CS.referrals.map(function (r) {
      let acts = [];
      if (can) {
        if (r.status === 'PENDING') acts.push('<a href="javascript:void(0)" onclick="advanceReferral(\'' + r.id + '\',\'ARRIVED\')">到店</a>');
        if (r.status === 'PENDING' || r.status === 'ARRIVED') {
          acts.push('<a href="javascript:void(0)" onclick="advanceReferral(\'' + r.id + '\',\'CONVERTED\')">成交</a>');
          acts.push('<a href="javascript:void(0)" onclick="advanceReferral(\'' + r.id + '\',\'CANCELLED\')">取消</a>');
        }
        if (r.rewardStatus === 'PENDING') {
          acts.push('<a href="javascript:void(0)" onclick="retryReferralReward(\'' + r.id + '\')">补发积分</a>');
        }
      }
      return '<tr><td>' + esc((r.createdAt || '').replace('T', ' ').slice(0, 16)) + '</td>'
        + '<td>' + esc(r.referralNo) + '</td><td>' + esc(RF_TYPE[r.referralType] || r.referralType) + '</td>'
        + '<td>' + esc(r.referrerName || '—') + (r.referrerPhone ? '<br>' + esc(r.referrerPhone) : '') + '</td>'
        + '<td>' + esc(r.referredName) + (r.referredPhone ? '<br>' + esc(r.referredPhone) : '') + '</td>'
        + '<td><span class="tag ' + (RF_TAG[r.status] || 'tag-gray') + '">'
        + esc(RF_STATUS[r.status] || r.status) + '</span></td>'
        + '<td>' + esc(r.rewardPoints || 0) + ' 分 · ' + esc(RF_REWARD[r.rewardStatus] || r.rewardStatus) + '</td>'
        + '<td style="max-width:240px">' + esc(r.rewardRemark || r.remark || '—') + '</td>'
        + '<td><div class="row-actions">' + (acts.join(' · ') || '—') + '</div></td></tr>';
    }).join('') : '<tr><td colspan="9" class="empty">暂无转介记录</td></tr>';
  }

  window.openConsultModal = async function () {
    await ensurePatients();
    const opts = '<option value="">未建档潜在患者（按手机号自动匹配）</option>'
      + (state.patients || []).slice(0, 300).map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name) + (p.phone ? ' · ' + esc(p.phone) : '') + '</option>';
      }).join('');
    const body = '<div id="csErr" class="login-error"></div>'
      + '<div class="field"><label>关联患者</label><select id="csPatient">' + opts + '</select></div>'
      + '<div class="field-row"><div class="field"><label>姓名 *</label><input id="csName"></div>'
      + '<div class="field"><label>手机号</label><input id="csPhone" placeholder="转化时按此号匹配/建档"></div></div>'
      + '<div class="field-row"><div class="field"><label>渠道</label><select id="csChannel">'
      + '<option value="WECHAT">微信</option><option value="WEB">网页</option>'
      + '<option value="PHONE">电话</option><option value="INAPP">站内</option></select></div>'
      + '<div class="field"><label>来源</label><input id="csSource" placeholder="小程序 / 朋友圈 / 到店"></div></div>'
      + '<div class="field"><label>意向项目</label><input id="csIntent" placeholder="如：种植、正畸"></div>'
      + '<div class="field"><label>咨询内容 *</label><textarea id="csContent" rows="4"></textarea></div>';
    openModal('新建咨询', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitConsult()">保存</button>', 'mid');
  };

  window.submitConsult = async function () {
    try {
      if (!cval('csName') || !cval('csContent')) {
        modalError('csErr', '姓名与咨询内容都要填写');
        return;
      }
      await api('/api/v1/clinic/consult/sessions', { method: 'POST', body: {
        patientId: cval('csPatient') || null,
        patientName: cval('csName'),
        phone: cval('csPhone') || null,
        channel: cval('csChannel'),
        source: cval('csSource') || null,
        intentItem: cval('csIntent') || null,
        content: cval('csContent')
      } });
      closeModal();
      cOk('咨询已登记');
      loadConsult();
    } catch (e) { modalError('csErr', e.message); }
  };

  window.openConsultReply = async function (id) {
    try {
      const msgs = await api('/api/v1/clinic/consult/sessions/' + id + '/messages') || [];
      const list = msgs.map(function (m) {
        const who = m.senderRole === 'PATIENT' ? '患者' : (m.senderRole === 'STAFF' ? (m.createdBy || '员工') : '系统');
        return '<div class="field-hint"><b>' + esc(who) + '</b> · '
          + esc((m.createdAt || '').replace('T', ' ').slice(0, 16)) + '<br>' + esc(m.content) + '</div>';
      }).join('') || '<div class="field-hint">暂无消息</div>';
      const body = '<div id="csReplyErr" class="login-error"></div>' + list
        + '<div class="field"><label>回复内容</label><textarea id="csReply" rows="3"></textarea></div>';
      openModal('咨询对话', body,
        '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
        + '<button class="btn btn-primary" onclick="submitConsultReply(\'' + id + '\')">发送回复</button>', 'mid');
    } catch (e) { cFail(e); }
  };

  window.submitConsultReply = async function (id) {
    try {
      if (!cval('csReply')) { modalError('csReplyErr', '请输入回复内容'); return; }
      await api('/api/v1/clinic/consult/sessions/' + id + '/messages',
        { method: 'POST', body: { content: cval('csReply') } });
      closeModal();
      cOk('已回复');
      loadConsult();
    } catch (e) { modalError('csReplyErr', e.message); }
  };

  window.openConsultConvert = async function (id) {
    await ensurePatients();
    const opts = '<option value="">按手机号自动匹配 / 建档</option>'
      + (state.patients || []).slice(0, 300).map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name) + (p.phone ? ' · ' + esc(p.phone) : '') + '</option>';
      }).join('');
    const body = '<div id="csConvertErr" class="login-error"></div>'
      + '<div class="field"><label>到店档案</label><select id="csConvertPatient">' + opts + '</select></div>'
      + '<div class="field"><label>备注</label><input id="csConvertRemark" placeholder="如：已约下周种植初诊"></div>'
      + '<div class="field-hint">不选档案时：先按咨询手机号匹配现有档案，没有就当场建档并关联。</div>';
    openModal('转化到店', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitConsultConvert(\'' + id + '\')">确认转化</button>', 'mid');
  };

  window.submitConsultConvert = async function (id) {
    try {
      await api('/api/v1/clinic/consult/sessions/' + id + '/convert', { method: 'POST', body: {
        patientId: cval('csConvertPatient') || null,
        remark: cval('csConvertRemark') || null
      } });
      closeModal();
      cOk('已转化到店');
      loadConsult();
    } catch (e) { modalError('csConvertErr', e.message); }
  };

  window.closeConsult = async function (id) {
    const remark = window.prompt('关闭原因（可留空）', '已答复，暂不到店');
    if (remark === null) return;
    try {
      await api('/api/v1/clinic/consult/sessions/' + id + '/close',
        { method: 'POST', body: { content: remark || null } });
      cOk('咨询已关闭');
      loadConsult();
    } catch (e) { cFail(e); }
  };

  window.invalidConsult = async function (id) {
    const remark = window.prompt('无效原因', '广告 / 骚扰 / 重复提交');
    if (remark === null) return;
    try {
      await api('/api/v1/clinic/consult/sessions/' + id + '/invalid',
        { method: 'POST', body: { content: remark || null } });
      loadConsult();
    } catch (e) { cFail(e); }
  };

  window.openReferralModal = async function () {
    await ensurePatients();
    const opts = '<option value="">不指定（按手机号匹配介绍人）</option>'
      + (state.patients || []).slice(0, 300).map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name) + (p.phone ? ' · ' + esc(p.phone) : '') + '</option>';
      }).join('');
    const body = '<div id="rfErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>类型</label><select id="rfType">'
      + '<option value="NEW">老带新</option><option value="BRANCH">门店转诊</option></select></div>'
      + '<div class="field"><label>奖励积分</label><input id="rfPoints" type="number" min="0" max="100000" value="100"></div></div>'
      + '<div class="field"><label>介绍人（系统内档案）</label><select id="rfReferrer">' + opts + '</select></div>'
      + '<div class="field-row"><div class="field"><label>介绍人姓名</label><input id="rfReferrerName"></div>'
      + '<div class="field"><label>介绍人手机号</label><input id="rfReferrerPhone"></div></div>'
      + '<div class="field-row"><div class="field"><label>被介绍人姓名 *</label><input id="rfReferredName"></div>'
      + '<div class="field"><label>被介绍人手机号</label><input id="rfReferredPhone"></div></div>'
      + '<div class="field"><label>备注</label><input id="rfRemark"></div>';
    openModal('登记转介', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitReferral()">保存</button>', 'mid');
  };

  window.submitReferral = async function () {
    try {
      if (!cval('rfReferredName')) { modalError('rfErr', '请填写被介绍人姓名'); return; }
      await api('/api/v1/clinic/consult/referrals', { method: 'POST', body: {
        referrerPatientId: cval('rfReferrer') || null,
        referrerName: cval('rfReferrerName') || null,
        referrerPhone: cval('rfReferrerPhone') || null,
        referredName: cval('rfReferredName'),
        referredPhone: cval('rfReferredPhone') || null,
        referralType: cval('rfType'),
        rewardPoints: Number(cval('rfPoints') || 0),
        remark: cval('rfRemark') || null
      } });
      closeModal();
      cOk('转介已登记');
      loadConsult();
    } catch (e) { modalError('rfErr', e.message); }
  };

  window.advanceReferral = async function (id, status) {
    if (status === 'CONVERTED' && !window.confirm('确认该转介已成交？将按登记积分为介绍人发放奖励。')) return;
    try {
      const r = await api('/api/v1/clinic/consult/referrals/' + id + '/status',
        { method: 'POST', body: { status: status } });
      cOk('已更新为「' + (RF_STATUS[r.status] || r.status) + '」'
        + (r.rewardStatus === 'GRANTED' ? '，奖励已发放'
          : (r.rewardStatus === 'PENDING' ? '，奖励待发放：' + (r.rewardRemark || '') : '')));
      loadConsult();
    } catch (e) { cFail(e); }
  };

  window.retryReferralReward = async function (id) {
    try {
      await api('/api/v1/clinic/consult/referrals/' + id + '/reward', { method: 'POST' });
      cOk('奖励已补发');
      loadConsult();
    } catch (e) { cFail(e); }
  };

  // ==================== v36 考勤排班（迁移自智齿云 employees / employee_schedules / attendance） ====================
  const ATT_STATUS = { NORMAL: '正常', LATE: '迟到', EARLY: '早退', LATE_EARLY: '迟到且早退', ABSENT: '缺勤', LEAVE: '请假', MANUAL: '补录' };
  const ATT_TAG = { NORMAL: 'tag-green', LATE: 'tag-amber', EARLY: 'tag-amber', LATE_EARLY: 'tag-red', ABSENT: 'tag-red', LEAVE: 'tag-blue', MANUAL: 'tag-gray' };
  const ATT_SHIFT_ABBR = { '早班': '早', '中班': '中', '晚班': '晚' };
  const ATT = { tab: 'schedule', employees: [], schedules: [], month: '', doctors: [] };

  function attMonthValue() {
    const el = document.getElementById('attMonth');
    if (el && el.value) return el.value;
    const d = new Date();
    return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2);
  }

  async function loadAttendance() {
    try {
      const month = attMonthValue();
      ATT.month = month;
      const stats = await api('/api/v1/clinic/attendance/stats?month=' + month);
      document.getElementById('attStats').innerHTML = [
        ['在职员工', stats.employeeCount], ['本月排班天数', stats.scheduledDays],
        ['今日排班/已打卡', stats.todayScheduled + ' / ' + stats.todayClocked],
        ['本月迟到/早退', stats.monthLate + ' / ' + stats.monthEarly],
        ['本月缺卡', stats.monthMissing], ['本月工时', stats.monthHours + ' 小时']
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0]) + '</div><div class="v">'
          + esc(c[1]) + '</div></div>';
      }).join('');

      if (!ATT.employees.length) {
        ATT.employees = await api('/api/v1/clinic/attendance/employees') || [];
        fillAttEmployeeSelects();
      }
      if (!ATT.doctors.length) {
        ATT.doctors = await api('/api/v1/ops/doctors').catch(function () { return []; }) || [];
      }
      if (ATT.tab === 'schedule') {
        ATT.schedules = await api('/api/v1/clinic/attendance/schedules?month=' + month) || [];
        renderAttMatrix();
      } else if (ATT.tab === 'record') {
        await loadAttRecords();
      } else {
        renderAttEmployees();
      }
    } catch (e) { cFail(e); }
  }
  window.loadAttendance = loadAttendance;

  function fillAttEmployeeSelects() {
    const opts = function (allLabel) {
      return (allLabel ? '<option value="">' + allLabel + '</option>' : '')
        + ATT.employees.filter(function (e) { return e.status === 'ACTIVE'; }).map(function (e) {
          return '<option value="' + e.id + '">' + esc(e.name) + '（' + esc(e.empNo) + '）</option>';
        }).join('');
    };
    ['attEmpFilter', 'attClockEmp', 'attManualEmp', 'attCellEmp'].forEach(function (id) {
      const el = document.getElementById(id);
      if (el) el.innerHTML = opts(id === 'attEmpFilter' ? '全部员工' : '');
    });
    const batch = document.getElementById('attBatchEmps');
    if (batch) {
      batch.innerHTML = ATT.employees.filter(function (e) { return e.status === 'ACTIVE'; })
        .map(function (e) {
          return '<option value="' + e.id + '">' + esc(e.name) + '（' + esc(e.empNo) + '）</option>';
        }).join('');
    }
  }

  window.switchAttTab = function (tab) {
    ATT.tab = tab;
    ['schedule', 'record', 'employee'].forEach(function (t) {
      document.getElementById('attPanel' + t.charAt(0).toUpperCase() + t.slice(1)).style.display = t === tab ? '' : 'none';
      document.getElementById('attTab' + t.charAt(0).toUpperCase() + t.slice(1)).className =
        'btn ' + (t === tab ? 'btn-primary' : 'btn-ghost');
    });
    loadAttendance();
  };

  function renderAttMatrix() {
    const box = document.getElementById('attMatrix');
    if (!box) return;
    const month = ATT.month;
    const y = Number(month.slice(0, 4));
    const m = Number(month.slice(5, 7));
    const days = new Date(y, m, 0).getDate();
    const emps = ATT.employees.filter(function (e) { return e.status === 'ACTIVE' || ATT.schedules.some(function (s) { return s.employeeId === e.id; }); });
    const map = {};
    ATT.schedules.forEach(function (s) {
      const key = s.employeeId + '|' + s.workDate;
      (map[key] = map[key] || []).push(s);
    });
    let html = '<table class="compact" style="font-size:12px"><thead><tr><th style="position:sticky;left:0;background:#fff">员工</th>';
    for (let d = 1; d <= days; d++) {
      const wd = new Date(y, m - 1, d).getDay();
      html += '<th style="min-width:30px;' + (wd === 0 || wd === 6 ? 'color:#ef4444' : '') + '">' + d + '</th>';
    }
    html += '</tr></thead><tbody>';
    const can = has('clinic:attendance:manage');
    emps.forEach(function (e) {
      html += '<tr><td style="position:sticky;left:0;background:#fff;white-space:nowrap">' + esc(e.name)
        + '<br><span class="field-hint">' + esc(e.department || '') + '</span></td>';
      for (let d = 1; d <= days; d++) {
        const date = month + '-' + ('0' + d).slice(-2);
        const list = map[e.id + '|' + date] || [];
        const label = list.map(function (s) { return ATT_SHIFT_ABBR[s.shift] || '班'; }).join('/');
        const tip = list.map(function (s) { return s.shift + ' ' + (s.startTime || '') + '-' + (s.endTime || ''); }).join('；');
        html += '<td style="text-align:center;cursor:pointer" title="' + esc(tip || '未排班') + '"'
          + (can ? ' onclick="openAttCell(\'' + e.id + '\',\'' + date + '\')"' : '') + '>'
          + (label ? '<b>' + esc(label) + '</b>' : '<span style="color:#cbd5e1">·</span>') + '</td>';
      }
      html += '</tr>';
    });
    html += '</tbody></table>';
    box.innerHTML = emps.length ? html : '<div class="empty" style="padding:20px">还没有在职员工，先到「员工档案」新增。</div>';
  }

  async function loadAttRecords() {
    const q = new URLSearchParams();
    const date = cval('attDate') || new Date().toISOString().slice(0, 10);
    q.set('from', date); q.set('to', date);
    if (cval('attEmpFilter')) q.set('employeeId', cval('attEmpFilter'));
    if (cval('attStatus')) q.set('status', cval('attStatus'));
    const list = await api('/api/v1/clinic/attendance/records?' + q.toString()) || [];
    const body = document.getElementById('attBody');
    if (!body) return;
    const nameOf = function (id) {
      const e = ATT.employees.filter(function (x) { return x.id === id; })[0];
      return e ? e.name : id;
    };
    body.innerHTML = list.length ? list.map(function (r) {
      const t = function (v) { return v ? v.replace('T', ' ').slice(0, 16) : '—'; };
      return '<tr><td>' + esc(r.workDate) + '</td><td>' + esc(nameOf(r.employeeId)) + '</td>'
        + '<td>' + esc(t(r.clockIn)) + '</td><td>' + esc(t(r.clockOut)) + '</td>'
        + '<td><span class="tag ' + (ATT_TAG[r.status] || 'tag-gray') + '">' + esc(ATT_STATUS[r.status] || r.status) + '</span></td>'
        + '<td>' + esc(r.lateMinutes || 0) + '</td><td>' + esc(r.earlyMinutes || 0) + '</td>'
        + '<td>' + esc(Math.round((r.workMinutes || 0) / 6) / 10) + ' 小时</td>'
        + '<td>' + esc(r.source || '—') + '</td><td>' + esc(r.remark || '—') + '</td></tr>';
    }).join('') : '<tr><td colspan="10" class="empty">当天还没有考勤记录</td></tr>';
  }

  function renderAttEmployees() {
    const body = document.getElementById('empBody');
    if (!body) return;
    const can = has('clinic:attendance:manage');
    body.innerHTML = ATT.employees.length ? ATT.employees.map(function (e) {
      return '<tr><td>' + esc(e.empNo) + '</td><td>' + esc(e.name) + '</td>'
        + '<td>' + esc(e.role || '—') + '</td><td>' + esc(e.department || '—') + '</td>'
        + '<td>' + esc(e.phone || '—') + '</td><td>' + esc(e.joinDate || '—') + '</td>'
        + '<td><span class="tag ' + (e.status === 'ACTIVE' ? 'tag-green' : 'tag-gray') + '">'
        + (e.status === 'ACTIVE' ? '在职' : '离职') + '</span></td>'
        + '<td><div class="row-actions">'
        + (can ? '<a href="javascript:void(0)" onclick="openEmployeeModal(\'' + e.id + '\')">编辑</a> · '
          + (e.status === 'ACTIVE'
            ? '<a href="javascript:void(0)" onclick="disableEmployee(\'' + e.id + '\')">办理离职</a>'
            : '<a href="javascript:void(0)" onclick="enableEmployee(\'' + e.id + '\')">恢复在职</a>')
          : '—')
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="8" class="empty">还没有员工档案</td></tr>';
  }

  window.openEmployeeModal = function (id) {
    const e = id ? ATT.employees.filter(function (x) { return x.id === id; })[0] : null;
    const body = '<div id="empErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>工号 *</label><input id="empNo" value="' + esc(e ? e.empNo : '') + '"></div>'
      + '<div class="field"><label>姓名 *</label><input id="empName" value="' + esc(e ? e.name : '') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>岗位</label><input id="empRole" value="' + esc(e ? e.role || '' : '') + '"></div>'
      + '<div class="field"><label>部门</label><input id="empDept" value="' + esc(e ? e.department || '' : '') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>手机号</label><input id="empPhone" value="' + esc(e ? e.phone || '' : '') + '"></div>'
      + '<div class="field"><label>入职日期</label><input id="empJoin" type="date" value="' + esc(e ? e.joinDate || '' : '') + '"></div></div>'
      + '<div class="field"><label>关联医生（可选，排班自动同步医生出诊）</label><select id="empDoctor">'
      + '<option value="">不关联</option>'
      + ATT.doctors.map(function (d) {
        return '<option value="' + esc(d.id) + '"'
          + (e && String(e.doctorId) === String(d.id) ? ' selected' : '') + '>'
          + esc(d.name) + (d.title ? '（' + esc(d.title) + '）' : '') + '</option>';
      }).join('')
      + '</select></div>'
      + '<div class="field"><label>备注</label><input id="empRemark" value="' + esc(e ? e.remark || '' : '') + '"></div>';
    openModal(e ? '编辑员工' : '新增员工', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitEmployee(' + (e ? "'" + e.id + "'" : 'null') + ')">保存</button>', 'mid');
  };

  window.submitEmployee = async function (id) {
    try {
      if (!cval('empNo') || !cval('empName')) { modalError('empErr', '工号与姓名都要填写'); return; }
      await api('/api/v1/clinic/attendance/employees' + (id ? '/' + id : ''), {
        method: id ? 'PUT' : 'POST',
        body: {
          empNo: cval('empNo'), name: cval('empName'), role: cval('empRole') || null,
          department: cval('empDept') || null, phone: cval('empPhone') || null,
          joinDate: cval('empJoin') || null, remark: cval('empRemark') || null,
          doctorId: cval('empDoctor') || null
        }
      });
      closeModal();
      cOk('员工已保存');
      ATT.employees = [];
      loadAttendance();
    } catch (e) { modalError('empErr', e.message); }
  };

  window.disableEmployee = async function (id) {
    if (!window.confirm('确认办理离职？离职后不能排班与打卡，历史考勤保留。')) return;
    try {
      await api('/api/v1/clinic/attendance/employees/' + id, { method: 'PUT', body: { status: 'LEFT' } });
      ATT.employees = [];
      loadAttendance();
    } catch (e) { cFail(e); }
  };

  window.enableEmployee = async function (id) {
    try {
      await api('/api/v1/clinic/attendance/employees/' + id, { method: 'PUT', body: { status: 'ACTIVE' } });
      ATT.employees = [];
      loadAttendance();
    } catch (e) { cFail(e); }
  };

  window.openBatchScheduleModal = function () {
    fillAttEmployeeSelects();
    const d = new Date();
    const body = '<div id="schErr" class="login-error"></div>'
      + '<div class="field"><label>员工 *（可多选）</label><select id="attBatchEmps" multiple size="6" style="width:100%"></select></div>'
      + '<div class="field-row"><div class="field"><label>开始日期 *</label><input id="schFrom" type="date" value="' + d.toISOString().slice(0, 10) + '"></div>'
      + '<div class="field"><label>结束日期 *</label><input id="schTo" type="date" value="' + d.toISOString().slice(0, 10) + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>班次</label><select id="schShift">'
      + '<option value="早班">早班 08:00-16:00</option><option value="中班">中班 12:00-20:00</option>'
      + '<option value="晚班">晚班 14:00-22:00</option></select></div>'
      + '<div class="field"><label>仅工作日</label><input id="schWorkday" type="checkbox"></div></div>'
      + '<div class="field"><label>备注</label><input id="schRemark"></div>';
    openModal('批量排班', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitBatchSchedule()">生成排班</button>', 'mid');
    fillAttEmployeeSelects();
  };

  window.submitBatchSchedule = async function () {
    try {
      const sel = document.getElementById('attBatchEmps');
      const ids = sel ? Array.prototype.slice.call(sel.selectedOptions).map(function (o) { return o.value; }) : [];
      if (!ids.length) { modalError('schErr', '请选择员工'); return; }
      const r = await api('/api/v1/clinic/attendance/schedules', { method: 'POST', body: {
        employeeIds: ids, from: cval('schFrom'), to: cval('schTo'), shift: cval('schShift'),
        workdayOnly: !!(document.getElementById('schWorkday') || {}).checked, remark: cval('schRemark') || null
      } });
      closeModal();
      cOk('新增 ' + r.created + ' 条排班' + (r.skipped ? '，跳过重复 ' + r.skipped + ' 条' : ''));
      loadAttendance();
    } catch (e) { modalError('schErr', e.message); }
  };

  window.openAttCell = function (employeeId, date) {
    const list = ATT.schedules.filter(function (s) { return s.employeeId === employeeId && s.workDate === date; });
    const existing = list.map(function (s) {
      return '<div class="field-hint">' + esc(s.shift) + ' ' + esc((s.startTime || '').slice(0, 5))
        + '-' + esc((s.endTime || '').slice(0, 5))
        + (has('clinic:attendance:manage')
          ? ' · <a href="javascript:void(0)" onclick="deleteAttSchedule(\'' + s.id + '\')">删除</a>' : '')
        + '</div>';
    }).join('');
    const body = '<div id="cellErr" class="login-error"></div>'
      + '<div class="field-hint">日期：' + esc(date) + '</div>' + (existing || '<div class="field-hint">当天暂无排班</div>')
      + '<div class="field"><label>新增班次</label><select id="cellShift">'
      + '<option value="早班">早班 08:00-16:00</option><option value="中班">中班 12:00-20:00</option>'
      + '<option value="晚班">晚班 14:00-22:00</option></select></div>';
    openModal('单日排班', body,
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + '<button class="btn btn-primary" onclick="submitAttCell(\'' + employeeId + '\',\'' + date + '\')">添加</button>', 'mid');
  };

  window.submitAttCell = async function (employeeId, date) {
    try {
      const r = await api('/api/v1/clinic/attendance/schedules', { method: 'POST', body: {
        employeeIds: [employeeId], from: date, to: date, shift: cval('cellShift')
      } });
      if (!r.created) { modalError('cellErr', '该班次已存在'); return; }
      closeModal();
      loadAttendance();
    } catch (e) { modalError('cellErr', e.message); }
  };

  window.deleteAttSchedule = async function (id) {
    try {
      await api('/api/v1/clinic/attendance/schedules/' + id, { method: 'DELETE' });
      closeModal();
      loadAttendance();
    } catch (e) { cFail(e); }
  };

  window.doClock = async function (kind) {
    try {
      const employeeId = cval('attClockEmp');
      if (!employeeId) { cFail(new Error('请先选择打卡员工')); return; }
      const r = await api('/api/v1/clinic/attendance/clock-' + kind + '?employeeId=' + employeeId,
        { method: 'POST' });
      cOk((kind === 'in' ? '上班打卡成功' : '下班打卡成功')
        + '（' + esc(ATT_STATUS[r.status] || r.status) + '）');
      loadAttendance();
    } catch (e) { cFail(e); }
  };

  window.openManualAttendance = function () {
    fillAttEmployeeSelects();
    const today = new Date().toISOString().slice(0, 10);
    const body = '<div id="manErr" class="login-error"></div>'
      + '<div class="field"><label>员工 *</label><select id="attManualEmp"></select></div>'
      + '<div class="field-row"><div class="field"><label>日期 *</label><input id="manDate" type="date" value="' + today + '"></div>'
      + '<div class="field"><label>状态</label><select id="manStatus">'
      + '<option value="NORMAL">正常</option><option value="LATE">迟到</option><option value="EARLY">早退</option>'
      + '<option value="LATE_EARLY">迟到且早退</option><option value="ABSENT">缺勤</option>'
      + '<option value="LEAVE">请假</option><option value="MANUAL">其他补录</option></select></div></div>'
      + '<div class="field-row"><div class="field"><label>上班时间</label><input id="manIn" type="datetime-local"></div>'
      + '<div class="field"><label>下班时间</label><input id="manOut" type="datetime-local"></div></div>'
      + '<div class="field"><label>备注</label><input id="manRemark" placeholder="补录原因，如：外出学习忘记打卡"></div>';
    openModal('考勤补录', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitManualAttendance()">保存</button>', 'mid');
    fillAttEmployeeSelects();
  };

  window.submitManualAttendance = async function () {
    try {
      if (!cval('attManualEmp') || !cval('manDate')) { modalError('manErr', '请选择员工与日期'); return; }
      await api('/api/v1/clinic/attendance/records', { method: 'POST', body: {
        employeeId: cval('attManualEmp'), workDate: cval('manDate'), status: cval('manStatus'),
        clockIn: cval('manIn') || null, clockOut: cval('manOut') || null, remark: cval('manRemark') || null
      } });
      closeModal();
      cOk('补录已保存');
      loadAttendance();
    } catch (e) { modalError('manErr', e.message); }
  };

  // ==================== v37 价目与模板（迁移自智齿云 tech_items / tech_combos / receipt_templates） ====================
  const PT_TYPE = {
    receipt: '收费票据', medical_record: '病历', treatment: '治疗单', prescription: '处方',
    consent: '知情同意书', appointment: '预约单', imaging_report: '检查报告',
    // v41：技工单随件送厂的 job slip；牙位/色号/交期/加工厂在票据版式里排不下
    job_slip: '技工单'
  };
  const TPL = { tab: 'charge', charges: [], combos: [], prints: [], comboLines: [] };

  async function loadTemplate() {
    const show = function (id, on) {
      const el = document.getElementById(id);
      if (el) el.style.display = on ? '' : 'none';
    };
    show('tplAddItem', TPL.tab === 'charge');
    show('tplAddCombo', TPL.tab === 'combo');
    show('tplAddPrint', TPL.tab === 'print');
    try {
      if (!TPL.charges.length) {
        TPL.charges = await api('/api/v1/clinic/template/charges') || [];
      }
      if (TPL.tab === 'charge') {
        const q = new URLSearchParams();
        if (cval('ciKeyword')) q.set('keyword', cval('ciKeyword'));
        if (cval('ciInsurance')) q.set('insurance', cval('ciInsurance'));
        if (cval('ciEnabled')) q.set('enabled', cval('ciEnabled'));
        const list = await api('/api/v1/clinic/template/charges?' + q.toString()) || [];
        renderChargeItems(list);
      } else if (TPL.tab === 'combo') {
        const q = new URLSearchParams();
        if (cval('cbKeyword')) q.set('keyword', cval('cbKeyword'));
        if (cval('cbEnabled')) q.set('enabled', cval('cbEnabled'));
        TPL.combos = await api('/api/v1/clinic/template/combos?' + q.toString()) || [];
        renderCombos();
      } else {
        const q = new URLSearchParams();
        if (cval('ptType')) q.set('type', cval('ptType'));
        TPL.prints = await api('/api/v1/clinic/template/prints?' + q.toString()) || [];
        renderPrints();
      }
    } catch (e) { cFail(e); }
  }
  window.loadTemplate = loadTemplate;

  window.switchTemplateTab = function (tab) {
    TPL.tab = tab;
    ['charge', 'combo', 'print'].forEach(function (t) {
      document.getElementById('tplPanel' + t.charAt(0).toUpperCase() + t.slice(1)).style.display = t === tab ? '' : 'none';
      document.getElementById('tplTab' + t.charAt(0).toUpperCase() + t.slice(1)).className =
        'btn ' + (t === tab ? 'btn-primary' : 'btn-ghost');
    });
    loadTemplate();
  };

  // P0-3/P2-3：删除此处的重复 money 定义（原为 toFixed(2)，函数提升后覆盖了文件开头
  // 带 ¥ 与千分位的统一版本，导致全站金额显示丢符号）。金额格式化统一走文件顶部 money()。

  function renderChargeItems(list) {
    const body = document.getElementById('chargeBody');
    if (!body) return;
    const can = has('clinic:template:manage');
    body.innerHTML = list.length ? list.map(function (c) {
      return '<tr><td>' + esc(c.code) + '</td><td>' + esc(c.name) + '</td>'
        + '<td>' + esc(c.category || '—') + '</td><td>' + esc(c.medicalInsurance || '—') + '</td>'
        + '<td>' + esc(c.billingUnit || '—') + '</td><td>' + money(c.outpatientPrice) + '</td>'
        + '<td>' + money(c.insurancePrice1) + '</td><td>' + money(c.limitPrice) + '</td>'
        + '<td><span class="tag ' + (c.enabled ? 'tag-green' : 'tag-gray') + '">'
        + (c.enabled ? '启用' : '停用') + '</span></td>'
        + '<td><div class="row-actions">'
        + (can ? '<a href="javascript:void(0)" onclick="openChargeItemModal(\'' + c.id + '\')">编辑</a>'
          + ' · <a href="javascript:void(0)" onclick="toggleChargeItem(\'' + c.id + '\',' + (c.enabled ? 'false' : 'true') + ')">'
          + (c.enabled ? '停用' : '启用') + '</a>' : '—')
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="10" class="empty">没有匹配的价目</td></tr>';
  }

  window.openChargeItemModal = function (id) {
    const c = id ? TPL.charges.filter(function (x) { return x.id === id; })[0] || {} : {};
    const body = '<div id="ciErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>编码 *</label><input id="ciCode" value="' + esc(c.code || '') + '"></div>'
      + '<div class="field"><label>名称 *</label><input id="ciName" value="' + esc(c.name || '') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>分类</label><input id="ciCategory" value="' + esc(c.category || '') + '"></div>'
      + '<div class="field"><label>技术/耗材</label><select id="ciTech">'
      + '<option value="技术"' + (c.techFlag === '耗材' ? '' : ' selected') + '>技术</option>'
      + '<option value="耗材"' + (c.techFlag === '耗材' ? ' selected' : '') + '>耗材</option></select></div></div>'
      + '<div class="field-row"><div class="field"><label>医保类别</label><select id="ciIns">'
      + ['甲类', '乙类', '自费'].map(function (v) {
        return '<option value="' + v + '"' + (c.medicalInsurance === v ? ' selected' : '') + '>' + v + '</option>';
      }).join('') + '</select></div>'
      + '<div class="field"><label>计价单位</label><input id="ciUnit" value="' + esc(c.billingUnit || '') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>门诊价</label><input id="ciPrice" type="number" step="0.01" min="0" value="' + (c.outpatientPrice || 0) + '"></div>'
      + '<div class="field"><label>医保价1</label><input id="ciInsPrice" type="number" step="0.01" min="0" value="' + (c.insurancePrice1 || 0) + '"></div>'
      + '<div class="field"><label>限价</label><input id="ciLimit" type="number" step="0.01" min="0" value="' + (c.limitPrice || 0) + '"></div></div>'
      + '<div class="field"><label>服务内容与价格构成</label><textarea id="ciContent" rows="2">' + esc(c.serviceContent || '') + '</textarea></div>'
      + '<div class="field"><label>计价说明</label><input id="ciNote" value="' + esc(c.pricingNote || '') + '"></div>';
    openModal(id ? '编辑价目' : '新增价目', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitChargeItem(' + (id ? "'" + id + "'" : 'null') + ')">保存</button>', 'mid');
  };

  window.submitChargeItem = async function (id) {
    try {
      if (!cval('ciCode') || !cval('ciName')) { modalError('ciErr', '编码与名称都要填写'); return; }
      await api('/api/v1/clinic/template/charges' + (id ? '/' + id : ''), {
        method: id ? 'PUT' : 'POST',
        body: {
          code: cval('ciCode'), name: cval('ciName'), category: cval('ciCategory') || null,
          techFlag: cval('ciTech'), medicalInsurance: cval('ciIns'), billingUnit: cval('ciUnit') || null,
          outpatientPrice: Number(cval('ciPrice') || 0), insurancePrice1: Number(cval('ciInsPrice') || 0),
          limitPrice: Number(cval('ciLimit') || 0), serviceContent: cval('ciContent') || null,
          pricingNote: cval('ciNote') || null
        }
      });
      closeModal();
      cOk('价目已保存');
      TPL.charges = [];
      loadTemplate();
    } catch (e) { modalError('ciErr', e.message); }
  };

  window.toggleChargeItem = async function (id, enabled) {
    try {
      await api('/api/v1/clinic/template/charges/' + id, { method: 'PUT', body: { enabled: enabled } });
      TPL.charges = [];
      loadTemplate();
    } catch (e) { cFail(e); }
  };

  function renderCombos() {
    const body = document.getElementById('comboBody');
    if (!body) return;
    const can = has('clinic:template:manage');
    body.innerHTML = TPL.combos.length ? TPL.combos.map(function (c) {
      let lines = [];
      try { lines = JSON.parse(c.itemsJson || '[]'); } catch (e) { lines = []; }
      return '<tr><td>' + esc(c.name) + '<br><span class="field-hint">' + esc(c.code || '') + '</span></td>'
        + '<td>' + esc(c.category || '—') + '</td><td>' + lines.length + ' 项</td>'
        + '<td><b>' + money(c.totalFee) + '</b></td>'
        + '<td><span class="tag ' + (c.enabled ? 'tag-green' : 'tag-gray') + '">'
        + (c.enabled ? '启用' : '停用') + '</span></td>'
        + '<td><div class="row-actions"><a href="javascript:void(0)" onclick="viewCombo(\'' + c.id + '\')">明细</a>'
        + (can ? ' · <a href="javascript:void(0)" onclick="openComboModal(\'' + c.id + '\')">编辑</a>'
          + ' · <a href="javascript:void(0)" onclick="toggleCombo(\'' + c.id + '\',' + (c.enabled ? 'false' : 'true') + ')">'
          + (c.enabled ? '停用' : '启用') + '</a>' : '')
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="6" class="empty">没有收费组合</td></tr>';
  }

  window.viewCombo = function (id) {
    const c = TPL.combos.filter(function (x) { return x.id === id; })[0];
    if (!c) return;
    let lines = [];
    try { lines = JSON.parse(c.itemsJson || '[]'); } catch (e) { lines = []; }
    const html = lines.map(function (l, i) {
      return '<tr><td>' + (i + 1) + '</td><td>' + esc(l.name) + '</td><td>' + esc(l.unit || '—') + '</td>'
        + '<td>' + money(l.price) + '</td><td>' + esc(l.quantity) + '</td>'
        + '<td>' + money(Number(l.price || 0) * Number(l.quantity || 0)) + '</td></tr>';
    }).join('') || '<tr><td colspan="6" class="empty">无明细</td></tr>';
    openModal(c.name + ' · 明细',
      '<div class="tbl-wrap"><table class="compact"><thead><tr><th>#</th><th>项目</th><th>单位</th>'
      + '<th>单价</th><th>数量</th><th>小计</th></tr></thead><tbody>' + html + '</tbody></table></div>'
      + '<div style="text-align:right;margin-top:8px"><b>合计：' + money(c.totalFee) + '</b></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>', 'mid');
  };

  // P0-3：原函数名与开单链路的 ensureChargeItems 重复，函数提升后覆盖后者，
  // 导致开单/病历/处置单填了 TPL.charges 而 chargeDatalistHtml 读 state.chargeItems 恒空。
  // 模板管理链路独立改名，两套缓存互不覆盖。
  async function ensureTplChargeItems() {
    if (!TPL.charges.length) {
      TPL.charges = await api('/api/v1/clinic/template/charges?enabled=true') || [];
    }
  }

  window.openComboModal = async function (id) {
    await ensureTplChargeItems();
    const c = id ? TPL.combos.filter(function (x) { return x.id === id; })[0] || {} : {};
    let lines = [];
    if (c.itemsJson) {
      try { lines = JSON.parse(c.itemsJson) || []; } catch (e) { lines = []; }
    }
    TPL.comboLines = lines.map(function (l) {
      return { name: l.name, code: l.code || null, category: l.category || null, unit: l.unit || null,
        price: Number(l.price || 0), quantity: Number(l.quantity || 0) };
    });
    const opts = TPL.charges.map(function (x) {
      return '<option value="' + x.id + '">' + esc(x.name) + ' · ' + money(x.outpatientPrice) + '</option>';
    }).join('');
    const body = '<div id="cbErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>名称 *</label><input id="cbName" value="' + esc(c.name || '') + '"></div>'
      + '<div class="field"><label>分类</label><input id="cbCategory" value="' + esc(c.category || '') + '"></div></div>'
      + '<div class="field-row"><div class="field"><label>编码</label><input id="cbCode" value="' + esc(c.code || '') + '"></div>'
      + '<div class="field"><label>备注</label><input id="cbRemark" value="' + esc(c.remark || '') + '"></div></div>'
      + '<div class="field"><label>添加明细</label><div style="display:flex;gap:8px">'
      + '<select id="cbItemSel" style="flex:1">' + opts + '</select>'
      + '<input id="cbItemQty" type="number" min="0" max="999" value="1" style="width:80px">'
      + '<button class="btn btn-ghost" onclick="addComboLine()">添加</button></div></div>'
      + '<div id="comboLinesBox"></div>';
    openModal(id ? '编辑收费组合' : '新增收费组合', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitCombo(' + (id ? "'" + id + "'" : 'null') + ')">保存</button>', 'mid');
    renderComboLines();
  };

  function renderComboLines() {
    const box = document.getElementById('comboLinesBox');
    if (!box) return;
    if (!TPL.comboLines.length) {
      box.innerHTML = '<div class="field-hint">还没有明细，至少添加 1 项。</div>';
      return;
    }
    let total = 0;
    const rows = TPL.comboLines.map(function (l, i) {
      const sub = Number(l.price || 0) * Number(l.quantity || 0);
      total += sub;
      return '<tr><td>' + esc(l.name) + '</td><td>' + money(l.price) + '</td>'
        + '<td><input type="number" min="0" max="999" value="' + l.quantity + '" style="width:70px" '
        + 'onchange="updateComboQty(' + i + ',this.value)"></td><td>' + money(sub) + '</td>'
        + '<td><a href="javascript:void(0)" onclick="removeComboLine(' + i + ')">删除</a></td></tr>';
    }).join('');
    box.innerHTML = '<table class="compact"><thead><tr><th>项目</th><th>单价</th><th>数量</th><th>小计</th><th></th></tr></thead>'
      + '<tbody>' + rows + '</tbody></table>'
      + '<div style="text-align:right;margin-top:6px"><b>合计：' + money(total) + '</b></div>';
  }

  window.addComboLine = function () {
    const sel = document.getElementById('cbItemSel');
    const item = TPL.charges.filter(function (x) { return String(x.id) === String(sel.value); })[0];
    if (!item) { modalError('cbErr', '请选择要添加的价目'); return; }
    const qty = Number((document.getElementById('cbItemQty') || {}).value || 1);
    if (qty < 0 || qty > 999) { modalError('cbErr', '数量需在 0~999 之间'); return; }
    TPL.comboLines.push({ name: item.name, code: item.code, category: item.category || null,
      unit: item.billingUnit || null, price: Number(item.outpatientPrice || 0), quantity: qty });
    renderComboLines();
  };

  window.updateComboQty = function (i, v) {
    const q = Number(v || 0);
    if (q < 0 || q > 999) { cFail(new Error('数量需在 0~999 之间')); return; }
    TPL.comboLines[i].quantity = q;
    renderComboLines();
  };

  window.removeComboLine = function (i) {
    TPL.comboLines.splice(i, 1);
    renderComboLines();
  };

  window.submitCombo = async function (id) {
    try {
      if (!cval('cbName')) { modalError('cbErr', '请填写组合名称'); return; }
      if (!TPL.comboLines.length) { modalError('cbErr', '至少添加 1 个明细项目'); return; }
      await api('/api/v1/clinic/template/combos' + (id ? '/' + id : ''), {
        method: id ? 'PUT' : 'POST',
        body: {
          code: cval('cbCode') || null, name: cval('cbName'), category: cval('cbCategory') || null,
          remark: cval('cbRemark') || null, items: TPL.comboLines
        }
      });
      closeModal();
      cOk('收费组合已保存');
      loadTemplate();
    } catch (e) { modalError('cbErr', e.message); }
  };

  window.toggleCombo = async function (id, enabled) {
    try {
      await api('/api/v1/clinic/template/combos/' + id, { method: 'PUT', body: { enabled: enabled } });
      loadTemplate();
    } catch (e) { cFail(e); }
  };

  function renderPrints() {
    const body = document.getElementById('printBody');
    if (!body) return;
    const can = has('clinic:template:manage');
    body.innerHTML = TPL.prints.length ? TPL.prints.map(function (t) {
      return '<tr><td>' + esc(t.name) + '</td><td>' + esc(PT_TYPE[t.templateType] || t.templateType) + '</td>'
        + '<td>' + esc(t.paperSize || '—') + '</td>'
        + '<td>' + (t.isDefault ? '<span class="tag tag-blue">默认</span>' : '—') + '</td>'
        + '<td><span class="tag ' + (t.enabled ? 'tag-green' : 'tag-gray') + '">'
        + (t.enabled ? '启用' : '停用') + '</span></td>'
        + '<td><div class="row-actions"><a href="javascript:void(0)" onclick="previewPrint(\'' + t.id + '\')">预览</a>'
        + (can ? ' · <a href="javascript:void(0)" onclick="openPrintModal(\'' + t.id + '\')">编辑</a>'
          + (t.isDefault ? '' : ' · <a href="javascript:void(0)" onclick="setDefaultPrint(\'' + t.id + '\')">设为默认</a>')
          + ' · <a href="javascript:void(0)" onclick="togglePrint(\'' + t.id + '\',' + (t.enabled ? 'false' : 'true') + ')">'
          + (t.enabled ? '停用' : '启用') + '</a>' : '')
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="6" class="empty">没有打印模板</td></tr>';
  }

  window.openPrintModal = function (id) {
    const t = id ? TPL.prints.filter(function (x) { return x.id === id; })[0] || {} : {};
    const types = Object.keys(PT_TYPE).map(function (k) {
      return '<option value="' + k + '"' + (t.templateType === k ? ' selected' : '') + '>' + PT_TYPE[k] + '</option>';
    }).join('');
    const body = '<div id="ptErr" class="login-error"></div>'
      + '<div class="field-row"><div class="field"><label>名称 *</label><input id="ptName" value="' + esc(t.name || '') + '"></div>'
      + '<div class="field"><label>类型</label><select id="ptTypeSel">' + types + '</select></div></div>'
      + '<div class="field-row"><div class="field"><label>机构名称</label><input id="ptClinic" value="' + esc(t.clinicName || '') + '"></div>'
      + '<div class="field"><label>电话</label><input id="ptPhone" value="' + esc(t.phone || '') + '"></div></div>'
      + '<div class="field"><label>地址</label><input id="ptAddress" value="' + esc(t.address || '') + '"></div>'
      + '<div class="field-row"><div class="field"><label>抬头说明</label><input id="ptHeader" value="' + esc(t.headerNote || '') + '"></div>'
      + '<div class="field"><label>落款/印章文字</label><input id="ptSeal" value="' + esc(t.sealText || '') + '"></div></div>'
      + '<div class="field"><label>页脚</label><input id="ptFooter" value="' + esc(t.footerText || '') + '"></div>'
      + '<div class="field-row"><div class="field"><label>纸张</label><select id="ptPaper">'
      + ['80mm', 'A5', 'A4'].map(function (v) {
        return '<option value="' + v + '"' + (t.paperSize === v ? ' selected' : '') + '>' + v + '</option>';
      }).join('') + '</select></div>'
      + '<div class="field"><label>默认</label><input id="ptDefault" type="checkbox"' + (t.isDefault ? ' checked' : '') + '></div></div>';
    openModal(id ? '编辑打印模板' : '新增打印模板', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitPrint(' + (id ? "'" + id + "'" : 'null') + ')">保存</button>', 'mid');
  };

  window.submitPrint = async function (id) {
    try {
      if (!cval('ptName')) { modalError('ptErr', '请填写模板名称'); return; }
      await api('/api/v1/clinic/template/prints' + (id ? '/' + id : ''), {
        method: id ? 'PUT' : 'POST',
        body: {
          name: cval('ptName'), templateType: cval('ptTypeSel'), clinicName: cval('ptClinic') || null,
          phone: cval('ptPhone') || null, address: cval('ptAddress') || null,
          headerNote: cval('ptHeader') || null, sealText: cval('ptSeal') || null,
          footerText: cval('ptFooter') || null, paperSize: cval('ptPaper'),
          isDefault: !!(document.getElementById('ptDefault') || {}).checked
        }
      });
      closeModal();
      cOk('模板已保存');
      loadTemplate();
    } catch (e) { modalError('ptErr', e.message); }
  };

  window.setDefaultPrint = async function (id) {
    try {
      await api('/api/v1/clinic/template/prints/' + id + '/default', { method: 'POST' });
      loadTemplate();
    } catch (e) { cFail(e); }
  };

  window.togglePrint = async function (id, enabled) {
    try {
      await api('/api/v1/clinic/template/prints/' + id, { method: 'PUT', body: { enabled: enabled } });
      loadTemplate();
    } catch (e) { cFail(e); }
  };

  window.previewPrint = function (id) {
    const t = TPL.prints.filter(function (x) { return x.id === id; })[0];
    if (!t) return;
    const width = t.paperSize === '80mm' ? '80mm' : '210mm';
    const html = '<html><head><meta charset="utf-8"><title>' + esc(t.name) + '</title>'
      + '<style>body{font-family:"Microsoft YaHei",sans-serif;width:' + width + ';margin:0 auto;padding:12px;color:#222}'
      + 'h2{text-align:center;margin:4px 0;font-size:16px}.muted{color:#666;font-size:12px;text-align:center}'
      + 'table{width:100%;border-collapse:collapse;margin-top:10px;font-size:12px}'
      + 'th,td{border-bottom:1px dashed #ccc;padding:5px 2px;text-align:left}'
      + '.foot{margin-top:14px;font-size:12px;display:flex;justify-content:space-between}'
      + '.seal{color:#c00;border:1px solid #c00;border-radius:50%;display:inline-block;padding:8px;font-size:11px}'
      + '</style></head><body>'
      + '<h2>' + esc(t.clinicName || '齿语口腔') + '</h2>'
      + '<div class="muted">' + esc(t.headerNote || PT_TYPE[t.templateType] || '') + '</div>'
      + '<div class="muted">' + esc(t.address || '') + (t.phone ? ' · ' + esc(t.phone) : '') + '</div>'
      + '<div style="margin-top:10px;font-size:13px">患者：示例患者　　病历号：P0001　　日期：'
      + new Date().toISOString().slice(0, 10) + '</div>'
      + '<table><thead><tr><th>项目</th><th>数量</th><th>金额</th></tr></thead><tbody>'
      + '<tr><td>口腔检查</td><td>1</td><td>50.00</td></tr>'
      + '<tr><td>超声波洁牙</td><td>1</td><td>380.00</td></tr></tbody></table>'
      + '<div style="text-align:right;margin-top:8px"><b>合计：430.00</b></div>'
      + '<div class="foot"><span>' + esc(t.footerText || '感谢您的信任，祝您早日康复') + '</span>'
      + (t.sealText ? '<span class="seal">' + esc(t.sealText) + '</span>' : '')
      + '</div></body></html>';
    const w = window.open('', '_blank', 'width=800,height=700');
    if (!w) { cFail(new Error('浏览器拦截了预览窗口，请允许弹窗')); return; }
    w.document.write(html);
    w.document.close();
  };

  // ==================== v38 语音助手（迁移自智齿云 dental_hotwords + 浏览器语音识别） ====================
  const VOICE = { hotwords: [], stats: null, rec: null, recording: false, finalText: '', baseText: '' };

  async function loadVoice() {
    try {
      VOICE.stats = await api('/api/v1/clinic/voice/stats');
      document.getElementById('voiceStats').innerHTML = [
        ['热词总数', VOICE.stats.total], ['启用中', VOICE.stats.enabled],
        ['分类数', VOICE.stats.categories], ['累计命中', VOICE.stats.totalHits]
      ].map(function (c) {
        return '<div class="usage-card"><div class="k">' + esc(c[0]) + '</div><div class="v">'
          + esc(c[1]) + '</div></div>';
      }).join('');

      const catSel = document.getElementById('hwCategory');
      if (catSel.options.length <= 1) {
        catSel.innerHTML = '<option value="">全部分类</option>'
          + (VOICE.stats.categoryCounts || []).map(function (c) {
            return '<option value="' + esc(c.category) + '">' + esc(c.category) + '（' + c.count + '）</option>';
          }).join('');
      }
      document.getElementById('hwCategoryChips').innerHTML =
        (VOICE.stats.categoryCounts || []).map(function (c) {
          return '<span class="tag tag-blue" style="cursor:pointer;margin:2px" '
            + 'onclick="filterHotwordCategory(\'' + esc(c.category) + '\')">'
            + esc(c.category) + ' ' + c.count + '</span>';
        }).join('');

      const q = new URLSearchParams();
      if (cval('hwCategory')) q.set('category', cval('hwCategory'));
      if (cval('hwKeyword')) q.set('keyword', cval('hwKeyword'));
      VOICE.hotwords = await api('/api/v1/clinic/voice/hotwords?' + q.toString()) || [];
      renderHotwords();
    } catch (e) { cFail(e); }
  }
  window.loadVoice = loadVoice;

  window.filterHotwordCategory = function (cat) {
    const sel = document.getElementById('hwCategory');
    sel.value = cat;
    loadVoice();
  };

  function renderHotwords() {
    const body = document.getElementById('hwBody');
    if (!body) return;
    const can = has('clinic:voice:manage');
    body.innerHTML = VOICE.hotwords.length ? VOICE.hotwords.map(function (h) {
      return '<tr><td>' + esc(h.word) + '</td><td>' + esc(h.category || '—') + '</td>'
        + '<td>' + esc(h.hitCount || 0) + '</td>'
        + '<td><span class="tag ' + (h.enabled ? 'tag-green' : 'tag-gray') + '">'
        + (h.enabled ? '启用' : '停用') + '</span>' + (h.builtin ? ' <span class="tag tag-blue">内置</span>' : '')
        + '</td><td><div class="row-actions">'
        + (can ? '<a href="javascript:void(0)" onclick="openHotwordModal(\'' + h.id + '\')">编辑</a> · '
          + '<a href="javascript:void(0)" onclick="toggleHotword(\'' + h.id + '\',' + (h.enabled ? 'false' : 'true') + ')">'
          + (h.enabled ? '停用' : '启用') + '</a>'
          + (h.builtin ? '' : ' · <a href="javascript:void(0)" onclick="deleteHotword(\'' + h.id + '\')">删除</a>')
          : '—')
        + '</div></td></tr>';
    }).join('') : '<tr><td colspan="5" class="empty">没有匹配的热词</td></tr>';
  }

  window.openHotwordModal = function (id) {
    const h = id ? VOICE.hotwords.filter(function (x) { return x.id === id; })[0] || {} : {};
    const cats = (VOICE.stats && VOICE.stats.categoryCounts || []).map(function (c) { return c.category; });
    const body = '<div id="hwErr" class="login-error"></div>'
      + '<div class="field"><label>热词 *</label><input id="hwWord" value="' + esc(h.word || '') + '"></div>'
      + '<div class="field"><label>分类</label><input id="hwCat" list="hwCatList" value="' + esc(h.category || '') + '">'
      + '<datalist id="hwCatList">' + cats.map(function (c) { return '<option value="' + esc(c) + '">'; }).join('') + '</datalist></div>';
    openModal(id ? '编辑热词' : '新增热词', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitHotword(' + (id ? "'" + id + "'" : 'null') + ')">保存</button>', 'mid');
  };

  window.submitHotword = async function (id) {
    try {
      if (!cval('hwWord')) { modalError('hwErr', '请填写热词'); return; }
      await api('/api/v1/clinic/voice/hotwords' + (id ? '/' + id : ''), {
        method: id ? 'PUT' : 'POST',
        body: { word: cval('hwWord'), category: cval('hwCat') || null }
      });
      closeModal();
      cOk('热词已保存');
      loadVoice();
    } catch (e) { modalError('hwErr', e.message); }
  };

  window.toggleHotword = async function (id, enabled) {
    try {
      await api('/api/v1/clinic/voice/hotwords/' + id, { method: 'PUT', body: { enabled: enabled } });
      loadVoice();
    } catch (e) { cFail(e); }
  };

  window.deleteHotword = async function (id) {
    if (!window.confirm('确认删除该热词？')) return;
    try {
      await api('/api/v1/clinic/voice/hotwords/' + id, { method: 'DELETE' });
      loadVoice();
    } catch (e) { cFail(e); }
  };

  window.openHotwordImport = function () {
    const body = '<div id="hwiErr" class="login-error"></div>'
      + '<div class="field"><label>分类</label><input id="hwiCat" placeholder="如：种植" value="未分类"></div>'
      + '<div class="field"><label>热词列表 *（换行或逗号分隔，自动跳过已存在）</label>'
      + '<textarea id="hwiText" rows="8" placeholder="种植牙&#10;全瓷冠&#10;即刻种植"></textarea></div>';
    openModal('批量导入热词', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitHotwordImport()">导入</button>', 'mid');
  };

  window.submitHotwordImport = async function () {
    try {
      if (!cval('hwiText')) { modalError('hwiErr', '请粘贴热词'); return; }
      const r = await api('/api/v1/clinic/voice/hotwords/import', {
        method: 'POST', body: { text: cval('hwiText'), category: cval('hwiCat') || null }
      });
      closeModal();
      cOk('导入 ' + r.inserted + ' 个' + (r.skipped ? '，跳过重复 ' + r.skipped + ' 个' : ''));
      loadVoice();
    } catch (e) { modalError('hwiErr', e.message); }
  };

  window.toggleVoice = function () {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    const btn = document.getElementById('voiceMicBtn');
    if (!SR) {
      document.getElementById('voiceHint').textContent =
        '当前浏览器不支持语音识别（建议 Chrome/Edge），可以直接在下方输入文字后点「识别热词」。';
      return;
    }
    if (VOICE.recording) {
      VOICE.recording = false;
      if (VOICE.rec) { try { VOICE.rec.stop(); } catch (e) { /* ignore */ } }
      btn.textContent = '开始录音';
      btn.className = 'btn btn-primary';
      document.getElementById('voiceHint').textContent = '录音已停止，可点「识别热词」统计命中。';
      matchVoiceHotwords(true);
      return;
    }
    const rec = new SR();
    rec.lang = 'zh-CN';
    rec.continuous = true;
    rec.interimResults = true;
    VOICE.baseText = cval('voiceText') || '';
    VOICE.finalText = '';
    rec.onresult = function (event) {
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const t = event.results[i][0].transcript;
        if (event.results[i].isFinal) {
          VOICE.finalText += t;
        } else {
          interim += t;
        }
      }
      const box = document.getElementById('voiceText');
      box.value = (VOICE.baseText ? VOICE.baseText + '\n' : '') + VOICE.finalText + interim;
    };
    rec.onerror = function (e) {
      VOICE.recording = false;
      btn.textContent = '开始录音';
      btn.className = 'btn btn-primary';
      document.getElementById('voiceHint').textContent = '语音识别出错：' + (e.error || '未知错误')
        + '（可改用文字输入）';
    };
    rec.onend = function () {
      if (VOICE.recording) {
        try { rec.start(); } catch (e) { /* ignore */ }
      }
    };
    VOICE.rec = rec;
    VOICE.recording = true;
    rec.start();
    btn.textContent = '停止录音';
    btn.className = 'btn btn-ghost';
    document.getElementById('voiceHint').textContent = '正在聆听，请用普通话口述……再点一次停止。';
  };

  /** 在转写文本里找启用的热词；上报命中（每段最多一次）。 */
  window.matchVoiceHotwords = async function (report) {
    const text = cval('voiceText') || '';
    if (!text.trim()) {
      document.getElementById('voiceHits').innerHTML = '<span class="field-hint">还没有可识别的文本</span>';
      return;
    }
    const enabled = VOICE.hotwords.filter(function (h) { return h.enabled; });
    const hits = enabled.filter(function (h) { return text.indexOf(h.word) >= 0; })
      .map(function (h) { return h.word; });
    document.getElementById('voiceHits').innerHTML = hits.length
      ? '命中热词：' + hits.map(function (w) { return '<span class="tag tag-green" style="margin:2px">' + esc(w) + '</span>'; }).join('')
      : '<span class="field-hint">未命中已启用热词</span>';
    if (report && hits.length) {
      try {
        await api('/api/v1/clinic/voice/hotwords/hit', { method: 'POST', body: { words: hits } });
      } catch (e) { /* 统计失败不影响主流程 */ }
    }
  };

  window.copyVoiceText = function () {
    const text = cval('voiceText') || '';
    if (!text) { cFail(new Error('没有可复制的文本')); return; }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { cOk('已复制'); },
        function () { cFail(new Error('复制失败，请手动选择文本')); });
    } else {
      cFail(new Error('当前浏览器不支持一键复制，请手动选择文本'));
    }
  };

  async function loadConsents() {
    try {
      const templates = await api('/api/v1/clinic/consents/templates');
      CLINIC_V22.templates = templates || [];
      const tbody = document.getElementById('consentTemplateBody');
      if (tbody) {
        tbody.innerHTML = CLINIC_V22.templates.length ? CLINIC_V22.templates.map(function (t) {
          const preview = String(t.content || '').replace(/\s+/g, ' ').slice(0, 60);
          const acts = t.builtin === 1 ? '<span class="tag tag-blue">内置</span>'
            : '<button onclick="disableConsentTemplate(\'' + t.id + '\')">停用</button>';
          return '<tr><td><b>' + esc(t.name) + '</b></td><td>' + esc(t.category) + '</td>'
            + '<td>' + (t.builtin === 1 ? '内置模板' : '门店自定义') + '</td>'
            + '<td>' + esc(preview) + '…</td><td>' + acts + '</td></tr>';
        }).join('') : '<tr><td colspan="5" class="empty">暂无可用模板</td></tr>';
      }
      await fillPatientSelect('consentPatient');
      await loadConsentDocuments();
    } catch (e) { cFail(e); }
  }
  window.loadConsents = loadConsents;

  async function loadConsentDocuments() {
    const body = document.getElementById('consentDocBody');
    if (!body) return;
    const pid = cval('consentPatient');
    if (!pid) {
      body.innerHTML = '<tr><td colspan="6" class="empty">请选择患者查看签署记录</td></tr>';
      return;
    }
    const list = await api('/api/v1/clinic/consents/documents?patientId=' + encodeURIComponent(pid));
    body.innerHTML = list.length ? list.map(function (d) {
      const acts = d.status === 'SIGNED'
        ? '<button onclick="voidConsent(\'' + d.id + '\')">作废</button>'
        : '<span class="subtitle">' + esc(d.voidReason || '') + '</span>';
      return '<tr><td>' + esc(cdate(d.signedAt)) + '</td>'
        + '<td>' + esc(d.templateName) + '</td><td>' + esc(d.signer) + '</td>'
        + '<td>' + (d.signMethod === 'ELECTRONIC' ? '电子签' : '纸质签')
        + (d.signatureUrl && /attachments\/(\d+)/.test(String(d.signatureUrl))
          ? ' · <a href="javascript:void(0)" onclick="viewAttachment(\'' + String(d.signatureUrl).match(/attachments\/(\d+)/)[1] + '\')">查看签名</a>' : '')
        + '</td>'
        + '<td>' + clinicStatusTag(d.status) + '</td><td>' + acts + '</td></tr>';
    }).join('') : '<tr><td colspan="6" class="empty">还没有签署记录</td></tr>';
  }
  // P2-2：inline onchange="loadConsentDocs(true)" 调用名与真实函数 loadConsentDocuments 不一致。
  window.loadConsentDocs = loadConsentDocuments;
  window.loadConsentDocuments = loadConsentDocuments;

  window.openConsentTemplateModal = function () {
    const body = '<div id="csErr" class="login-error"></div>'
      + '<div class="field"><label>模板名称 *</label><input id="csName" placeholder="如：拔牙知情同意书（本院版）"></div>'
      + '<div class="field"><label>分类 *</label><select id="csCategory">'
      + ['拔牙', '种植', '根管', '正畸', '麻醉', '修复', '通用'].map(function (c) {
        return '<option value="' + c + '">' + c + '</option>';
      }).join('') + '</select></div>'
      + '<div class="field"><label>正文 *</label><textarea id="csContent" rows="9" '
      + 'placeholder="患者姓名：____&#10;治疗项目：____&#10;医师说明：____&#10;患者签名：____"></textarea></div>';
    openModal('新建知情同意书模板', body,
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitConsentTemplate()">保存模板</button>');
  };

  window.submitConsentTemplate = async function () {
    try {
      await api('/api/v1/clinic/consents/templates', {
        method: 'POST',
        body: {
          name: cval('csName'),
          category: cval('csCategory'),
          content: document.getElementById('csContent').value
        }
      });
      closeModal(); cOk('模板已保存'); loadConsents();
    } catch (e) { modalError('csErr', e.message); }
  };

  window.disableConsentTemplate = async function (id) {
    try {
      await api('/api/v1/clinic/consents/templates/' + id + '/disable', { method: 'POST' });
      cOk('模板已停用，历史签署记录不受影响'); loadConsents();
    } catch (e) { cFail(e); }
  };

  // ---------- R8-E10：知情同意书真实签署 ----------
  // 签名板：鼠标 / 触摸手写，导出 PNG 后作为患者的签署凭证上传，文书里只保存引用地址
  var uxSigPad = null;
  function uxInitSignaturePad() {
    var canvas = document.getElementById('csSigPad');
    if (!canvas) return;
    var ctx = canvas.getContext('2d');
    var ratio = Math.max(1, window.devicePixelRatio || 1);
    var w = canvas.clientWidth || 520;
    canvas.width = w * ratio;
    canvas.height = 140 * ratio;
    ctx.scale(ratio, ratio);
    ctx.lineWidth = 2.2;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#111';
    var drawing = false;
    var pos = function (e) {
      var r = canvas.getBoundingClientRect();
      var t = e.touches ? e.touches[0] : e;
      return { x: t.clientX - r.left, y: t.clientY - r.top };
    };
    var start = function (e) { drawing = true; var p = pos(e); ctx.beginPath(); ctx.moveTo(p.x, p.y); if (e.cancelable) e.preventDefault(); };
    var move = function (e) { if (!drawing) return; var p = pos(e); ctx.lineTo(p.x, p.y); ctx.stroke(); if (e.cancelable) e.preventDefault(); };
    var end = function () { drawing = false; };
    canvas.addEventListener('mousedown', start); canvas.addEventListener('mousemove', move);
    window.addEventListener('mouseup', end);
    canvas.addEventListener('touchstart', start, { passive: false });
    canvas.addEventListener('touchmove', move, { passive: false });
    canvas.addEventListener('touchend', end);
    uxSigPad = { canvas: canvas, ctx: ctx, dirty: false };
    canvas.addEventListener('mousemove', function () { if (uxSigPad) uxSigPad.dirty = true; });
    canvas.addEventListener('touchmove', function () { if (uxSigPad) uxSigPad.dirty = true; });
  }

  window.uxSignatureClear = function () {
    if (uxSigPad) {
      uxSigPad.ctx.clearRect(0, 0, uxSigPad.canvas.width, uxSigPad.canvas.height);
      uxSigPad.dirty = false;
    }
    var done = document.getElementById('csSigDone');
    if (done) done.textContent = '';
  };

  function uxSignatureBlob() {
    if (!uxSigPad || !uxSigPad.dirty) return null;
    return new Promise(function (resolve) { uxSigPad.canvas.toBlob(resolve, 'image/png'); });
  }

  /** 把签名图 / 纸质签署照片存为患者的签署凭证，返回可长期访问的站内路径 */
  async function uxUploadConsentFile(blob, patientId, fileName) {
    var fd = new FormData();
    fd.append('file', blob, fileName);
    fd.append('patientId', patientId);
    fd.append('category', 'PHOTO');
    var r = await uploadApi('/api/v1/clinic/attachments', fd);
    var id = r && (r.id || (r.data && r.data.id));
    if (!id) throw new Error('签名上传失败，请重试');
    return '/api/v1/clinic/attachments/' + id + '/file';
  }

  window.uxSubmitConsentSign = async function () {
    var err = function (m) { modalError('csSignErr', m); };
    try {
      var patientId = cval('csSignPatient');
      if (!patientId) { err('请选择患者'); return; }
      var method = cval('csMethod');
      var paper = document.getElementById('csPaperFile');
      var file = paper && paper.files && paper.files[0];
      var signatureUrl = null;
      if (method === 'ELECTRONIC') {
        var blob = await uxSignatureBlob();
        if (!blob) { err('请让患者在签名板上手写签名'); return; }
        signatureUrl = await uxUploadConsentFile(blob, patientId, 'consent-signature.png');
      } else if (file) {
        signatureUrl = await uxUploadConsentFile(file, patientId, file.name || 'consent-paper.jpg');
      }
      await api('/api/v1/clinic/consents/documents/sign', {
        method: 'POST',
        body: {
          clinicPatientId: patientId,
          visitId: cval('csSignVisit') || null,
          templateId: cval('csSignTemplate'),
          signer: cval('csSigner') || null,
          signMethod: method,
          signatureUrl: signatureUrl,
          remark: cval('csRemark') || null,
          diagnosis: cval('csDiagnosis') || null,
          teeth: cval('csTeeth') || null,
          doctorName: cval('csDoctor') || null
        }
      });
      closeModal(); cOk('同意书已签署并留痕（患者信息与签署信息已写入文书）');
      var sel = document.getElementById('consentPatient');
      if (sel) sel.value = patientId;
      loadConsents();
    } catch (e) { modalError('csSignErr', e.message); }
  };

  window.openConsentSignModal = async function () {
    try {
      const options = CLINIC_V22.templates.map(function (t) {
        return '<option value="' + t.id + '">' + esc(t.name) + '</option>';
      }).join('');
      const body = '<div id="csSignErr" class="login-error"></div>'
        + '<div class="field"><label>患者 *</label><select id="csSignPatient"></select><div id="csAllergy"></div></div>'
        + '<div class="field-row">'
        + '<div class="field"><label>模板 *</label><select id="csSignTemplate">' + options + '</select></div>'
        + '<div class="field"><label>关联就诊（可选）</label><select id="csSignVisit"><option value="">不关联就诊</option></select></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>诊断（写入文书）</label><input id="csDiagnosis" placeholder="如：36 慢性根尖周炎"></div>'
        + '<div class="field"><label>牙位（写入文书）</label><input id="csTeeth" placeholder="如：36、46"></div>'
        + '</div>'
        + '<div class="field-row">'
        + '<div class="field"><label>签署医师（写入文书）</label>' + doctorSelectHtml('csDoctor') + '</div>'
        + '<div class="field"><label>签署人</label><input id="csSigner" placeholder="默认患者本人"></div>'
        + '</div>'
        + '<div class="field"><label>签署方式 *</label><select id="csMethod" onchange="uxConsentMethodChanged()">'
        + '<option value="ELECTRONIC">电子签（患者在本机签名板手写）</option>'
        + '<option value="PAPER">纸质签（签署后拍照上传）</option></select></div>'
        + '<div id="csSigBlock">'
        + '<div class="field"><label>患者手写签名 *（请患者本人书写）</label>'
        + '<canvas id="csSigPad" style="width:100%;height:140px;border:1px dashed #94a3b8;border-radius:8px;background:#fff;touch-action:none;cursor:crosshair"></canvas>'
        + '<div style="margin-top:6px"><button type="button" class="btn btn-ghost btn-sm" onclick="uxSignatureClear()">清空重签</button>'
        + '<span id="csSigDone" class="field-hint" style="margin-left:8px"></span></div></div></div>'
        + '<div id="csPaperBlock" style="display:none">'
        + '<div class="field"><label>纸质签署照片（可选，上传后随文书留存）</label><input id="csPaperFile" type="file" accept="image/*" class="form-input"></div></div>'
        + '<div class="field"><label>备注</label><input id="csRemark" placeholder="选填"></div>'
        + '<div class="field-hint">签署后，患者姓名、诊断、牙位、签署医师与时间会自动写入文书；电子签必须带有患者手写签名，不能只选「电子签」。</div>';
      openModal('签署知情同意书', body,
        '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
        + '<button class="btn btn-primary" onclick="uxSubmitConsentSign()">确认签署</button>', 'wide');
      await fillPatientSelect('csSignPatient');
      fillDoctorSelect('csDoctor', '');
      fillVisitSelect('csSignVisit', '', 'csDoctor');
      uxBindAllergyBanner('csSignPatient', 'csAllergy');
      uxInitSignaturePad();
    } catch (e) { cFail(e); }
  };

  window.uxConsentMethodChanged = function () {
    var electronic = cval('csMethod') !== 'PAPER';
    document.getElementById('csSigBlock').style.display = electronic ? '' : 'none';
    document.getElementById('csPaperBlock').style.display = electronic ? 'none' : '';
  };


  window.voidConsent = function (id) {
    openModal('作废知情同意书',
      '<div id="csVoidErr" class="login-error"></div>'
      + '<div class="field"><label>作废原因 *</label><input id="csVoidReason" placeholder="如：签署信息有误，重新签署"></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">取消</button>'
      + '<button class="btn btn-primary" onclick="submitConsentVoid(\'' + id + '\')">确认作废</button>');
  };

  window.submitConsentVoid = async function (id) {
    try {
      await api('/api/v1/clinic/consents/documents/' + id + '/void', {
        method: 'POST', body: { reason: cval('csVoidReason') }
      });
      closeModal(); cOk('已作废，原记录保留可追溯'); loadConsents();
    } catch (e) { modalError('csVoidErr', e.message); }
  };

  // ==================== v23 AI 报表助理 ====================
  var AI = { wide: false, last: null, view: 'chart', loading: false };

  function aiEl(id) { return document.getElementById(id); }

  window.openAssistant = function () {
    var btn = aiEl('aiAssistantBtn');
    if (btn && btn.style.display === 'none') return;
    aiEl('aiMask').classList.add('show');
    if (!AI.hintsLoaded) { AI.hintsLoaded = true; loadAssistantHints(); loadLlmStatus(); }
    var scope = aiEl('aiScopeHint');
    if (scope) {
      // R7-P2-9：AI 只查当前门店，范围文案不能再写「全部门店」
      scope.textContent = '当前门店：' + currentTenantName()
        + '；门店由右上角切换，AI 不接收跨门店取数，问句提到其它门店会直接拒绝';
    }
    voiceInit();
    setTimeout(function () { var q = aiEl('aiQuestion'); if (q) q.focus(); }, 50);
  };

  window.closeAssistant = function () {
    aiEl('aiMask').classList.remove('show');
  };

  window.toggleAssistantWidth = function () {
    AI.wide = !AI.wide;
    aiEl('aiDrawer').classList.toggle('wide', AI.wide);
    aiEl('aiWideBtn').textContent = AI.wide ? '还原' : '加宽';
  };

  async function loadAssistantHints() {
    var box = aiEl('aiHints');
    if (!box) return;
    try {
      var list = await api('/api/v1/assistant/suggestions');
      box.innerHTML = (list || []).map(function (s) {
        return '<span class="ai-hint" onclick="useAssistantHint(this)" data-q="' + esc(s.question) + '">'
          + esc(s.label || s.question) + '</span>';
      }).join('');
    } catch (e) {
      box.innerHTML = '';
    }
  }

  window.useAssistantHint = function (el) {
    var q = el.getAttribute('data-q');
    var input = aiEl('aiQuestion');
    if (input) { input.value = q; }
    submitAssistant();
  };

  // ==================== v25：门店 Key 配置与用量 ====================

  function renderKeyNotice() {
    var box = aiEl('aiKeyNotice');
    if (!box) return;
    var s = AI.llm;
    if (s && s.configured) {
      box.style.display = 'none';
      box.innerHTML = '';
      return;
    }
    var action = has('assistant:config')
      ? '<button class="link-btn" onclick="openLlmConfig()">去设置</button>'
      : '请联系门店管理员配置';
    box.style.display = 'block';
    box.innerHTML = '<b>未配置门店 API Key</b>：当前仅使用内置规则匹配固定报表，智能问答与患者/病历检索不可用。'
      + action;
  }

  async function loadLlmStatus() {
    try {
      AI.llm = await api('/api/v1/assistant/llm-status');
    } catch (e) {
      AI.llm = { configured: false, cipherReady: false, mask: '' };
    }
    renderKeyNotice();
  }

  var LLM_PRESETS = {
    DEEPSEEK: { model: 'deepseek-chat', baseUrl: 'https://api.deepseek.com' },
    HUNYUAN: { model: 'hunyuan', baseUrl: 'https://api.hunyuan.cloud.tencent.com/v1' },
    CUSTOM: { model: '', baseUrl: '' }
  };

  window.applyProviderDefaults = function () {
    var sel = document.getElementById('llmProvider');
    var preset = LLM_PRESETS[sel ? sel.value : 'DEEPSEEK'];
    if (!preset) return;
    var model = document.getElementById('llmModel');
    var url = document.getElementById('llmBaseUrl');
    if (model) model.value = preset.model;
    if (url) url.value = preset.baseUrl;
  };

  window.openLlmConfig = async function () {
    var s = AI.llm || { configured: false, mask: '', provider: 'DEEPSEEK',
      model: 'deepseek-chat', baseUrl: 'https://api.deepseek.com' };
    var stateText = s.configured
      ? '<span class="llm-state on">已配置</span> 当前 Key：' + esc(s.mask || '——')
      : '<span class="llm-state off">未配置</span> 门店尚未设置大模型';
    var provider = s.provider || 'DEEPSEEK';
    var body = '<div class="llm-cfg-tip">' + stateText + '</div>'
      + '<div class="llm-cfg-tip sub">一套配置供报表助理与 AI 电话共用。'
      + 'Key 以加密方式保存在本门店，页面不会再次显示明文；未配置时仅固定报表可用内置规则查询。</div>'
      + (s.cipherReady === false
        ? '<div class="llm-cfg-warn">服务端未配置加密主密钥，暂时无法保存 Key，请联系平台管理员。</div>' : '')
      + '<label class="fp-label" for="llmProvider">模型供应商</label>'
      + '<select id="llmProvider" onchange="applyProviderDefaults()" style="width:100%">'
      + '<option value="DEEPSEEK"' + (provider === 'DEEPSEEK' ? ' selected' : '') + '>DeepSeek</option>'
      + '<option value="HUNYUAN"' + (provider === 'HUNYUAN' ? ' selected' : '') + '>腾讯混元</option>'
      + '<option value="CUSTOM"' + (provider === 'CUSTOM' ? ' selected' : '') + '>自定义 OpenAI 兼容网关</option>'
      + '</select>'
      + '<label class="fp-label" for="llmModel" style="margin-top:10px">模型名</label>'
      + '<input id="llmModel" value="' + esc(s.model || '') + '" placeholder="如 deepseek-chat" style="width:100%">'
      + '<label class="fp-label" for="llmBaseUrl" style="margin-top:10px">接口地址（OpenAI 兼容）</label>'
      + '<input id="llmBaseUrl" value="' + esc(s.baseUrl || '') + '" placeholder="https://..." style="width:100%">'
      + '<label class="fp-label" for="llmKey" style="margin-top:10px">API Key</label>'
      + '<input id="llmKey" type="password" autocomplete="off" spellcheck="false"'
      + ' placeholder="留空则保留原有 Key" style="width:100%">'
      + '<div class="llm-cfg-hint">仅保存密文；输入框不会回填已有 Key。修改模型/地址时无需重填 Key。</div>'
      + '<div class="form-error" id="mErr" style="display:none"></div>'
      + '<div class="form-error" id="llmTestMsg" style="display:none"></div>';
    var foot = '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>'
      + '<button class="btn btn-ghost" onclick="testLlmKey()">测试连接</button>'
      + (s.configured ? '<button class="btn btn-ghost" onclick="removeLlmKey()">停用</button>' : '')
      + '<button class="btn btn-primary" id="mSubmit" onclick="saveLlmKey()">保存</button>';
    openModal('门店 AI 模型设置', body, foot);
  };

  window.saveLlmKey = async function () {
    var p = document.getElementById('llmProvider');
    var m = document.getElementById('llmModel');
    var u = document.getElementById('llmBaseUrl');
    var k = document.getElementById('llmKey');
    var provider = p ? p.value : 'DEEPSEEK';
    var model = m ? m.value.trim() : '';
    var baseUrl = u ? u.value.trim() : '';
    var value = k ? k.value.trim() : '';
    if (!model) { modalError('mErr', '请填写模型名'); return; }
    if (!/^[A-Za-z0-9._\-:]{1,100}$/.test(model)) {
      modalError('mErr', '模型名只支持字母、数字、点、下划线、横线与冒号');
      return;
    }
    if (!baseUrl) { modalError('mErr', '请填写接口地址'); return; }
    if (!/^https?:\/\/[^\s/@]+(?::\d{1,5})?(?:\/[^\s]*)?$/i.test(baseUrl)) {
      modalError('mErr', '接口地址需为完整的 http:// 或 https:// 地址');
      return;
    }
    if (value && provider === 'DEEPSEEK' && !/^sk-[A-Za-z0-9_-]{16,127}$/.test(value)) {
      modalError('mErr', 'DeepSeek Key 应为 sk- 开头、至少 16 位的字母数字组合');
      return;
    }
    var btn = document.getElementById('mSubmit');
    if (btn) btn.disabled = true;
    try {
      await api('/api/v1/assistant/llm-config', {
        method: 'PUT',
        body: { provider: provider, model: model, baseUrl: baseUrl, apiKey: value }
      });
      await loadLlmStatus();
      cOk('门店模型配置已保存（Key 仅存密文）');
      closeModal();
    } catch (e) {
      modalError('mErr', e.message || '保存失败');
    } finally {
      if (btn) btn.disabled = false;
    }
  };

  window.testLlmKey = async function () {
    modalError('llmTestMsg', '正在测试…');
    try {
      var r = await api('/api/v1/assistant/llm-config/test', { method: 'POST' });
      modalError('llmTestMsg', (r && r.ok ? '✓ ' : '✗ ') + (r ? r.message : '测试失败'));
    } catch (e) {
      modalError('llmTestMsg', '测试失败：' + (e.message || '请稍后重试'));
    }
  };

  window.removeLlmKey = async function () {
    if (!confirm('停用后本门店所有账号都无法使用智能问答与检索，确认停用？')) return;
    try {
      await api('/api/v1/assistant/llm-config', { method: 'DELETE' });
      await loadLlmStatus();
      closeModal();
      cOk('已停用门店 API Key');
    } catch (e) {
      modalError('mErr', e.message || '停用失败');
    }
  };

  window.openAssistantUsage = function () {
    var scene = AI.usageScene || 'ALL';
    var filter = '<div class="llm-usage-filter">场景：<select id="usageScene" onchange="switchUsageScene()">'
      + '<option value="ALL"' + (scene === 'ALL' ? ' selected' : '') + '>全部场景</option>'
      + '<option value="CLASSIFY"' + (scene === 'CLASSIFY' ? ' selected' : '') + '>报表智能问数</option>'
      + '<option value="DIALOGUE_INTENT"' + (scene === 'DIALOGUE_INTENT' ? ' selected' : '') + '>AI 电话意图识别</option>'
      + '</select></div>';
    openModal('本门店 AI 用量', filter + '<div id="usageBody"><div class="ai-empty">正在加载用量…</div></div>',
      '<button class="btn btn-ghost" onclick="closeModal()">关闭</button>');
    loadUsageBody(scene);
  };

  window.switchUsageScene = function () {
    var sel = document.getElementById('usageScene');
    AI.usageScene = sel ? sel.value : 'ALL';
    loadUsageBody(AI.usageScene);
  };

  async function loadUsageBody(scene) {
    try {
      var s = await api('/api/v1/assistant/usage?scene=' + encodeURIComponent(scene || 'ALL'));
      if (!document.getElementById('modalMask').classList.contains('show')) return;
      var cards = '<div class="llm-usage-grid">'
        + llmUsageCard('调用次数', s.totalCalls || 0)
        + llmUsageCard('成功 / 失败', (s.successCalls || 0) + ' / ' + (s.failCalls || 0))
        + llmUsageCard('Token（入 / 出）', (s.promptTokens || 0) + ' / ' + (s.completionTokens || 0))
        + llmUsageCard('平均耗时', (s.avgLatencyMs || 0) + ' ms')
        + '</div>';
      var rows = (s.daily || []).map(function (d) {
        return '<tr><td>' + esc(d.date) + '</td><td>' + d.calls + '</td><td>' + d.success
          + '</td><td>' + d.promptTokens + '</td><td>' + d.completionTokens + '</td></tr>';
      }).join('');
      var table = rows
        ? '<table class="table"><thead><tr><th>日期</th><th>调用</th><th>成功</th><th>输入Token</th><th>输出Token</th></tr></thead><tbody>'
          + rows + '</tbody></table>'
        : '<div class="ai-empty">本月暂无调用记录</div>';
      var body = document.getElementById('usageBody');
      if (body) body.innerHTML =
        '<div class="llm-cfg-tip">统计月份：' + esc(s.month || '') + '，仅统计当前门店</div>'
        + cards + table;
    } catch (e) {
      var box = document.getElementById('usageBody');
      if (box) box.innerHTML = '<div class="form-error">加载失败：' + esc(e.message || '') + '</div>';
    }
  }

  // P2-4：原与文件前部的 usageCard 重名，提升后覆盖通用版，导致知识库统计卡片样式错乱。
  // 重命名为 llmUsageCard，供 LLM 用量弹窗专用；知识库 stats 仍用通用 usageCard。
  function llmUsageCard(label, value) {
    return '<div class="llm-usage-card"><div class="llm-usage-label">' + esc(label)
      + '</div><div class="llm-usage-value">' + esc(String(value)) + '</div></div>';
  }

  // ---- 语音输入（浏览器原生 Web Speech）----
  // 两个硬前提，缺一个就用不了，所以不静默失败、每种情况都给能指导操作的提示：
  //   ① 必须是安全上下文：https 或 localhost。http 下浏览器连麦克风权限都不给；
  //   ② 识别走浏览器厂商的语音服务（Chrome→Google、Edge→Microsoft），
  //      国内网络下 Chrome 常直接报 network 错误，Edge 成功率更高。
  // 识别结果只填进输入框，不自动提交——避免听错一个字就跑去查错数据。
  var AI_PLACEHOLDER = '例如：今年每个月的实收趋势做个折线图';
  var VOICE_LEGACY = { rec: null, on: false, base: '' };

  function voiceApi() {
    return window.SpeechRecognition || window.webkitSpeechRecognition || null;
  }
  function voiceSecure() {
    return window.isSecureContext === true
      || location.hostname === 'localhost' || location.hostname === '127.0.0.1';
  }
  function voiceBtn() { return document.getElementById('aiMic'); }
  function voiceWarn(msg) { banner('warn', msg); }

  function voiceInit() {
    var b = voiceBtn();
    if (!b) return;
    if (!voiceApi()) {
      b.disabled = true;
      b.title = '当前浏览器不支持语音识别，请用 Edge 或 Chrome';
    } else if (!voiceSecure()) {
      b.title = '语音输入需要 HTTPS 访问（当前为 http）';
    } else {
      b.disabled = false;
      b.title = '语音输入';
    }
  }

  function voiceReset() {
    VOICE_LEGACY.on = false;
    var b = voiceBtn();
    if (b) { b.classList.remove('on'); b.title = '语音输入'; }
    var input = aiEl('aiQuestion');
    if (input) input.placeholder = AI_PLACEHOLDER;
  }

  function voiceErrText(code) {
    switch (code) {
      case 'not-allowed':
      case 'service-not-allowed':
        return '麦克风被拒绝。点地址栏左侧的锁形图标 → 允许麦克风，然后重试';
      case 'no-speech':
        return '没听到声音，靠近麦克风再说一次';
      case 'audio-capture':
        return '没有找到可用的麦克风，请检查设备是否插好';
      case 'network':
        return '浏览器语音服务连不上（Chrome 走 Google 服务，国内常被拦截）。'
          + '建议改用 Edge 再试，或配置服务端语音识别';
      case 'aborted':
        return '';
      default:
        return '语音识别失败（' + code + '），请重试或改用键盘输入';
    }
  }

  window.toggleVoiceInput = function () {
    if (VOICE_LEGACY.on) {
      if (VOICE_LEGACY.rec) { try { VOICE_LEGACY.rec.stop(); } catch (e) { /* 已自动结束 */ } }
      return;
    }
    if (!voiceSecure()) {
      voiceWarn('语音输入需要 HTTPS 访问（或 localhost）。当前是 ' + location.protocol + '//'
        + location.host + '，浏览器不允许使用麦克风。请改用 https 域名访问，或先用键盘输入');
      return;
    }
    var Api = voiceApi();
    if (!Api) { voiceWarn('当前浏览器不支持语音识别，请用 Edge 或 Chrome 最新版'); return; }

    var input = aiEl('aiQuestion');
    VOICE_LEGACY.base = input ? input.value : '';
    var rec = new Api();
    rec.lang = 'zh-CN';
    rec.continuous = false;
    rec.interimResults = true;
    rec.maxAlternatives = 1;
    rec.onstart = function () {
      VOICE_LEGACY.on = true;
      var b = voiceBtn();
      if (b) { b.classList.add('on'); b.title = '正在听…再点一次停止'; }
      if (input) input.placeholder = '正在听…说完会自动填入输入框';
    };
    rec.onresult = function (ev) {
      var text = '';
      for (var i = ev.resultIndex; i < ev.results.length; i++) {
        text += ev.results[i][0].transcript;
      }
      if (input) {
        var base = VOICE_LEGACY.base ? VOICE_LEGACY.base.trim() : '';
        input.value = base ? base + ' ' + text.trim() : text.trim();
      }
    };
    rec.onerror = function (ev) {
      var msg = voiceErrText(ev.error || 'unknown');
      if (msg) voiceWarn(msg);
    };
    rec.onend = function () {
      voiceReset();
      if (input) input.focus();
    };
    VOICE_LEGACY.rec = rec;
    try {
      rec.start();
    } catch (e) {
      voiceWarn('麦克风启动失败：' + (e.message || '未知原因'));
      voiceReset();
    }
  };

  window.uxAiRetry = function (question) {
    var chat = aiEl('aiChat');
    if (chat) { chat.innerHTML = ''; }
    var input = aiEl('aiQuestion');
    if (input) { input.value = question || ''; }
    window.submitAssistant();
  };

  window.uxAiRewrite = function () {
    var input = aiEl('aiQuestion');
    if (input) {
      input.value = '';
      input.focus();
      input.placeholder = '换一种问法，例如：今年每月实收趋势 / 这个月生意怎么样';
    }
  };

  async function askAssistantWithRetry(question) {
    let lastErr;
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        return await api('/api/v1/assistant/ask', { method: 'POST', body: { question: question } });
      } catch (e) {
        lastErr = e;
        // 只对网络抖动 / 5xx 自动重试一次；400/401/403/409 是确定性错误，重试无意义
        const status = e && (e.status || 0);
        const transient = !status || status >= 500 || status === 502 || status === 503 || status === 504;
        if (!transient || attempt === 1) throw e;
        await new Promise(function (resolve) { setTimeout(resolve, 260); });
      }
    }
    throw lastErr;
  }

  window.submitAssistant = async function () {
    if (AI.loading) return;
    var input = aiEl('aiQuestion');
    var question = input ? input.value.trim() : '';
    if (!question) { cFail('请先输入想问的问题'); return; }
    AI.loading = true;
    appendAiQuestion(question);
    if (input) input.value = '';
    var chat = aiEl('aiChat');
    var wait = document.createElement('div');
    wait.className = 'ai-msg a';
    wait.innerHTML = '<div class="ai-empty">正在查询…</div>';
    chat.appendChild(wait);
    chat.scrollTop = chat.scrollHeight;
    try {
      var result = await askAssistantWithRetry(question);
      wait.remove();
      AI.last = result;
      if (result && result.searchType) {
        appendAiSearchAnswer(result);
      } else {
        AI.view = result.chart === 'table' ? 'table' : 'chart';
        appendAiAnswer(result);
      }
    } catch (e) {
      wait.remove();
      var err = document.createElement('div');
      err.className = 'ai-msg a';
      var msg = (e && e.message) || '查询失败';
      window.__uxAiRetryQ = question;
      var actions = '<div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:8px">'
        + '<button class="btn btn-ghost btn-sm" onclick="uxAiRetry(window.__uxAiRetryQ)">重试</button>'
        + '<button class="btn btn-ghost btn-sm" onclick="uxAiRewrite()">换个问法</button>'
        + (/切换门店/.test(msg) ? '<button class="btn btn-primary btn-sm" onclick="closeAssistant();document.getElementById(\'storeSelect\').focus()">去切换门店</button>' : '')
        + '</div>';
      err.innerHTML = '<div class="ai-empty" role="alert"><div>' + esc(msg) + '</div>' + actions + '</div>';
      chat.appendChild(err);
      chat.scrollTop = chat.scrollHeight;
    } finally {
      AI.loading = false;
    }
  };

  function appendAiQuestion(text) {
    var chat = aiEl('aiChat');
    var el = document.createElement('div');
    el.className = 'ai-msg q';
    el.textContent = text;
    chat.appendChild(el);
    chat.scrollTop = chat.scrollHeight;
  }

  /** v24：渲染患者/病历检索结果列表 */
  function appendAiSearchAnswer(r) {
    var chat = aiEl('aiChat');
    var el = document.createElement('div');
    el.className = 'ai-msg a';
    var isRecord = r.searchType === 'RECORD';
    var title = (isRecord ? '病历检索' : '患者检索') + '：“' + (r.keyword || '') + '”';
    var scopeText = aiScopeText(r.scope);
    var hits = r.hits || [];
    var body;
    if (!hits.length) {
      body = '<div class="ai-empty">本门店范围内没有找到匹配记录</div>';
    } else {
      var rows = hits.map(function (h) {
        var meta = [];
        if (h.chartNo) meta.push((isRecord ? '病历号 ' : '档案号 ') + esc(h.chartNo));
        if (!isRecord && h.phoneMasked) meta.push(esc(h.phoneMasked));
        if (h.source) meta.push('来源 ' + esc(h.source));
        if (h.lastVisitDate) meta.push((isRecord ? '就诊 ' : '最近 ') + esc(h.lastVisitDate));
        return '<div class="ai-search-item">'
          + '<div class="ai-search-title">' + esc(h.name || '—')
          + '<span class="ai-search-tag">' + esc(isRecord ? (h.phoneMasked || '病历') : '患者') + '</span></div>'
          + '<div class="ai-search-meta">' + (meta.join(' · ') || '—') + '</div>'
          + (h.summary ? '<div class="ai-search-summary">' + esc(h.summary) + '</div>' : '')
          + '</div>';
      }).join('');
      body = '<div class="ai-search-list">' + rows + '</div>';
    }
    el.innerHTML = '<div class="ai-card-head"><span class="ai-card-title">' + esc(title) + '</span>'
      + '<span><span class="ai-scope-tag">' + esc(scopeText) + '</span> '
      + '<span class="ai-card-meta">' + esc(cdate(r.generatedAt)) + '</span></span></div>'
      + body
      + '<div class="ai-caliber">口径：' + esc(r.caliber || '') + '</div>';
    chat.appendChild(el);
    chat.scrollTop = chat.scrollHeight;
  }

  // P1-13/P1-14：范围文案统一为「全部门店」，与 caliber / 面板标题一致；v50 带上当前门店名。
  function aiScopeText(scope) {
    return scope === 'OWN' ? '仅本人接诊范围' : '当前门店：' + currentTenantName();
  }

  function aiTabsHtml(view) {
    return '<div class="ai-tabs">'
      + '<button class="ai-tab ' + (view === 'chart' ? 'on' : '') + '" data-ai-view="chart">图形</button>'
      + '<button class="ai-tab ' + (view === 'table' ? 'on' : '') + '" data-ai-view="table">切表看数</button>'
      + '</div>';
  }

  function appendAiAnswer(r) {
    var chat = aiEl('aiChat');
    var el = document.createElement('div');
    el.className = 'ai-msg a';
    var view = r.chart === 'table' ? 'table' : 'chart';
    var tabs = r.chart !== 'table' ? aiTabsHtml(view) : '';
    // P1-14：每张卡片自己持有结果与视图，不再依赖全局 AI.last 与重复 id。
    el._aiResult = r;
    el._aiView = view;
    el.innerHTML = '<div class="ai-card-head"><span class="ai-card-title">' + esc(r.title) + '</span>'
      + '<span><span class="ai-scope-tag">' + esc(aiScopeText(r.scope)) + '</span> '
      + '<span class="ai-card-meta">' + esc(cdate(r.generatedAt)) + '</span></span></div>'
      + '<div class="ai-result-body">' + tabs + renderAiBody(r, view) + '</div>'
      + ((r.warnings || []).length
          ? '<div class="ai-warning">' + (r.warnings || []).map(function (w) {
              return '<div>' + esc(w) + '</div>';
            }).join('') + '</div>'
          : '')
      + '<div class="ai-caliber">口径：' + esc(r.caliber || '') + '</div>';
    // P1-14：事件委托，点哪张卡的 tab 只切哪张卡。
    var bodyEl = el.querySelector('.ai-result-body');
    if (bodyEl) {
      bodyEl.addEventListener('click', function (ev) {
        var btn = ev.target.closest('[data-ai-view]');
        if (!btn) return;
        el._aiView = btn.getAttribute('data-ai-view');
        bodyEl.innerHTML = aiTabsHtml(el._aiView) + renderAiBody(el._aiResult, el._aiView);
      });
    }
    chat.appendChild(el);
    chat.scrollTop = chat.scrollHeight;
  }

  // P1-14：兼容旧调用；新逻辑走卡片内事件委托，这里只切最后一张卡作为兜底。
  window.aiSwitchView = function (view) {
    AI.view = view;
    var chat = aiEl('aiChat');
    if (!chat) return;
    var cards = chat.querySelectorAll('.ai-msg.a .ai-result-body');
    var body = cards.length ? cards[cards.length - 1] : null;
    if (!body) return;
    var host = body.parentNode;
    var r = host._aiResult;
    if (!r) return;
    host._aiView = view;
    body.innerHTML = aiTabsHtml(view) + renderAiBody(r, view);
  };

  function renderAiBody(r, view) {
    if (!r || !r.rows || !r.rows.length) {
      return '<div class="ai-empty">该范围内没有数据</div>';
    }
    if (view === 'table' || r.chart === 'table') {
      return renderAiTable(r);
    }
    if (r.chart === 'pie') {
      return renderAiPie(r);
    }
    if (r.chart === 'bar') {
      return renderAiBar(r);
    }
    return renderAiLine(r);
  }

  function renderAiTable(r) {
    // P1-13：表格列改为「除内部字段外全部展示」，不再用白名单——
    // 白名单漏掉了 value2（就诊人数）、unitCost、itemId 等，切表后数据凭空消失。
    var cols = Object.keys(r.rows[0]).filter(function (k) {
      // 内部渲染字段（下划线开头）不展示；其余数据列一律保留。
      return k.indexOf('_') !== 0;
    });
    var head = cols.map(function (k) {
      return '<th>' + esc(aiColLabel(k)) + '</th>';
    }).join('');
    var body = r.rows.map(function (row) {
      var cls = row.level === 'EXPIRED' ? ' class="ai-row-expired"'
        : (row.level === 'EXPIRING' ? ' class="ai-row-expiring"' : '');
      var tds = cols.map(function (k) {
        return '<td>' + esc(aiCell(row[k])) + '</td>';
      }).join('');
      return '<tr' + cls + '>' + tds + '</tr>';
    }).join('');
    return '<div class="tbl-wrap"><table class="ai-table"><thead><tr>' + head
      + '</tr></thead><tbody>' + body + '</tbody></table></div>';
  }

  function aiColLabel(k) {
    return ({ label: r_label(), value: '数值', value2: '数值2', amount: '金额', patients: '人数',
      income: '收款', refund: '退款', billCount: '账单数', batchNo: '批号',
      quantity: '结存', expiryDate: '有效期至', daysLeft: '剩余天数',
      level: '状态', visits: '接诊人次', avgPerVisit: '人均', revisits: '复诊人数',
      billNo: '账单号', outstanding: '欠费', unitCost: '单价', itemId: '项目ID',
      itemName: '项目', doctorName: '医生', name: '名称', category: '分类' })[k] || k;
  }
  function r_label() { return '项目'; }

  function aiCell(v) {
    if (v === null || v === undefined) return '—';
    if (typeof v === 'number') return Number(v).toLocaleString('zh-CN');
    if (v === 'EXPIRED') return '已过期';
    if (v === 'EXPIRING') return '临期';
    return String(v);
  }

  /** AI 图表配色：多序列按序取色。CSS 变量优先，便于深浅主题统一（P2-8）。 */
  var AI_COLORS = ['#0d9488', '#2563eb', '#d97706', '#7c3aed', '#db2777', '#059669'];

  /**
   * 手写 SVG 折线图：零依赖，符合项目零构建风格。
   * P1-13：支持多序列——原来只画 series[0]，到店趋势的第二条「就诊人数」被丢弃。
   */
  function renderAiLine(r) {
    var series = (r.series || []).filter(function (s) { return s && s.values && s.values.length; });
    var labels = r.labels || [];
    if (!series.length) { return '<div class="ai-empty">没有可绘制的数据</div>'; }
    var n = series[0].values.length;
    var W = 640, H = 240, padL = 52, padR = 14, padT = 14, padB = 34;
    var max = 0;
    series.forEach(function (s) {
      s.values.forEach(function (v) { max = Math.max(max, Number(v) || 0); });
    });
    if (max <= 0) { max = 1; }
    var innerW = W - padL - padR, innerH = H - padT - padB;
    var x = function (i) { return padL + (n === 1 ? innerW / 2 : innerW * i / (n - 1)); };
    var y = function (v) { return padT + innerH - (Number(v) || 0) / max * innerH; };
    var grid = '';
    for (var g = 0; g <= 3; g++) {
      var gy = padT + innerH * g / 3;
      var gv = max * (1 - g / 3);
      grid += '<line x1="' + padL + '" y1="' + gy + '" x2="' + (W - padR) + '" y2="' + gy
        + '" stroke="#e5e7eb" stroke-width="1"/>'
        + '<text x="' + (padL - 6) + '" y="' + (gy + 4) + '" text-anchor="end" font-size="10" fill="#64748b">'
        + shortNum(gv) + '</text>';
    }
    var lines = series.map(function (s, si) {
      var color = AI_COLORS[si % AI_COLORS.length];
      var pts = s.values.map(function (v, i) { return x(i).toFixed(1) + ',' + y(v).toFixed(1); }).join(' ');
      var dots = s.values.map(function (v, i) {
        return '<circle cx="' + x(i).toFixed(1) + '" cy="' + y(v).toFixed(1)
          + '" r="3" fill="' + color + '"><title>' + esc(s.name || '') + ' · ' + (labels[i] || '')
          + '：' + aiCell(v) + '</title></circle>';
      }).join('');
      return '<polyline points="' + pts + '" fill="none" stroke="' + color + '" stroke-width="2"/>'
        + dots;
    }).join('');
    var xlabels = labels.map(function (l, i) {
      if (labels.length > 13 && i % 2 === 1) return '';
      return '<text x="' + x(i).toFixed(1) + '" y="' + (H - 12) + '" text-anchor="middle" font-size="10" fill="#64748b">'
        + esc(l) + '</text>';
    }).join('');
    var legend = series.length > 1
      ? '<div class="ai-legend">' + series.map(function (s, si) {
          return '<span><i style="background:' + AI_COLORS[si % AI_COLORS.length] + '"></i>'
            + esc(s.name || ('系列' + (si + 1))) + '</span>';
        }).join('') + '</div>'
      : '';
    return legend + '<svg class="ai-chart" viewBox="0 0 ' + W + ' ' + H + '" preserveAspectRatio="xMidYMid meet" role="img">'
      + '<title>' + esc(r.title) + '</title>' + grid + lines + xlabels + '</svg>';
  }

  /** P1-13：柱状排行图。医生业绩等 chart=bar 指标此前错误地走折线，无法直观比较。 */
  function renderAiBar(r) {
    var vals = (r.series && r.series[0] && r.series[0].values) || [];
    var labels = r.labels || [];
    if (!vals.length) { return '<div class="ai-empty">没有可绘制的数据</div>'; }
    var W = 640, H = 240, padL = 52, padR = 14, padT = 14, padB = 44;
    var max = Math.max.apply(null, vals.map(function (v) { return Number(v) || 0; }));
    if (max <= 0) { max = 1; }
    var innerW = W - padL - padR, innerH = H - padT - padB;
    var slot = innerW / vals.length;
    var barW = Math.min(46, slot * 0.62);
    var grid = '';
    for (var g = 0; g <= 3; g++) {
      var gy = padT + innerH * g / 3;
      var gv = max * (1 - g / 3);
      grid += '<line x1="' + padL + '" y1="' + gy + '" x2="' + (W - padR) + '" y2="' + gy
        + '" stroke="#e5e7eb" stroke-width="1"/>'
        + '<text x="' + (padL - 6) + '" y="' + (gy + 4) + '" text-anchor="end" font-size="10" fill="#64748b">'
        + shortNum(gv) + '</text>';
    }
    var bars = vals.map(function (v, i) {
      var h = (Number(v) || 0) / max * innerH;
      var bx = padL + slot * i + (slot - barW) / 2;
      var by = padT + innerH - h;
      var label = labels[i] || '';
      return '<rect x="' + bx.toFixed(1) + '" y="' + by.toFixed(1) + '" width="' + barW.toFixed(1)
        + '" height="' + h.toFixed(1) + '" fill="' + AI_COLORS[0] + '" rx="2"><title>'
        + esc(label) + '：' + aiCell(v) + '</title></rect>'
        + '<text x="' + (padL + slot * i + slot / 2).toFixed(1) + '" y="' + (H - 14)
        + '" text-anchor="middle" font-size="10" fill="#64748b">' + esc(label) + '</text>'
        + '<text x="' + (padL + slot * i + slot / 2).toFixed(1) + '" y="' + (by - 4).toFixed(1)
        + '" text-anchor="middle" font-size="10" fill="#64748b">' + esc(aiCell(v)) + '</text>';
    }).join('');
    return '<svg class="ai-chart" viewBox="0 0 ' + W + ' ' + H + '" preserveAspectRatio="xMidYMid meet" role="img">'
      + '<title>' + esc(r.title) + '</title>' + grid + bars + '</svg>';
  }

  /** 手写 SVG 饼图：按 value 占比 */
  function renderAiPie(r) {
    var vals = (r.series && r.series[0] && r.series[0].values) || [];
    var labels = r.labels || [];
    var total = vals.reduce(function (a, b) { return a + (Number(b) || 0); }, 0);
    if (total <= 0) { return '<div class="ai-empty">没有可绘制的数据</div>'; }
    var cx = 110, cy = 110, R = 88;
    // P2-8：与折线/柱状共用统一配色（CSS 变量优先），避免各图主题色不一致。
    var palette = AI_COLORS;
    var angle = -Math.PI / 2;
    var paths = '';
    vals.forEach(function (v, i) {
      var frac = (Number(v) || 0) / total;
      var end = angle + frac * Math.PI * 2;
      var x1 = cx + R * Math.cos(angle), y1 = cy + R * Math.sin(angle);
      var x2 = cx + R * Math.cos(end), y2 = cy + R * Math.sin(end);
      var large = frac > 0.5 ? 1 : 0;
      paths += '<path d="M' + cx + ',' + cy + ' L' + x1.toFixed(1) + ',' + y1.toFixed(1)
        + ' A' + R + ',' + R + ' 0 ' + large + ',1 ' + x2.toFixed(1) + ',' + y2.toFixed(1)
        + ' Z" fill="' + palette[i % palette.length] + '"><title>'
        + esc(labels[i] || '') + '：' + aiCell(v) + '（' + (frac * 100).toFixed(1) + '%）</title></path>';
      angle = end;
    });
    var legend = vals.map(function (v, i) {
      var pct = ((Number(v) || 0) / total * 100).toFixed(1);
      return '<div style="display:flex;align-items:center;gap:7px;font-size:12px;margin-bottom:5px">'
        + '<span style="width:10px;height:10px;border-radius:2px;background:' + palette[i % palette.length] + '"></span>'
        + '<span style="flex:1">' + esc(labels[i] || '') + '</span>'
        + '<span style="color:var(--text-sub)">' + pct + '%</span></div>';
    }).join('');
    return '<div style="display:flex;gap:16px;align-items:center;flex-wrap:wrap">'
      + '<svg class="ai-chart" viewBox="0 0 220 220" style="max-width:220px" role="img">'
      + '<title>' + esc(r.title) + '</title>' + paths + '</svg>'
      + '<div style="flex:1;min-width:160px">' + legend + '</div></div>';
  }

  function shortNum(v) {
    if (v >= 10000) { return (v / 10000).toFixed(1) + '万'; }
    if (v >= 1000) { return (v / 1000).toFixed(1) + 'k'; }
    return String(Math.round(v));
  }

  // 日期框的空/非空会因键入、选日期、失焦而变，统一在文档级同步
  ['input', 'change', 'focusout'].forEach(function (ev) {
    document.addEventListener(ev, function (e) { markDatePh(e.target); }, true);
  });


  // ==================== v50：好用性增强（搜索 / 待办 / 表格 / 草稿 / 360 / 偏好） ====================

  var UX = { enhancing: false, searchIndex: null, searchSel: -1, todoItems: [], prefsTimer: null };
  window.UX_PREFS = {};
  window.UX_PREFS_LOADED = false;

  var UX_PAGE_NAMES = {};
  (function buildPageNames() {
    document.querySelectorAll('#navList .nav-item').forEach(function (item) {
      var page = item.getAttribute('data-page');
      var group = item.closest ? item.closest('.nav-group') : null;
      var groupName = group ? (group.querySelector('.nav-group-head') || {}).textContent : '';
      UX_PAGE_NAMES[page] = {
        name: item.textContent.trim(),
        group: groupName ? groupName.replace(/\s+/g, ' ').trim() : ''
      };
    });
  })();

  var UX_PAGE_HELP = {
    overview: {
      what: '老板每天第一眼看的经营首屏：本月到店、复诊、预约、实收，以及门店档案、套餐结算、今日日报与电话去向。',
      caliber: '到店/复诊/预约/实收与对账报表本月 KPI、AI 助理 store.monthly 使用同一数据源（/api/v1/ops/overview-metrics）；实收 = 已收 − 已退且排除作废账单。',
      tips: ['每张卡片下方显示“较上月”变化，可点「指标口径说明」看每个数字的算法。', '右上角「刷新」重拉数据；顶部「推送今日日报」只有公众号已接入且有人送达时才会显示已送达。']
    },
    workbench: {
      what: '今日工作台：候诊叫号屏、今日候诊队列与今日预约，全部实时聚合自业务流水。',
      caliber: '今日净收入按当日收款减退款；候诊队列只含今日登记到诊的患者。',
      tips: ['到诊患者可直接「开始接诊 / 完成 / 取消」；今日预约可一键签到、叫号。', '叫号屏每 15 秒自动刷新一次。']
    },
    patients: {
      what: '按门店隔离的患者档案库。列表支持即时搜索、计数、导出 CSV、排序和分页。',
      caliber: '关键词同时匹配姓名、病历号、手机号；删除进回收站，可撤销或恢复；合并会把源档案历史迁移到主档。',
      tips: ['点「详情」打开患者 360，可直接去预约、开单、建回访。', '新建档案时姓名和手机号为必填，输入过程会自动保存草稿。']
    },
    finance: {
      what: '对账报表：净收入 = 收款 − 退款；欠费 = 应收 − 净已收。',
      caliber: '选择本月区间时，顶部 KPI 直接取统一经营指标接口，与门店概览、AI 助理完全同源；跨月区间取所选范围口径。',
      tips: ['右上角「导出 CSV」导出当前区间数据，包含口径与导出时间。', '日期筛选后可点表格列头排序、搜索、分页。']
    },
    schedule: {
      what: '预约排班：日历、时间轴、列表与椅位视图；支持建预约、改约、签到、叫号。',
      caliber: '预约数按预约日期归月，排除已取消与改约原单；到诊以是否产生到诊记录为准。',
      tips: ['点时间轴空白可带日期时间直接约；患者 360 里点「去预约」会自动带入患者姓名和电话。']
    },
    bills: {
      what: '收费管理：手工开单、收款、退款、作废与账单明细。',
      caliber: '金额以收退款流水为唯一口径；收款不超应收，退款不超净已收。作废账单需 8 秒后生效，可立即撤销。',
      tips: ['支持按状态筛选、列头排序、勾选批量导出 CSV。']
    },
    inventory: {
      what: '库房耗材：批次效期管理，领用按效期先进先出，低量与临期自动预警。',
      caliber: '结存 = 各批次数量之和；预警包括低于安全库存、已过期、30 天内到期。',
      tips: ['「入库/领用/盘点」都会留流水，可在下方表格导出核对。']
    },
    followups: {
      what: '回访随访：按项目规则自动生成回访任务，含 AI 外呼队列与人工回访。',
      caliber: '待回访 = 状态 PENDING；逾期 = 应回访日早于今天仍待回访。',
      tips: ['完成回访时填写结果与备注，便于后续统计转化。']
    },
    template: {
      what: '价目与模板：医保价目、收费组合与打印模板。',
      caliber: '价目按编码/名称/分类搜索；表格默认每页 20 行，可按名称、价格排序，并导出 CSV 发给前台。',
      tips: ['组合金额由明细按数量重算；改价可在每行「编辑」里操作。']
    },
    calls: { what: '通话记录：最近来电、意图与处理结果。', caliber: 'AI 独立处理指未转人工且终态完成的通话。', tips: ['可排序、分页、导出 CSV。'] },
    tutorial: { what: '7 步图文上手教程，按真实门店界面顺序走一遍。', caliber: '完成进度保存在账号偏好中，换设备登录后仍能看到。', tips: ['点「去门店概览」等按钮会直接跳到对应页面。'] },
    kb: { what: '知识库：结构化数据答不了的长尾问题走这里。', caliber: '答案含金额时必须与价目表一致，否则不会播报。', tips: ['支持搜索、排序与导出。'] },
    message: { what: '消息触达：发送记录、模板管理与通道统计。', caliber: '无接收渠道时发送记录为空，不代表发送成功。', tips: ['空态时可直接点「新建发送」开始。'] }
  };

  // ---------- 偏好同步 ----------
  window.uxLoadPrefs = async function () {
    var local = {};
    try { local = JSON.parse(localStorage.getItem('chiyu_ui_prefs') || '{}') || {}; } catch (e) { local = {}; }
    window.UX_PREFS = Object.assign({}, local);
    try {
      var r = await api('/api/v1/ui-prefs', { tenant: null });
      if (r && r.prefs && Object.keys(r.prefs).length) {
        window.UX_PREFS = Object.assign({}, local, r.prefs);
      }
    } catch (e) { /* 离线/接口失败时用本地偏好 */ }
    window.UX_PREFS_LOADED = true;
    try { localStorage.setItem('chiyu_ui_prefs', JSON.stringify(window.UX_PREFS)); } catch (e) { /* ignore */ }
    uxApplyDisplayPrefs();
    uxRenderFavoritesNav();
    return window.UX_PREFS;
  };

  window.uxSavePref = function (key, value) {
    window.UX_PREFS = window.UX_PREFS || {};
    window.UX_PREFS[key] = value;
    try { localStorage.setItem('chiyu_ui_prefs', JSON.stringify(window.UX_PREFS)); } catch (e) { /* ignore */ }
    clearTimeout(UX.prefsTimer);
    UX.prefsTimer = setTimeout(function () {
      api('/api/v1/ui-prefs', { method: 'PUT', body: window.UX_PREFS, tenant: null }).catch(function () { /* 静默，本地已存 */ });
    }, 500);
  };

  function uxApplyDisplayPrefs() {
    var theme = window.UX_PREFS.theme || 'light';
    var density = window.UX_PREFS.density || 'normal';
    document.documentElement.setAttribute('data-theme', theme);
    document.documentElement.setAttribute('data-density', density);
  }

  window.uxSetTheme = function (theme) {
    window.uxSavePref('theme', theme);
    uxApplyDisplayPrefs();
    if (document.getElementById('uxPrefsModalBody')) uxRenderPrefsModal();
  };
  window.uxSetDensity = function (density) {
    window.uxSavePref('density', density);
    uxApplyDisplayPrefs();
    if (document.getElementById('uxPrefsModalBody')) uxRenderPrefsModal();
  };

  window.uxOpenPrefs = function () {
    openModal('显示与个性化设置', '<div id="uxPrefsModalBody"></div>',
      '<button class="btn btn-primary" onclick="closeModal()">完成</button>');
    uxRenderPrefsModal();
  };
  function uxRenderPrefsModal() {
    var box = document.getElementById('uxPrefsModalBody');
    if (!box) return;
    var theme = window.UX_PREFS.theme || 'light';
    var density = window.UX_PREFS.density || 'normal';
    var favs = window.UX_PREFS.favorites || [];
    box.innerHTML = '<div class="field"><label>主题</label><div style="display:flex;gap:8px">'
      + '<button type="button" class="btn ' + (theme === 'light' ? 'btn-primary' : 'btn-ghost') + '" onclick="uxSetTheme(\'light\')">浅色（默认）</button>'
      + '<button type="button" class="btn ' + (theme === 'dark' ? 'btn-primary' : 'btn-ghost') + '" onclick="uxSetTheme(\'dark\')">深色</button>'
      + '</div></div>'
      + '<div class="field"><label>界面密度</label><div style="display:flex;gap:8px">'
      + '<button type="button" class="btn ' + (density === 'normal' ? 'btn-primary' : 'btn-ghost') + '" onclick="uxSetDensity(\'normal\')">标准</button>'
      + '<button type="button" class="btn ' + (density === 'compact' ? 'btn-primary' : 'btn-ghost') + '" onclick="uxSetDensity(\'compact\')">紧凑（一屏看更多）</button>'
      + '</div></div>'
      + '<div class="field"><label>已收藏页面（' + favs.length + '）</label>'
      + '<div class="field-hint">打开任意页面后点标题旁的 ☆ 可加入常用，侧边栏顶部会出现「常用」分组。</div></div>'
      + '<div class="field"><label>快捷键</label><div class="field-hint">Ctrl / Cmd + K：全局搜索页面、按钮、字段；Esc：关闭弹窗/搜索/待办面板。</div></div>';
  }

  // ---------- 面包屑 / 帮助 / 收藏 / 最近访问 ----------
  function uxPageMeta(page) {
    var meta = UX_PAGE_NAMES[page] || {};
    var title = meta.name;
    if (!title) {
      var h = document.querySelector('#page-' + page + ' h1');
      title = h ? h.textContent.trim() : page;
    }
    return { page: page, name: title, group: meta.group || '' };
  }

  window.uxOnPage = function (page, options) {
    try {
      uxRenderCrumb(page);
      uxInjectPageTools(page);
      uxTrackRecent(page);
      uxAutoLabel(document);
      var active = document.getElementById('page-' + page);
      if (active) uxEnhancePage(page);
      if (page === 'overview' || page === 'workbench') {
        setTimeout(function () { if (window.uxRefreshTodos) window.uxRefreshTodos(); }, 30);
      }
      if (page === 'overview') uxRenderMobileHome();
      document.title = uxPageMeta(page).name + ' · 齿语 AI 运营后台';
    } catch (e) {
      console.warn('uxOnPage', e);
    }
  };

  function uxRenderCrumb(page) {
    var host = document.getElementById('uxCrumb');
    if (!host) return;
    var meta = uxPageMeta(page);
    var storeName = currentTenantName();
    host.innerHTML = '<button type="button" onclick="uxOpenSearch()">工作台</button>'
      + '<span class="sep">/</span>'
      + (meta.group ? '<span>' + esc(meta.group) + '</span><span class="sep">/</span>' : '')
      + '<span class="cur">' + esc(meta.name) + '</span>'
      + '<span class="ux-crumb-store">· ' + esc(storeName) + '</span>';
  }

  function uxTrackRecent(page) {
    if (!page) return;
    var recent = (window.UX_PREFS.recent || []).filter(function (p) { return p !== page; });
    recent.unshift(page);
    if (recent.length > 8) recent = recent.slice(0, 8);
    window.UX_PREFS.recent = recent;
    try { localStorage.setItem('chiyu_ui_prefs', JSON.stringify(window.UX_PREFS)); } catch (e) { /* ignore */ }
  }

  function uxIsFavorite(page) {
    return (window.UX_PREFS.favorites || []).indexOf(page) >= 0;
  }

  window.uxToggleFavorite = function (page) {
    if (!page) page = state.currentPage;
    var favs = (window.UX_PREFS.favorites || []).slice();
    var i = favs.indexOf(page);
    if (i >= 0) { favs.splice(i, 1); banner('info', '已取消收藏「' + uxPageMeta(page).name + '」'); }
    else { favs.push(page); banner('info', '已收藏「' + uxPageMeta(page).name + '」，侧边栏顶部可快速进入'); }
    window.uxSavePref('favorites', favs);
    uxRenderFavoritesNav();
    uxInjectPageTools(page, true);
  };

  function uxRenderFavoritesNav() {
    var nav = document.getElementById('navList');
    if (!nav) return;
    var old = document.getElementById('uxFavGroup');
    if (old) old.remove();
    var favs = (window.UX_PREFS.favorites || []).filter(function (p) {
      var item = nav.querySelector('.nav-item[data-page="' + p + '"]');
      return item && item.style.display !== 'none';
    });
    if (!favs.length) return;
    var div = document.createElement('div');
    div.className = 'nav-group';
    div.id = 'uxFavGroup';
    div.setAttribute('data-group', 'uxfav');
    div.innerHTML = '<button type="button" class="nav-group-head">常用'
      + '<svg class="nav-caret" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4"><path d="M6 9l6 6 6-6"/></svg></button>'
      + '<div class="nav-group-body">' + favs.map(function (p) {
        var m = uxPageMeta(p);
        return '<div class="nav-item" data-ux-fav="' + esc(p) + '" onclick="switchPage(\'' + esc(p) + '\')">'
          + '<svg class="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z"/></svg>'
          + esc(m.name) + '</div>';
      }).join('') + '</div>';
    nav.insertBefore(div, nav.firstChild);
    var saved = navGroupState();
    div.classList.toggle('collapsed', !!saved['uxfav']);
  }

  function uxInjectPageTools(page, force) {
    var el = document.getElementById('page-' + page);
    if (!el) return;
    var h1 = el.querySelector('.page-header h1');
    if (!h1) return;
    var old = h1.querySelector('.ux-page-tools');
    if (old && force) old.remove();
    if (h1.querySelector('.ux-page-tools')) return;
    var wrap = document.createElement('span');
    wrap.className = 'ux-page-tools';
    wrap.innerHTML = '<button type="button" class="ux-page-help" title="当前页面帮助" aria-label="当前页面帮助" onclick="uxShowPageHelp(\'' + esc(page) + '\')">?</button>'
      + '<button type="button" class="ux-page-help" title="收藏/取消收藏当前页面" aria-label="收藏当前页面" onclick="uxToggleFavorite(\'' + esc(page) + '\')">' + (uxIsFavorite(page) ? '★' : '☆') + '</button>';
    h1.appendChild(wrap);
  }

  window.uxShowPageHelp = function (page) {
    var help = UX_PAGE_HELP[page] || {
      what: '当前页面用于门店日常运营。遇到数据异常可先点「刷新」或查看右上角「帮助与口径」。',
      caliber: '页面数据均来自当前登录门店，权限由账号角色决定。',
      tips: ['可用 Ctrl + K 全局搜索页面、按钮或字段。']
    };
    var meta = uxPageMeta(page);
    var html = '<div class="field-hint" style="margin-bottom:8px"><b>' + esc(meta.name) + '</b>'
      + (meta.group ? ' · ' + esc(meta.group) : '') + '</div>'
      + '<div class="section-title">这个页面能做什么</div><div style="font-size:13px;line-height:1.75">' + esc(help.what) + '</div>'
      + '<div class="section-title">口径与数据来源</div><div class="ux-caliber-box">' + esc(help.caliber) + '</div>'
      + '<div class="section-title">小技巧</div><ul style="padding-left:18px;font-size:12.5px;line-height:1.9;color:var(--text-sub)">'
      + (help.tips || []).map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') + '</ul>';
    openModal('页面帮助 · ' + meta.name, html, '<button class="btn btn-primary" onclick="closeModal()">知道了</button>');
  };

  window.uxOpenHelp = function () {
    var pages = Object.keys(UX_PAGE_HELP).map(function (p) {
      var m = uxPageMeta(p);
      return '<button type="button" class="ux-todo-chip" onclick="closeModal();switchPage(\'' + esc(p) + '\');setTimeout(function(){uxShowPageHelp(\'' + esc(p) + '\')},200)">'
        + esc(m.name) + '</button>';
    }).join('');
    openModal('帮助与口径',
      '<div class="field-hint" style="margin-bottom:10px">齿语 AI 运营后台 v50 · 所有经营数字按统一口径计算；下面可查看各页面说明。</div>'
      + '<div class="ux-todo-strip">' + pages + '</div>'
      + '<div class="section-title">快捷键</div>'
      + '<div class="field-hint">Ctrl / Cmd + K 全局搜索 · Esc 关闭弹窗/搜索/待办 · 表格列头可点击排序 · 表格工具栏可导出 CSV</div>'
      + '<div class="section-title">遇到问题</div>'
      + '<div class="field-hint">在「使用反馈」提交问题或建议，平台运营回复后会显示在列表；数据异常请先点刷新或重试。</div>',
      '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
  };

  window.uxOpenChangelog = function () {
    openModal('更新日志',
      '<div class="section-title">v51 · 2026-12-16</div>'
      + '<ul style="padding-left:18px;font-size:12.5px;line-height:1.9;color:var(--text-sub)">'
      + '<li>经营闭环可纠错：到诊可撤销、已到店预约可回退（需管理员并填写原因），删除档案前会校验未完成的预约、就诊与欠费。</li>'
      + '<li>数据口径统一：收款与退款分列，作废单流水单列并可切换是否计入；客单价按已收款账单计算；复诊率统一为百分比；门店概览、对账报表与 AI 助理口径一致。</li>'
      + '<li>日报改为「今日预约 / 已到店 / 未到店 / 到诊率」，与预约排班同一口径；推送前可预览编辑并留档。</li>'
      + '<li>叫号屏显示当前叫号；小程序员工端按已预约 / 已到店 / 叫号中 / 已完成分组展示。</li>'
      + '<li>录入更规范：预约校验营业时间与预约范围，支付方式、月份、状态等参数填错会给出明确提示。</li>'
      + '<li>订阅账单：AI 套餐月费与门店系统月费分开显示，账单与发票金额一致；未开始的账期不能提前出账，发票可作废。</li>'
      + '<li>安全与体验：建档草稿不再在浏览器保存证件号与病史，并按账号隔离；CSV 导出已做公式注入防护并记录筛选条件。</li>'
      + '</ul>'
      + '<div class="section-title">v50 · 2026-12-16</div>'
      + '<ul style="padding-left:18px;font-size:12.5px;line-height:1.9;color:var(--text-sub)">'
      + '<li>首屏经营指标统一口径：增加较上月、去年同月、更新时间和口径说明，对账报表与 AI 助理同源。</li>'
      + '<li>日报推送显示真实送达状态：未接入 / 无人绑定 / 窗口过期 / 失败不再显示“已推送”。</li>'
      + '<li>AI 助理明确显示当前门店与数据范围，提到其它门店直接拒绝并提示切换。</li>'
      + '<li>新增全局搜索（Ctrl+K）、面包屑、常用收藏、今日待办与通知角标、列排序/分页/批量导出。</li>'
      + '<li>患者 360 详情与去预约/开单/回访快捷动作；弹窗支持 Esc 关闭与焦点归位。</li>'
      + '<li>表单必填校验与草稿；删除类操作 8 秒内可撤销；教程进度跨设备同步。</li>'
      + '<li>深色/紧凑模式、移动端快捷工作台、全站无障碍标签补齐。</li>'
      + '</ul>'
      + '<div class="section-title">v49</div>'
      + '<div class="field-hint">CORS 白名单修复、并发鉴权与计费加固。小程序：H5 版（/miniapp/）与微信端已接入真实接口；微信体验版 / 正式版需上传新包后生效。</div>',
      '<button class="btn btn-primary" onclick="closeModal()">关闭</button>');
  };

  // ---------- 全局搜索（Ctrl/Cmd + K） ----------
  function uxBuildSearchIndex() {
    var index = [];
    var seen = {};
    function add(entry) {
      var key = entry.kind + '|' + entry.page + '|' + entry.label;
      if (seen[key]) return;
      seen[key] = true;
      index.push(entry);
    }
    Object.keys(UX_PAGE_NAMES).forEach(function (page) {
      var meta = UX_PAGE_NAMES[page];
      if (!meta.name) return;
      add({ kind: '页面', label: meta.name, page: page, sub: meta.group, norm: (meta.name + ' ' + meta.group + ' ' + page).toLowerCase() });
      var el = document.getElementById('page-' + page);
      if (!el) return;
      var help = UX_PAGE_HELP[page];
      if (help) {
        add({ kind: '口径', label: meta.name + ' · 指标口径与帮助', page: page, sub: help.caliber, norm: (meta.name + ' ' + help.what + ' ' + help.caliber + ' ' + (help.tips || []).join(' ')).toLowerCase(), help: true });
      }
      el.querySelectorAll('button, a[onclick], [role="button"]').forEach(function (btn) {
        var label = (btn.textContent || '').replace(/\s+/g, ' ').trim();
        if (!label || label.length > 14) return;
        if (btn.closest && (btn.closest('.row-actions') || btn.closest('td'))) return;
        var perm = btn.getAttribute('data-perm');
        if (perm && !has(perm)) return;
        if (btn.style.display === 'none') return;
        add({ kind: '按钮', label: label, page: page, sub: meta.name, norm: (label + ' ' + meta.name + ' ' + (btn.getAttribute('title') || '')).toLowerCase(), btnLabel: label });
      });
      el.querySelectorAll('input[id], select[id], textarea[id]').forEach(function (input) {
        var label = input.getAttribute('placeholder') || input.getAttribute('aria-label') || input.getAttribute('title') || '';
        var field = input.closest ? input.closest('.field, .filter-field') : null;
        var lab = field ? (field.querySelector('label, .filter-label') || {}).textContent : '';
        if (lab) lab = lab.replace(/\s+/g, ' ').trim();
        if (!label && !lab) return;
        add({ kind: '字段', label: lab || label, page: page, sub: (lab && label) ? label : meta.name, norm: ((lab || '') + ' ' + label + ' ' + (input.id || '') + ' ' + meta.name).toLowerCase(), fieldId: input.id, placeholder: input.getAttribute('placeholder') || '' });
      });
    });
    return index;
  }

  var UX_SEARCH_RESULTS = [];

  window.uxOpenSearch = function () {
    var overlay = document.getElementById('uxSearchOverlay');
    if (!overlay) return;
    if (!UX.searchIndex) {
      try { UX.searchIndex = uxBuildSearchIndex(); } catch (e) { UX.searchIndex = []; }
    }
    overlay.classList.add('show');
    var input = document.getElementById('uxSearchInput');
    if (input) {
      input.value = '';
      uxRenderSearchResults('');
      setTimeout(function () { input.focus(); }, 30);
    }
  };

  window.uxCloseSearch = function () {
    var overlay = document.getElementById('uxSearchOverlay');
    if (overlay) overlay.classList.remove('show');
  };

  function uxRenderSearchResults(q) {
    var box = document.getElementById('uxSearchResults');
    if (!box) return;
    var query = String(q || '').trim().toLowerCase();
    var index = UX.searchIndex || [];
    var results;
    if (!query) {
      var recent = (window.UX_PREFS.recent || []).map(function (p) {
        var m = uxPageMeta(p);
        return { kind: '最近', label: m.name, page: p, sub: m.group };
      }).filter(function (r) { return UX_PAGE_NAMES[r.page]; });
      results = recent.concat(index.filter(function (e) { return e.kind === '页面'; }));
      var seenR = {};
      results = results.filter(function (r) {
        var k = r.page + r.label; if (seenR[k]) return false; seenR[k] = true; return true;
      });
    } else {
      var terms = query.split(/\s+/).filter(Boolean);
      results = index.filter(function (e) {
        var hay = e.norm || (e.kind + ' ' + e.label + ' ' + (e.sub || '')).toLowerCase();
        return terms.every(function (t) { return hay.indexOf(t) >= 0; });
      }).map(function (e) {
        var score = 0;
        if (e.label.toLowerCase() === query) score += 100;
        if (e.label.toLowerCase().indexOf(query) === 0) score += 40;
        if (e.label.toLowerCase().indexOf(query) >= 0) score += 20;
        if (e.page && uxPageMeta(e.page).name.toLowerCase().indexOf(query) >= 0) score += 10;
        if (e.kind === '页面') score += 5;
        if ((window.UX_PREFS.favorites || []).indexOf(e.page) >= 0) score += 3;
        return { entry: e, score: score };
      }).sort(function (a, b) { return b.score - a.score; }).slice(0, 24).map(function (x) { return x.entry; });
    }
    UX_SEARCH_RESULTS = results;
    UX.searchSel = results.length ? 0 : -1;
    if (!results.length) {
      box.innerHTML = '<div class="ux-search-empty">没有找到「' + esc(q) + '」相关的页面、按钮或字段。<br>试试「预约」「患者」「导出」「客单价」，或按 Esc 关闭。</div>';
      return;
    }
    var html = '';
    var lastGroup = '';
    results.forEach(function (r, i) {
      var g = r.kind === '页面' || r.kind === '最近' ? '页面' : r.kind;
      if (g !== lastGroup) {
        if (lastGroup) html += '</div>';
        html += '<div class="ux-search-group">' + (g === '页面' || g === '最近' ? '页面' : (g === '按钮' ? '按钮与操作' : (g === '字段' ? '表单字段' : '口径与帮助'))) + '</div><div>';
        lastGroup = g;
      }
      html += '<div class="ux-search-item' + (i === 0 ? ' active' : '') + '" role="option" data-idx="' + i + '">'
        + '<span class="ux-search-kind">' + esc(r.kind === '最近' ? '最近' : r.kind) + '</span>'
        + '<span>' + esc(r.label) + '</span>'
        + '<span class="ux-search-sub">' + esc(r.sub || '') + '</span></div>';
    });
    box.innerHTML = html + '</div>';
    box.querySelectorAll('.ux-search-item').forEach(function (node) {
      node.addEventListener('click', function () { uxRunSearchResult(Number(node.getAttribute('data-idx'))); });
      node.addEventListener('mousemove', function () {
        UX.searchSel = Number(node.getAttribute('data-idx'));
        box.querySelectorAll('.ux-search-item').forEach(function (n) { n.classList.toggle('active', n === node); });
      });
    });
  }

  function uxRunSearchResult(idx) {
    var r = UX_SEARCH_RESULTS[idx];
    if (!r) return;
    window.uxCloseSearch();
    if (!r.page) return;
    switchPage(r.page);
    setTimeout(function () {
      var scope = document.getElementById('page-' + r.page);
      if (!scope) return;
      if (r.help) { uxShowPageHelp(r.page); return; }
      if (r.kind === '页面' || r.kind === '最近') {
        if (r.kind === '最近' || r.kind === '页面') return;
      }
      if (r.kind === '按钮' && r.btnLabel) {
        var btn = null;
        scope.querySelectorAll('button, a[onclick]').forEach(function (b) {
          if (!btn && (b.textContent || '').replace(/\s+/g, ' ').trim() === r.btnLabel) btn = b;
        });
        if (btn) {
          btn.classList.add('ux-flash');
          setTimeout(function () { btn.classList.remove('ux-flash'); }, 1600);
          try { btn.click(); } catch (e) { /* ignore */ }
        }
        return;
      }
      if (r.kind === '字段') {
        var field = null;
        if (r.fieldId) field = document.getElementById(r.fieldId);
        if (!field && r.placeholder) {
          scope.querySelectorAll('input,select,textarea').forEach(function (f) {
            if (!field && f.getAttribute('placeholder') === r.placeholder) field = f;
          });
        }
        if (field) {
          field.classList.add('ux-flash');
          if (field.scrollIntoView) field.scrollIntoView({ block: 'center', behavior: 'smooth' });
          setTimeout(function () { field.classList.remove('ux-flash'); }, 1800);
          setTimeout(function () { try { field.focus(); } catch (e) { /* ignore */ } }, 120);
        }
      }
    }, 220);
  }

  (function bindSearchKeyboard() {
    document.addEventListener('keydown', function (e) {
      var overlay = document.getElementById('uxSearchOverlay');
      var open = overlay && overlay.classList.contains('show');
      if (!open) return;
      var box = document.getElementById('uxSearchResults');
      if (e.key === 'Escape') { e.preventDefault(); window.uxCloseSearch(); }
      else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        if (!UX_SEARCH_RESULTS.length) return;
        e.preventDefault();
        var delta = e.key === 'ArrowDown' ? 1 : -1;
        UX.searchSel = (UX.searchSel + delta + UX_SEARCH_RESULTS.length) % UX_SEARCH_RESULTS.length;
        if (box) {
          box.querySelectorAll('.ux-search-item').forEach(function (n) {
            var idx = Number(n.getAttribute('data-idx'));
            n.classList.toggle('active', idx === UX.searchSel);
            if (idx === UX.searchSel && n.scrollIntoView) n.scrollIntoView({ block: 'nearest' });
          });
        }
      } else if (e.key === 'Enter') {
        e.preventDefault();
        if (UX.searchSel >= 0) uxRunSearchResult(UX.searchSel);
      }
    });
    document.addEventListener('input', function (e) {
      if (e.target && e.target.id === 'uxSearchInput') uxRenderSearchResults(e.target.value);
    });
  })();

  // ---------- 全局快捷键 / Esc / 焦点陷阱 ----------
  document.addEventListener('keydown', function (e) {
    if ((e.ctrlKey || e.metaKey) && (e.key === 'k' || e.key === 'K')) {
      e.preventDefault();
      window.uxOpenSearch();
      return;
    }
    if (e.key === 'Escape') {
      var overlay = document.getElementById('uxSearchOverlay');
      if (overlay && overlay.classList.contains('show')) { e.preventDefault(); window.uxCloseSearch(); return; }
      var todo = document.getElementById('uxTodoPanel');
      if (todo && todo.classList.contains('show')) { e.preventDefault(); window.uxCloseTodoPanel(); return; }
      var mask = document.getElementById('modalMask');
      if (mask && mask.classList.contains('show')) { e.preventDefault(); window.closeModal(); return; }
      var ai = document.getElementById('aiMask');
      if (ai && ai.classList.contains('show')) { e.preventDefault(); window.closeAssistant(); return; }
    }
    if (e.key === 'Tab') {
      var m = document.getElementById('modalMask');
      if (m && m.classList.contains('show')) {
        var focusables = m.querySelectorAll('button:not([disabled]), [href], input:not([type="hidden"]):not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])');
        var arr = Array.prototype.filter.call(focusables, function (el) { return el.offsetParent !== null || el === document.activeElement; });
        if (!arr.length) return;
        var first = arr[0], last = arr[arr.length - 1];
        if (e.shiftKey && (document.activeElement === first || !m.contains(document.activeElement))) {
          e.preventDefault(); try { last.focus(); } catch (err) { /* ignore */ }
        } else if (!e.shiftKey && (document.activeElement === last || !m.contains(document.activeElement))) {
          e.preventDefault(); try { first.focus(); } catch (err) { /* ignore */ }
        }
      }
    }
  });

  // ---------- 今日待办 ----------
  function uxTodoIcon(ch) { return '<span class="ux-todo-ico" aria-hidden="true">' + ch + '</span>'; }

  window.uxToggleTodoPanel = function () {
    var panel = document.getElementById('uxTodoPanel');
    var mask = document.getElementById('uxTodoMask');
    if (!panel) return;
    var show = !panel.classList.contains('show');
    panel.classList.toggle('show', show);
    panel.setAttribute('aria-hidden', show ? 'false' : 'true');
    if (mask) mask.classList.toggle('show', show);
    if (show) window.uxRefreshTodos();
  };
  window.uxCloseTodoPanel = function () {
    var panel = document.getElementById('uxTodoPanel');
    var mask = document.getElementById('uxTodoMask');
    if (panel) { panel.classList.remove('show'); panel.setAttribute('aria-hidden', 'true'); }
    if (mask) mask.classList.remove('show');
  };

  var uxTodosBusy = null;
  var uxTodosLastStart = 0;
  window.uxRefreshTodos = async function (force) {
    if (!state.token || !state.me) return;
    // R7-P2-11：首屏有多个入口（登录、切页、概览加载完）触发待办刷新：
    // 进行中的请求直接复用；3 秒内刚刷新过的也不再重复请求
    if (uxTodosBusy) return uxTodosBusy;
    if (!force && Date.now() - uxTodosLastStart < 3000) return;
    uxTodosLastStart = Date.now();
    uxTodosBusy = (async function () {
    var today = todayStr();
    var items = [];
    var reqs = [];
    if (has('ops:followup:view')) {
      // 分页接口只返回第一页，角标数量必须用 total；逾期数从第一页（最多 100 条）里数
      reqs.push(api('/api/v1/ops/followups?status=PENDING&limit=100').then(function (list) {
        var arr = (Array.isArray(list) ? list : (list && list.items)) || [];
        var total = Array.isArray(list) ? arr.length : Number((list && list.total) || 0);
        var overdue = arr.filter(function (t) { return t.dueDate && String(t.dueDate).slice(0, 10) < today; }).length;
        if (total) {
          items.push({ key: 'followup', icon: '访', title: '待回访任务', count: total, hot: overdue > 0,
            sub: (overdue ? '其中逾期 ' + overdue + ' 条 · ' : '') + '点此进入回访随访处理', page: 'followups' });
        }
      }).catch(function () {}));
    }
    if (has('clinic:bill:view')) {
      reqs.push(api('/api/v1/clinic/bills?unpaidOnly=true').then(function (list) {
        var arr = (list || []).filter(function (b) { return b.status !== 'VOID'; });
        var remain = arr.reduce(function (s, b) { return s + Math.max(0, Number(b.receivable || 0) - (Number(b.paidAmount || 0) - Number(b.refundedAmount || 0))); }, 0);
        if (arr.length) {
          items.push({ key: 'bills', icon: '款', title: '未结清账单', count: arr.length, hot: true,
            sub: '待收合计 ' + money(remain) + ' · 点此进入收费管理', page: 'bills' });
        }
      }).catch(function () {}));
    }
    if (has('ops:inventory:view')) {
      reqs.push(api('/api/v1/ops/inventory/alerts').then(function (list) {
        var arr = list || [];
        if (arr.length) {
          items.push({ key: 'inventory', icon: '库', title: '耗材库存预警', count: arr.length, hot: true,
            sub: '低库存 / 临期 / 已过期 · 点此进入库房耗材', page: 'inventory' });
        }
      }).catch(function () {}));
    }
    if (has('ops:schedule:view')) {
      reqs.push(api('/api/v1/ops/schedule/appointments?from=' + today + '&to=' + today).then(function (list) {
        var arr = (list || []).filter(function (a) { return a.status === 'CONFIRMED' || a.status === 'ARRIVED'; });
        if (arr.length) {
          items.push({ key: 'appts', icon: '约', title: '今日预约', count: arr.length, hot: false,
            sub: '今日还有 ' + arr.length + ' 个有效预约 · 点此进入预约排班', page: 'schedule' });
        }
      }).catch(function () {}));
    }
    if (has('clinic:workbench')) {
      reqs.push(api('/api/v1/clinic/workbench').then(function (d) {
        var k = (d && d.kpi) || {};
        var waiting = Number(k.waiting || 0);
        if (waiting > 0) {
          items.push({ key: 'waiting', icon: '候', title: '候诊患者', count: waiting, hot: false,
            sub: '还有 ' + waiting + ' 位患者候诊 · 点此进入今日工作', page: 'workbench' });
        }
      }).catch(function () {}));
    }
    if (has('feedback:manage') && isPlatformUser()) {
      reqs.push(api('/api/v1/admin/feedback?status=PENDING&limit=200', { tenant: null }).then(function (list) {
        var arr = list || [];
        if (arr.length) {
          items.push({ key: 'feedback', icon: '馈', title: '待回复反馈', count: arr.length, hot: true,
            sub: '商户提交的问题待处理 · 点此进入使用反馈', page: 'feedback' });
        }
      }).catch(function () {}));
    }
    await Promise.all(reqs);
    UX.todoItems = items;
    var total = items.reduce(function (s, it) { return s + Number(it.count || 0); }, 0);
    var badge = document.getElementById('uxTodoBadge');
    if (badge) {
      badge.textContent = total > 99 ? '99+' : String(total);
      badge.hidden = total <= 0;
    }
    var bell = document.getElementById('uxTodoBtn');
    if (bell) bell.classList.toggle('has-todo', total > 0);

    var body = document.getElementById('uxTodoBody');
    if (body) {
      body.innerHTML = items.length ? items.map(function (it) {
        return '<button type="button" class="ux-todo-item" onclick="uxTodoGo(\'' + esc(it.page) + '\')">'
          + uxTodoIcon(it.icon)
          + '<span class="ux-todo-main"><span class="ux-todo-title">' + esc(it.title)
          + '<span class="ux-todo-sub">' + esc(it.sub) + '</span></span></span>'
          + '<span class="ux-todo-count' + (it.hot ? ' hot' : '') + '">' + esc(it.count) + '</span></button>';
      }).join('') : '<div class="ux-todo-empty">今天没有待办事项，所有预约、回访、欠费与库存都在正轨上。</div>';
    }
    ['uxTodoCard', 'uxWbTodoCard'].forEach(function (id) {
      var card = document.getElementById(id);
      if (!card) return;
      if (!items.length) {
        card.innerHTML = '<div class="ux-todo-card-title">今日待办'
          + '<span class="ux-meta-chip">更新于 ' + new Date().toLocaleTimeString('zh-CN', { hour12: false }) + '</span></div>'
          + '<div class="ux-todo-strip"><span class="ux-meta-chip">暂无待办：没有逾期回访、欠费、低库存或候诊积压</span></div>';
      } else {
        card.innerHTML = '<div class="ux-todo-card-title">今日待办 <span class="ux-todo-count' + (total > 0 ? ' hot' : '') + '" style="margin-left:6px">' + total + ' 项</span>'
          + '<span class="ux-meta-chip">更新于 ' + new Date().toLocaleTimeString('zh-CN', { hour12: false }) + '</span></div>'
          + '<div class="ux-todo-strip">' + items.map(function (it) {
            return '<button type="button" class="ux-todo-chip' + (it.hot ? ' hot' : '') + '" onclick="uxTodoGo(\'' + esc(it.page) + '\')">'
              + esc(it.title) + ' <b>' + esc(it.count) + '</b>'
              + (it.hot ? '<span class="u">需处理</span>' : '') + '</button>';
          }).join('') + '</div>';
      }
    });
    })().finally(function () { uxTodosBusy = null; });
    return uxTodosBusy;
  };

  window.uxTodoGo = function (page) {
    window.uxCloseTodoPanel();
    if (page) switchPage(page);
  };

  // ---------- 移动端快捷首页 ----------
  function uxRenderMobileHome() {
    var page = document.getElementById('page-overview');
    if (!page) return;
    var old = document.getElementById('uxMobileHome');
    if (old) old.remove();
    var header = page.querySelector('.page-header');
    var div = document.createElement('div');
    div.id = 'uxMobileHome';
    div.className = 'ux-mobile-home';
    div.innerHTML = '<div class="card" style="margin-bottom:0">'
      + '<div style="display:flex;align-items:center;justify-content:space-between">'
      + '<b style="font-size:14px">移动工作台</b><a href="javascript:;" onclick="uxToggleTodoPanel()">查看今日待办 →</a></div>'
      + '<div class="ux-mobile-actions">'
      + '<button type="button" onclick="switchPage(\'workbench\')"><b>叫号</b>候诊叫号屏</button>'
      + '<button type="button" onclick="openCheckIn()"><b>到诊</b>登记到诊</button>'
      + '<button type="button" onclick="openPatientModal()"><b>建档</b>新建档案</button>'
      + '<button type="button" onclick="switchPage(\'bills\')"><b>开单</b>收费管理</button>'
      + '</div></div>';
    if (header && header.nextSibling) page.insertBefore(div, header.nextSibling);
    else page.insertBefore(div, page.firstChild);
  }

  // ---------- 无障碍：自动补 aria-label / scope ----------
  function uxAutoLabel(root) {
    if (!root) return;
    root.querySelectorAll('input, select, textarea').forEach(function (el) {
      if (el.getAttribute('aria-label') || el.getAttribute('aria-labelledby')) return;
      var id = el.id;
      var hasLabel = false;
      if (id) {
        try { hasLabel = !!document.querySelector('label[for="' + id.replace(/"/g, '\\"') + '"]'); } catch (e) { hasLabel = false; }
      }
      if (!hasLabel && el.closest) hasLabel = !!el.closest('label');
      if (hasLabel) return;
      var text = el.getAttribute('placeholder') || el.getAttribute('title') || '';
      if (!text && el.closest) {
        var field = el.closest('.field, .filter-field, td, .toolbar');
        if (field) {
          var lab = field.querySelector('label, .filter-label, .field-label');
          if (lab) text = lab.textContent.replace(/\s+/g, ' ').replace(/\*/g, '').trim();
        }
      }
      if (!text && el.tagName === 'SELECT') text = '请选择';
      if (!text) text = '输入框';
      el.setAttribute('aria-label', text);
    });
    root.querySelectorAll('th').forEach(function (th) {
      if (!th.getAttribute('scope')) th.setAttribute('scope', 'col');
    });
    root.querySelectorAll('button').forEach(function (btn) {
      if (btn.getAttribute('aria-label')) return;
      var txt = (btn.textContent || '').replace(/\s+/g, ' ').trim();
      if (!txt || txt === '×' || txt === '&times;') {
        btn.setAttribute('aria-label', btn.getAttribute('title') || '关闭');
      }
    });
    root.querySelectorAll('table').forEach(function (t) {
      if (!t.getAttribute('aria-label')) {
        var h = t.closest ? t.closest('.card, .modal-body, .page') : null;
        var title = h ? (h.querySelector('.card-title, h3, h1') || {}).textContent : '';
        if (title) t.setAttribute('aria-label', title.replace(/\s+/g, ' ').trim());
      }
    });
  }

  // ---------- 表格增强：计数 / 排序 / 分页 / 勾选批量导出 / CSV / 列设置 ----------
  function uxPageSizeDefault() { return Number(window.UX_PREFS.tablePageSize || 20); }

  window.uxDownloadCsv = function (filename, lines) {
    var csv = '\uFEFF' + lines.map(function (row) {
      return row.map(function (cell) {
        var v = cell === null || cell === undefined ? '' : String(cell);
        // R7-P1-4 CSV 公式注入防护：以 = + - @ 制表/回车 开头的内容前置单引号，
        // Excel/WPS 会按文本原样显示；纯数字（含负数）不处理，避免金额被转成文本
        if (/^[=+@\t\r]/.test(v) || (/^-.*/.test(v) && !/^-(\d|[¥￥]\d)/.test(v))) v = "'" + v;
        if (/[",\r\n]/.test(v)) v = '"' + v.replace(/"/g, '""') + '"';
        return v;
      }).join(',');
    }).join('\r\n');
    var blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    var url = URL.createObjectURL(blob);
    var a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(function () { URL.revokeObjectURL(url); }, 1500);
    if (window.uxToast) window.uxToast('已导出 ' + filename);
  };

  window.uxToast = function (text, opts) {
    var wrap = document.getElementById('uxToastWrap');
    if (!wrap) return;
    var o = opts || {};
    var el = document.createElement('div');
    el.className = 'ux-toast' + (o.type === 'error' ? ' err' : '');
    el.setAttribute('role', o.type === 'error' ? 'alert' : 'status');
    el.innerHTML = '<span>' + esc(text) + '</span>'
      + (o.actionLabel ? '<button type="button" data-ux-toast-act="1">' + esc(o.actionLabel) + '</button>' : '');
    var timer = null;
    function close() {
      clearTimeout(timer);
      if (el.parentNode) el.parentNode.removeChild(el);
    }
    if (o.actionLabel) {
      el.querySelector('[data-ux-toast-act]').addEventListener('click', function () {
        close();
        if (typeof o.onAction === 'function') o.onAction();
      });
    }
    wrap.appendChild(el);
    timer = setTimeout(close, o.duration || 4000);
  };

  /** R7-P2-10：把当前页面生效的筛选条件逐项写出来，导出文件日后才能还原口径 */
  function uxActiveFilters(page) {
    var out = [];
    var nodes = document.querySelectorAll('#page-' + page + ' .toolbar input, #page-' + page
      + ' .toolbar select, #page-' + page + ' .filters input, #page-' + page + ' .filters select,'
      + ' #page-' + page + ' .ux-filter-bar input, #page-' + page + ' .ux-filter-bar select');
    Array.prototype.forEach.call(nodes, function (el) {
      if (el.type === 'hidden' || el.type === 'checkbox' || el.disabled) return;
      var value = el.type === 'radio' ? (el.checked ? el.value : '') : el.value;
      if (el.tagName === 'SELECT' && el.selectedIndex >= 0) value = el.options[el.selectedIndex].text;
      value = String(value || '').trim();
      if (!value || /^(全部|请选择|不限|—|-)$/.test(value)) return;
      var field = el.closest('.field, .filter, label');
      var labelEl = field ? field.querySelector('label, span, .k') : null;
      var label = (el.placeholder && !/搜索|请输入/.test(el.placeholder)) ? el.placeholder
        : labelEl ? labelEl.textContent : '';
      label = String(label || '').replace(/[:：*]/g, '').trim();
      out.push((label || '关键词') + '：' + value);
    });
    return out;
  }

  function uxCsvMeta(page, table) {
    var titleEl = document.querySelector('#page-' + page + ' .page-header h1');
    var title = titleEl ? titleEl.textContent.replace(/[?☆★]/g, '').trim() : '';
    var help = UX_PAGE_HELP[page];
    var filters = uxActiveFilters(page);
    return [
      ['导出时间', new Date().toLocaleString('zh-CN', { hour12: false })],
      ['导出页面', title || uxPageMeta(page).name],
      ['数据口径', (help && help.caliber) || ('当前门店：' + currentTenantName())],
      ['数据范围', '当前门店（' + currentTenantName() + '）'
        + (filters.length ? '筛选条件：' + filters.join('；') : '未设置筛选条件（全部数据）')]
    ];
  }

  function uxTableDataRows(table) {
    if (!table.tBodies || !table.tBodies[0]) return [];
    return Array.prototype.filter.call(table.tBodies[0].rows, function (tr) {
      if (tr.classList.contains('sum-row')) return false;
      if (tr.querySelector('td[colspan]')) return false;
      if (tr.querySelector('.ux-empty-row')) return false;
      return true;
    });
  }

  function uxTableHeaders(table) {
    var row = table.tHead && table.tHead.rows && table.tHead.rows[0];
    if (!row) return [];
    return Array.prototype.slice.call(row.cells).filter(function (th) { return !th.classList.contains('ux-check-col'); });
  }

  function uxExportTable(table, onlySelected) {
    var page = state.currentPage;
    var st = table._ux || {};
    var allTh = table.tHead && table.tHead.rows[0] ? Array.prototype.slice.call(table.tHead.rows[0].cells) : [];
    var headers = allTh.filter(function (th) { return !th.classList.contains('ux-check-col') && th.style.display !== 'none'; });
    var keepIdx = headers.map(function (th) { return allTh.indexOf(th); });
    var rows = uxTableDataRows(table).filter(function (tr) {
      if (onlySelected) return st.selected && st.selected.has(tr);
      return true;
    });
    var lines = uxCsvMeta(page, table);
    lines.push([]);
    lines.push(headers.map(function (th) { return th.textContent.replace(/[▲▼⇅]/g, '').replace(/\s+/g, ' ').trim(); }));
    rows.forEach(function (tr) {
      var cells = Array.prototype.slice.call(tr.cells);
      lines.push(keepIdx.map(function (ci) {
        var c = cells[ci];
        return c ? c.textContent.replace(/\s+/g, ' ').trim() : '';
      }));
    });
    var titleEl = document.querySelector('#page-' + page + ' .page-header h1');
    var base = (titleEl ? titleEl.textContent.replace(/[?☆★]/g, '').trim() : '导出').replace(/[\\/:*?"<>|]/g, '');
    var ts = new Date().toISOString().replace(/[-:T]/g, '').substring(0, 14);
    window.uxDownloadCsv(base + (onlySelected ? '_已选' : '') + '_' + ts + '.csv', lines);
  }

  function uxApplyTable(table) {
    var st = table._ux;
    if (!st) return;
    var rows = uxTableDataRows(table);
    var total = rows.length;
    var size = st.pageSize || 20;
    var pages = Math.max(1, Math.ceil(total / size));
    if (st.page > pages) st.page = pages;
    if (st.page < 1) st.page = 1;
    var start = (st.page - 1) * size;
    rows.forEach(function (tr, i) {
      tr.style.display = (i >= start && i < start + size) ? '' : 'none';
    });
    Array.prototype.forEach.call(table.tBodies[0].rows, function (tr) {
      if (tr.querySelector('td[colspan]')) tr.style.display = '';
    });
    if (st.countEl) st.countEl.innerHTML = total
      ? '共 <b>' + total + '</b> 条' + (total > size ? '（第 ' + (start + 1) + '–' + Math.min(total, start + size) + ' 条）' : '')
      : '共 <b>0</b> 条';
    if (st.pagerEl) {
      st.pagerEl.style.display = total > size ? '' : 'none';
      if (st.pagerInfo) st.pagerInfo.textContent = '第 ' + st.page + ' / ' + pages + ' 页 · 共 ' + total + ' 条';
      if (st.prevBtn) st.prevBtn.disabled = st.page <= 1;
      if (st.nextBtn) st.nextBtn.disabled = st.page >= pages;
    }
    if (st.batchBar) {
      var n = st.selected ? st.selected.size : 0;
      st.batchBar.classList.toggle('show', n > 0);
      if (st.batchInfo) st.batchInfo.textContent = '已选 ' + n + ' 项';
    }
  }

  function uxSortTable(table, visualCol, keepDir) {
    var st = table._ux;
    if (!st) return;
    var ths = table.tHead && table.tHead.rows[0] ? Array.prototype.slice.call(table.tHead.rows[0].cells) : [];
    var th = ths[visualCol];
    if (!th) return;
    if (keepDir) {
      st.sort = { col: visualCol, dir: keepDir };
    } else if (st.sort && st.sort.col === visualCol) {
      st.sort.dir = st.sort.dir === 'asc' ? 'desc' : 'asc';
    } else {
      st.sort = { col: visualCol, dir: 'asc' };
    }
    var rows = uxTableDataRows(table);
    var dir = st.sort.dir === 'asc' ? 1 : -1;
    function cellOf(tr) {
      var c = tr.cells[visualCol];
      return c ? c.textContent.replace(/\s+/g, ' ').trim() : '';
    }
    function numOf(v) {
      var s = v.replace(/[¥￥,\s%]/g, '');
      if (/^-?\d+(\.\d+)?$/.test(s)) return Number(s);
      return null;
    }
    rows.sort(function (a, b) {
      var va = cellOf(a), vb = cellOf(b);
      var na = numOf(va), nb = numOf(vb);
      if (na !== null && nb !== null) return (na - nb) * dir;
      return va.localeCompare(vb, 'zh-CN') * dir;
    });
    var tbody = table.tBodies[0];
    rows.forEach(function (r) { tbody.appendChild(r); });
    // R7-P2-7：数据行被整体挪到表尾后，合计行会被顶到第一行；排序后把合计行放回最后
    Array.prototype.forEach.call(tbody.querySelectorAll('tr.sum-row, tr:has(td[colspan])'), function (tr) {
      tbody.appendChild(tr);
    });
    ths.forEach(function (h) {
      if (!h.classList.contains('ux-sortable')) return;
      h.dataset.sortDir = (h === th) ? st.sort.dir : '';
      var arrow = h.querySelector('.ux-sort-arrow');
      if (arrow) arrow.textContent = (h === th) ? (st.sort.dir === 'asc' ? '▲' : '▼') : '⇅';
    });
    uxApplyTable(table);
  }

  function uxEnhanceTable(table, page, idx) {
    if (!table || !table.tBodies || !table.tBodies[0]) return;
    if (table.classList.contains('ai-table') || table.classList.contains('chair-grid')) return;
    if (table.closest && table.closest('.tooth-chart, .ux-skip, .tut-wrap')) return;
    var tbody = table.tBodies[0];
    var rows = uxTableDataRows(table);
    var isEmpty = rows.length === 0 && !!tbody.querySelector('td[colspan]');
    if (!table.tHead || !table.tHead.rows.length) return;

    var sig = rows.length + '|' + (rows[0] ? rows[0].textContent.length : 0) + '|'
      + (rows.length ? rows[rows.length - 1].textContent.substring(0, 60) : '') + '|' + page;
    var st = table._ux;
    if (!st) {
      st = table._ux = { page: 1, pageSize: uxPageSizeDefault(), sort: null, selected: new Set(), sig: '', hiddenCols: [] };
    }
    if (st.sig !== sig) {
      st.sig = sig;
      st.page = 1;
      st.selected = new Set();
    }
    if (isEmpty) {
      if (st.barEl) { st.barEl.style.display = 'none'; if (st.pagerEl) st.pagerEl.style.display = 'none'; if (st.batchBar) st.batchBar.style.display = 'none'; }
      return;
    }
    if (st.barEl) st.barEl.style.display = '';

    var wrap = table.closest('.tbl-wrap');
    var host = wrap ? wrap.parentNode : table.parentNode;
    if (!wrap) {
      wrap = document.createElement('div');
      wrap.className = 'tbl-wrap';
      table.parentNode.insertBefore(wrap, table);
      wrap.appendChild(table);
    }
    if (!st.barEl) {
      var bar = document.createElement('div');
      bar.className = 'ux-table-bar';
      bar.innerHTML = '<span class="ux-table-count"></span><span class="spacer"></span>'
        + '<button type="button" class="ux-table-tool" data-ux="cols">列设置</button>'
        + '<button type="button" class="ux-table-tool" data-ux="csv">导出 CSV</button>';
      host.insertBefore(bar, wrap);
      st.barEl = bar;
      st.countEl = bar.querySelector('.ux-table-count');

      var batch = document.createElement('div');
      batch.className = 'ux-batch-bar';
      batch.innerHTML = '<span class="ux-batch-info">已选 0 项</span><span class="spacer"></span>'
        + '<button type="button" class="ux-table-tool" data-ux="export-sel">导出所选 CSV</button>'
        + '<button type="button" class="ux-table-tool" data-ux="clear-sel">取消选择</button>';
      host.insertBefore(batch, wrap);
      st.batchBar = batch;
      st.batchInfo = batch.querySelector('.ux-batch-info');

      var pager = document.createElement('div');
      pager.className = 'ux-pager';
      pager.innerHTML = '<span class="ux-pager-info"></span>'
        + '<button type="button" data-ux="prev">上一页</button>'
        + '<button type="button" data-ux="next">下一页</button>'
        + '<label>每页 <select data-ux="size"><option value="20">20</option><option value="50">50</option><option value="100">100</option><option value="500">500</option></select> 条</label>';
      host.insertBefore(pager, wrap.nextSibling);
      st.pagerEl = pager;
      st.pagerInfo = pager.querySelector('.ux-pager-info');
      st.prevBtn = pager.querySelector('[data-ux="prev"]');
      st.nextBtn = pager.querySelector('[data-ux="next"]');
      var sel = pager.querySelector('[data-ux="size"]');
      sel.value = String(st.pageSize);
      if (sel.value !== String(st.pageSize)) sel.value = '20';
      st.sizeSel = sel;

      bar.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-ux]');
        if (!btn) return;
        var act = btn.getAttribute('data-ux');
        if (act === 'csv') uxExportTable(table, false);
        if (act === 'cols') uxToggleColPanel(table, host, wrap);
      });
      batch.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-ux]');
        if (!btn) return;
        var act = btn.getAttribute('data-ux');
        if (act === 'export-sel') uxExportTable(table, true);
        if (act === 'clear-sel') {
          st.selected.forEach(function (tr) { var cb = tr.querySelector('input[type="checkbox"]'); if (cb) cb.checked = false; tr.classList.remove('ux-row-selected'); });
          st.selected = new Set();
          var all = table.tHead.querySelector('input[data-ux="all"]');
          if (all) all.checked = false;
          uxApplyTable(table);
        }
      });
      st.prevBtn.addEventListener('click', function () { st.page--; uxApplyTable(table); });
      st.nextBtn.addEventListener('click', function () { st.page++; uxApplyTable(table); });
      st.sizeSel.addEventListener('change', function () {
        st.pageSize = Number(st.sizeSel.value) || 20;
        st.page = 1;
        window.UX_PREFS.tablePageSize = st.pageSize;
        try { localStorage.setItem('chiyu_ui_prefs', JSON.stringify(window.UX_PREFS)); } catch (err) { /* ignore */ }
        uxApplyTable(table);
      });
    }

    var headRow = table.tHead.rows[0];
    if (!headRow.querySelector('th.ux-check-col')) {
      var th0 = document.createElement('th');
      th0.className = 'ux-check-col';
      th0.innerHTML = '<input type="checkbox" data-ux="all" aria-label="全选本页">';
      headRow.insertBefore(th0, headRow.firstChild);
    }
    var allCb = headRow.querySelector('input[data-ux="all"]');
    var ths = Array.prototype.slice.call(headRow.cells);
    ths.forEach(function (th, ci) {
      if (th.classList.contains('ux-check-col')) return;
      var label = th.textContent.replace(/[▲▼⇅]/g, '').trim();
      if (!label || label === '操作') return;
      if (!th.classList.contains('ux-sortable')) {
        th.classList.add('ux-sortable');
        th.setAttribute('title', '点击按此列排序');
        var arrow = document.createElement('span');
        arrow.className = 'ux-sort-arrow';
        arrow.textContent = '⇅';
        th.appendChild(arrow);
        th.addEventListener('click', function (e) {
          if (e.target.closest('button, a, input')) return;
          uxSortTable(table, Array.prototype.indexOf.call(table.tHead.rows[0].cells, th));
        });
      }
      try {
        var hidden = (window.UX_PREFS.tableCols || {})[page + ':' + idx + ':' + ci];
        th.style.display = hidden ? 'none' : '';
      } catch (e) { /* ignore */ }
    });
    if (allCb) {
      allCb.onchange = function () {
        var visible = rows.filter(function (tr) { return tr.style.display !== 'none'; });
        visible.forEach(function (tr) {
          var cb = tr.querySelector('input[type="checkbox"]');
          if (!cb) return;
          cb.checked = allCb.checked;
          if (allCb.checked) st.selected.add(tr); else st.selected.delete(tr);
          tr.classList.toggle('ux-row-selected', cb.checked);
        });
        uxApplyTable(table);
      };
    }

    rows.forEach(function (tr) {
      if (!tr.querySelector('td.ux-check-col')) {
        var td = document.createElement('td');
        td.className = 'ux-check-col';
        td.innerHTML = '<input type="checkbox" aria-label="选择该行">';
        tr.insertBefore(td, tr.firstChild);
      }
      var cb = tr.querySelector('td.ux-check-col input');
      if (cb) {
        cb.onchange = function () {
          if (cb.checked) st.selected.add(tr); else st.selected.delete(tr);
          tr.classList.toggle('ux-row-selected', cb.checked);
          uxApplyTable(table);
        };
      }
      var cells = tr.cells;
      ths.forEach(function (th, ci) {
        if (cells[ci]) {
          var hide = th.style.display === 'none';
          cells[ci].style.display = hide ? 'none' : '';
        }
      });
    });

    if (st.sort) {
      uxSortTable(table, st.sort.col, st.sort.dir);
    }
    uxApplyTable(table);
  }

  function uxToggleColPanel(table, host, wrap) {
    var st = table._ux;
    if (!st) return;
    var existing = host.querySelector('.ux-col-panel');
    if (existing) { existing.remove(); return; }
    var ths = Array.prototype.slice.call(table.tHead.rows[0].cells);
    var panel = document.createElement('div');
    panel.className = 'ux-col-panel';
    panel.innerHTML = '<span style="color:var(--text-sub)">显示列：</span>' + ths.map(function (th, ci) {
      if (th.classList.contains('ux-check-col')) return '';
      var label = th.textContent.replace(/[▲▼⇅]/g, '').trim() || ('列' + ci);
      return '<label><input type="checkbox" data-ci="' + ci + '"' + (th.style.display === 'none' ? '' : ' checked') + '>' + esc(label) + '</label>';
    }).join('');
    host.insertBefore(panel, wrap);
    panel.addEventListener('change', function (e) {
      var cb = e.target.closest('input[data-ci]');
      if (!cb) return;
      var ci = cb.getAttribute('data-ci');
      var show = cb.checked;
      var cellsTh = table.tHead.rows[0].cells[ci];
      if (cellsTh) cellsTh.style.display = show ? '' : 'none';
      Array.prototype.forEach.call(table.tBodies[0].rows, function (tr) {
        var c = tr.cells[ci];
        if (c) c.style.display = show ? '' : 'none';
      });
      var map = window.UX_PREFS.tableCols || {};
      var key = state.currentPage + ':' + Array.prototype.indexOf.call(host.querySelectorAll('table'), table) + ':' + ci;
      if (show) delete map[key]; else map[key] = 1;
      window.UX_PREFS.tableCols = map;
      try { localStorage.setItem('chiyu_ui_prefs', JSON.stringify(window.UX_PREFS)); } catch (err) { /* ignore */ }
    });
  }

  function uxEnhanceTables() {
    var active = document.querySelector('.page.active');
    if (!active) return;
    var page = state.currentPage;
    var tables = active.querySelectorAll('table.compact');
    UX.enhancing = true;
    try {
      Array.prototype.forEach.call(tables, function (t, i) { uxEnhanceTable(t, page, i); });
    } catch (e) { console.warn('uxEnhanceTables', e); }
    UX.enhancing = false;
  }

  // ---------- 空态 CTA ----------
  var UX_EMPTY_CTA = {
    patients: [{ label: '新建档案', action: 'openPatientModal()', primary: true }],
    workbench: [{ label: '登记到诊', action: 'openCheckIn()', primary: true }, { label: '去预约排班', action: "switchPage('schedule')" }],
    triage: [{ label: '去登记到诊', action: "switchPage('workbench')" }],
    message: [{ label: '新建发送', action: 'openSendMessageModal()', primary: true }],
    consult: [{ label: '新建咨询', action: 'openConsultModal()', primary: true }],
    schedule: [{ label: '新增预约', action: "openAppointmentModal('', '', todayStr())", primary: true }],
    followups: [{ label: '新建回访', action: 'openFollowUpModal()', primary: true }],
    inventory: [{ label: '新增耗材', action: 'openItemModal()', primary: true }, { label: '入库', action: "openStockModal('inbound')" }],
    bills: [{ label: '手工开单', action: 'openBillModal()', primary: true }],
    records: [{ label: '新建病历', action: 'openRecordModal()', primary: true }],
    calls: [{ label: '刷新', action: 'loadCalls(true)' }],
    kb: [{ label: '新增条目', action: 'openKbModal()', primary: true }],
    template: [{ label: '新增价目', action: 'openChargeItemModal()', primary: true }],
    feedback: [{ label: '提交使用反馈', action: "switchPage('feedback')" }]
  };

  function uxEnhanceEmptyStates(page) {
    var active = document.getElementById('page-' + page);
    if (!active) return;
    var ctas = UX_EMPTY_CTA[page];
    if (!ctas) return;
    active.querySelectorAll('.empty').forEach(function (empty) {
      if (empty.querySelector('.ux-empty-cta, button')) return;
      if (empty.classList.contains('ux-empty-row')) return;
      var div = document.createElement('div');
      div.className = 'ux-empty-cta';
      div.innerHTML = ctas.map(function (c, i) {
        return '<button type="button" class="btn ' + (c.primary ? 'btn-primary' : 'btn-ghost') + '" data-ux-cta="' + i + '">' + esc(c.label) + '</button>';
      }).join('');
      div.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-ux-cta]');
        if (!btn) return;
        var c = ctas[Number(btn.getAttribute('data-ux-cta'))];
        if (!c) return;
        try { (new Function(c.action))(); } catch (err) { cFail(err); }
      });
      empty.appendChild(div);
    });
  }

  // ---------- 输入即时搜索（防抖 350ms） ----------
  function uxWireInstantSearch(root) {
    if (!root) return;
    root.querySelectorAll('input[onkeydown*="Enter"]').forEach(function (input) {
      if (input.dataset.uxDebounce) return;
      input.dataset.uxDebounce = '1';
      input.setAttribute('autocomplete', 'off');
      var timer = null;
      input.addEventListener('input', function () {
        clearTimeout(timer);
        timer = setTimeout(function () {
          try {
            input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', bubbles: true }));
          } catch (e) { /* ignore */ }
        }, 350);
      });
    });
  }

  function uxEnhancePage(page) {
    try { uxWireInstantSearch(document.getElementById('page-' + page)); } catch (e) { /* ignore */ }
    try { uxEnhanceTables(); } catch (e) { /* ignore */ }
    try { uxEnhanceEmptyStates(page); } catch (e) { /* ignore */ }
    try { uxAutoLabel(document.getElementById('page-' + page)); } catch (e) { /* ignore */ }
  }

  (function observeContent() {
    if (!window.MutationObserver) return;
    var timer = null;
    var observer = new MutationObserver(function () {
      if (UX.enhancing) return;
      clearTimeout(timer);
      timer = setTimeout(function () {
        var active = document.querySelector('.page.active');
        if (!active || !active.id) return;
        uxEnhanceTables();
        uxEnhanceEmptyStates(active.id.replace('page-', ''));
        uxAutoLabel(active);
        var modalBody = document.getElementById('modalBody');
        if (modalBody && document.getElementById('modalMask').classList.contains('show')) uxAutoLabel(modalBody);
      }, 80);
    });
    var content = document.querySelector('.content');
    if (content) observer.observe(content, { childList: true, subtree: true });
    var modal = document.getElementById('modalMask');
    if (modal) observer.observe(modal, { childList: true, subtree: true });
  })();

  // ---------- 患者 360 与快捷动作 ----------
  function uxFindPatient(id) {
    if (!id) return null;
    return (CLINIC.patients || []).filter(function (x) { return String(x.id) === String(id); })[0] || null;
  }

  window.uxWhenModalOpen = function (cb, tries) {
    var n = tries || 0;
    var mask = document.getElementById('modalMask');
    if (mask && mask.classList.contains('show') && document.getElementById('modalBody').innerHTML) { cb(); return; }
    if (n > 30) return;
    setTimeout(function () { window.uxWhenModalOpen(cb, n + 1); }, 80);
  };

  window.patient360Action = async function (action, id) {
    var p = uxFindPatient(id);
    if (!p) {
      try { p = await api('/api/v1/clinic/patients/' + id); } catch (e) { cFail(e); return; }
    }
    if (action === 'schedule') {
      switchPage('schedule');
      try { await openAppointmentModal('', '', todayStr()); } catch (e) { cFail(e); return; }
      window.uxWhenModalOpen(function () {
        var n = document.getElementById('apName');
        var ph = document.getElementById('apPhone');
        if (n) { n.value = p.name || ''; n.classList.add('ux-flash'); }
        if (ph) { ph.value = p.phone || ''; }
      });
    } else if (action === 'bill') {
      switchPage('bills');
      try { await openBillModal(); } catch (e) { cFail(e); return; }
      window.uxWhenModalOpen(function () {
        var sel = document.getElementById('blPatient');
        if (sel) {
          sel.value = String(p.id);
          sel.dispatchEvent(new Event('change'));
          sel.classList.add('ux-flash');
        }
        if (window.resetBillCoupons) window.resetBillCoupons();
        if (window.resetBillPoints) window.resetBillPoints();
      });
    } else if (action === 'followup') {
      switchPage('followups');
      try { await openFollowUpModal(); } catch (e) { cFail(e); return; }
      window.uxWhenModalOpen(function () {
        var sel = document.getElementById('fuPatient');
        if (sel) { sel.value = String(p.id); sel.classList.add('ux-flash'); }
      });
    }
  };

  window.openPatient360 = async function (id) {
    try {
      var p = uxFindPatient(id);
      if (!p) p = await api('/api/v1/clinic/patients/' + id);
      if (!p) { cFail(new Error('未找到患者档案')); return; }
      var results = await Promise.all([
        has('clinic:bill:view') ? api('/api/v1/clinic/bills?patientId=' + id).catch(function () { return null; }) : Promise.resolve(null),
        has('clinic:record:view') ? api('/api/v1/clinic/records?patientId=' + id).catch(function () { return null; }) : Promise.resolve(null),
        has('ops:followup:view') ? api('/api/v1/ops/followups').catch(function () { return null; }) : Promise.resolve(null)
      ]);
      var bills = results[0] || [];
      var records = results[1] || [];
      var fuRaw = results[2];
      var fuArr = Array.isArray(fuRaw) ? fuRaw : (fuRaw && fuRaw.items) || [];
      var followups = fuArr.filter(function (f) { return f.patientName === p.name; });
      var outstanding = bills.reduce(function (s, b) {
        if (b.status === 'VOID') return s;
        return s + Math.max(0, Number(b.receivable || 0) - (Number(b.paidAmount || 0) - Number(b.refundedAmount || 0)));
      }, 0);
      var recentRecords = records.slice(0, 5).map(function (r) {
        return '<tr><td>' + esc(cdate(r.visitDate || r.createdAt)) + '</td><td>' + esc(r.doctorName || '—')
          + '</td><td>' + esc(r.chiefComplaint || r.diagnosis || '—') + '</td><td>' + esc(r.status || '—') + '</td></tr>';
      }).join('');
      var recentBills = bills.slice(0, 5).map(function (b) {
        return '<tr><td>' + esc(b.billNo) + '</td><td>' + esc(cdate(b.createdAt)) + '</td>'
          + '<td class="num">' + money(b.receivable) + '</td><td>' + clinicStatusTag(b.status) + '</td></tr>';
      }).join('');
      var pendingFuArr = followups.filter(function (f) { return f.status === 'PENDING'; });
      var pendingFu = pendingFuArr.slice(0, 5).map(function (f) {
        return '<tr><td>' + esc(f.projectName || '—') + '</td><td>' + esc(f.dueDate) + '</td>'
          + '<td>' + esc(labelOf(f.channel)) + '</td><td>' + opsTag(f.status) + '</td></tr>';
      }).join('');
      var html = '<div class="ux-p360-quick">'
        + (has('ops:schedule:manage') ? '<button class="btn btn-primary btn-sm" onclick="closeModal();patient360Action(\'schedule\',\'' + p.id + '\')">去预约</button>' : '')
        + (has('clinic:bill:manage') ? '<button class="btn btn-ghost btn-sm" onclick="closeModal();patient360Action(\'bill\',\'' + p.id + '\')">去开单</button>' : '')
        + (has('ops:finance:manage') ? '<button class="btn btn-ghost btn-sm" onclick="uxOpenDeposit(\'' + p.id + '\')">预交充值</button>' : '')
        + (has('ops:followup:manage') ? '<button class="btn btn-ghost btn-sm" onclick="closeModal();patient360Action(\'followup\',\'' + p.id + '\')">新建回访</button>' : '')
        + (has('clinic:patient:manage') ? '<button class="btn btn-ghost btn-sm" onclick="closeModal();openPatientModal(\'' + p.id + '\')">编辑档案</button>' : '')
        + '</div>'
        + '<div class="field-hint"><b>' + esc(p.name) + '</b> · 病历号 ' + esc(p.chartNo || '—')
        + ' · ' + esc(p.sex || '—') + ' / ' + esc(p.birthday || '—')
        + ' · 手机 ' + esc(p.phoneMasked || '—') + '</div>'
        + '<div class="field-hint">标签：' + esc(p.tags || '—') + '　来源：' + esc(p.source || '—')
        + '　过敏史：' + esc(p.allergyHistory || '无') + '</div>'
        + '<div class="ux-p360-grid">'
        + '<div class="ux-p360-stat"><div class="k">有效账单 / 欠费</div><div class="v">'
        + bills.filter(function (b) { return b.status !== 'VOID'; }).length + ' 笔 / ' + money(outstanding)
        + (bills.some(function (b) { return b.status === 'VOID'; }) ? '（另有已作废单，未计入）' : '') + '</div></div>'
        + '<div class="ux-p360-stat"><div class="k">病历数</div><div class="v">' + records.length + ' 份</div></div>'
        + '<div class="ux-p360-stat"><div class="k">待回访</div><div class="v">' + pendingFuArr.length + ' 条</div></div>'
        + '</div>'
        + '<div class="ux-p360-section"><h4>最近病历</h4><div class="tbl-wrap"><table class="compact"><thead><tr><th>日期</th><th>医生</th><th>主诉/诊断</th><th>状态</th></tr></thead><tbody>'
        + (recentRecords || '<tr><td colspan="4" class="empty">暂无病历</td></tr>') + '</tbody></table></div></div>'
        + '<div class="ux-p360-section"><h4>最近账单</h4><div class="tbl-wrap"><table class="compact"><thead><tr><th>单号</th><th>开单时间</th><th class="num">应收</th><th>状态</th></tr></thead><tbody>'
        + (recentBills || '<tr><td colspan="4" class="empty">暂无账单</td></tr>') + '</tbody></table></div></div>'
        + '<div class="ux-p360-section"><h4>待回访</h4><div class="tbl-wrap"><table class="compact"><thead><tr><th>项目</th><th>应回访日</th><th>渠道</th><th>状态</th></tr></thead><tbody>'
        + (pendingFu || '<tr><td colspan="4" class="empty">暂无待回访</td></tr>') + '</tbody></table></div></div>';
      openModal('患者 360 · ' + p.name, html,
        '<button class="btn btn-ghost" onclick="closeModal();openPatientModal(\'' + p.id + '\')">编辑档案</button>'
        + '<button class="btn btn-primary" onclick="closeModal()">关闭</button>', 'wide');
    } catch (e) { cFail(e); }
  };

  // ---------- 患者表单：必填实时校验 + 草稿 ----------
  // R7-P1-3：草稿只保留不敏感的录入进度，按「账号 + 门店」隔离，退出登录即清除。
  // 身份证、地址、过敏/用药/既往史、备注一律不落浏览器；手机号只留尾号用于提示，不回填。
  var PATIENT_DRAFT_KEY_BASE = 'chiyu_patient_draft_v2';
  var PATIENT_DRAFT_FIELDS = ['cpName', 'cpSex', 'cpBirthday', 'cpSource', 'cpGroup'];
  var PATIENT_DRAFT_LEGACY_KEY = 'chiyu_patient_draft_v1';
  function patientDraftKey() {
    var u = state.me ? (state.me.user || state.me) : null;
    var who = u ? (u.id || u.userId || u.username || 'anon') : 'anon';
    return PATIENT_DRAFT_KEY_BASE + '_' + who + '_' + (TenantContextId() || '');
  }
  function TenantContextId() {
    try { return String(state.tenantId || (state.me && state.me.tenantId) || ''); } catch (e) { return ''; }
  }
  window.uxPatientDraftClear = function () {
    try {
      localStorage.removeItem(patientDraftKey());
      localStorage.removeItem(PATIENT_DRAFT_LEGACY_KEY);
    } catch (e) { /* ignore */ }
  };

  window.uxPatientFormInit = function (p) {
    var mask = document.getElementById('modalMask');
    if (!mask) return;
    function validate(showError) {
      var err = '';
      var name = cval('cpName').trim();
      var phone = cval('cpPhone').trim();
      var birthday = cval('cpBirthday').trim();
      var idCard = cval('cpIdCard').trim();
      var warn = [];
      if (!name) warn.push('姓名');
      if (!p && !phone) warn.push('手机号');
      if (warn.length) err = '还需填写：' + warn.join('、');
      if (!err && phone && !/^1[3-9]\d{9}$/.test(phone)) err = '手机号格式不正确，应为 11 位大陆手机号';
      if (!err && birthday && birthday > todayStr()) err = '生日不能晚于今天';
      if (!err && idCard && !/^([0-9]{15}|[0-9]{17}[0-9Xx])$/.test(idCard)) err = '证件号应为 15 位或 18 位身份证号（末位可为 X）';
      modalError('mErr', err);
      return !err;
    }
    var saveDraft = function () {
      if (p) return;
      var draft = { createdAt: Date.now(), values: {} };
      PATIENT_DRAFT_FIELDS.forEach(function (id) {
        var el = document.getElementById(id);
        if (el) draft.values[id] = el.value;
      });
      // 手机号只记尾号，恢复时提示而不回填
      var phoneEl = document.getElementById('cpPhone');
      if (phoneEl && phoneEl.value) draft.phoneTail = phoneEl.value.slice(-4);
      if (Object.keys(draft.values).every(function (k) { return !draft.values[k]; }) && !draft.phoneTail) return;
      try {
        localStorage.setItem(patientDraftKey(), JSON.stringify(draft));
        localStorage.removeItem(PATIENT_DRAFT_LEGACY_KEY);
      } catch (e) { /* ignore */ }
    };
    PATIENT_DRAFT_FIELDS.forEach(function (id) {
      var el = document.getElementById(id);
      if (!el) return;
      el.addEventListener('input', function () { validate(false); saveDraft(); });
      el.addEventListener('change', function () { validate(false); saveDraft(); });
    });
    if (!p) {
      var draft = null;
      try { draft = JSON.parse(localStorage.getItem(patientDraftKey()) || 'null'); } catch (e) { draft = null; }
      var hint = document.getElementById('cpDraftHint');
      if (draft && draft.values && hint && Date.now() - Number(draft.createdAt || 0) < 7 * 24 * 3600 * 1000) {
        var hasValue = draft.phoneTail || Object.keys(draft.values).some(function (k) { return draft.values[k]; });
        if (hasValue) {
          hint.innerHTML = '<div class="ux-draft-hint"><span>检测到上次未保存的新建草稿（' + esc(new Date(draft.createdAt).toLocaleString('zh-CN', { hour12: false })) + '）'
            + (draft.phoneTail ? '，手机号尾号 ' + esc(draft.phoneTail) : '') + '。</span>'
            + '<button type="button" id="uxDraftRestore">恢复草稿</button><button type="button" id="uxDraftDiscard">丢弃</button>'
            + '<div class="field-hint">为保护患者隐私，证件号、地址与病史不会被保存为草稿，需要重新填写。</div></div>';
          document.getElementById('uxDraftRestore').onclick = function () {
            PATIENT_DRAFT_FIELDS.forEach(function (id) {
              var el = document.getElementById(id);
              if (el && draft.values[id] !== undefined) el.value = draft.values[id];
            });
            hint.innerHTML = '';
            validate(false);
            banner('info', '已恢复上次未保存的草稿');
          };
          document.getElementById('uxDraftDiscard').onclick = function () {
            window.uxPatientDraftClear();
            hint.innerHTML = '';
          };
        }
      }
    }
    validate(false);
  };

  // ---------- 撤销：删除类操作 8 秒内可撤销 ----------
  function uxDeferAction(opts) {
    var done = false;
    var timer = setTimeout(function () {
      if (done) return;
      done = true;
      Promise.resolve().then(function () { return opts.commit(); }).catch(function (e) {
        cFail(e);
        if (opts.onFail) opts.onFail();
      });
    }, opts.delay || 8000);
    window.uxToast(opts.message + '（' + Math.round((opts.delay || 8000) / 1000) + ' 秒内可撤销）', {
      duration: opts.delay || 8000,
      actionLabel: '撤销',
      onAction: function () {
        done = true;
        clearTimeout(timer);
        if (opts.onUndo) opts.onUndo();
        banner('info', opts.undoMessage || '已撤销该操作');
      }
    });
  }

  window.ptDelete = function (id) {
    if (!confirm('将该档案移入回收站？（提交后 8 秒内仍可撤销）')) return;
    var row = null;
    document.querySelectorAll('#patientBody button').forEach(function (b) {
      if (b.getAttribute('onclick') && b.getAttribute('onclick').indexOf('ptDelete(\'' + id + '\')') >= 0) row = b.closest('tr');
    });
    if (row) row.style.opacity = '.35';
    uxDeferAction({
      message: '已移入回收站',
      undoMessage: '已撤销删除，档案仍在原处',
      onUndo: function () { if (row) row.style.opacity = ''; },
      onFail: function () { if (row) row.style.opacity = ''; loadPatients(true); },
      commit: function () {
        return api('/api/v1/clinic/patients/' + id, { method: 'DELETE' }).then(function () {
          CLINIC.patients = [];
          loadPatients(true);
        });
      }
    });
  };

  window.deleteRule = function (id) {
    if (!confirm('删除该回访规则？（8 秒内可撤销）')) return;
    var row = null;
    document.querySelectorAll('#followupRuleBody button').forEach(function (b) {
      if (b.getAttribute('onclick') && b.getAttribute('onclick').indexOf('deleteRule(\'' + id + '\')') >= 0) row = b.closest('tr');
    });
    if (row) row.style.opacity = '.35';
    uxDeferAction({
      message: '规则已删除',
      undoMessage: '已撤销删除，规则仍在',
      onUndo: function () { if (row) row.style.opacity = ''; },
      onFail: function () { if (row) row.style.opacity = ''; loadFollowups(true); },
      commit: function () {
        return api('/api/v1/ops/followups/rules/' + id, { method: 'DELETE' }).then(function () { loadFollowups(true); });
      }
    });
  };

  window.billVoid = function (id) {
    if (!confirm('作废该账单？（8 秒内可撤销）')) return;
    var row = null;
    document.querySelectorAll('#billBody button').forEach(function (b) {
      if (b.getAttribute('onclick') && b.getAttribute('onclick').indexOf('billVoid(\'' + id + '\')') >= 0) row = b.closest('tr');
    });
    if (row) row.style.opacity = '.35';
    uxDeferAction({
      message: '账单已作废',
      undoMessage: '已撤销作废，账单保持原状态',
      onUndo: function () { if (row) row.style.opacity = ''; },
      onFail: function () { if (row) row.style.opacity = ''; loadBills(true); },
      commit: function () {
        return api('/api/v1/clinic/bills/' + id + '/void', { method: 'POST' }).then(function () { loadBills(true); });
      }
    });
  };

  window.cancelFollowUp = function (id) {
    if (!confirm('取消该回访任务？（8 秒内可撤销）')) return;
    var row = null;
    document.querySelectorAll('#followupBody button').forEach(function (b) {
      if (b.getAttribute('onclick') && b.getAttribute('onclick').indexOf('cancelFollowUp(\'' + id + '\')') >= 0) row = b.closest('tr');
    });
    if (row) row.style.opacity = '.35';
    uxDeferAction({
      message: '回访任务已取消',
      undoMessage: '已撤销取消，任务仍在待办中',
      onUndo: function () { if (row) row.style.opacity = ''; },
      onFail: function () { if (row) row.style.opacity = ''; loadFollowups(true); },
      commit: function () {
        return api('/api/v1/ops/followups/' + id + '/cancel?reason=' + encodeURIComponent('前台取消'), { method: 'POST' })
          .then(function () { loadFollowups(true); });
      }
    });
  };

  // ---------- 对账报表导出 ----------
  window.uxExportFinance = function () {
    var d = state.financeData;
    if (!d) { cFail(new Error('请先等待对账报表加载完成')); return; }
    var lines = [['导出时间', new Date().toLocaleString('zh-CN', { hour12: false })],
      ['统计区间', d.from + ' 至 ' + d.to],
      ['数据口径', '净收入 = 收款 − 退款；欠费 = 应收 − 净已收；本月 KPI 与门店概览/AI 助理同源（门店：' + currentTenantName() + '）'],
      [], ['一、区间指标']];
    var cur = d.metrics && d.metrics.current;
    if (cur) {
      lines.push(['指标', '本月值', '上月值', '去年同月']);
      lines.push(['就诊人数', cur.visitPatients, d.metrics.previousMonth && d.metrics.previousMonth.visitPatients, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.visitPatients]);
      lines.push(['复诊率(%)', cur.revisitRate, d.metrics.previousMonth && d.metrics.previousMonth.revisitRate, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.revisitRate]);
      lines.push(['预约数', cur.appointmentCount, d.metrics.previousMonth && d.metrics.previousMonth.appointmentCount, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.appointmentCount]);
      lines.push(['账单数', cur.billCount, d.metrics.previousMonth && d.metrics.previousMonth.billCount, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.billCount]);
      if (cur.money) {
        lines.push(['实收', cur.money.received, d.metrics.previousMonth && d.metrics.previousMonth.money && d.metrics.previousMonth.money.received, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.money && d.metrics.lastYearSameMonth.money.received]);
        lines.push(['客单价', cur.money.avgTicket, d.metrics.previousMonth && d.metrics.previousMonth.money && d.metrics.previousMonth.money.avgTicket, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.money && d.metrics.lastYearSameMonth.money.avgTicket]);
        lines.push(['欠费', cur.money.outstanding, d.metrics.previousMonth && d.metrics.previousMonth.money && d.metrics.previousMonth.money.outstanding, d.metrics.lastYearSameMonth && d.metrics.lastYearSameMonth.money && d.metrics.lastYearSameMonth.money.outstanding]);
      }
    } else {
      lines.push(['今日净收', d.daily.net], ['今日收款', d.daily.income], ['今日退款', d.daily.refund], ['客单价', d.ov.avgTicket], ['复诊率(%)', d.ov.revisitRate], ['账单数', d.ov.billCount]);
    }
    lines.push([], ['二、医生业绩']);
    lines.push(['医生', '金额']);
    Object.keys(d.ov.doctorPerformance || {}).forEach(function (k) { lines.push([k, d.ov.doctorPerformance[k]]); });
    lines.push([], ['三、项目结构']);
    lines.push(['项目', '金额']);
    Object.keys(d.ov.itemMix || {}).forEach(function (k) { lines.push([k, d.ov.itemMix[k]]); });
    lines.push([], ['四、欠费清单']);
    lines.push(['单号', '患者', '应收', '已收', '欠费']);
    (d.out.rows || []).forEach(function (r) { lines.push([r.billNo, r.patientName || '', r.receivable, r.paid, r.outstanding]); });
    window.uxDownloadCsv('对账报表_' + d.from + '_' + d.to + '.csv', lines);
  };

  window.addEventListener('DOMContentLoaded', boot);
})();
