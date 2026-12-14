/*
 * 后端 API 接入层（v2）。
 *
 * 后端地址通过两种方式提供，任一即可：
 *   1) 页面 URL 参数：?api=http://localhost:8080
 *   2) 全局变量：window.CHIYU_API_BASE = 'http://localhost:8080'
 *
 * 未配置时 enabled=false，页面仍可用内置演示脚本运行，不影响对外展示。
 *
 * 注意：v2 的会话入参是 callerNumber（明文号码），脱敏与哈希在后端完成；
 * v1 的 callerMasked 已废弃，传明文是因为真实网关只会给到明文号码。
 */
(function () {
  var params = new URLSearchParams(window.location.search);
  var base = (params.get('api') || window.CHIYU_API_BASE || '').replace(/\/+$/, '');
  var TENANT = params.get('tenant') || '1001';

  function request(path, options) {
    var opts = options || {};
    opts.headers = Object.assign({
      'Content-Type': 'application/json',
      'X-Tenant-Id': TENANT
    }, opts.headers || {});
    return fetch(base + path, opts).then(function (res) {
      if (!res.ok) {
        throw new Error('HTTP ' + res.status);
      }
      return res.json();
    }).then(function (json) {
      if (json.code !== 0) {
        throw new Error(json.message || '接口返回错误');
      }
      return json.data;
    });
  }

  window.ChiyuApi = {
    enabled: !!base,
    base: base,
    tenant: TENANT,

    createSession: function (callerNumber) {
      return request('/api/v1/calls/sessions', {
        method: 'POST',
        body: JSON.stringify({ callerNumber: callerNumber || '13856785678', direction: 1 })
      });
    },

    sendTurn: function (sessionId, text) {
      return request('/api/v1/calls/sessions/' + sessionId + '/turns', {
        method: 'POST',
        body: JSON.stringify({ text: text })
      });
    },

    hangup: function (sessionId) {
      return request('/api/v1/calls/sessions/' + sessionId + '/hangup', { method: 'POST' });
    },

    store: function () { return request('/api/v1/store'); },
    listAppointments: function () { return request('/api/v1/appointments'); },
    listServices: function () { return request('/api/v1/services'); },
    listDoctors: function () { return request('/api/v1/doctors'); },
    schedule: function (days) { return request('/api/v1/schedule?days=' + (days || 3)); },

    dailyReport: function () { return request('/api/v1/ops/report/daily'); },
    usage: function () { return request('/api/v1/ops/usage'); },
    health: function () { return request('/api/v1/ops/health'); },
    enableTransfer: function () { return request('/api/v1/ops/transfer/enable', { method: 'POST' }); },
    disableTransfer: function () { return request('/api/v1/ops/transfer/disable', { method: 'POST' }); }
  };
})();
