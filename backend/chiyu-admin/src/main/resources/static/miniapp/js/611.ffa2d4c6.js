"use strict";
(self["webpackJsonp"] = self["webpackJsonp"] || []).push([[611],{

/***/ 2083:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  A: function() { return /* binding */ Taro; }
});

// NAMESPACE OBJECT: ./node_modules/@tarojs/api/dist/interceptor/interceptors.js
var interceptors_namespaceObject = {};
__webpack_require__.r(interceptors_namespaceObject);
__webpack_require__.d(interceptors_namespaceObject, {
  logInterceptor: function() { return logInterceptor; },
  timeoutInterceptor: function() { return timeoutInterceptor; }
});

// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/current.js
var current = __webpack_require__(6273);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/options.js
var options = __webpack_require__(9978);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/env.js
var env = __webpack_require__(4527);
;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/next-tick.js


var TIMEOUT = 100;
var nextTick = function nextTick(cb, ctx) {
  var beginTime = Date.now();
  var router = current/* Current */.E.router;
  var timerFunc = function timerFunc() {
    setTimeout(function () {
      ctx ? cb.call(ctx) : cb();
    }, 1);
  };
  if (router === null) return timerFunc();
  var path = router.$taroPath;
  /**
   * 三种情况
   *   1. 调用 nextTick 时，pendingUpdate 已经从 true 变为 false（即已更新完成），那么需要光等 100ms
   *   2. 调用 nextTick 时，pendingUpdate 为 true，那么刚好可以搭上便车
   *   3. 调用 nextTick 时，pendingUpdate 还是 false，框架仍未启动更新逻辑，这时最多轮询 100ms，等待 pendingUpdate 变为 true。
   */
  function next() {
    var _a, _b, _c;
    var pageElement = env/* default */.A.document.getElementById(path);
    if (pageElement === null || pageElement === void 0 ? void 0 : pageElement.pendingUpdate) {
      if (true) {
        // eslint-disable-next-line dot-notation
        (_c = (_b = (_a = pageElement.firstChild) === null || _a === void 0 ? void 0 : _a['componentOnReady']) === null || _b === void 0 ? void 0 : _b.call(_a).then(function () {
          timerFunc();
        })) !== null && _c !== void 0 ? _c : timerFunc();
      } else {}
    } else if (Date.now() - beginTime > TIMEOUT) {
      timerFunc();
    } else {
      setTimeout(function () {
        return next();
      }, 20);
    }
  }
  next();
};

// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/emitter/emitter.js
var emitter = __webpack_require__(4671);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/event-emitter.js
var event_emitter = __webpack_require__(7958);
;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/env.js
var ENV_TYPE = {
  ASCF: 'ASCF',
  WEAPP: 'WEAPP',
  SWAN: 'SWAN',
  ALIPAY: 'ALIPAY',
  TT: 'TT',
  QQ: 'QQ',
  JD: 'JD',
  WEB: 'WEB',
  RN: 'RN',
  HARMONY: 'HARMONY',
  QUICKAPP: 'QUICKAPP',
  HARMONYHYBRID: 'HARMONYHYBRID'
};
function getEnv() {
  if (false) {} else if (false) {} else if (false) {} else if (false) {} else if (false) {} else if (false) {} else if (false) {} else if (true) {
    return ENV_TYPE.WEB;
  } else {}
}

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/is.js
var is = __webpack_require__(9517);
;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/interceptor/chain.js



var Chain = /*#__PURE__*/function () {
  function Chain(requestParams, interceptors, index) {
    (0,classCallCheck/* default */.A)(this, Chain);
    this.index = index || 0;
    this.requestParams = requestParams || {};
    this.interceptors = interceptors || [];
  }
  return (0,createClass/* default */.A)(Chain, [{
    key: "proceed",
    value: function proceed() {
      var requestParams = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      this.requestParams = requestParams;
      if (this.index >= this.interceptors.length) {
        throw new Error('chain 参数错误, 请勿直接修改 request.chain');
      }
      var nextInterceptor = this._getNextInterceptor();
      var nextChain = this._getNextChain();
      var p = nextInterceptor(nextChain);
      var res = p.catch(function (err) {
        return Promise.reject(err);
      });
      Object.keys(p).forEach(function (k) {
        return (0,is/* isFunction */.Tn)(p[k]) && (res[k] = p[k]);
      });
      return res;
    }
  }, {
    key: "_getNextInterceptor",
    value: function _getNextInterceptor() {
      return this.interceptors[this.index];
    }
  }, {
    key: "_getNextChain",
    value: function _getNextChain() {
      return new Chain(this.requestParams, this.interceptors, this.index + 1);
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/interceptor/index.js



var Link = /*#__PURE__*/function () {
  function Link(interceptor) {
    (0,classCallCheck/* default */.A)(this, Link);
    this.taroInterceptor = interceptor;
    this.chain = new Chain();
  }
  return (0,createClass/* default */.A)(Link, [{
    key: "request",
    value: function request(requestParams) {
      var chain = this.chain;
      var taroInterceptor = this.taroInterceptor;
      chain.interceptors = chain.interceptors.filter(function (interceptor) {
        return interceptor !== taroInterceptor;
      }).concat(taroInterceptor);
      return chain.proceed(Object.assign({}, requestParams));
    }
  }, {
    key: "addInterceptor",
    value: function addInterceptor(interceptor) {
      this.chain.interceptors.push(interceptor);
    }
  }, {
    key: "cleanInterceptors",
    value: function cleanInterceptors() {
      this.chain = new Chain();
    }
  }]);
}();
function interceptorify(promisifyApi) {
  return new Link(function (chain) {
    return promisifyApi(chain.requestParams);
  });
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/interceptor/interceptors.js

function timeoutInterceptor(chain) {
  var requestParams = chain.requestParams;
  var p;
  var res = new Promise(function (resolve, reject) {
    var timeout = setTimeout(function () {
      clearTimeout(timeout);
      reject(new Error('网络链接超时,请稍后再试！'));
    }, requestParams && requestParams.timeout || 60000);
    p = chain.proceed(requestParams);
    p.then(function (res) {
      if (!timeout) return;
      clearTimeout(timeout);
      resolve(res);
    }).catch(function (err) {
      timeout && clearTimeout(timeout);
      reject(err);
    });
  });
  // @ts-ignore
  if (!(0,is/* isUndefined */.b0)(p) && (0,is/* isFunction */.Tn)(p.abort)) res.abort = p.abort;
  return res;
}
function logInterceptor(chain) {
  var requestParams = chain.requestParams;
  var method = requestParams.method,
    data = requestParams.data,
    url = requestParams.url;
  // eslint-disable-next-line no-console
  console.log("http ".concat(method || 'GET', " --> ").concat(url, " data: "), data);
  var p = chain.proceed(requestParams);
  var res = p.then(function (res) {
    // eslint-disable-next-line no-console
    console.log("http <-- ".concat(url, " result:"), res);
    return res;
  });
  // @ts-ignore
  if ((0,is/* isFunction */.Tn)(p.abort)) res.abort = p.abort;
  return res;
}

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/defineProperty.js
var defineProperty = __webpack_require__(4467);
;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/tools.js


function Behavior(options) {
  return options;
}
_c = Behavior;
function getPreload(current) {
  return function (key, val) {
    current.preloadData = (0,is/* isObject */.Gv)(key) ? key : (0,defineProperty/* default */.A)({}, key, val);
  };
}
var defaultDesignWidth = 750;
var defaultDesignRatio = {
  640: 2.34 / 2,
  750: 1,
  828: 1.81 / 2
};
var defaultBaseFontSize = 20;
var defaultUnitPrecision = 5;
var defaultTargetUnit = 'rpx';
function getInitPxTransform(taro) {
  return function (config) {
    var _config$designWidth = config.designWidth,
      designWidth = _config$designWidth === void 0 ? defaultDesignWidth : _config$designWidth,
      _config$deviceRatio = config.deviceRatio,
      deviceRatio = _config$deviceRatio === void 0 ? defaultDesignRatio : _config$deviceRatio,
      _config$baseFontSize = config.baseFontSize,
      baseFontSize = _config$baseFontSize === void 0 ? defaultBaseFontSize : _config$baseFontSize,
      _config$targetUnit = config.targetUnit,
      targetUnit = _config$targetUnit === void 0 ? defaultTargetUnit : _config$targetUnit,
      _config$unitPrecision = config.unitPrecision,
      unitPrecision = _config$unitPrecision === void 0 ? defaultUnitPrecision : _config$unitPrecision;
    taro.config = taro.config || {};
    taro.config.designWidth = designWidth;
    taro.config.deviceRatio = deviceRatio;
    taro.config.baseFontSize = baseFontSize;
    taro.config.targetUnit = targetUnit;
    taro.config.unitPrecision = unitPrecision;
  };
}
function getPxTransform(taro) {
  return function (size) {
    var config = taro.config || {};
    var baseFontSize = config.baseFontSize;
    var deviceRatio = config.deviceRatio || defaultDesignRatio;
    var designWidth = function () {
      var input = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 0;
      return (0,is/* isFunction */.Tn)(config.designWidth) ? config.designWidth(input) : config.designWidth || defaultDesignWidth;
    }(size);
    if (!(designWidth in deviceRatio)) {
      throw new Error("deviceRatio \u914D\u7F6E\u4E2D\u4E0D\u5B58\u5728 ".concat(designWidth, " \u7684\u8BBE\u7F6E\uFF01"));
    }
    var targetUnit = config.targetUnit || defaultTargetUnit;
    var unitPrecision = config.unitPrecision || defaultUnitPrecision;
    var formatSize = ~~size;
    var rootValue = 1 / deviceRatio[designWidth];
    switch (targetUnit) {
      case 'rem':
        rootValue *= baseFontSize * 2;
        break;
      case 'px':
        rootValue *= 2;
        break;
    }
    var val = formatSize / rootValue;
    if (unitPrecision >= 0 && unitPrecision <= 100) {
      val = Number(val.toFixed(unitPrecision));
    }
    return val + targetUnit;
  };
}

var _c;
$RefreshReg$(_c, "Behavior");
;// CONCATENATED MODULE: ./node_modules/@tarojs/api/dist/index.js






/* eslint-disable camelcase */
var Taro = {
  Behavior: Behavior,
  getEnv: getEnv,
  ENV_TYPE: ENV_TYPE,
  Link: Link,
  interceptors: interceptors_namespaceObject,
  Current: current/* Current */.E,
  getCurrentInstance: current/* getCurrentInstance */.n,
  options: options/* options */.f,
  nextTick: nextTick,
  eventCenter: emitter/* eventCenter */.k,
  Events: event_emitter/* Events */.s,
  getInitPxTransform: getInitPxTransform,
  interceptorify: interceptorify
};
Taro.initPxTransform = getInitPxTransform(Taro);
Taro.preload = getPreload(current/* Current */.E);
Taro.pxTransform = getPxTransform(Taro);


/***/ }),

/***/ 6349:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   c: function() { return /* binding */ classnames; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(2284);

function createCommonjsModule(fn, basedir, module) {
  return module = {
    path: basedir,
    exports: {},
    require: function require(path, base) {
      return commonjsRequire();
    }
  }, fn(module, module.exports), module.exports;
}
function commonjsRequire() {
  throw new Error('Dynamic requires are not currently supported by @rollup/plugin-commonjs');
}
var classnames = createCommonjsModule(function (module) {
  /*!
  	Copyright (c) 2018 Jed Watson.
  	Licensed under the MIT License (MIT), see
  	http://jedwatson.github.io/classnames
  */
  /* global define */

  (function () {
    var hasOwn = {}.hasOwnProperty;
    function classNames() {
      var classes = '';
      for (var i = 0; i < arguments.length; i++) {
        var arg = arguments[i];
        if (arg) {
          classes = appendClass(classes, parseValue(arg));
        }
      }
      return classes;
    }
    function parseValue(arg) {
      if (typeof arg === 'string' || typeof arg === 'number') {
        return arg;
      }
      if ((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(arg) !== 'object') {
        return '';
      }
      if (Array.isArray(arg)) {
        return classNames.apply(null, arg);
      }
      if (arg.toString !== Object.prototype.toString && !arg.toString.toString().includes('[native code]')) {
        return arg.toString();
      }
      var classes = '';
      for (var key in arg) {
        if (hasOwn.call(arg, key) && arg[key]) {
          classes = appendClass(classes, key);
        }
      }
      return classes;
    }
    function appendClass(value, newClass) {
      if (!newClass) {
        return value;
      }
      if (value) {
        return value + ' ' + newClass;
      }
      return value + newClass;
    }
    if (module.exports) {
      classNames.default = classNames;
      module.exports = classNames;
    } else {
      window.classNames = classNames;
    }
  })();
});


/***/ }),

/***/ 6782:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   a: function() { return /* binding */ isVisible; },
/* harmony export */   d: function() { return /* binding */ debounce; }
/* harmony export */ });
/* unused harmony exports i, t */

function throttle(fn) {
  var threshold = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 250;
  var scope = arguments.length > 2 ? arguments[2] : undefined;
  var lastTime = 0;
  var deferTimer;
  return function () {
    for (var _len = arguments.length, args = new Array(_len), _key = 0; _key < _len; _key++) {
      args[_key] = arguments[_key];
    }
    var context = scope || this;
    var now = Date.now();
    if (now - lastTime > threshold) {
      fn.apply(this, args);
      lastTime = now;
    } else {
      clearTimeout(deferTimer);
      deferTimer = setTimeout(function () {
        lastTime = now;
        fn.apply(context, args);
      }, threshold);
    }
  };
}
function debounce(fn) {
  var ms = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 250;
  var scope = arguments.length > 2 ? arguments[2] : undefined;
  var timer;
  return function () {
    for (var _len2 = arguments.length, args = new Array(_len2), _key2 = 0; _key2 < _len2; _key2++) {
      args[_key2] = arguments[_key2];
    }
    var context = scope || this;
    clearTimeout(timer);
    timer = setTimeout(function () {
      fn.apply(context, args);
    }, ms);
  };
}
function isVisible(e) {
  return !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length);
}
function isElement(e) {
  return (typeof HTMLElement === "undefined" ? "undefined" : _typeof(HTMLElement)) === 'object' ? e instanceof HTMLElement : e && _typeof(e) === 'object' && e !== null && e.nodeType === 1 && typeof e.nodeName === 'string';
}


/***/ }),

/***/ 9375:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   X: function() { return /* binding */ defineCustomElement; }
/* harmony export */ });
/* unused harmony exports P, TaroPullToRefreshCore */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(2901);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(6899);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(5361);
/* harmony import */ var _stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(2902);
/* harmony import */ var _tarojs_taro__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(3699);
/* harmony import */ var _index2_js__WEBPACK_IMPORTED_MODULE_6__ = __webpack_require__(6349);







var indexCss = ".rmc-pull-to-refresh-content{transform-origin:0 0}.rmc-pull-to-refresh-content-wrapper{min-height:100%}.rmc-pull-to-refresh-transition{transition:transform .3s}@keyframes rmc-pull-to-refresh-indicator{50%{opacity:.2}to{opacity:1}}.rmc-pull-to-refresh-indicator{text-align:center;height:30px;line-height:10px}.rmc-pull-to-refresh-indicator>div{background-color:gray;border-radius:100%;width:6px;height:6px;margin:3px;animation:.5s linear infinite both rmc-pull-to-refresh-indicator;display:inline-block}.rmc-pull-to-refresh-indicator>div:nth-child(0){animation-delay:-.1s!important}.rmc-pull-to-refresh-indicator>div:first-child{animation-delay:-.2s!important}.rmc-pull-to-refresh-indicator>div:nth-child(2){animation-delay:-.3s!important}.rmc-pull-to-refresh-down .rmc-pull-to-refresh-indicator{margin-top:-25px}";
function setTransform(nodeStyle, value) {
  nodeStyle.transform = value;
  nodeStyle.webkitTransform = value;
  nodeStyle.MozTransform = value;
}
var isWebView = typeof navigator !== 'undefined' && /(iPhone|iPod|iPad).*AppleWebKit(?!.*Safari)/i.test(navigator.userAgent);
var INDICATOR = {
  activate: 'release',
  deactivate: 'pull',
  release: 'loading',
  finish: 'finish'
};
var supportsPassive = false;
try {
  var opts = Object.defineProperty({}, 'passive', {
    get: function get() {
      supportsPassive = true;
    }
  });
  window.addEventListener('cancel', function () {
    return {};
  }, opts);
} catch (e) {}
var willPreventDefault = supportsPassive ? {
  passive: false
} : false;
var PullToRefresh = /*@__PURE__*/(0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__/* .proxyCustomElement */ .w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(this, _class);
    _this = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(this, _class);
    _this.__registerHost();
    _this.onRefresh = (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__/* .createEvent */ .lh)(_this, "refresh", 7);
    _this._ScreenY = 0;
    _this._startScreenY = 0;
    _this._lastScreenY = 0;
    _this._isMounted = false;
    _this.triggerPullDownRefresh = function (flag) {
      // 在初始化时、用代码 自动 触发 pullDownRefresh
      // 添加this._isMounted的判断，否则组建一实例化，currSt就会是finish
      if (!_this.dragOnEdge && _this._isMounted) {
        if (flag) {
          _this._lastScreenY = _this.distanceToRefresh + 1;
          // change dom need after setState
          _this.currSt = 'release';
          _this.setContentStyle(_this._lastScreenY);
        } else {
          _this.currSt = 'finish';
          _this.reset();
        }
      }
    };
    _this.init = function () {
      var ele = _this.scrollContainer;
      var child = _this.el.querySelector('.rmc-pull-to-refresh-content');
      _this.el.appendChild = child === null || child === void 0 ? void 0 : child.appendChild.bind(child);
      _this.el.insertBefore = child === null || child === void 0 ? void 0 : child.insertBefore.bind(child);
      _this.el.replaceChild = child === null || child === void 0 ? void 0 : child.replaceChild.bind(child);
      _this.el.removeChild = child === null || child === void 0 ? void 0 : child.removeChild.bind(child);
      _this._to = {
        touchstart: _this.onTouchStart.bind(_this, ele),
        touchmove: _this.onTouchMove.bind(_this, ele),
        touchend: _this.onTouchEnd.bind(_this, ele),
        touchcancel: _this.onTouchEnd.bind(_this, ele)
      };
      Object.keys(_this._to).forEach(function (key) {
        ele.addEventListener(key, _this._to[key], willPreventDefault);
      });
    };
    _this.destroy = function () {
      // fix 频繁切换页面，可能会导致 this._to 为空造成报错
      if (!_this._to) return;
      var ele = _this.scrollContainer;
      Object.keys(_this._to).forEach(function (key) {
        ele.removeEventListener(key, _this._to[key]);
      });
    };
    _this.onTouchStart = function (_, e) {
      _this._ScreenY = _this._startScreenY = e.touches[0].screenY;
      // 一开始 refreshing 为 true 时 this._lastScreenY 有值
      _this._lastScreenY = _this._lastScreenY || 0;
    };
    _this.isEdge = function (ele) {
      var container = _this.scrollContainer;
      if (container && container === document.body) {
        // In chrome61 `document.body.scrollTop` is invalid
        var scrollNode = document.scrollingElement ? document.scrollingElement : document.body;
        return scrollNode.scrollTop <= 0;
      }
      return ele.scrollTop <= 0;
    };
    _this.damp = function (dy) {
      if (Math.abs(_this._lastScreenY) > _this.damping) {
        return 0;
      }
      var ratio = Math.abs(_this._ScreenY - _this._startScreenY) / window.screen.height;
      dy *= (1 - ratio) * 0.6;
      return dy;
    };
    _this.onTouchMove = function (ele, e) {
      // 使用 pageY 对比有问题
      var _screenY = e.touches[0].screenY;
      // 拖动方向不符合的不处理
      if (_this._startScreenY > _screenY) {
        return;
      }
      if (_this.isEdge(ele)) {
        if (!_this.dragOnEdge) {
          // 当用户开始往上滑的时候isEdge还是false的话，会导致this._ScreenY不是想要的，只有当isEdge为true时，再上滑，才有意义
          // 下面这行代码解决了上面这个问题
          _this._ScreenY = _this._startScreenY = e.touches[0].screenY;
          _this.dragOnEdge = true;
        }
        if (e.cancelable) {
          e.preventDefault();
        }
        // add stopPropagation with fastclick will trigger content onClick event. why?
        // ref https://github.com/ant-design/ant-design-mobile/issues/2141
        // e.stopPropagation();
        var _diff = Math.round(_screenY - _this._ScreenY);
        _this._ScreenY = _screenY;
        _this._lastScreenY += _this.damp(_diff);
        _this.setContentStyle(_this._lastScreenY);
        if (Math.abs(_this._lastScreenY) < _this.distanceToRefresh) {
          if (_this.currSt !== 'deactivate') {
            // console.log('back to the distance');
            _this.currSt = 'deactivate';
          }
        } else {
          if (_this.currSt === 'deactivate') {
            // console.log('reach to the distance');
            _this.currSt = 'activate';
          }
        }
        // https://github.com/ant-design/ant-design-mobile/issues/573#issuecomment-339560829
        // iOS UIWebView issue, It seems no problem in WKWebView
        if (isWebView && e.changedTouches[0].clientY < 0) {
          _this.onTouchEnd();
        }
      }
    };
    _this.onTouchEnd = function () {
      if (_this.dragOnEdge) {
        _this.dragOnEdge = false;
      }
      if (_this.currSt === 'activate') {
        _this.currSt = 'release';
        _this.onRefresh.emit(_this);
        _this._lastScreenY = _this.distanceToRefresh + 1;
        _this.setContentStyle(_this._lastScreenY);
      } else if (_this.currSt === 'release') {
        _this._lastScreenY = _this.distanceToRefresh + 1;
        _this.setContentStyle(_this._lastScreenY);
      } else {
        _this.reset();
      }
    };
    _this.reset = function () {
      _this._lastScreenY = 0;
      _this.setContentStyle(0);
    };
    _this.setContentStyle = function (ty) {
      // TODO: Why sometimes do not have `this.contentRef` ?
      if (_this.contentRef) {
        // translate3d 不清理 会影响内部元素 定位
        if (ty) {
          setTransform(_this.contentRef.style, "translate3d(0px,".concat(ty, "px,0)"));
        } else {
          setTransform(_this.contentRef.style, '');
        }
      }
    };
    _this.prefixCls = 'rmc-pull-to-refresh';
    _this.distanceToRefresh = 50;
    _this.damping = 100;
    _this.indicator = INDICATOR;
    _this.currSt = 'deactivate';
    _this.dragOnEdge = false;
    return _this;
  }
  (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(_class, _HTMLElement);
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(_class, [{
    key: "scrollContainer",
    get: function get() {
      return this.el.parentElement || this.el.closest('.taro_page_stationed') || document.querySelector('.taro_page_stationed') || document.querySelector('.taro_page') || document.querySelector('.taro_router') || document.querySelector('.taro-tabbar__panel') || document.body;
    }
  }, {
    key: "statusChange",
    value: function statusChange() {
      var _a, _b, _c, _d;
      var pageEl = this.scrollContainer;
      switch (this.currSt) {
        case 'release':
          (_b = (_a = pageEl === null || pageEl === void 0 ? void 0 : pageEl.__page) === null || _a === void 0 ? void 0 : _a.onPullDownRefresh) === null || _b === void 0 ? void 0 : _b.call(_a);
          break;
        case 'deactivate':
          (_d = (_c = pageEl === null || pageEl === void 0 ? void 0 : pageEl.__page) === null || _c === void 0 ? void 0 : _c.onPullIntercept) === null || _d === void 0 ? void 0 : _d.call(_c);
      }
    }
  }, {
    key: "disconnectedCallback",
    value: function disconnectedCallback() {
      this.destroy();
    }
  }, {
    key: "componentDidLoad",
    value: function componentDidLoad() {
      var _this2 = this;
      this.init();
      this._isMounted = true;
      _tarojs_taro__WEBPACK_IMPORTED_MODULE_5__/* .eventCenter */ .kA.on('__taroStartPullDownRefresh', function (_ref) {
        var successHandler = _ref.successHandler,
          errorHandler = _ref.errorHandler;
        try {
          _this2.triggerPullDownRefresh(true);
          successHandler({
            errMsg: 'startPullDownRefresh: ok'
          });
        } catch (e) {
          errorHandler({
            errMsg: 'startPullDownRefresh: fail'
          });
        }
      });
      _tarojs_taro__WEBPACK_IMPORTED_MODULE_5__/* .eventCenter */ .kA.on('__taroStopPullDownRefresh', function (_ref2) {
        var successHandler = _ref2.successHandler,
          errorHandler = _ref2.errorHandler;
        setTimeout(function () {
          try {
            _this2.triggerPullDownRefresh(false);
            successHandler({
              errMsg: 'stopPullDownRefresh: ok'
            });
          } catch (e) {
            errorHandler({
              errMsg: 'stopPullDownRefresh: fail'
            });
          }
        }, 0);
      });
    }
  }, {
    key: "render",
    value: function render() {
      var _this3 = this;
      var renderRefresh = function renderRefresh(cls) {
        var currSt = _this3.currSt,
          dragOnEdge = _this3.dragOnEdge,
          prefixCls = _this3.prefixCls;
        var cla = (0,_index2_js__WEBPACK_IMPORTED_MODULE_6__.c)(cls, !dragOnEdge && "".concat(prefixCls, "-transition"));
        var showIndicator = currSt === 'activate' || currSt === 'release';
        return (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", {
          class: "".concat(prefixCls, "-content-wrapper")
        }, (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", {
          class: cla,
          ref: function ref(el) {
            _this3.contentRef = el;
          }
        }, showIndicator && (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", {
          class: "".concat(prefixCls, "-indicator")
        }, (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", null), (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", null), (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("div", null)), (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)("slot", null)));
      };
      if (this.scrollContainer) {
        return renderRefresh("".concat(this.prefixCls, "-content ").concat(this.prefixCls, "-down"));
      }
      return (0,_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__.h)(_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__/* .Host */ .xr, {
        class: (0,_index2_js__WEBPACK_IMPORTED_MODULE_6__.c)(this.prefixCls, "".concat(this.prefixCls, "-down"))
      }, renderRefresh("".concat(this.prefixCls, "-content")));
    }
  }, {
    key: "el",
    get: function get() {
      return this;
    }
  }], [{
    key: "watchers",
    get: function get() {
      return {
        "currSt": ["statusChange"]
      };
    }
  }, {
    key: "style",
    get: function get() {
      return indexCss;
    }
  }]);
}(_stencil_core_internal_client__WEBPACK_IMPORTED_MODULE_0__/* .HTMLElement */ .wt), [4, "taro-pull-to-refresh-core", {
  "prefixCls": [1, "prefix-cls"],
  "distanceToRefresh": [2, "distance-to-refresh"],
  "damping": [2],
  "indicator": [16],
  "currSt": [32],
  "dragOnEdge": [32]
}]);
function defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-pull-to-refresh-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-pull-to-refresh-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, PullToRefresh);
        }
        break;
    }
  });
}
var TaroPullToRefreshCore = (/* unused pure expression or super */ null && (PullToRefresh));
var defineCustomElement = defineCustomElement$1;


/***/ }),

/***/ 3699:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  Ay: function() { return /* binding */ taro; },
  kA: function() { return /* binding */ eventCenter; },
  ZA: function() { return /* binding */ initPxTransform; }
});

// UNUSED EXPORTS: Behavior, Current, ENV_TYPE, Events, Link, canIUseWebp, getAppInfo, getEnv, history, interceptorify, interceptors, options, preload, pxTransform, requirePlugin, useAddToFavorites, useDidHide, useDidShow, useError, useKeyboardHeight, useLaunch, useLoad, useOptionMenuClick, usePageNotFound, usePageScroll, usePullDownRefresh, usePullIntercept, useReachBottom, useReady, useResize, useRouter, useSaveExitState, useScope, useShareAppMessage, useShareTimeline, useTabItemTap, useTitleClick, useUnhandledRejection, useUnload

// EXTERNAL MODULE: ./node_modules/@tarojs/plugin-framework-react/dist/runtime.js + 1 modules
var runtime = __webpack_require__(2904);
// EXTERNAL MODULE: ./node_modules/@tarojs/api/dist/index.js + 6 modules
var dist = __webpack_require__(2083);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/history.js
var dist_history = __webpack_require__(8817);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/api.js
var api = __webpack_require__(8365);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/is.js
var is = __webpack_require__(9517);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/index.js
var utils = __webpack_require__(9806);
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/framework/index.js


var getApp = function getApp() {
  return dist/* default */.A.getCurrentInstance().app;
};
// 自定义组件
var getCurrentInstance = dist/* default */.A.getCurrentInstance;

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/custom-component.js


// 自定义组件
var nextTick = dist/* default */.A.nextTick;

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/route/index.js


var router = {
  addRouteBuilder: /* @__PURE__ */(0,utils/* temporarilyNotSupport */.x7)('addRouteBuilder'),
  getRouteContext: /* @__PURE__ */(0,utils/* temporarilyNotSupport */.x7)('getRouteContext'),
  removeRouteBuilder: /* @__PURE__ */(0,utils/* temporarilyNotSupport */.x7)('removeRouteBuilder')
};
// FIXME 方法导出类型未对齐，后续修复


;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/animation/worklet.js

var createNotSupportedObject = function createNotSupportedObject(obj, methods) {
  methods.forEach(function (method) {
    Object.defineProperty(obj, method, {
      get: function get() {
        return (0,utils/* temporarilyNotSupport */.x7)(method);
      }
    });
  });
  return obj;
};
var easingMethods = ['bounce', 'ease', 'elastic', 'linear', 'quad', 'cubic', 'poly', 'bezier', 'circle', 'sin', 'exp', 'in', 'out', 'inOut'];
var workletMethods = ['cancelAnimation', 'derived', 'shared', 'decay', 'spring', 'timing', 'delay', 'repeat', 'sequence', 'runOnJS', 'runOnUI'];
var worklet = createNotSupportedObject({}, workletMethods);
worklet.Easing = createNotSupportedObject({}, easingMethods);
worklet.scrollViewContext = createNotSupportedObject({}, ['scrollTo']);

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/taro.js











var _Taro2 = dist/* default */.A,
  Behavior = _Taro2.Behavior,
  getEnv = _Taro2.getEnv,
  ENV_TYPE = _Taro2.ENV_TYPE,
  Link = _Taro2.Link,
  interceptors = _Taro2.interceptors,
  interceptorify = _Taro2.interceptorify,
  Current = _Taro2.Current,
  options = _Taro2.options,
  eventCenter = _Taro2.eventCenter,
  Events = _Taro2.Events,
  preload = _Taro2.preload;
var taro = {
  // @ts-ignore
  Behavior: Behavior,
  getEnv: getEnv,
  ENV_TYPE: ENV_TYPE,
  Link: Link,
  interceptors: interceptors,
  interceptorify: interceptorify,
  Current: Current,
  getCurrentInstance: getCurrentInstance,
  options: options,
  nextTick: nextTick,
  eventCenter: eventCenter,
  Events: Events,
  preload: preload,
  history: dist_history/* history */.b6,
  navigateBack: api/* navigateBack */.Tl,
  navigateTo: api/* navigateTo */.VJ,
  reLaunch: api/* reLaunch */.hd,
  redirectTo: api/* redirectTo */.SE,
  getCurrentPages: api/* getCurrentPages */.Sg,
  switchTab: api/* switchTab */.OG,
  router: router,
  worklet: worklet
};
var requirePlugin = /* @__PURE__ */(0,utils/* permanentlyNotSupport */.CD)('requirePlugin');
function getConfig() {
  var _a;
  if (this === null || this === void 0 ? void 0 : this.pxTransformConfig) return this.pxTransformConfig;
  return (_a = taro).config || (_a.config = {});
}
var defaultDesignWidth = 750;
var defaultDesignRatio = {
  640: 2.34 / 2,
  750: 1,
  828: 1.81 / 2
};
var defaultBaseFontSize = 20;
var defaultUnitPrecision = 5;
var defaultTargetUnit = 'rem';
var initPxTransform = function initPxTransform(_ref) {
  var _ref$designWidth = _ref.designWidth,
    designWidth = _ref$designWidth === void 0 ? defaultDesignWidth : _ref$designWidth,
    _ref$deviceRatio = _ref.deviceRatio,
    deviceRatio = _ref$deviceRatio === void 0 ? defaultDesignRatio : _ref$deviceRatio,
    _ref$baseFontSize = _ref.baseFontSize,
    baseFontSize = _ref$baseFontSize === void 0 ? defaultBaseFontSize : _ref$baseFontSize,
    _ref$unitPrecision = _ref.unitPrecision,
    unitPrecision = _ref$unitPrecision === void 0 ? defaultUnitPrecision : _ref$unitPrecision,
    _ref$targetUnit = _ref.targetUnit,
    targetUnit = _ref$targetUnit === void 0 ? defaultTargetUnit : _ref$targetUnit;
  var config = getConfig.call(this);
  config.designWidth = designWidth;
  config.deviceRatio = deviceRatio;
  config.baseFontSize = baseFontSize;
  config.targetUnit = targetUnit;
  config.unitPrecision = unitPrecision;
};
var pxTransform = function pxTransform() {
  var size = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 0;
  var config = getConfig.call(this);
  var baseFontSize = config.baseFontSize || defaultBaseFontSize;
  var deviceRatio = config.deviceRatio || defaultDesignRatio;
  var designWidth = function () {
    var input = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 0;
    return (0,is/* isFunction */.Tn)(config.designWidth) ? config.designWidth(input) : config.designWidth;
  }(size);
  if (!(designWidth in config.deviceRatio)) {
    throw new Error("deviceRatio \u914D\u7F6E\u4E2D\u4E0D\u5B58\u5728 ".concat(designWidth, " \u7684\u8BBE\u7F6E\uFF01"));
  }
  var targetUnit = config.targetUnit || defaultTargetUnit;
  var unitPrecision = config.unitPrecision || defaultUnitPrecision;
  var formatSize = ~~size;
  var rootValue = 1 / deviceRatio[designWidth];
  switch (targetUnit) {
    case 'vw':
      rootValue = designWidth / 100;
      break;
    case 'px':
      rootValue *= 2;
      break;
    default:
      // rem
      rootValue *= baseFontSize * 2;
  }
  var val = formatSize / rootValue;
  if (unitPrecision >= 0 && unitPrecision <= 100) {
    // Number(val): 0.50000 => 0.5
    val = Number(val.toFixed(unitPrecision));
  }
  return val + targetUnit;
};
var canIUseWebp = function canIUseWebp() {
  var canvas = document.createElement('canvas');
  return canvas.toDataURL('image/webp').indexOf('data:image/webp') === 0;
};
var getAppInfo = function getAppInfo() {
  var config = getConfig.call(this);
  return {
    platform: "web" || 0,
    taroVersion: "4.1.9" || 0,
    designWidth: config.designWidth
  };
};
taro.requirePlugin = requirePlugin;
taro.getApp = getApp;
taro.pxTransform = pxTransform;
taro.initPxTransform = initPxTransform;
taro.canIUseWebp = canIUseWebp;
taro.getAppInfo = getAppInfo;

taro.useAddToFavorites = runtime/* useAddToFavorites */.xr;
taro.useDidHide = runtime/* useDidHide */.Lx;
taro.useDidShow = runtime/* useDidShow */.CW;
taro.useError = runtime/* useError */.qz;
taro.useLaunch = runtime/* useLaunch */.Fn;
taro.useLoad = runtime/* useLoad */.Y5;
taro.useOptionMenuClick = runtime/* useOptionMenuClick */.sU;
taro.useKeyboardHeight = runtime/* useKeyboardHeight */.U6;
taro.usePageNotFound = runtime/* usePageNotFound */.ov;
taro.usePageScroll = runtime/* usePageScroll */._P;
taro.usePullDownRefresh = runtime/* usePullDownRefresh */.yP;
taro.usePullIntercept = runtime/* usePullIntercept */.Xi;
taro.useReachBottom = runtime/* useReachBottom */.wh;
taro.useReady = runtime/* useReady */.HC;
taro.useResize = runtime/* useResize */.st;
taro.useRouter = runtime/* useRouter */.rd;
taro.useSaveExitState = runtime/* useSaveExitState */.aH;
taro.useShareAppMessage = runtime/* useShareAppMessage */.vv;
taro.useShareTimeline = runtime/* useShareTimeline */.Sq;
taro.useTabItemTap = runtime/* useTabItemTap */.ZC;
taro.useTitleClick = runtime/* useTitleClick */.W5;
taro.useScope = runtime/* useScope */.gh;
taro.useUnhandledRejection = runtime/* useUnhandledRejection */.Kt;
taro.useUnload = runtime/* useUnload */.b6;


/***/ }),

/***/ 2904:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  ND: function() { return /* binding */ createReactApp; },
  xr: function() { return /* binding */ useAddToFavorites; },
  Lx: function() { return /* binding */ useDidHide; },
  CW: function() { return /* binding */ useDidShow; },
  qz: function() { return /* binding */ useError; },
  U6: function() { return /* binding */ useKeyboardHeight; },
  Fn: function() { return /* binding */ useLaunch; },
  Y5: function() { return /* binding */ useLoad; },
  sU: function() { return /* binding */ useOptionMenuClick; },
  ov: function() { return /* binding */ usePageNotFound; },
  _P: function() { return /* binding */ usePageScroll; },
  yP: function() { return /* binding */ usePullDownRefresh; },
  Xi: function() { return /* binding */ usePullIntercept; },
  wh: function() { return /* binding */ useReachBottom; },
  HC: function() { return /* binding */ useReady; },
  st: function() { return /* binding */ useResize; },
  rd: function() { return /* binding */ useRouter; },
  aH: function() { return /* binding */ useSaveExitState; },
  gh: function() { return /* binding */ useScope; },
  vv: function() { return /* binding */ useShareAppMessage; },
  Sq: function() { return /* binding */ useShareTimeline; },
  ZC: function() { return /* binding */ useTabItemTap; },
  W5: function() { return /* binding */ useTitleClick; },
  Kt: function() { return /* binding */ useUnhandledRejection; },
  b6: function() { return /* binding */ useUnload; }
});

// UNUSED EXPORTS: connectReactPage, createH5NativeComponentConfig, createNativeComponentConfig, createNativePageConfig, setReconciler

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/defineProperty.js
var defineProperty = __webpack_require__(4467);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/slicedToArray.js + 2 modules
var slicedToArray = __webpack_require__(9831);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/callSuper.js + 3 modules
var callSuper = __webpack_require__(6899);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/inherits.js + 1 modules
var inherits = __webpack_require__(5361);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/toConsumableArray.js + 2 modules
var toConsumableArray = __webpack_require__(6769);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/utils.js
var utils = __webpack_require__(8920);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/is.js
var is = __webpack_require__(9517);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/runtime-hooks.js
var runtime_hooks = __webpack_require__(9340);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/current.js
var current = __webpack_require__(6273);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/dsl/common.js + 1 modules
var common = __webpack_require__(3663);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/index.js
var dist_utils = __webpack_require__(1878);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/env.js
var env = __webpack_require__(4527);
;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/bom/document.js



function createDocument() {
  /**
     * <document>
     *   <html>
     *     <head></head>
     *     <body>
     *       <container>
     *         <app id="app" />
     *       </container>
     *     </body>
     *   </html>
     * </document>
     */
  var doc = new TaroDocument();
  var documentCreateElement = doc.createElement.bind(doc);
  var html = documentCreateElement(HTML);
  var head = documentCreateElement(HEAD);
  var body = documentCreateElement(BODY);
  var app = documentCreateElement(APP);
  app.id = APP;
  var container = documentCreateElement(CONTAINER); // 多包一层主要为了兼容 vue
  doc.appendChild(html);
  html.appendChild(head);
  html.appendChild(body);
  body.appendChild(container);
  container.appendChild(app);
  doc.documentElement = html;
  doc.head = head;
  doc.body = body;
  return doc;
}
// Note: 小程序端 vite 打包成 commonjs，const document = xxx 会报错，所以把 document 改为 taroDocumentProvider
var taroDocumentProvider =  true ? env/* default */.A.document : 0;

// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/constants/index.js
var constants = __webpack_require__(8850);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/perf.js + 1 modules
var perf = __webpack_require__(5353);
;// CONCATENATED MODULE: ./node_modules/@tarojs/plugin-framework-react/dist/runtime.js








var _s2 = $RefreshSig$();


var reactMeta = {
  PageContext: utils/* EMPTY_OBJ */.MZ,
  R: utils/* EMPTY_OBJ */.MZ
};
var HOOKS_APP_ID = 'taro-app';
function isClassComponent(R, component) {
  var _a;
  var prototype = component.prototype;
  // For React Redux
  if ((_a = component.displayName) === null || _a === void 0 ? void 0 : _a.includes('Connect')) return false;
  return (0,is/* isFunction */.Tn)(component.render) || !!(prototype === null || prototype === void 0 ? void 0 : prototype.isReactComponent) || prototype instanceof R.Component // compat for some others react-like library
;
}
function ensureIsArray(item) {
  if ((0,is/* isArray */.cy)(item)) {
    return item;
  } else {
    return item ? [item] : [];
  }
}
/**
 * set writable, enumerable to true
 */
function setDefaultDescriptor(obj) {
  obj.writable = true;
  obj.enumerable = true;
  return obj;
}
/**
 * 设置入口的路由参数
 * @param options 小程序传入的参数
 */
function setRouterParams(options) {
  current/* Current */.E.router = Object.assign({
    params: options === null || options === void 0 ? void 0 : options.query
  }, options);
}
var createTaroHook = function createTaroHook(lifecycle) {
  var _s = $RefreshSig$();
  return _s(function (fn) {
    _s();
    var React = reactMeta.R,
      PageContext = reactMeta.PageContext;
    var id = React.useContext(PageContext) || HOOKS_APP_ID;
    var instRef = React.useRef();
    // hold fn ref and keep up to date
    var fnRef = React.useRef(fn);
    if (fnRef.current !== fn) fnRef.current = fn;
    React.useLayoutEffect(function () {
      var inst = instRef.current = (0,common/* getPageInstance */.zk)(id);
      var first = false;
      if (!inst) {
        first = true;
        instRef.current = Object.create(null);
        inst = instRef.current;
      }
      // callback is immutable but inner function is up to date
      var callback = function callback() {
        return fnRef.current.apply(fnRef, arguments);
      };
      if ((0,is/* isFunction */.Tn)(inst[lifecycle])) {
        inst[lifecycle] = [inst[lifecycle], callback];
      } else {
        inst[lifecycle] = [].concat((0,toConsumableArray/* default */.A)(inst[lifecycle] || []), [callback]);
      }
      if (first) {
        (0,common/* injectPageInstance */.wT)(inst, id);
      }
      return function () {
        var inst = instRef.current;
        if (!inst) return;
        var list = inst[lifecycle];
        if (list === callback) {
          inst[lifecycle] = undefined;
        } else if ((0,is/* isArray */.cy)(list)) {
          inst[lifecycle] = list.filter(function (item) {
            return item !== callback;
          });
        }
        instRef.current = undefined;
      };
    }, []);
  }, "lmhusQ/sZj/2davx5TlDqNKanvQ=");
};
/** LifeCycle */
var useDidHide = createTaroHook('componentDidHide');
var useDidShow = createTaroHook('componentDidShow');
/** App */
var useError = createTaroHook('onError');
var useUnhandledRejection = createTaroHook('onUnhandledRejection');
var useLaunch = createTaroHook('onLaunch');
var usePageNotFound = createTaroHook('onPageNotFound');
/** Page */
var useLoad = createTaroHook('onLoad');
var usePageScroll = createTaroHook('onPageScroll');
var usePullDownRefresh = createTaroHook('onPullDownRefresh');
var usePullIntercept = createTaroHook('onPullIntercept');
var useReachBottom = createTaroHook('onReachBottom');
var useResize = createTaroHook('onResize');
var useUnload = createTaroHook('onUnload');
/** Mini-Program */
var useAddToFavorites = createTaroHook('onAddToFavorites');
var useOptionMenuClick = createTaroHook('onOptionMenuClick');
var useKeyboardHeight = createTaroHook('onKeyboardHeight');
var useSaveExitState = createTaroHook('onSaveExitState');
var useShareAppMessage = createTaroHook('onShareAppMessage');
var useShareTimeline = createTaroHook('onShareTimeline');
var useTitleClick = createTaroHook('onTitleClick');
/** Router */
var useReady = createTaroHook('onReady');
var useRouter = function useRouter() {
  _s2();
  var dynamic = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : false;
  var React = reactMeta.R;
  return dynamic ? current/* Current */.E.router : React.useMemo(function () {
    return current/* Current */.E.router;
  }, []);
};
_s2(useRouter, "nwk+m61qLgjDVUp4IGV/072DDN4=");
var useTabItemTap = createTaroHook('onTabItemTap');
var useScope = function useScope() {
  return undefined;
};
var taroHooks = /*#__PURE__*/Object.freeze({
  __proto__: null,
  useAddToFavorites: useAddToFavorites,
  useDidHide: useDidHide,
  useDidShow: useDidShow,
  useError: useError,
  useKeyboardHeight: useKeyboardHeight,
  useLaunch: useLaunch,
  useLoad: useLoad,
  useOptionMenuClick: useOptionMenuClick,
  usePageNotFound: usePageNotFound,
  usePageScroll: usePageScroll,
  usePullDownRefresh: usePullDownRefresh,
  usePullIntercept: usePullIntercept,
  useReachBottom: useReachBottom,
  useReady: useReady,
  useResize: useResize,
  useRouter: useRouter,
  useSaveExitState: useSaveExitState,
  useScope: useScope,
  useShareAppMessage: useShareAppMessage,
  useShareTimeline: useShareTimeline,
  useTabItemTap: useTabItemTap,
  useTitleClick: useTitleClick,
  useUnhandledRejection: useUnhandledRejection,
  useUnload: useUnload
});
var h$1;
var ReactDOM$1;
var Fragment;
var pageKeyId = (0,dist_utils/* incrementId */.F$)();
function setReconciler(ReactDOM) {
  runtime_hooks/* hooks */.JL.tap('getLifecycle', function (instance, lifecycle) {
    lifecycle = lifecycle.replace(/^on(Show|Hide)$/, 'componentDid$1');
    return instance[lifecycle];
  });
  runtime_hooks/* hooks */.JL.tap('modifyMpEvent', function (event) {
    // Note: ohos 上事件没有设置 type 类型 setter 方法导致报错
    Object.defineProperty(event, 'type', {
      value: event.type.replace(/-/g, '')
    });
  });
  runtime_hooks/* hooks */.JL.tap('batchedEventUpdates', function (cb) {
    ReactDOM === null || ReactDOM === void 0 ? void 0 : ReactDOM.unstable_batchedUpdates(cb);
  });
  runtime_hooks/* hooks */.JL.tap('mergePageInstance', function (prev, next) {
    if (!prev || !next) return;
    // 子组件使用 lifecycle hooks 注册了生命周期后，会存在 prev，里面是注册的生命周期回调。
    // prev 使用 Object.create(null) 创建，H5 的 fast-refresh 可能也会导致存在 prev，要排除这些意外产生的 prev
    if ('constructor' in prev) return;
    Object.keys(prev).forEach(function (item) {
      var prevList = prev[item];
      var nextList = ensureIsArray(next[item]);
      next[item] = nextList.concat(prevList);
    });
  });
  if (true) {
    runtime_hooks/* hooks */.JL.tap('createPullDownComponent', function (el, _, R, customWrapper) {
      var isReactComponent = isClassComponent(R, el);
      return R.forwardRef(function (props, ref) {
        var newProps = Object.assign({}, props);
        var refs = isReactComponent ? {
          ref: ref
        } : {
          forwardedRef: ref,
          // 兼容 react-redux 7.20.1+
          reactReduxForwardedRef: ref
        };
        return h$1(customWrapper || 'taro-pull-to-refresh-core', null, h$1(el, Object.assign(Object.assign({}, newProps), refs)));
      });
    });
    runtime_hooks/* hooks */.JL.tap('getDOMNode', function (inst) {
      // 由于react 18移除了ReactDOM.findDOMNode方法，修复H5端 Taro.createSelectorQuery设置in(scope)时，报错问题
      // https://zh-hans.react.dev/reference/react-dom/findDOMNode
      if (!inst) {
        return taroDocumentProvider;
      } else if (inst instanceof HTMLElement) {
        return inst;
      } else if (inst.$taroPath) {
        var el = taroDocumentProvider.getElementById(inst.$taroPath);
        return el !== null && el !== void 0 ? el : taroDocumentProvider;
      }
    });
  }
}
function connectReactPage(R, id) {
  return function (Page) {
    // eslint-disable-next-line dot-notation
    var isReactComponent = isClassComponent(R, Page);
    var inject = function inject(node) {
      return node && (0,common/* injectPageInstance */.wT)(node, id);
    };
    var refs = isReactComponent ? {
      ref: inject
    } : {
      forwardedRef: inject,
      // 兼容 react-redux 7.20.1+
      reactReduxForwardedRef: inject
    };
    if (reactMeta.PageContext === utils/* EMPTY_OBJ */.MZ) {
      reactMeta.PageContext = R.createContext('');
    }
    return /*#__PURE__*/function (_R$Component) {
      function PageWrapper() {
        var _this;
        (0,classCallCheck/* default */.A)(this, PageWrapper);
        _this = (0,callSuper/* default */.A)(this, PageWrapper, arguments);
        _this.state = {
          hasError: false
        };
        return _this;
      }
      (0,inherits/* default */.A)(PageWrapper, _R$Component);
      return (0,createClass/* default */.A)(PageWrapper, [{
        key: "componentDidCatch",
        value:
        // React 16 uncaught error 会导致整个应用 crash，
        // 目前把错误缩小到页面
        function componentDidCatch(error, info) {
          if (false) {}
        }
      }, {
        key: "render",
        value: function render() {
          var children = this.state.hasError ? [] : h$1(reactMeta.PageContext.Provider, {
            value: id
          }, h$1(Page, Object.assign(Object.assign({}, this.props), refs)));
          if (true) {
            return h$1('div', {
              id: id,
              className: 'taro_page'
            }, children);
          } else {}
        }
      }], [{
        key: "getDerivedStateFromError",
        value: function getDerivedStateFromError(error) {
          var _a, _b;
          (_b = (_a = current/* Current */.E.app) === null || _a === void 0 ? void 0 : _a.onError) === null || _b === void 0 ? void 0 : _b.call(_a, error.message + error.stack);
          return {
            hasError: true
          };
        }
      }]);
    }(R.Component);
  };
}
/**
 * 桥接小程序 App 构造器和 React 渲染流程
 * @param App 用户编写的入口组件
 * @param react 框架
 * @param dom 框架渲染器
 * @param config 入口组件配置 app.config.js 的内容
 * @returns 传递给 App 构造器的对象 obj ：App(obj)
 */
function createReactApp(App, react, dom, config) {
  if (false) {}
  reactMeta.R = react;
  h$1 = react.createElement;
  ReactDOM$1 = dom;
  Fragment = react.Fragment;
  var appInstanceRef = react.createRef();
  var isReactComponent = isClassComponent(react, App);
  var appWrapper;
  var appWrapperResolver;
  var appWrapperPromise = new Promise(function (resolve) {
    return appWrapperResolver = resolve;
  });
  setReconciler(ReactDOM$1);
  function getAppInstance() {
    return appInstanceRef.current;
  }
  function waitAppWrapper(cb) {
    /**
     * 当同个事件触发多次时，waitAppWrapper 会出现同步和异步任务的执行顺序问题，
     * 导致某些场景下 onShow 会优于 onLaunch 执行
     */
    appWrapperPromise.then(function () {
      return cb();
    });
    // appWrapper ? cb() : appWrapperPromise.then(() => cb())
  }
  function renderReactRoot() {
    var _a, _b;
    var appId = (config === null || config === void 0 ? void 0 : config.appId) || 'app';
    var container = taroDocumentProvider.getElementById(appId);
    if (container == null) {
      var appContainer = taroDocumentProvider.getElementById(constants/* CONTAINER */.MR);
      container = taroDocumentProvider.createElement(appId);
      container.id = appId;
      appContainer === null || appContainer === void 0 ? void 0 : appContainer.appendChild(container);
    }
    if ((react.version || '').startsWith('18')) {
      var root = ReactDOM$1.createRoot(container);
      (_a = root.render) === null || _a === void 0 ? void 0 : _a.call(root, h$1(AppWrapper));
    } else {
      // eslint-disable-next-line react/no-deprecated
      (_b = ReactDOM$1.render) === null || _b === void 0 ? void 0 : _b.call(ReactDOM$1, h$1(AppWrapper), container);
    }
  }
  var AppWrapper = /*#__PURE__*/function (_react$Component) {
    function AppWrapper(props) {
      var _this2;
      (0,classCallCheck/* default */.A)(this, AppWrapper);
      _this2 = (0,callSuper/* default */.A)(this, AppWrapper, [props]);
      // run createElement() inside the render function to make sure that owner is right
      _this2.pages = [];
      _this2.elements = [];
      appWrapper = _this2;
      appWrapperResolver(_this2);
      return _this2;
    }
    (0,inherits/* default */.A)(AppWrapper, _react$Component);
    return (0,createClass/* default */.A)(AppWrapper, [{
      key: "mount",
      value: function mount(pageComponent, id, cb) {
        var pageWrapper = connectReactPage(react, id)(pageComponent);
        var key = id + pageKeyId();
        var page = function page() {
          return h$1(pageWrapper, {
            key: key,
            tid: id
          });
        };
        this.pages.push(page);
        this.forceUpdate(function () {
          perf/* perf */.k.stop(constants/* PAGE_INIT */.zP);
          return cb.apply(void 0, arguments);
        });
      }
    }, {
      key: "unmount",
      value: function unmount(id, cb) {
        var elements = this.elements;
        var idx = elements.findIndex(function (item) {
          return item.props.tid === id;
        });
        elements.splice(idx, 1);
        this.forceUpdate(cb);
      }
    }, {
      key: "render",
      value: function render() {
        var pages = this.pages,
          elements = this.elements;
        while (pages.length > 0) {
          var page = pages.pop();
          elements.push(page());
        }
        var props = null;
        if (isReactComponent) {
          props = {
            ref: appInstanceRef
          };
        }
        return h$1(App, props,  true ? h$1(Fragment !== null && Fragment !== void 0 ? Fragment : 'div', null, elements.slice()) : 0);
      }
    }]);
  }(react.Component);
  if (false) {}
  var _hooks$call$app = (0,slicedToArray/* default */.A)(runtime_hooks/* hooks */.JL.call('getMiniLifecycleImpl').app, 3),
    ONLAUNCH = _hooks$call$app[0],
    ONSHOW = _hooks$call$app[1],
    ONHIDE = _hooks$call$app[2];
  var appObj = Object.create({
    render: function render(cb) {
      appWrapper.forceUpdate(cb);
    },
    mount: function mount(component, id, cb) {
      if (appWrapper) {
        appWrapper.mount(component, id, cb);
      } else {
        appWrapperPromise.then(function (appWrapper) {
          return appWrapper.mount(component, id, cb);
        });
      }
    },
    unmount: function unmount(id, cb) {
      if (appWrapper) {
        appWrapper.unmount(id, cb);
      } else {
        appWrapperPromise.then(function (appWrapper) {
          return appWrapper.unmount(id, cb);
        });
      }
    }
  }, (0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)({
    config: setDefaultDescriptor({
      configurable: true,
      value: config
    })
  }, ONLAUNCH, setDefaultDescriptor({
    value: function value(options) {
      var _this3 = this;
      setRouterParams(options);
      if (true) {
        // 由于 H5 路由初始化的时候会清除 app 下的 dom 元素，所以需要在路由初始化后执行 render
        renderReactRoot();
      }
      var onLaunch = function onLaunch() {
        var _a;
        // 用户编写的入口组件实例
        var app = getAppInstance();
        _this3.$app = app;
        if (app) {
          // 把 App Class 上挂载的额外属性同步到全局 app 对象中
          if (app.taroGlobalData) {
            var globalData = app.taroGlobalData;
            var keys = Object.keys(globalData);
            var descriptors = Object.getOwnPropertyDescriptors(globalData);
            keys.forEach(function (key) {
              Object.defineProperty(_this3, key, {
                configurable: true,
                enumerable: true,
                get: function get() {
                  return globalData[key];
                },
                set: function set(value) {
                  globalData[key] = value;
                }
              });
            });
            Object.defineProperties(_this3, descriptors);
          }
          (_a = app.onLaunch) === null || _a === void 0 ? void 0 : _a.call(app, options);
        }
        triggerAppHook('onLaunch', options);
      };
      waitAppWrapper(onLaunch);
    }
  })), ONSHOW, setDefaultDescriptor({
    value: function value(options) {
      setRouterParams(options);
      var onShow = function onShow() {
        var _a;
        /**
        * trigger lifecycle
        */
        var app = getAppInstance();
        // class component, componentDidShow
        (_a = app === null || app === void 0 ? void 0 : app.componentDidShow) === null || _a === void 0 ? void 0 : _a.call(app, options);
        // functional component, useDidShow
        triggerAppHook('onShow', options);
      };
      waitAppWrapper(onShow);
    }
  })), ONHIDE, setDefaultDescriptor({
    value: function value() {
      var onHide = function onHide() {
        var _a;
        /**
         * trigger lifecycle
         */
        var app = getAppInstance();
        // class component, componentDidHide
        (_a = app === null || app === void 0 ? void 0 : app.componentDidHide) === null || _a === void 0 ? void 0 : _a.call(app);
        // functional component, useDidHide
        triggerAppHook('onHide');
      };
      waitAppWrapper(onHide);
    }
  })), "onError", setDefaultDescriptor({
    value: function value(error) {
      var onError = function onError() {
        var _a;
        var app = getAppInstance();
        (_a = app === null || app === void 0 ? void 0 : app.onError) === null || _a === void 0 ? void 0 : _a.call(app, error);
        triggerAppHook('onError', error);
        if (false) {}
      };
      waitAppWrapper(onError);
    }
  })), "onUnhandledRejection", setDefaultDescriptor({
    value: function value(res) {
      var onUnhandledRejection = function onUnhandledRejection() {
        var _a;
        var app = getAppInstance();
        (_a = app === null || app === void 0 ? void 0 : app.onUnhandledRejection) === null || _a === void 0 ? void 0 : _a.call(app, res);
        triggerAppHook('onUnhandledRejection', res);
      };
      waitAppWrapper(onUnhandledRejection);
    }
  })), "onPageNotFound", setDefaultDescriptor({
    value: function value(res) {
      var onPageNotFound = function onPageNotFound() {
        var _a;
        var app = getAppInstance();
        (_a = app === null || app === void 0 ? void 0 : app.onPageNotFound) === null || _a === void 0 ? void 0 : _a.call(app, res);
        triggerAppHook('onPageNotFound', res);
      };
      waitAppWrapper(onPageNotFound);
    }
  })));
  function triggerAppHook(lifecycle) {
    for (var _len = arguments.length, option = new Array(_len > 1 ? _len - 1 : 0), _key = 1; _key < _len; _key++) {
      option[_key - 1] = arguments[_key];
    }
    var instance = (0,common/* getPageInstance */.zk)(HOOKS_APP_ID);
    if (instance) {
      var app = getAppInstance();
      var func = runtime_hooks/* hooks */.JL.call('getLifecycle', instance, lifecycle);
      if (Array.isArray(func)) {
        func.forEach(function (cb) {
          return cb.apply(app, option);
        });
      }
    }
  }
  current/* Current */.E.app = appObj;
  return appObj;
}
var getNativeCompId = (0,dist_utils/* incrementId */.F$)();
var h;
var ReactDOM;
var nativeComponentApp;
function initNativeComponentEntry(params) {
  var _a;
  var R = params.R,
    ReactDOM = params.ReactDOM,
    cb = params.cb,
    _params$isDefaultEntr = params.isDefaultEntryDom,
    isDefaultEntryDom = _params$isDefaultEntr === void 0 ? true : _params$isDefaultEntr;
  var NativeComponentWrapper = /*#__PURE__*/function (_R$Component2) {
    function NativeComponentWrapper() {
      var _this4;
      _classCallCheck(this, NativeComponentWrapper);
      _this4 = _callSuper(this, NativeComponentWrapper, arguments);
      _this4.root = R.createRef();
      _this4.ctx = _this4.props.getCtx();
      return _this4;
    }
    _inherits(NativeComponentWrapper, _R$Component2);
    return _createClass(NativeComponentWrapper, [{
      key: "componentDidMount",
      value: function componentDidMount() {
        this.ctx.component = this;
        var rootElement = this.root.current;
        rootElement.ctx = this.ctx;
        rootElement.performUpdate(true);
      }
    }, {
      key: "render",
      value: function render() {
        return h('root', {
          ref: this.root,
          id: this.props.compId
        }, this.props.renderComponent(this.ctx));
      }
    }]);
  }(R.Component);
  var Entry = /*#__PURE__*/function (_R$Component3) {
    function Entry() {
      var _this5;
      _classCallCheck(this, Entry);
      _this5 = _callSuper(this, Entry, arguments);
      _this5.state = {
        components: []
      };
      return _this5;
    }
    _inherits(Entry, _R$Component3);
    return _createClass(Entry, [{
      key: "componentDidMount",
      value: function componentDidMount() {
        if (isDefaultEntryDom) {
          Current.app = this;
        } else {
          nativeComponentApp = this;
        }
        cb && cb();
      }
    }, {
      key: "mount",
      value: function mount(Component, compId, getCtx, cb) {
        var isReactComponent = isClassComponent(R, Component);
        var inject = function inject(node) {
          return node && injectPageInstance(node, compId);
        };
        var refs = isReactComponent ? {
          ref: inject
        } : {
          forwardedRef: inject,
          reactReduxForwardedRef: inject
        };
        if (reactMeta.PageContext === EMPTY_OBJ) {
          reactMeta.PageContext = R.createContext('');
        }
        var item = {
          compId: compId,
          element: h(NativeComponentWrapper, {
            key: compId,
            compId: compId,
            getCtx: getCtx,
            renderComponent: function renderComponent(ctx) {
              return h(reactMeta.PageContext.Provider, {
                value: compId
              }, h(Component, Object.assign(Object.assign(Object.assign({}, (ctx.data || (ctx.data = {})).props), refs), {
                $scope: ctx
              })));
            }
          })
        };
        this.setState({
          components: [].concat(_toConsumableArray(this.state.components), [item])
        }, function () {
          return cb && cb();
        });
      }
    }, {
      key: "unmount",
      value: function unmount(compId, cb) {
        var components = this.state.components;
        var index = components.findIndex(function (item) {
          return item.compId === compId;
        });
        var next = [].concat(_toConsumableArray(components.slice(0, index)), _toConsumableArray(components.slice(index + 1)));
        this.setState({
          components: next
        }, function () {
          removePageInstance(compId);
          cb && cb();
        });
      }
    }, {
      key: "render",
      value: function render() {
        var components = this.state.components;
        return components.map(function (_ref) {
          var element = _ref.element;
          return element;
        });
      }
    }]);
  }(R.Component);
  setReconciler(ReactDOM);
  var app = document.getElementById('app');
  if (!isDefaultEntryDom && !nativeComponentApp) {
    // create
    var nativeApp = document.createElement('nativeComponent');
    // insert
    (_a = app === null || app === void 0 ? void 0 : app.parentNode) === null || _a === void 0 ? void 0 : _a.appendChild(nativeApp);
    app = nativeApp;
  }
  // eslint-disable-next-line react/no-deprecated
  ReactDOM.render(h(Entry, {}), app);
}
function createNativePageConfig(Component, pageName, data, react, reactDOM, pageConfig) {
  reactMeta.R = react;
  h = react.createElement;
  ReactDOM = reactDOM;
  setReconciler(ReactDOM);
  var _hooks$call$page = _slicedToArray(hooks.call('getMiniLifecycleImpl').page, 7),
    ONLOAD = _hooks$call$page[0],
    ONUNLOAD = _hooks$call$page[1],
    ONREADY = _hooks$call$page[2],
    ONSHOW = _hooks$call$page[3],
    ONHIDE = _hooks$call$page[4],
    LIFECYCLES = _hooks$call$page[5],
    SIDE_EFFECT_LIFECYCLES = _hooks$call$page[6];
  var unmounting = false;
  var prepareMountList = [];
  var pageElement = null;
  var loadResolver;
  var hasLoaded;
  var id = pageName !== null && pageName !== void 0 ? pageName : "taro_page_".concat(getNativeCompId());
  function setCurrentRouter(page) {
    var router = page.route || page.__route__ || page.$taroPath;
    Current.router = {
      params: page.$taroParams,
      path: addLeadingSlash(router),
      $taroPath: page.$taroPath,
      onReady: getOnReadyEventKey(id),
      onShow: getOnShowEventKey(id),
      onHide: getOnHideEventKey(id)
    };
    if (!isUndefined(page.exitState)) {
      Current.router.exitState = page.exitState;
    }
  }
  var pageObj = _defineProperty(_defineProperty(_defineProperty(_defineProperty(_defineProperty({
    options: pageConfig
  }, ONLOAD, function () {
    var _this6 = this;
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var cb = arguments.length > 1 ? arguments[1] : undefined;
    hasLoaded = new Promise(function (resolve) {
      loadResolver = resolve;
    });
    Current.page = this;
    this.config = pageConfig || {};
    // this.$taroPath 是页面唯一标识
    var uniqueOptions = Object.assign({}, options, {
      $taroTimestamp: Date.now()
    });
    var $taroPath = this.$taroPath = getPath(id, uniqueOptions);
    // this.$taroParams 作为暴露给开发者的页面参数对象，可以被随意修改
    if (this.$taroParams == null) {
      this.$taroParams = uniqueOptions;
    }
    setCurrentRouter(this);
    window.trigger(CONTEXT_ACTIONS.INIT, $taroPath);
    var mountCallback = function mountCallback() {
      pageElement = document.getElementById($taroPath);
      ensure(pageElement !== null, '没有找到页面实例。');
      safeExecute($taroPath, ONLOAD, _this6.$taroParams);
      loadResolver();
      pageElement.ctx = _this6;
      pageElement.performUpdate(true, cb);
    };
    var mount = function mount() {
      if (!Current.app) {
        initNativeComponentEntry({
          R: react,
          ReactDOM: ReactDOM,
          cb: function cb() {
            Current.app.mount(Component, $taroPath, function () {
              return _this6;
            }, mountCallback);
          }
        });
      } else {
        Current.app.mount(Component, $taroPath, function () {
          return _this6;
        }, mountCallback);
      }
    };
    if (unmounting) {
      prepareMountList.push(mount);
    } else {
      mount();
    }
  }), ONUNLOAD, function () {
    var $taroPath = this.$taroPath;
    // 销毁当前页面的上下文信息
    window.trigger(CONTEXT_ACTIONS.DESTROY, $taroPath);
    // 触发onUnload生命周期
    safeExecute($taroPath, ONUNLOAD);
    resetCurrent();
    unmounting = true;
    Current.app.unmount($taroPath, function () {
      unmounting = false;
      removePageInstance($taroPath);
      if (pageElement) {
        pageElement.ctx = null;
        pageElement = null;
      }
      if (prepareMountList.length) {
        prepareMountList.forEach(function (fn) {
          return fn();
        });
        prepareMountList = [];
      }
    });
  }), ONREADY, function () {
    var _this7 = this;
    hasLoaded.then(function () {
      // 触发生命周期
      safeExecute(_this7.$taroPath, ON_READY);
      // 通过事件触发子组件的生命周期
      requestAnimationFrame(function () {
        return eventCenter.trigger(getOnReadyEventKey(id));
      });
      _this7.onReady.called = true;
    });
  }), ONSHOW, function () {
    var _this8 = this;
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    hasLoaded.then(function () {
      // 设置 Current 的 page 和 router
      Current.page = _this8;
      setCurrentRouter(_this8);
      // 恢复上下文信息
      window.trigger(CONTEXT_ACTIONS.RECOVER, _this8.$taroPath);
      // 触发生命周期
      safeExecute(_this8.$taroPath, ON_SHOW, options);
      // 通过事件触发子组件的生命周期
      requestAnimationFrame(function () {
        return eventCenter.trigger(getOnShowEventKey(id));
      });
    });
  }), ONHIDE, function () {
    // 缓存当前页面上下文信息
    window.trigger(CONTEXT_ACTIONS.RESTORE, this.$taroPath);
    // 设置 Current 的 page 和 router
    if (Current.page === this) {
      Current.page = null;
      Current.router = null;
    }
    // 触发生命周期
    safeExecute(this.$taroPath, ON_HIDE);
    // 通过事件触发子组件的生命周期
    eventCenter.trigger(getOnHideEventKey(id));
  });
  function resetCurrent() {
    // 小程序插件页面卸载之后返回到宿主页面时，需重置Current页面和路由。否则引发插件组件二次加载异常 fix:#11991
    Current.page = null;
    Current.router = null;
  }
  LIFECYCLES.forEach(function (lifecycle) {
    pageObj[lifecycle] = function () {
      return _callSpread(safeExecute, void 0, [this.$taroPath, lifecycle].concat(Array.prototype.slice.call(arguments)));
    };
  });
  // onShareAppMessage 和 onShareTimeline 一样，会影响小程序右上方按钮的选项，因此不能默认注册。
  SIDE_EFFECT_LIFECYCLES.forEach(function (lifecycle) {
    var _a;
    if (Component[lifecycle] || ((_a = Component.prototype) === null || _a === void 0 ? void 0 : _a[lifecycle]) || Component[lifecycle.replace(/^on/, 'enable')]) {
      pageObj[lifecycle] = function () {
        var _a;
        for (var _len2 = arguments.length, args = new Array(_len2), _key2 = 0; _key2 < _len2; _key2++) {
          args[_key2] = arguments[_key2];
        }
        var target = (_a = args[0]) === null || _a === void 0 ? void 0 : _a.target;
        if (target === null || target === void 0 ? void 0 : target.id) {
          var _id = target.id;
          var element = document.getElementById(_id);
          if (element) {
            target.dataset = element.dataset;
          }
        }
        return _callSpread(safeExecute, void 0, [this.$taroPath, lifecycle].concat(args));
      };
    }
  });
  pageObj.eh = eventHandler;
  if (!isUndefined(data)) {
    pageObj.data = data;
  }
  hooks.call('modifyPageObject', pageObj);
  return pageObj;
}
function createH5NativeComponentConfig(Component, react, reactDOM) {
  reactMeta.R = react;
  h = react.createElement;
  ReactDOM = reactDOM;
  setReconciler(ReactDOM);
  return Component;
}
function createNativeComponentConfig(Component, react, reactDOM, componentConfig) {
  var _a, _b;
  reactMeta.R = react;
  h = react.createElement;
  ReactDOM = reactDOM;
  setReconciler(ReactDOM);
  var isNewBlended = componentConfig.isNewBlended;
  var componentObj = {
    options: componentConfig,
    properties: {
      props: {
        type: null,
        value: null,
        observer: function observer(_newVal, oldVal) {
          var _a, _b, _c, _d;
          if (false) { var inst; }
          oldVal && ((_d = this.component) === null || _d === void 0 ? void 0 : _d.forceUpdate());
        }
      }
    },
    created: function created() {
      var _a, _b;
      if (false) { var inst; }
      var app = isNewBlended ? nativeComponentApp : Current.app;
      if (!app) {
        initNativeComponentEntry({
          R: react,
          ReactDOM: ReactDOM,
          isDefaultEntryDom: !isNewBlended
        });
      }
    },
    attached: function attached() {
      var _this9 = this;
      var compId = this.compId = getNativeCompId();
      setCurrent(compId);
      this.config = componentConfig;
      var app = isNewBlended ? nativeComponentApp : Current.app;
      app.mount(Component, compId, function () {
        return _this9;
      }, function () {
        var instance = getPageInstance(compId);
        if (instance && instance.node) {
          var el = document.getElementById(instance.node.uid);
          if (el) {
            el.ctx = _this9;
          }
        }
      });
    },
    ready: function ready() {
      safeExecute(this.compId, 'onReady');
    },
    detached: function detached() {
      resetCurrent();
      var app = isNewBlended ? nativeComponentApp : Current.app;
      app.unmount(this.compId);
    },
    pageLifetimes: {
      show: function show(options) {
        safeExecute(this.compId, 'onShow', options);
      },
      hide: function hide() {
        safeExecute(this.compId, 'onHide');
      }
    },
    methods: {
      eh: eventHandler,
      onLoad: function onLoad(options) {
        safeExecute(this.compId, 'onLoad', options);
      },
      onUnload: function onUnload() {
        safeExecute(this.compId, 'onUnload');
      }
    }
  };
  function resetCurrent() {
    // 小程序插件页面卸载之后返回到宿主页面时，需重置Current页面和路由。否则引发插件组件二次加载异常 fix:#11991
    Current.page = null;
    Current.router = null;
  }
  // onShareAppMessage 和 onShareTimeline 一样，会影响小程序右上方按钮的选项，因此不能默认注册。
  if (Component.onShareAppMessage || ((_a = Component.prototype) === null || _a === void 0 ? void 0 : _a.onShareAppMessage) || Component.enableShareAppMessage) {
    componentObj.methods.onShareAppMessage = function (options) {
      var target = options === null || options === void 0 ? void 0 : options.target;
      if (target) {
        var id = target.id;
        var element = document.getElementById(id);
        if (element) {
          target.dataset = element.dataset;
        }
      }
      return safeExecute(this.compId, 'onShareAppMessage', options);
    };
  }
  if (Component.onShareTimeline || ((_b = Component.prototype) === null || _b === void 0 ? void 0 : _b.onShareTimeline) || Component.enableShareTimeline) {
    componentObj.methods.onShareTimeline = function () {
      return safeExecute(this.compId, 'onShareTimeline');
    };
  }
  if (false) {}
  return componentObj;
}
function setCurrent(compId) {
  if (!getCurrentPages || typeof getCurrentPages !== 'function') return;
  var pages = getCurrentPages();
  var currentPage = pages[pages.length - 1];
  if (Current.page === currentPage) return;
  Current.page = currentPage;
  var route = currentPage.route || currentPage.__route__;
  var router = {
    params: currentPage.options || {},
    path: addLeadingSlash(route),
    $taroPath: compId,
    onReady: '',
    onHide: '',
    onShow: ''
  };
  Current.router = router;
  if (!currentPage.options) {
    // 例如在微信小程序中，页面 options 的设置时机比组件 attached 慢
    Object.defineProperty(currentPage, 'options', {
      enumerable: true,
      configurable: true,
      get: function get() {
        return this._optionsValue;
      },
      set: function set(value) {
        router.params = value;
        this._optionsValue = value;
      }
    });
  }
}
runtime_hooks/* hooks */.JL.tap('initNativeApi', function (taro) {
  for (var hook in taroHooks) {
    taro[hook] = taroHooks[hook];
  }
});
if (false) { var oldDiffedHook, oldVNodeHook, options; }


/***/ }),

/***/ 1077:
/***/ (function(__unused_webpack_module, __unused_webpack___webpack_exports__, __webpack_require__) {

/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_defineProperty_js__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(4467);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(9831);
/* harmony import */ var _tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(1878);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9517);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(8920);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(9340);




function genAttrMapFnFromDir(dir) {
  var fn = function fn(key, value) {
    var lowerKey = key.toLowerCase();
    if (lowerKey in dir) {
      var res = dir[lowerKey];
      if ((0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(res)) {
        key = res;
      } else {
        key = res[0];
        value = res[1][value] || value;
      }
    }
    return [key, value];
  };
  return fn;
}
var inlineElements = new Set(["i", "abbr", "select", "acronym", "small", "bdi", "kbd", "strong", "big", "sub", "sup", "br", "mark", "meter", "template", "cite", "object", "time", "code", "output", "u", "data", "picture", "tt", "datalist", "var", "dfn", "del", "q", "em", "s", "embed", "samp", "b"]);
var blockElements = new Set(["body", "svg", "address", "fieldset", "li", "span", "article", "figcaption", "main", "aside", "figure", "nav", "blockquote", "footer", "ol", "details", "p", "dialog", "h1", "h2", "h3", "h4", "h5", "h6", "pre", "dd", "header", "section", "div", "hgroup", "table", "dl", "hr", "ul", "dt", "view", "view-block"]);
var specialElements = new Map([['slot', 'slot'], ['form', 'form'], ['iframe', 'web-view'], ['img', 'image'], ['audio', 'audio'], ['video', 'video'], ['canvas', 'canvas'], ['a', {
  mapName: function mapName(props) {
    if (props.as && (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(props.as)) return props.as.toLowerCase();
    return !props.href || /^javascript/.test(props.href) ? 'view' : 'navigator';
  },
  mapNameCondition: ['href'],
  mapAttr: genAttrMapFnFromDir({
    href: 'url',
    target: ['openType', {
      _blank: 'navigate',
      _self: 'redirect'
    }]
  })
}], ['input', {
  mapName: function mapName(props) {
    if (props.type === 'checkbox') {
      return 'checkbox';
    } else if (props.type === 'radio') {
      return 'radio';
    }
    return 'input';
  },
  mapNameCondition: ['type'],
  mapAttr: function mapAttr(key, value, props) {
    var htmlKey = key.toLowerCase();
    if (htmlKey === 'autofocus') {
      key = 'focus';
    } else if (htmlKey === 'readonly') {
      if (props.disabled === true) {
        value = true;
      }
      key = 'disabled';
    } else if (htmlKey === 'type') {
      if (value === 'password') {
        key = 'password';
        value = true;
      } else if (value === 'tel') {
        value = 'number';
      }
    } else if (htmlKey === 'maxlength') {
      key = 'maxlength';
    }
    return [key, value];
  }
}], ['label', {
  mapName: 'label',
  mapAttr: genAttrMapFnFromDir({
    htmlfor: 'for'
  })
}], ['textarea', {
  mapName: 'textarea',
  mapAttr: genAttrMapFnFromDir({
    autofocus: 'focus',
    readonly: 'disabled',
    maxlength: 'maxlength'
  })
}], ['progress', {
  mapName: 'progress',
  mapAttr: function mapAttr(key, value, props) {
    if (key === 'value') {
      var max = props.max || 1;
      key = 'percent';
      value = Math.round(value / max * 100);
    }
    return [key, value];
  }
}], ['button', {
  mapName: 'button',
  mapAttr: function mapAttr(key, value) {
    if (key === 'type' && (value === 'submit' || value === 'reset')) {
      key = 'formType';
    }
    return [key, value];
  }
}]]);
function isHtmlTags(nodeName) {
  if (inlineElements.has(nodeName) || blockElements.has(nodeName) || specialElements.has(nodeName)) {
    return true;
  }
  return false;
}
function getMappedType(nodeName, rawProps, node) {
  if (inlineElements.has(nodeName)) {
    return 'text';
  } else if (specialElements.has(nodeName)) {
    var mapping = specialElements.get(nodeName);
    if ((0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(mapping)) {
      return mapping;
    }
    var mapName = mapping.mapName;
    return (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isFunction */ .Tn)(mapName) ? mapName(rawProps) : mapName;
  } else {
    // fix #15326
    if (false) {}
    if (node) {
      var props = node.props;
      for (var prop in props) {
        var propInCamelCase = (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .toCamelCase */ .Cb)(prop);
        if (propInCamelCase === 'catchMove' && props[prop] !== false) {
          return 'catch-view';
        }
      }
    }
    if (!node) {
      return 'view';
    }
    if (node.isOnlyClickBinded() && !(0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(node)) {
      return 'click-view';
    } else if (node.isAnyEventBinded()) {
      return 'view';
    } else if ((0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(node)) {
      return 'static-view';
    } else {
      return 'pure-view';
    }
  }
}
function getAttrMapFn(nodeName) {
  var mapping = specialElements.get(nodeName);
  if (!(0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(mapping)) {
    return mapping === null || mapping === void 0 ? void 0 : mapping.mapAttr;
  }
}
function getMapNameByCondition(nodeName, attr, props) {
  var mapping = specialElements.get(nodeName);
  if (!mapping || (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(mapping)) return;
  var mapName = mapping.mapName,
    mapNameCondition = mapping.mapNameCondition;
  if (!mapNameCondition) return;
  if (mapNameCondition.indexOf(attr) > -1 && !(0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .isString */ .Kg)(mapName)) {
    return mapName(props);
  }
}
function mapNameByContion(nodeName, key, element, componentsAlias) {
  var mapName = getMapNameByCondition(nodeName, key, element.props);
  if (mapName) {
    var mapNameAlias = componentsAlias[mapName]._num;
    element.enqueueUpdate({
      path: "".concat(element._path, ".", "nn" /* Shortcuts.NodeName */),
      value: mapNameAlias
    });
  }
}
function ensureHtmlClass(tagName) {
  var className = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  var classList = className.split(' ');
  var htmlClass = "h5-".concat(tagName);
  if (classList.indexOf(htmlClass) === -1) {
    classList.unshift(htmlClass);
  }
  return classList.join(' ');
}
function ensureRect(props) {
  var style = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  var cssText = style;
  var width = props.width,
    height = props.height;
  if (width) {
    cssText = "width: ".concat(width, ";").concat(cssText);
  }
  if (height) {
    cssText = "height: ".concat(height, ";").concat(cssText);
  }
  return cssText;
}
function defineMappedProp(obj, propName, mapName) {
  Object.defineProperty(obj, propName, {
    enumerable: true,
    configurable: true,
    get: function get() {
      return obj[mapName];
    },
    set: function set(val) {
      obj[mapName] = val;
    }
  });
}
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifyHydrateData', function (data, node) {
  var nodeName = data["nn" /* Shortcuts.NodeName */];
  if (!isHtmlTags(nodeName)) return;
   false && 0;
  // map nodeName
  data["nn" /* Shortcuts.NodeName */] = getMappedType(nodeName, data, node);
  // map attr Key/Value
  var attrMapFn = getAttrMapFn(nodeName);
  if (attrMapFn) {
    for (var key in data) {
      var value = data[key];
      var _attrMapFn = attrMapFn(key, value, data),
        _attrMapFn2 = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(_attrMapFn, 2),
        mapKey = _attrMapFn2[0],
        mapValue = _attrMapFn2[1];
      if (key !== mapKey) {
        delete data[key];
        data[mapKey] = mapValue;
      } else if (value !== mapValue) {
        data[key] = mapValue;
      }
    }
  }
  if (nodeName === 'br') {
    data["cn" /* Shortcuts.Childnodes */] = [(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_defineProperty_js__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A)((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_defineProperty_js__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A)({}, "nn" /* Shortcuts.NodeName */, '#text'), "v", '\n')];
  }
  data["cl" /* Shortcuts.Class */] = ensureHtmlClass(nodeName, data["cl" /* Shortcuts.Class */]);
  data["st" /* Shortcuts.Style */] = ensureRect(data, data["st" /* Shortcuts.Style */]);
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifySetAttrPayload', function (element, key, payload, componentsAlias) {
  var nodeName = element.nodeName,
    _path = element._path,
    props = element.props;
  if (!isHtmlTags(nodeName)) return;
  // map nodeName
  mapNameByContion(nodeName, key, element, componentsAlias);
  var mapName = getMappedType(nodeName, props);
  var alias = componentsAlias[mapName];
  // map attr Key/Value
  var attrMapFn = getAttrMapFn(nodeName);
  if (attrMapFn) {
    var value = payload.value;
    var _attrMapFn3 = attrMapFn(key, value, props),
      _attrMapFn4 = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(_attrMapFn3, 2),
      mapKey = _attrMapFn4[0],
      mapValue = _attrMapFn4[1];
    payload.path = "".concat(_path, ".").concat(alias[mapKey] || mapKey);
    payload.value = mapValue;
  } else if (alias[key] && alias[key] !== key) {
    payload.path = "".concat(_path, ".").concat((0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .toCamelCase */ .Cb)(alias[key]));
  }
  if (key === "cl" /* Shortcuts.Class */) {
    payload.value = ensureHtmlClass(nodeName, payload.value);
  } else if (key === "st" /* Shortcuts.Style */ || key === 'width' || key === 'height') {
    payload.path = "".concat(_path, ".", "st" /* Shortcuts.Style */);
    payload.value = ensureRect(props, element.style.cssText);
  }
  if (blockElements.has(element.nodeName) && "h5" !== 'swan') {
    var viewAlias = componentsAlias.view._num;
    var staticViewAlias = componentsAlias['static-view']._num;
    var catchViewAlias = componentsAlias['catch-view']._num;
    var clickViewAlias = componentsAlias['click-view']._num;
    var qualifiedNameInCamelCase = (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .toCamelCase */ .Cb)(key);
    var dataPath = "".concat(_path, ".", "nn" /* Shortcuts.NodeName */);
    if (qualifiedNameInCamelCase === 'catchMove') {
      // catchMove = true: catch-view
      // catchMove = false: view or click-view or static-view
      element.enqueueUpdate({
        path: dataPath,
        value: payload.value ? catchViewAlias : element.isOnlyClickBinded() && !(0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element) ? clickViewAlias : element.isAnyEventBinded() ? viewAlias : staticViewAlias
      });
    } else if ((0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element) && !element.isAnyEventBinded()) {
      // pure-view => static-view
      // static-view => static-view 因为没有办法分辨之前是不是 pure，所以就算之前是 static 也需要 setData
      element.enqueueUpdate({
        path: dataPath,
        value: staticViewAlias
      });
    }
  }
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifyRmAttrPayload', function (element, key, payload, componentsAlias) {
  var nodeName = element.nodeName,
    _path = element._path,
    props = element.props;
  if (!isHtmlTags(nodeName)) return;
  // map nodeName
  mapNameByContion(nodeName, key, element, componentsAlias);
  var mapName = getMappedType(nodeName, props);
  var alias = componentsAlias[mapName];
  // map attr Key/Value
  var attrMapFn = getAttrMapFn(nodeName);
  if (attrMapFn) {
    var value = payload[key];
    var _attrMapFn5 = attrMapFn(key, value, props),
      _attrMapFn6 = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(_attrMapFn5, 1),
      mapKey = _attrMapFn6[0];
    payload.path = "".concat(_path, ".").concat(alias[mapKey] || mapKey);
  } else if (alias[key] && alias[key] !== key) {
    payload.path = "".concat(_path, ".").concat((0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .toCamelCase */ .Cb)(alias[key]));
  }
  if (key === "cl" /* Shortcuts.Class */) {
    payload.value = ensureHtmlClass(nodeName, payload.value);
  } else if (key === "st" /* Shortcuts.Style */ || key === 'width' || key === 'height') {
    payload.path = "".concat(_path, ".", "st" /* Shortcuts.Style */);
    payload.value = ensureRect(props, element.style.cssText);
  }
  if (blockElements.has(element.nodeName) && "h5" !== 'swan') {
    var viewAlias = componentsAlias.view._num;
    var staticViewAlias = componentsAlias['static-view']._num;
    var pureViewAlias = componentsAlias['pure-view']._num;
    var clickViewAlias = componentsAlias['click-view']._num;
    var qualifiedNameInCamelCase = (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .toCamelCase */ .Cb)(key);
    var dataPath = "".concat(_path, ".", "nn" /* Shortcuts.NodeName */);
    if (qualifiedNameInCamelCase === 'catchMove') {
      // catch-view => view or click-view or static-view or pure-view
      element.enqueueUpdate({
        path: dataPath,
        value: element.isOnlyClickBinded() && !(0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element) ? clickViewAlias : element.isAnyEventBinded() ? viewAlias : (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element) ? staticViewAlias : pureViewAlias
      });
    } else if (!(0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element)) {
      // static-view => pure-view
      // pure-view => pure-view 因为没有办法分辨之前是不是 pure，所以就算之前是 pure 也需要 setData
      element.enqueueUpdate({
        path: dataPath,
        value: pureViewAlias
      });
    }
  }
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('onAddEvent', function (type, _handler, _options, node) {
  node = node;
  if (!isHtmlTags(node.nodeName)) return;
  if (type === 'click') {
    defineMappedProp(node.__handlers, type, 'tap');
  } else if (node.nodeName === 'input') {
    if (type === 'change') {
      if (node.props.type === 'checkbox' || node.props.type === 'radio') {
        defineMappedProp(node.__handlers, type, 'tap');
      } else {
        defineMappedProp(node.__handlers, type, 'input');
      }
    } else if (type === 'keypress') {
      defineMappedProp(node.__handlers, type, 'confirm');
    }
  }
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifyTaroEvent', function (event, element) {
  var nodeName = element.nodeName,
    props = element.props;
  if (nodeName === 'input' && event.type === 'tap') {
    if (props.type === 'checkbox') {
      props.checked = !props.checked;
    } else if (props.type === 'radio' && !props.checked) {
      props.checked = true;
    }
    if (event.mpEvent) {
      var _event$mpEvent = event.mpEvent,
        currentTarget = _event$mpEvent.currentTarget,
        target = _event$mpEvent.target;
      currentTarget.checked = props.checked;
      if (target.id === currentTarget.id) {
        target.checked = props.checked;
      }
    }
  }
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifyAddEventListener', function (element, sideEffect, getComponentsAlias) {
  // 如果是从没有事件绑定到有事件绑定，且是 block 元素，则转换为 view
  if (blockElements.has(element.nodeName) && sideEffect !== false && !element.isAnyEventBinded()) {
    var componentsAlias = getComponentsAlias();
    var alias = componentsAlias.view._num;
    element.enqueueUpdate({
      path: "".concat(element._path, ".", "nn" /* Shortcuts.NodeName */),
      value: alias
    });
  }
});
_tarojs_shared__WEBPACK_IMPORTED_MODULE_3__/* .hooks */ .JL.tap('modifyRemoveEventListener', function (element, sideEffect, getComponentsAlias) {
  // 如果已没有绑定事件，且是 block 元素，则转换为 static-view 或 pure-view
  if ( true && blockElements.has(element.nodeName) && sideEffect !== false && !element.isAnyEventBinded()) {
    var componentsAlias = getComponentsAlias();
    var value = (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .isHasExtractProp */ .Vg)(element) ? 'static-view' : 'pure-view';
    var valueAlias = componentsAlias[value]._num;
    element.enqueueUpdate({
      path: "".concat(element._path, ".", "nn" /* Shortcuts.NodeName */),
      value: valueAlias
    });
  }
});

/***/ }),

/***/ 600:
/***/ (function(__unused_webpack_module, __unused_webpack___webpack_exports__, __webpack_require__) {


// EXTERNAL MODULE: ./node_modules/style-loader/dist/runtime/injectStylesIntoStyleTag.js
var injectStylesIntoStyleTag = __webpack_require__(5072);
var injectStylesIntoStyleTag_default = /*#__PURE__*/__webpack_require__.n(injectStylesIntoStyleTag);
// EXTERNAL MODULE: ./node_modules/style-loader/dist/runtime/styleDomAPI.js
var styleDomAPI = __webpack_require__(7825);
var styleDomAPI_default = /*#__PURE__*/__webpack_require__.n(styleDomAPI);
// EXTERNAL MODULE: ./node_modules/style-loader/dist/runtime/setAttributesWithoutAttributes.js
var setAttributesWithoutAttributes = __webpack_require__(5056);
var setAttributesWithoutAttributes_default = /*#__PURE__*/__webpack_require__.n(setAttributesWithoutAttributes);
// EXTERNAL MODULE: ./node_modules/style-loader/dist/runtime/insertStyleElement.js
var insertStyleElement = __webpack_require__(540);
var insertStyleElement_default = /*#__PURE__*/__webpack_require__.n(insertStyleElement);
// EXTERNAL MODULE: ./node_modules/style-loader/dist/runtime/styleTagTransform.js
var styleTagTransform = __webpack_require__(1113);
var styleTagTransform_default = /*#__PURE__*/__webpack_require__.n(styleTagTransform);
// EXTERNAL MODULE: ./node_modules/css-loader/dist/cjs.js??ruleSet[1].rules[2].oneOf[2].use[0]!./node_modules/@tarojs/components/dist/taro-components/taro-components.css
var taro_components = __webpack_require__(8780);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/taro-components/taro-components.css

      
      
      
      
      
      
      
      
      

var options = {};

options.styleTagTransform = (styleTagTransform_default());
options.setAttributes = (setAttributesWithoutAttributes_default());
options.insert = function insertAtTop(element) {
                // eslint-disable-next-line no-var
                var parent = document.querySelector('head');
                if (parent) {
                    // eslint-disable-next-line no-var
                    var lastInsertedElement = window._lastElementInsertedByStyleLoader;
                    if (!lastInsertedElement) {
                        parent.insertBefore(element, parent.firstChild);
                    }
                    else if (lastInsertedElement.nextSibling) {
                        parent.insertBefore(element, lastInsertedElement.nextSibling);
                    }
                    else {
                        parent.appendChild(element);
                    }
                    window._lastElementInsertedByStyleLoader = element;
                }
            };
options.domAPI = (styleDomAPI_default());
options.insertStyleElement = (insertStyleElement_default());

var update = injectStylesIntoStyleTag_default()(taro_components/* default */.A, options);




       /* harmony default export */ var taro_components_taro_components = (taro_components/* default */.A && taro_components/* default */.A.locals ? taro_components/* default */.A.locals : undefined);

;// CONCATENATED MODULE: ./node_modules/@tarojs/plugin-platform-h5/dist/runtime/index.js


if (false) {}

/***/ }),

/***/ 8365:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   OG: function() { return /* binding */ switchTab; },
/* harmony export */   SE: function() { return /* binding */ redirectTo; },
/* harmony export */   Sg: function() { return /* binding */ getCurrentPages; },
/* harmony export */   Tl: function() { return /* binding */ navigateBack; },
/* harmony export */   VJ: function() { return /* binding */ navigateTo; },
/* harmony export */   hd: function() { return /* binding */ reLaunch; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_6__ = __webpack_require__(1212);
/* harmony import */ var tslib__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(1635);
/* harmony import */ var _tarojs_runtime__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(5445);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(7547);
/* harmony import */ var history__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(523);
/* harmony import */ var _history_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(8817);
/* harmony import */ var _router_stack_js__WEBPACK_IMPORTED_MODULE_7__ = __webpack_require__(7519);
/* harmony import */ var _utils_index_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(287);









var routeEvtChannel = _tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .EventChannel */ .o.routeChannel;
function processNavigateUrl(option) {
  var _a;
  var pathPieces = (0,history__WEBPACK_IMPORTED_MODULE_1__/* .parsePath */ .Rr)(option.url);
  // 处理相对路径
  if ((_a = pathPieces.pathname) === null || _a === void 0 ? void 0 : _a.includes('./')) {
    var parts = _utils_index_js__WEBPACK_IMPORTED_MODULE_2__/* .routesAlias */ .V.getOrigin(_history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.location.pathname).split('/');
    parts.pop();
    pathPieces.pathname.split('/').forEach(function (item) {
      if (item === '.') return;
      item === '..' ? parts.pop() : parts.push(item);
    });
    pathPieces.pathname = parts.join('/');
  }
  // 确保是 / 开头的路径
  pathPieces.pathname = (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_4__/* .addLeadingSlash */ .tb)(pathPieces.pathname);
  // 处理自定义路由
  pathPieces.pathname = _utils_index_js__WEBPACK_IMPORTED_MODULE_2__/* .routesAlias */ .V.getAlias((0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_4__/* .addLeadingSlash */ .tb)(pathPieces.pathname));
  // 处理 basename
  pathPieces.pathname = (0,_history_js__WEBPACK_IMPORTED_MODULE_3__/* .prependBasename */ .RW)(pathPieces.pathname);
  // hack fix history v5 bug: https://github.com/remix-run/history/issues/814
  if (!pathPieces.search) pathPieces.search = '';
  return pathPieces;
}
function navigate(option, method) {
  return (0,tslib__WEBPACK_IMPORTED_MODULE_5__/* .__awaiter */ .sH)(this, void 0, void 0, /*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_6__/* ["default"] */ .A)().m(function _callee() {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_6__/* ["default"] */ .A)().w(function (_context) {
      while (1) switch (_context.n) {
        case 0:
          return _context.a(2, new Promise(function (resolve, reject) {
            _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.method = method;
            var success = option.success,
              complete = option.complete,
              fail = option.fail;
            var unListen = _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.listen(function () {
              var res = {
                errMsg: "".concat(method, ":ok")
              };
              if (method === 'navigateTo') {
                res.eventChannel = routeEvtChannel;
                routeEvtChannel.addEvents(option.events);
              }
              success === null || success === void 0 ? void 0 : success(res);
              complete === null || complete === void 0 ? void 0 : complete(res);
              resolve(res);
              unListen();
            });
            try {
              if ('url' in option) {
                var pathPieces = processNavigateUrl(option);
                var state = {
                  timestamp: Date.now()
                };
                if (method === 'navigateTo') {
                  // Note: 由于 spa 会针对弱网情况下，短时间内多次跳转同一个页面跳转加了锁，后续如果有用户反馈返回无效，那可能是这个问题
                  _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.push(pathPieces, state);
                } else if (method === 'redirectTo' || method === 'switchTab') {
                  _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.replace(pathPieces, state);
                } else if (method === 'reLaunch') {
                  _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.delta = _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.length;
                  _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.replace(pathPieces, state);
                }
              } else if (method === 'navigateBack') {
                _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.delta = option.delta;
                if (_router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.length > option.delta) {
                  _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.go(-option.delta);
                } else {
                  _history_js__WEBPACK_IMPORTED_MODULE_3__/* .history */ .b6.go(1 - _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.length);
                }
              }
            } catch (error) {
              var res = {
                errMsg: "".concat(method, ":fail ").concat(error.message || error)
              };
              fail === null || fail === void 0 ? void 0 : fail(res);
              complete === null || complete === void 0 ? void 0 : complete(res);
              if (fail || complete) {
                return resolve(res);
              } else {
                return reject(res);
              }
            }
          }));
      }
    }, _callee);
  }));
}
function navigateTo(option) {
  return navigate(option, 'navigateTo');
}
function redirectTo(option) {
  return navigate(option, 'redirectTo');
}
function navigateBack() {
  var option = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {
    delta: 1
  };
  if (!option.delta || option.delta < 1) {
    option.delta = 1;
  }
  return navigate(option, 'navigateBack');
}
function switchTab(option) {
  return navigate(option, 'switchTab');
}
function reLaunch(option) {
  return navigate(option, 'reLaunch');
}
function getCurrentPages() {
  if (false) {}
  var pages = _router_stack_js__WEBPACK_IMPORTED_MODULE_7__/* ["default"] */ .A.get();
  return pages.map(function (e) {
    var _a;
    return Object.assign(Object.assign({}, e), {
      route: ((_a = e.path) === null || _a === void 0 ? void 0 : _a.replace(/\?.*/g, '')) || ''
    });
  });
}


/***/ }),

/***/ 8817:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Dh: function() { return /* binding */ setHistory; },
/* harmony export */   RW: function() { return /* binding */ prependBasename; },
/* harmony export */   b6: function() { return /* binding */ history; }
/* harmony export */ });
/* unused harmony exports createMpaHistory, setHistoryMode */






var history;
var basename = '/';
var MpaHistory = /*#__PURE__*/(/* unused pure expression or super */ null && (function () {
  function MpaHistory() {
    _classCallCheck(this, MpaHistory);
    this.back = window.history.back;
    this.forward = window.history.forward;
    this.pushState = this.eventState('pushState');
    this.replaceState = this.eventState('replaceState');
  }
  return _createClass(MpaHistory, [{
    key: "location",
    get: function get() {
      return {
        pathname: window.location.pathname,
        search: window.location.search,
        hash: window.location.hash,
        key: "".concat(window.history.length),
        state: window.history.state
      };
    }
  }, {
    key: "createHref",
    value: function createHref(_to) {
      throw new Error('Method not implemented.');
    }
  }, {
    key: "parseUrl",
    value: function parseUrl(to) {
      var url = to.pathname || '';
      if (RouterConfig.isPage(addLeadingSlash(url))) {
        url += '.html';
      }
      if (to.search) {
        url += "?".concat(to.search);
      }
      if (to.hash) {
        url += to.hash.startsWith('#') ? to.hash : "#".concat(to.hash);
      }
      return url;
    }
  }, {
    key: "push",
    value: function push(to) {
      var _state = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      window.location.assign(this.parseUrl(to));
      // this.pushState(_state, '', this.parseUrl(to))
    }
  }, {
    key: "replace",
    value: function replace(to) {
      var _state = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      window.location.replace(this.parseUrl(to));
      // this.replaceState(_state, '', this.parseUrl(to))
    }
  }, {
    key: "go",
    value: function go(delta) {
      window.history.go(delta);
    }
  }, {
    key: "listen",
    value: function listen(listener) {
      function callback(e) {
        if (e.action === 'pushState') {
          listener({
            action: Action.Push,
            location: this.location
          });
        } else if (e.action === 'replaceState') {
          listener({
            action: Action.Replace,
            location: this.location
          });
        } else {
          // NOTE: 这里包括 back、forward、go 三种可能，并非是 POP 事件
          listener({
            action: Action.Pop,
            location: this.location
          });
        }
      }
      window.addEventListener('popstate', callback);
      return function () {
        window.removeEventListener('popstate', callback);
      };
    }
  }, {
    key: "block",
    value: function block(_blocker) {
      throw new Error('Method not implemented.');
    }
  }, {
    key: "eventState",
    value: function eventState(action) {
      return function (data, unused, url) {
        var wrapper = window.history[action](data, unused, url);
        var evt = new Event(action);
        evt.action = action;
        evt.state = data;
        evt.unused = unused;
        evt.url = url;
        window.dispatchEvent(evt);
        return wrapper;
      };
    }
  }]);
}()));
function setHistory(h) {
  var base = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '/';
  history = h;
  basename = base;
}
function createMpaHistory(_) {
  return new MpaHistory();
}
function setHistoryMode(mode) {
  var base = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '/';
  var options = {
    window: window
  };
  basename = base;
  if (mode === 'browser') {
    history = createBrowserHistory(options);
  } else if (mode === 'multi') {
    history = createMpaHistory();
  } else {
    // default is hash
    history = createHashHistory(options);
  }
}
function prependBasename() {
  var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  return basename.replace(/\/$/, '') + '/' + url.replace(/^\//, '');
}


/***/ }),

/***/ 8226:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  HQ: function() { return /* binding */ handleAppMountWithTabbar; }
});

// UNUSED EXPORTS: createBrowserHistory, createHashHistory, createMpaHistory, createMultiRouter, createRouter, getCurrentPages, handleAppMount, history, isDingTalk, isWeixin, navigateBack, navigateTo, prependBasename, reLaunch, redirectTo, routesAlias, setHistory, setHistoryMode, setMpaTitle, setNavigationBarLoading, setNavigationBarStyle, setTitle, switchTab

// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/style.js
var style = __webpack_require__(400);
;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/navigationBar.js

var home_svg_str = "\n<svg width=\"24\" height=\"24\" viewBox=\"0 0 24 24\" fill=\"none\" xmlns=\"http://www.w3.org/2000/svg\">\n    <path d=\"M23.8899 12.2737C23.8232 12.3584 23.7237 12.3997 23.6198 12.3974H20.7994V23.5996C20.7994 23.8194 20.6213 24 20.4001 24H14.7994C14.5791 24 14.4002 23.8194 14.4002 23.5996V15.6H9.59963V23.5996C9.59963 23.8194 9.42075 24 9.20033 24H3.59968C3.48981 24 3.38964 23.954 3.31764 23.8811C3.24495 23.8091 3.2004 23.7087 3.2004 23.5996V12.3975H0.398546V12.3967C0.296893 12.396 0.194446 12.3544 0.11579 12.2738C-0.0371146 12.114 -0.0400714 11.864 0.11579 11.7076L11.7201 0.117284C11.8767 -0.0390948 12.1298 -0.0390948 12.2863 0.117284L23.8899 11.7076C24.0465 11.864 24.0265 12.0995 23.8899 12.2737ZM12.0029 0.964625L1.37086 11.5854L3.59968 11.5839V11.5999C3.65537 11.5999 3.70804 11.611 3.75557 11.6307C3.89952 11.692 4.00046 11.8339 4.00046 11.9996V23.1991H8.79955V15.2003C8.79955 14.9789 8.97917 14.8002 9.20033 14.8002H14.7995C15.0207 14.8002 15.2003 14.9789 15.2003 15.2003V23.1991H20.0001V11.9996C20.0001 11.8339 20.1003 11.692 20.2443 11.6307C20.2918 11.611 20.3453 11.5999 20.4001 11.5999V11.5713L22.6193 11.5691L12.0029 0.964625Z\" fill=\"currentColor\"/>\n</svg>\n";
var back_svg_str = "\n<svg width=\"24\" height=\"24\" viewBox=\"0 0 24 24\" fill=\"none\" xmlns=\"http://www.w3.org/2000/svg\">\n    <path d=\"M17.8206 22.9016L7.45515 11.8756L17.8206 1.09845C18.0598 0.849741 18.0598 0.435233 17.8206 0.186528C17.5814 -0.0621762 17.1827 -0.0621762 16.9435 0.186528L6.1794 11.4611C5.9402 11.7098 5.9402 12.1244 6.1794 12.3731L16.9435 23.8135C17.1827 24.0622 17.5814 24.0622 17.8206 23.8135C18.0598 23.5648 18.0598 23.1503 17.8206 22.9016Z\" fill=\"currentColor\"/>\n</svg>\n";
var loading_svg_str = "\n<svg t=\"1709608074670\" class=\"icon\" viewBox=\"0 0 1024 1024\" version=\"1.1\" xmlns=\"http://www.w3.org/2000/svg\" p-id=\"4741\" width=\"24\" height=\"24\"><path d=\"M256 529.066667H85.333333a17.066667 17.066667 0 1 1 0-34.133334h170.666667a17.066667 17.066667 0 0 1 0 34.133334z\" opacity=\".278\" p-id=\"4742\"></path><path d=\"M99.84 640a17.066667 17.066667 0 0 1-4.437333-33.553067l164.693333-44.373333a17.066667 17.066667 0 1 1 8.891733 32.9728l-164.693333 44.373333a17.544533 17.544533 0 0 1-4.4544 0.580267z\" opacity=\".322\" p-id=\"4743\"></path><path d=\"M264.533333 462.523733a16.896 16.896 0 0 1-4.369066-0.580266l-164.693334-43.52a17.0496 17.0496 0 1 1 8.721067-32.989867l164.693333 43.52a17.066667 17.066667 0 1 1-4.352 33.570133z\" opacity=\".239\" p-id=\"4744\"></path><path d=\"M384.017067 307.2a17.032533 17.032533 0 0 1-14.7968-8.533333l-85.333334-147.626667a17.066667 17.066667 0 0 1 29.559467-17.083733l85.333333 147.626666A17.066667 17.066667 0 0 1 384.017067 307.2z\" opacity=\".122\" p-id=\"4745\"></path><path d=\"M639.982933 307.2a17.0496 17.0496 0 0 1-14.762666-25.6l85.333333-147.626667a17.066667 17.066667 0 1 1 29.559467 17.066667l-85.333334 147.626667a17.032533 17.032533 0 0 1-14.7968 8.533333z\" opacity=\".922\" p-id=\"4746\"></path><path d=\"M692.906667 347.306667a17.066667 17.066667 0 0 1-12.117334-29.098667l120.337067-121.173333a17.066667 17.066667 0 1 1 24.234667 24.046933l-120.337067 121.173333a17.1008 17.1008 0 0 1-12.117333 5.051734z\" opacity=\".878\" p-id=\"4747\"></path><path d=\"M733.883733 401.066667a17.066667 17.066667 0 0 1-8.5504-31.8464l147.626667-85.333334a17.0496 17.0496 0 1 1 17.066667 29.5424l-147.626667 85.333334a16.776533 16.776533 0 0 1-8.516267 2.304z\" opacity=\".839\" p-id=\"4748\"></path><path d=\"M512 273.066667a17.066667 17.066667 0 0 1-17.066667-17.066667V85.333333a17.066667 17.066667 0 0 1 34.133334 0v170.666667a17.066667 17.066667 0 0 1-17.066667 17.066667z\" p-id=\"4749\"></path><path d=\"M578.577067 281.6a17.066667 17.066667 0 0 1-16.520534-21.418667l43.52-164.693333a17.066667 17.066667 0 0 1 33.006934 8.721067l-43.52 164.693333a17.066667 17.066667 0 0 1-16.4864 12.6976z\" opacity=\".961\" p-id=\"4750\"></path><path d=\"M445.44 282.453333a17.066667 17.066667 0 0 1-16.469333-12.629333l-44.373334-164.693333a17.066667 17.066667 0 0 1 32.955734-8.891734l44.373333 164.693334a17.066667 17.066667 0 0 1-16.4864 21.521066z\" opacity=\".078\" p-id=\"4751\"></path><path d=\"M924.177067 640c-1.4848 0-2.9696-0.187733-4.4544-0.580267l-164.693334-44.373333a17.066667 17.066667 0 0 1 8.874667-32.9728l164.693333 44.373333a17.066667 17.066667 0 0 1-4.420266 33.553067z\" opacity=\".722\" p-id=\"4752\"></path><path d=\"M881.476267 742.4a17.015467 17.015467 0 0 1-8.482134-2.269867l-148.48-85.333333a17.0496 17.0496 0 1 1 16.9984-29.5936l148.48 85.333333a17.0496 17.0496 0 0 1-8.516266 31.863467z\" opacity=\".678\" p-id=\"4753\"></path><path d=\"M813.226667 830.293333a17.015467 17.015467 0 0 1-12.066134-5.000533l-120.337066-120.337067a17.0496 17.0496 0 1 1 24.132266-24.132266l120.337067 120.337066a17.0496 17.0496 0 0 1-12.066133 29.1328z\" opacity=\".639\" p-id=\"4754\"></path><path d=\"M938.666667 529.066667H768a17.066667 17.066667 0 1 1 0-34.133334h170.666667a17.066667 17.066667 0 1 1 0 34.133334z\" opacity=\".761\" p-id=\"4755\"></path><path d=\"M401.066667 941.226667a17.066667 17.066667 0 0 1-16.4864-21.504l44.373333-164.693334a17.066667 17.066667 0 1 1 32.955733 8.874667l-44.373333 164.693333a17.066667 17.066667 0 0 1-16.469333 12.629334z\" opacity=\".478\" p-id=\"4756\"></path><path d=\"M298.6496 898.56a17.066667 17.066667 0 0 1-14.779733-25.565867l85.333333-148.48a17.083733 17.083733 0 0 1 29.5936 16.9984l-85.333333 148.48a17.032533 17.032533 0 0 1-14.813867 8.567467z\" opacity=\".439\" p-id=\"4757\"></path><path d=\"M512 955.733333a17.066667 17.066667 0 0 1-17.066667-17.066666V768a17.066667 17.066667 0 1 1 34.133334 0v170.666667a17.066667 17.066667 0 0 1-17.066667 17.066666z\" opacity=\".522\" p-id=\"4758\"></path><path d=\"M725.3504 898.56a17.032533 17.032533 0 0 1-14.7968-8.533333l-85.333333-147.626667a17.066667 17.066667 0 0 1 29.559466-17.066667l85.333334 147.626667a17.066667 17.066667 0 0 1-14.762667 25.6z\" opacity=\".6\" p-id=\"4759\"></path><path d=\"M622.062933 942.08c-7.509333 0-14.421333-5.0176-16.469333-12.629333l-44.3904-164.693334a17.066667 17.066667 0 1 1 32.9728-8.874666l44.3904 164.693333a17.066667 17.066667 0 0 1-16.503467 21.504z\" opacity=\".561\" p-id=\"4760\"></path><path d=\"M759.4496 463.36a17.083733 17.083733 0 0 1-4.420267-33.553067l164.693334-44.373333a17.066667 17.066667 0 0 1 8.874666 32.955733l-164.693333 44.373334a16.657067 16.657067 0 0 1-4.4544 0.597333z\" opacity=\".702\" p-id=\"4761\"></path><path d=\"M330.24 347.306667a17.015467 17.015467 0 0 1-12.066133-5.000534l-120.32-120.32a17.0496 17.0496 0 1 1 24.132266-24.132266l120.32 120.32a17.0496 17.0496 0 0 1-12.066133 29.1328z\" opacity=\".161\" p-id=\"4762\"></path><path d=\"M290.116267 401.066667a17.032533 17.032533 0 0 1-8.533334-2.286934l-147.626666-85.333333a17.066667 17.066667 0 1 1 17.083733-29.5424l147.626667 85.333333a17.066667 17.066667 0 0 1-8.5504 31.829334z\" opacity=\".2\" p-id=\"4763\"></path><path d=\"M142.523733 742.4a17.066667 17.066667 0 0 1-8.567466-31.8464l147.626666-85.333333a17.066667 17.066667 0 1 1 17.083734 29.559466l-147.626667 85.333334a16.930133 16.930133 0 0 1-8.516267 2.286933z\" opacity=\".361\" p-id=\"4764\"></path><path d=\"M209.92 830.293333a17.066667 17.066667 0 0 1-12.117333-29.098666l120.32-121.173334a17.066667 17.066667 0 0 1 24.2176 24.029867l-120.32 121.1904a16.896 16.896 0 0 1-12.100267 5.051733z\" opacity=\".4\" p-id=\"4765\"></path></svg>\n";
function navigationBar_initNavigationBar(config, container) {
  if (config.router.mode === 'multi') return;
  var navigationBar = document.createElement('div');
  navigationBar.classList.add('taro-navigation-bar-no-icon');
  var navigationBarBackBtn = document.createElement('div');
  navigationBarBackBtn.classList.add('taro-navigation-bar-back');
  var navigationBarHomeBtn = document.createElement('div');
  navigationBarHomeBtn.classList.add('taro-navigation-bar-home');
  navigationBarBackBtn.innerHTML = back_svg_str;
  navigationBarHomeBtn.innerHTML = home_svg_str;
  var navigationBarTitleWrap = document.createElement('div');
  navigationBarTitleWrap.classList.add('taro-navigation-bar-title-wrap');
  var navigationBarLoading = document.createElement('div');
  navigationBarLoading.classList.add('taro-navigation-bar-loading');
  navigationBarLoading.innerHTML = loading_svg_str;
  var navigationBarTitle = document.createElement('div');
  navigationBarTitle.classList.add('taro-navigation-bar-title');
  navigationBarTitleWrap.appendChild(navigationBarLoading);
  navigationBarTitleWrap.appendChild(navigationBarTitle);
  navigationBar.appendChild(navigationBarHomeBtn);
  navigationBar.appendChild(navigationBarBackBtn);
  navigationBar.appendChild(navigationBarTitleWrap);
  navigationBar.id = 'taro-navigation-bar';
  // prepend 不兼容 android6
  container.insertBefore(navigationBar, container.firstChild);
  (0,style/* loadNavigationBarStyle */.rP)();
}

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/defineProperty.js
var defineProperty = __webpack_require__(4467);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/callSpread.js
var callSpread = __webpack_require__(8018);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/toConsumableArray.js + 2 modules
var toConsumableArray = __webpack_require__(6769);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/slicedToArray.js + 2 modules
var slicedToArray = __webpack_require__(9831);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/callSuper.js + 3 modules
var callSuper = __webpack_require__(6899);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/inherits.js + 1 modules
var inherits = __webpack_require__(5361);
// EXTERNAL MODULE: ./node_modules/@stencil/core/internal/client/index.js + 1 modules
var client = __webpack_require__(2902);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/router.js
var router = __webpack_require__(5445);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/taro.js + 4 modules
var taro = __webpack_require__(3699);
// EXTERNAL MODULE: ./node_modules/@tarojs/components/dist/components/index2.js
var index2 = __webpack_require__(6349);
// EXTERNAL MODULE: ./node_modules/resolve-pathname/esm/resolve-pathname.js
var resolve_pathname = __webpack_require__(4307);
// EXTERNAL MODULE: ./node_modules/@tarojs/components/dist/components/index3.js
var index3 = __webpack_require__(6782);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-tabbar.js














var splitUrl = function splitUrl(_url) {
  var url = _url || '';
  var pos;
  var res = {
    path: null,
    query: null,
    fragment: null
  };
  pos = url.indexOf('#');
  if (pos > -1) {
    res.fragment = url.substring(pos + 1);
    url = url.substring(0, pos);
  }
  pos = url.indexOf('?');
  if (pos > -1) {
    res.query = url.substring(pos + 1);
    url = url.substring(0, pos);
  }
  res.path = url;
  return res;
};
var TabbarItem = function TabbarItem(_ref) {
  var index = _ref.index,
    _ref$isSelected = _ref.isSelected,
    isSelected = _ref$isSelected === void 0 ? false : _ref$isSelected,
    textColor = _ref.textColor,
    iconPath = _ref.iconPath,
    badgeText = _ref.badgeText,
    _ref$showRedDot = _ref.showRedDot,
    showRedDot = _ref$showRedDot === void 0 ? false : _ref$showRedDot,
    pagePath = _ref.pagePath,
    text = _ref.text,
    onSelect = _ref.onSelect;
  var className = (0,index2.c)('weui-tabbar__item', {
    'weui-bar__item_on': isSelected
  });
  var badgeStyle = {
    position: 'absolute',
    top: '-2px',
    right: '-13px'
  };
  var dotStyle = {
    position: 'absolute',
    top: '0',
    right: '-6px'
  };
  function onClick() {
    var page = taro/* default */.Ay.getCurrentPages().shift();
    if (typeof (page === null || page === void 0 ? void 0 : page.onTabItemTap) === 'function' && (0,index3.a)(this)) {
      page.onTabItemTap({
        index: index,
        pagePath: pagePath,
        text: text
      });
    }
    onSelect(index);
  }
  return (0,client.h)("a", {
    key: index,
    href: 'javascript:;',
    class: className,
    onClick: onClick
  }, (0,client.h)("span", {
    style: {
      display: 'inline-block',
      position: 'relative'
    }
  }, (0,client.h)("img", {
    src: iconPath,
    alt: '',
    class: 'weui-tabbar__icon'
  }), !!badgeText && (0,client.h)("span", {
    class: 'weui-badge taro-tabbar-badge',
    style: badgeStyle
  }, badgeText), showRedDot && (0,client.h)("span", {
    class: 'weui-badge weui-badge_dot',
    style: dotStyle
  })), (0,client.h)("p", {
    class: 'weui-tabbar__label',
    style: {
      color: textColor
    }
  }, text));
};
_c = TabbarItem;
var indexCss = ".weui-tabbar{z-index:500;background-color:#f7f7fa;align-items:center;width:100%;display:flex;position:absolute;bottom:0}.weui-tabbar:before{content:\" \";color:#c0bfc4;transform-origin:0 0;border-top:1px solid #c0bfc4;height:1px;position:absolute;top:0;left:0;right:0;transform:scaleY(.5)}.weui-tabbar__item{padding:5px 0;padding-bottom:constant(safe-area-inset-bottom);padding-bottom:env(safe-area-inset-bottom);color:#999;text-align:center;-webkit-tap-highlight-color:transparent;flex:1;font-size:0;display:block}.weui-tabbar__item.weui-bar__item_on .weui-tabbar__icon,.weui-tabbar__item.weui-bar__item_on .weui-tabbar__icon>i,.weui-tabbar__item.weui-bar__item_on .weui-tabbar__label{color:#09bb07}.weui-tabbar__icon{width:27px;height:27px;display:inline-block}.weui-tabbar__icon img{width:100%;height:100%}i.weui-tabbar__icon,.weui-tabbar__icon>i{color:#999;font-size:24px}.weui-tabbar__label{text-align:center;color:#999;font-size:10px;line-height:1.8}.weui-badge{color:#fff;text-align:center;vertical-align:middle;background-color:#f43530;border-radius:18px;min-width:8px;padding:.15em .4em;font-size:12px;line-height:1.2;display:inline-block}.weui-badge_dot{min-width:0;padding:.4em}:root{--taro-tabbar-height:50px}#app{height:100%}.taro-tabbar__border-white:before{border-top-color:#fff!important}.taro-tabbar__container{flex-direction:column;height:100%;display:flex;overflow:hidden}.taro-tabbar__panel{-webkit-overflow-scrolling:auto;flex:1;position:relative;overflow:auto}.taro-tabbar__tabbar{width:100%;height:var(--taro-tabbar-height);transition:bottom .2s,top .2s;position:relative}.taro-tabbar__tabbar-top{top:0}.taro-tabbar__tabbar-bottom{margin-bottom:constant(safe-area-inset-bottom);margin-bottom:env(safe-area-inset-bottom);bottom:0}.taro-tabbar__tabbar-hide{display:none}.taro-tabbar__tabbar-slideout{flex:0 0;top:-52px}.taro-tabbar__panel+.taro-tabbar__tabbar-slideout{top:auto;bottom:-52px}";
var STATUS_SHOW = 0;
var STATUS_HIDE = 1;
var STATUS_SLIDEOUT = 2;
var basicTabBarClassName = 'taro-tabbar__tabbar';
var hideTabBarClassName = 'taro-tabbar__tabbar-hide';
var hideTabBarWithAnimationClassName = 'taro-tabbar__tabbar-slideout';
var Tabbar = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onLongPress = (0,client/* createEvent */.lh)(_this, "longpress", 7);
    _this.homePage = '';
    _this.customRoutes = [];
    _this.tabbarPos = 'bottom';
    _this.getOriginUrl = function (url) {
      var customRoute = _this.customRoutes.filter(function (_ref2) {
        var _ref3 = (0,slicedToArray/* default */.A)(_ref2, 2),
          customUrl = _ref3[1];
        var pathA = splitUrl(customUrl).path;
        var pathB = splitUrl(url).path;
        return pathA === pathB;
      });
      return (0,router/* stripSuffix */.yK)(customRoute.length ? customRoute[0][0] : url, '.html');
    };
    _this.getSelectedIndex = function (url) {
      var foundIndex = -1;
      _this.list.forEach(function (_ref4, idx) {
        var pagePath = _ref4.pagePath;
        var pathA = splitUrl(url).path;
        var pathB = splitUrl(pagePath).path;
        if (pathA === pathB) {
          foundIndex = idx;
        }
      });
      return foundIndex;
    };
    _this.switchTab = function (index) {
      _this.selectedIndex = index;
      taro/* default */.Ay.switchTab({
        url: _this.list[index].pagePath
      });
    };
    _this.switchTabHandler = function (_ref5) {
      var url = _ref5.url,
        successHandler = _ref5.successHandler,
        errorHandler = _ref5.errorHandler;
      var currentUrl = _this.getOriginUrl(_this.getCurrentUrl() || _this.homePage);
      var nextTab = (0,resolve_pathname/* default */.A)(url, currentUrl);
      var foundIndex = _this.getSelectedIndex(nextTab);
      if (foundIndex > -1) {
        _this.switchTab(foundIndex);
        successHandler({
          errMsg: 'switchTab:ok'
        });
      } else {
        errorHandler({
          errMsg: "switchTab:fail page \"".concat(nextTab, "\" is not found")
        });
      }
    };
    _this.routerChangeHandler = function (options) {
      var _a;
      var to = (_a = options === null || options === void 0 ? void 0 : options.toLocation) === null || _a === void 0 ? void 0 : _a.path;
      var currentPage;
      if (typeof to === 'string') {
        var routerBasename = _this.conf.basename || '/';
        currentPage = (0,router/* stripBasename */.pb)((0,router/* addLeadingSlash */.tb)(to || _this.homePage), routerBasename) || '/';
      } else {
        currentPage = _this.getCurrentUrl();
      }
      _this.selectedIndex = _this.getSelectedIndex(_this.getOriginUrl(currentPage));
    };
    _this.setTabBarBadgeHandler = function (_ref6) {
      var index = _ref6.index,
        text = _ref6.text,
        successHandler = _ref6.successHandler,
        errorHandler = _ref6.errorHandler;
      var list = (0,toConsumableArray/* default */.A)(_this.list);
      if (index in list) {
        list[index].showRedDot = false;
        list[index].badgeText = text;
        successHandler({
          errMsg: 'setTabBarBadge:ok'
        });
      } else {
        errorHandler({
          errMsg: 'setTabBarBadge:fail tabbar item not found'
        });
      }
      _this.list = list;
    };
    _this.removeTabBarBadgeHandler = function (_ref7) {
      var index = _ref7.index,
        successHandler = _ref7.successHandler,
        errorHandler = _ref7.errorHandler;
      var list = (0,toConsumableArray/* default */.A)(_this.list);
      if (index in list) {
        list[index].badgeText = null;
        list[index].badgeText = null;
        successHandler({
          errMsg: 'removeTabBarBadge:ok'
        });
      } else {
        errorHandler({
          errMsg: 'removeTabBarBadge:fail tabbar item not found'
        });
      }
      _this.list = list;
    };
    _this.showTabBarRedDotHandler = function (_ref8) {
      var index = _ref8.index,
        successHandler = _ref8.successHandler,
        errorHandler = _ref8.errorHandler;
      var list = (0,toConsumableArray/* default */.A)(_this.list);
      if (index in list) {
        list[index].badgeText = null;
        list[index].showRedDot = true;
        successHandler({
          errMsg: 'showTabBarRedDot:ok'
        });
      } else {
        errorHandler({
          errMsg: 'showTabBarRedDot:fail tabbar item not found'
        });
      }
      _this.list = list;
    };
    _this.hideTabBarRedDotHandler = function (_ref9) {
      var index = _ref9.index,
        successHandler = _ref9.successHandler,
        errorHandler = _ref9.errorHandler;
      var list = (0,toConsumableArray/* default */.A)(_this.list);
      if (index in list) {
        list[index].showRedDot = false;
        successHandler({
          errMsg: 'hideTabBarRedDot:ok'
        });
      } else {
        errorHandler({
          errMsg: 'hideTabBarRedDot:fail tabbar item not found'
        });
      }
      _this.list = list;
    };
    _this.showTabBarHandler = function (_ref0) {
      var successHandler = _ref0.successHandler;
      _this.status = STATUS_SHOW;
      successHandler({
        errMsg: 'showTabBar:ok'
      });
    };
    _this.hideTabBarHandler = function (_ref1) {
      var animation = _ref1.animation,
        successHandler = _ref1.successHandler;
      _this.status = animation ? STATUS_SLIDEOUT : STATUS_HIDE;
      successHandler({
        errMsg: 'hideTabBar:ok'
      });
    };
    _this.setTabBarStyleHandler = function (_ref10) {
      var color = _ref10.color,
        selectedColor = _ref10.selectedColor,
        backgroundColor = _ref10.backgroundColor,
        borderStyle = _ref10.borderStyle,
        successHandler = _ref10.successHandler;
      if (backgroundColor) _this.backgroundColor = backgroundColor;
      if (borderStyle) _this.borderStyle = borderStyle;
      if (color) _this.color = color;
      if (selectedColor) _this.selectedColor = selectedColor;
      successHandler({
        errMsg: 'setTabBarStyle:ok'
      });
    };
    _this.setTabBarItemHandler = function (_ref11) {
      var index = _ref11.index,
        iconPath = _ref11.iconPath,
        selectedIconPath = _ref11.selectedIconPath,
        text = _ref11.text,
        successHandler = _ref11.successHandler,
        errorHandler = _ref11.errorHandler;
      var list = (0,toConsumableArray/* default */.A)(_this.list);
      if (index in list) {
        if (iconPath) list[index].iconPath = iconPath;
        if (selectedIconPath) list[index].selectedIconPath = selectedIconPath;
        if (text) list[index].text = text;
        successHandler({
          errMsg: 'setTabBarItem:ok'
        });
      } else {
        errorHandler({
          errMsg: 'setTabBarItem:fail tabbar item not found'
        });
      }
      _this.list = list;
    };
    _this.conf = undefined;
    _this.list = undefined;
    _this.borderStyle = undefined;
    _this.backgroundColor = undefined;
    _this.color = undefined;
    _this.selectedColor = undefined;
    _this.selectedIndex = -1;
    _this.status = STATUS_SHOW;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "componentWillLoad",
    value: function componentWillLoad() {
      var _this2 = this;
      var _a, _b;
      var list = ((_a = this.conf) === null || _a === void 0 ? void 0 : _a.list) || [];
      var customRoutes = ((_b = this.conf) === null || _b === void 0 ? void 0 : _b.customRoutes) || {};
      if (Object.prototype.toString.call(list) !== '[object Array]' || list.length < 2 || list.length > 5) {
        throw new Error('tabBar 配置错误');
      }
      this.homePage = (0,router/* addLeadingSlash */.tb)(this.conf.homePage);
      var _loop = function _loop(key) {
        var path = customRoutes[key];
        key = (0,router/* addLeadingSlash */.tb)(key);
        if (typeof path === 'string') {
          _this2.customRoutes.push([key, (0,router/* addLeadingSlash */.tb)(path)]);
        } else if ((path === null || path === void 0 ? void 0 : path.length) > 0) {
          var _this2$customRoutes;
          (0,callSpread/* default */.A)((_this2$customRoutes = _this2.customRoutes).push, _this2$customRoutes, (0,toConsumableArray/* default */.A)(path.map(function (p) {
            return [key, (0,router/* addLeadingSlash */.tb)(p)];
          })));
        }
      };
      for (var key in customRoutes) {
        _loop(key);
      }
      list.forEach(function (item) {
        if (item.pagePath.indexOf('/') !== 0) {
          item.pagePath = '/' + item.pagePath;
        }
      });
      this.list = list;
      this.borderStyle = this.conf.borderStyle;
      this.backgroundColor = this.conf.backgroundColor;
      this.color = this.conf.color;
      this.selectedColor = this.conf.selectedColor;
    }
  }, {
    key: "getCurrentUrl",
    value: function getCurrentUrl() {
      var routePath = (0,router/* getCurrentPage */.p$)(this.conf.mode, this.conf.basename);
      return decodeURI(routePath === '/' ? this.homePage : routePath);
    }
  }, {
    key: "bindEvent",
    value: function bindEvent() {
      taro/* eventCenter */.kA.on('__taroRouterChange', this.routerChangeHandler);
      taro/* eventCenter */.kA.on('__taroSwitchTab', this.switchTabHandler);
      taro/* eventCenter */.kA.on('__taroSetTabBarBadge', this.setTabBarBadgeHandler);
      taro/* eventCenter */.kA.on('__taroRemoveTabBarBadge', this.removeTabBarBadgeHandler);
      taro/* eventCenter */.kA.on('__taroShowTabBarRedDotHandler', this.showTabBarRedDotHandler);
      taro/* eventCenter */.kA.on('__taroHideTabBarRedDotHandler', this.hideTabBarRedDotHandler);
      taro/* eventCenter */.kA.on('__taroShowTabBar', this.showTabBarHandler);
      taro/* eventCenter */.kA.on('__taroHideTabBar', this.hideTabBarHandler);
      taro/* eventCenter */.kA.on('__taroSetTabBarStyle', this.setTabBarStyleHandler);
      taro/* eventCenter */.kA.on('__taroSetTabBarItem', this.setTabBarItemHandler);
    }
  }, {
    key: "removeEvent",
    value: function removeEvent() {
      taro/* eventCenter */.kA.off('__taroRouterChange', this.routerChangeHandler);
      taro/* eventCenter */.kA.off('__taroSwitchTab', this.switchTabHandler);
      taro/* eventCenter */.kA.off('__taroSetTabBarBadge', this.setTabBarBadgeHandler);
      taro/* eventCenter */.kA.off('__taroRemoveTabBarBadge', this.removeTabBarBadgeHandler);
      taro/* eventCenter */.kA.off('__taroShowTabBarRedDotHandler', this.showTabBarRedDotHandler);
      taro/* eventCenter */.kA.off('__taroHideTabBarRedDotHandler', this.hideTabBarRedDotHandler);
      taro/* eventCenter */.kA.off('__taroShowTabBar', this.showTabBarHandler);
      taro/* eventCenter */.kA.off('__taroHideTabBar', this.hideTabBarHandler);
      taro/* eventCenter */.kA.off('__taroSetTabBarStyle', this.setTabBarStyleHandler);
      taro/* eventCenter */.kA.off('__taroSetTabBarItem', this.setTabBarItemHandler);
    }
  }, {
    key: "componentDidLoad",
    value: function componentDidLoad() {
      this.tabbarPos = this.tabbar.nextElementSibling ? 'top' : 'bottom';
      this.bindEvent();
      this.routerChangeHandler();
    }
  }, {
    key: "disconnectedCallback",
    value: function disconnectedCallback() {
      this.removeEvent();
    }
  }, {
    key: "render",
    value: function render() {
      var _this3 = this;
      var _this$tabbarPos = this.tabbarPos,
        tabbarPos = _this$tabbarPos === void 0 ? 'bottom' : _this$tabbarPos;
      var status = this.status;
      var containerCls = (0,index2.c)('weui-tabbar', (0,defineProperty/* default */.A)({}, "taro-tabbar__border-".concat(this.borderStyle || 'black'), true));
      var shouldHideTabBar = this.selectedIndex === -1 || status === STATUS_HIDE;
      var shouldSlideout = status === STATUS_SLIDEOUT;
      return (0,client.h)(client/* Host */.xr, {
        class: (0,index2.c)(basicTabBarClassName, "".concat(basicTabBarClassName, "-").concat(tabbarPos), (0,defineProperty/* default */.A)((0,defineProperty/* default */.A)({}, hideTabBarClassName, shouldHideTabBar), hideTabBarWithAnimationClassName, shouldSlideout))
      }, (0,client.h)("div", {
        class: containerCls,
        style: {
          backgroundColor: this.backgroundColor || '',
          height: 'inherit'
        }
      }, this.list.map(function (item, index) {
        var isSelected = _this3.selectedIndex === index;
        var textColor;
        var iconPath;
        if (isSelected) {
          textColor = _this3.selectedColor || '';
          iconPath = item.selectedIconPath;
        } else {
          textColor = _this3.color || '';
          iconPath = item.iconPath;
        }
        return (0,client.h)(TabbarItem, {
          index: index,
          onSelect: _this3.switchTab.bind(_this3),
          isSelected: isSelected,
          textColor: textColor,
          iconPath: iconPath,
          pagePath: item.pagePath,
          text: item.text,
          badgeText: item.badgeText,
          showRedDot: item.showRedDot
        });
      })));
    }
  }, {
    key: "tabbar",
    get: function get() {
      return this;
    }
  }], [{
    key: "style",
    get: function get() {
      return indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [0, "taro-tabbar", {
  "conf": [16],
  "list": [32],
  "borderStyle": [32],
  "backgroundColor": [32],
  "color": [32],
  "selectedColor": [32],
  "selectedIndex": [32],
  "status": [32]
}]);
function defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-tabbar"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-tabbar":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Tabbar);
        }
        break;
    }
  });
}
var TaroTabbar = (/* unused pure expression or super */ null && (Tabbar));
var defineCustomElement = defineCustomElement$1;

var _c;
$RefreshReg$(_c, "TabbarItem");
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/tab-bar.js




var tabConf;
function initTabBarApis() {
  var config = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  tabConf = config.tabBar;
}
/**
 * 显示 tabBar 某一项的右上角的红点
 */
var showTabBarRedDot = function showTabBarRedDot(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "showTabBarRedDot:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var index = options.index,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'showTabBarRedDot',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof index !== 'number') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'index',
        correct: 'Number',
        wrong: index
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroShowTabBarRedDotHandler', {
      index: index,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 显示 tabBar
 */
var showTabBar = function showTabBar() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "showTabBar:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var animation = options.animation,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'showTabBar',
    success: success,
    fail: fail,
    complete: complete
  });
  if (options.hasOwnProperty('animation') && typeof animation !== 'boolean') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'animation',
        correct: 'Boolean',
        wrong: animation
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroShowTabBar', {
      animation: animation,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 动态设置 tabBar 的整体样式
 */
var setTabBarStyle = function setTabBarStyle() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "setTabBarStyle:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var color = options.color,
    selectedColor = options.selectedColor,
    backgroundColor = options.backgroundColor,
    borderStyle = options.borderStyle,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'setTabBarStyle',
    success: success,
    fail: fail,
    complete: complete
  });
  var errMsg;
  if (color && !isValidColor(color)) {
    errMsg = 'color';
  } else if (selectedColor && !isValidColor(selectedColor)) {
    errMsg = 'selectedColor';
  } else if (backgroundColor && !isValidColor(backgroundColor)) {
    errMsg = 'backgroundColor';
  } else if (borderStyle && !/^(black|white)$/.test(borderStyle)) {
    errMsg = 'borderStyle';
  }
  if (errMsg) {
    return handle.fail({
      errMsg: "invalid ".concat(errMsg)
    });
  }
  if (!tabConf) {
    return handle.fail();
  }
  var obj = {};
  if (color) obj.color = color;
  if (selectedColor) obj.selectedColor = selectedColor;
  if (backgroundColor) obj.backgroundColor = backgroundColor;
  if (borderStyle) obj.borderStyle = borderStyle;
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroSetTabBarStyle', {
      color: color,
      selectedColor: selectedColor,
      backgroundColor: backgroundColor,
      borderStyle: borderStyle,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 动态设置 tabBar 某一项的内容
 */
var setTabBarItem = function setTabBarItem(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "setTabBarItem:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var index = options.index,
    text = options.text,
    iconPath = options.iconPath,
    selectedIconPath = options.selectedIconPath,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'setTabBarItem',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof index !== 'number') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'index',
        correct: 'Number',
        wrong: index
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroSetTabBarItem', {
      index: index,
      text: text,
      iconPath: iconPath,
      selectedIconPath: selectedIconPath,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 为 tabBar 某一项的右上角添加文本
 */
var setTabBarBadge = function setTabBarBadge(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "setTabBarBadge:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var index = options.index,
    text = options.text,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'setTabBarBadge',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof index !== 'number') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'index',
        correct: 'Number',
        wrong: index
      })
    });
  }
  if (typeof text !== 'string') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'text',
        correct: 'String',
        wrong: text
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroSetTabBarBadge', {
      index: index,
      text: text.replace(/[\u0391-\uFFE5]/g, 'aa').length > 4 ? '...' : text,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 移除 tabBar 某一项右上角的文本
 */
var removeTabBarBadge = function removeTabBarBadge(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "removeTabBarBadge:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var index = options.index,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'removeTabBarBadge',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof index !== 'number') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'index',
        correct: 'Number',
        wrong: index
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroRemoveTabBarBadge', {
      index: index,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 隐藏 tabBar 某一项的右上角的红点
 */
var hideTabBarRedDot = function hideTabBarRedDot(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "hideTabBarRedDot:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var index = options.index,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'hideTabBarRedDot',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof index !== 'number') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'index',
        correct: 'Number',
        wrong: index
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroHideTabBarRedDotHandler', {
      index: index,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};
/**
 * 隐藏 tabBar
 */
var hideTabBar = function hideTabBar() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "hideTabBar:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var animation = options.animation,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'hideTabBar',
    success: success,
    fail: fail,
    complete: complete
  });
  if (options.hasOwnProperty('animation') && typeof animation !== 'boolean') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'animation',
        correct: 'Boolean',
        wrong: animation
      })
    });
  }
  return new Promise(function (resolve, reject) {
    Taro.eventCenter.trigger('__taroHideTabBar', {
      animation: animation,
      successHandler: function successHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.success(res, {
          resolve: resolve,
          reject: reject
        });
      },
      errorHandler: function errorHandler() {
        var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
        return handle.fail(res, {
          resolve: resolve,
          reject: reject
        });
      }
    });
  });
};

;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/tabbar.js


function initTabbar(config, history) {
  if (config.tabBar == null || config.tabBar.custom) {
    return;
  }
  // TODO: custom-tab-bar
  defineCustomElement();
  var tabbar = document.createElement('taro-tabbar');
  var homePage = config.entryPagePath || (config.pages ? config.pages[0] : '');
  tabbar.conf = config.tabBar;
  tabbar.conf.homePage = history.location.pathname === '/' ? homePage : history.location.pathname;
  var routerConfig = config.router;
  tabbar.conf.mode = routerConfig && routerConfig.mode ? routerConfig.mode : 'hash';
  if (routerConfig.customRoutes) {
    tabbar.conf.custom = true;
    tabbar.conf.customRoutes = routerConfig.customRoutes;
  } else {
    tabbar.conf.custom = false;
    tabbar.conf.customRoutes = {};
  }
  if (typeof routerConfig.basename !== 'undefined') {
    tabbar.conf.basename = routerConfig.basename;
  }
  var container = document.getElementById('container');
  container === null || container === void 0 ? void 0 : container.appendChild(tabbar);
  initTabBarApis(config);
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/index.js









function handleAppMount(config, _) {
  var appId = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : config.appId || 'app';
  var app = document.getElementById(appId);
  var isPosition = true;
  if (!app) {
    app = document.createElement('div');
    app.id = appId;
    isPosition = false;
  }
  var appWrapper = (app === null || app === void 0 ? void 0 : app.parentNode) || (app === null || app === void 0 ? void 0 : app.parentElement) || document.body;
  app.classList.add('taro_router');
  if (!isPosition) appWrapper.appendChild(app);
  initNavigationBar(config, appWrapper);
}
function handleAppMountWithTabbar(config, history) {
  var appId = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : config.appId || 'app';
  var app = document.getElementById(appId);
  var isPosition = true;
  if (!app) {
    app = document.createElement('div');
    app.id = appId;
    isPosition = false;
  }
  var appWrapper = (app === null || app === void 0 ? void 0 : app.parentNode) || (app === null || app === void 0 ? void 0 : app.parentElement) || document.body;
  app.classList.add('taro_router');
  var container = document.createElement('div');
  container.classList.add('taro-tabbar__container');
  container.id = 'container';
  var panel = document.createElement('div');
  panel.classList.add('taro-tabbar__panel');
  panel.appendChild(app.cloneNode(true));
  container.appendChild(panel);
  if (!isPosition) {
    appWrapper.appendChild(container);
  } else {
    appWrapper.replaceChild(container, app);
  }
  initTabbar(config, history);
  navigationBar_initNavigationBar(config, container);
}


/***/ }),

/***/ 2411:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  a: function() { return /* binding */ createRouter; }
});

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/regenerator.js + 1 modules
var regenerator = __webpack_require__(1212);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/slicedToArray.js + 2 modules
var slicedToArray = __webpack_require__(9831);
// EXTERNAL MODULE: ./node_modules/tslib/tslib.es6.mjs
var tslib_es6 = __webpack_require__(1635);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/index.js
var utils = __webpack_require__(1878);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/router.js
var utils_router = __webpack_require__(5445);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/emitter/emitter.js
var emitter = __webpack_require__(4671);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/current.js
var current = __webpack_require__(6273);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/dsl/common.js + 1 modules
var common = __webpack_require__(3663);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/runtime-hooks.js
var runtime_hooks = __webpack_require__(9340);
// EXTERNAL MODULE: ./node_modules/history/index.js + 1 modules
var node_modules_history = __webpack_require__(523);
// EXTERNAL MODULE: ./node_modules/universal-router/module.js + 1 modules
var universal_router_module = __webpack_require__(8699);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/history.js
var dist_history = __webpack_require__(8817);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/utils/index.js
var dist_utils = __webpack_require__(287);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/router/index.js



var RouterConfig = /*#__PURE__*/function () {
  function RouterConfig() {
    (0,classCallCheck/* default */.A)(this, RouterConfig);
  }
  return (0,createClass/* default */.A)(RouterConfig, null, [{
    key: "config",
    get: function get() {
      return this.__config;
    },
    set: function set(e) {
      this.__config = e;
    }
  }, {
    key: "pages",
    get: function get() {
      return this.config.pages || [];
    }
  }, {
    key: "router",
    get: function get() {
      return this.config.router || {};
    }
  }, {
    key: "mode",
    get: function get() {
      return this.router.mode || 'hash';
    }
  }, {
    key: "customRoutes",
    get: function get() {
      return this.router.customRoutes || {};
    }
    // 这个方法不考虑 basename 和 customRoutes，只判断原始的 url 是否在 pages 中
  }, {
    key: "isPage",
    value: function isPage() {
      var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      return this.pages.findIndex(function (e) {
        return (0,utils_router/* addLeadingSlash */.tb)(e) === url;
      }) !== -1;
    }
  }]);
}();

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/typeof.js
var esm_typeof = __webpack_require__(2284);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/bom/raf.js
var raf = __webpack_require__(2208);
// EXTERNAL MODULE: ./node_modules/query-string/index.js + 4 modules
var query_string = __webpack_require__(8798);
;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/events/resize.js
var pageResizeFn;
function bindPageResize(page) {
  pageResizeFn && window.removeEventListener('resize', pageResizeFn);
  pageResizeFn = function pageResizeFn() {
    if (page.onResize) {
      var mediaQuery = window.matchMedia('(orientation: portrait)');
      page.onResize({
        deviceOrientation: mediaQuery.matches ? 'portrait' : 'landscape',
        size: {
          windowHeight: window.innerHeight,
          windowWidth: window.innerWidth,
          screenHeight: window.screen.height,
          screenWidth: window.screen.width
        }
      });
    }
  };
  window.addEventListener('resize', pageResizeFn, false);
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/events/scroll.js

var pageScrollFn = {};
var pageDOM = window;
function bindPageScroll(page, scrollEl) {
  var distance = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : 50;
  var _a;
  var pagePath = page ? page === null || page === void 0 ? void 0 : page.path : (_a = current/* Current */.E.router) === null || _a === void 0 ? void 0 : _a.path;
  pageScrollFn[pagePath] && scrollEl.removeEventListener('scroll', pageScrollFn[pagePath]);
  pageDOM = scrollEl;
  var isReachBottom = false;
  pageScrollFn[pagePath] = function () {
    var _a;
    (_a = page.onPageScroll) === null || _a === void 0 ? void 0 : _a.call(page, {
      scrollTop: pageDOM instanceof Window ? window.scrollY : pageDOM.scrollTop
    });
    if (isReachBottom && getOffset() > distance) {
      isReachBottom = false;
    }
    if (page.onReachBottom && !isReachBottom && getOffset() < distance) {
      isReachBottom = true;
      page.onReachBottom();
    }
  };
  pageDOM.addEventListener('scroll', pageScrollFn[pagePath], false);
}
function getOffset() {
  if (pageDOM instanceof Window) {
    return document.documentElement.scrollHeight - window.scrollY - window.innerHeight;
  } else {
    return pageDOM.scrollHeight - pageDOM.scrollTop - pageDOM.clientHeight;
  }
}

// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/style.js
var style = __webpack_require__(400);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/api.js
var api = __webpack_require__(8365);
// EXTERNAL MODULE: ./node_modules/@tarojs/router/dist/router/stack.js
var stack = __webpack_require__(7519);
;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/router/navigation-bar.js








var NavigationBarHandler = /*#__PURE__*/function () {
  function NavigationBarHandler(pageContext) {
    var _this = this;
    (0,classCallCheck/* default */.A)(this, NavigationBarHandler);
    this.isLoadDdEntry = false;
    this.cache = {};
    this.pageContext = pageContext;
    this.init();
    emitter/* eventCenter */.k.on('__taroH5SetNavigationBarTitle', function (title) {
      _this.setTitle(title);
    });
    emitter/* eventCenter */.k.on('__taroH5setNavigationBarLoading', function (loading) {
      _this.setNavigationLoading(loading);
    });
    emitter/* eventCenter */.k.on('__taroH5setNavigationBarColor', function (_ref) {
      var backgroundColor = _ref.backgroundColor,
        frontColor = _ref.frontColor;
      if (typeof backgroundColor === 'string') _this.setNavigationBarBackground(backgroundColor);
      if (typeof frontColor === 'string') _this.setNavigationBarTextStyle(frontColor);
    });
  }
  return (0,createClass/* default */.A)(NavigationBarHandler, [{
    key: "toHomeFn",
    value: function toHomeFn() {
      (0,api/* reLaunch */.hd)({
        url: this.pageContext.originHomePage
      });
    }
  }, {
    key: "backFn",
    value: function backFn() {
      (0,api/* navigateBack */.Tl)();
    }
  }, {
    key: "homeBtnElement",
    get: function get() {
      var _a;
      if (!this.navigationBarElement) return null;
      return (_a = this.navigationBarElement.getElementsByClassName('taro-navigation-bar-home')) === null || _a === void 0 ? void 0 : _a[0];
    }
  }, {
    key: "backBtnElement",
    get: function get() {
      var _a;
      if (!this.navigationBarElement) return null;
      return (_a = this.navigationBarElement.getElementsByClassName('taro-navigation-bar-back')) === null || _a === void 0 ? void 0 : _a[0];
    }
  }, {
    key: "titleElement",
    get: function get() {
      var _a;
      if (!this.navigationBarElement) return null;
      return (_a = this.navigationBarElement.getElementsByClassName('taro-navigation-bar-title')) === null || _a === void 0 ? void 0 : _a[0];
    }
  }, {
    key: "loadingElement",
    get: function get() {
      if (!this.navigationBarElement) return null;
      return this.navigationBarElement.getElementsByClassName('taro-navigation-bar-loading')[0];
    }
  }, {
    key: "init",
    value: function init() {
      var _a, _b;
      this.setNavigationBarElement();
      if (!this.navigationBarElement) return;
      (_a = this.homeBtnElement) === null || _a === void 0 ? void 0 : _a.addEventListener('click', this.toHomeFn.bind(this));
      (_b = this.backBtnElement) === null || _b === void 0 ? void 0 : _b.addEventListener('click', this.backFn.bind(this));
    }
  }, {
    key: "setNavigationBarElement",
    value: function setNavigationBarElement() {
      this.navigationBarElement = document.getElementById('taro-navigation-bar');
    }
  }, {
    key: "load",
    value: function load() {
      this.setCacheValue();
      this.setTitle();
      this.setNavigationBarVisible();
      this.setFnBtnState();
      this.setNavigationBarBackground();
      this.setNavigationBarTextStyle();
      this.setNavigationLoading();
    }
  }, {
    key: "setCacheValue",
    value: function setCacheValue() {
      var currentPage = this.pageContext.originPathname;
      if ((0,esm_typeof/* default */.A)(this.cache[currentPage]) !== 'object') {
        this.cache[currentPage] = {};
      }
    }
  }, {
    key: "setFnBtnState",
    value: function setFnBtnState() {
      var currentRouter = this.pageContext.currentPage;
      if (this.pageContext.isTabBar(currentRouter) || this.pageContext.homePage === currentRouter) {
        this.fnBtnToggleToNone();
      } else if (stack/* default */.A.length > 1) {
        this.fnBtnToggleToBack();
      } else {
        this.fnBtnToggleToHome();
      }
    }
  }, {
    key: "shiftLoadingState",
    value: function shiftLoadingState(show) {
      if (!this.loadingElement) return;
      if (show) {
        this.loadingElement.classList.add('taro-navigation-bar-loading-show');
      } else {
        this.loadingElement.classList.remove('taro-navigation-bar-loading-show');
      }
    }
  }, {
    key: "setNavigationLoading",
    value: function setNavigationLoading(show) {
      var _a;
      if (!this.navigationBarElement) return;
      var currentPage = this.pageContext.originPathname;
      var isShow;
      if (typeof show === 'boolean') {
        isShow = show;
        this.cache[currentPage] && (this.cache[currentPage].loading = isShow);
      } else {
        var cacheValue = (_a = this.cache[currentPage]) === null || _a === void 0 ? void 0 : _a.loading;
        if (typeof cacheValue === 'boolean') {
          isShow = cacheValue;
        } else {
          // 默认值为 false
          isShow = false;
          this.cache[currentPage] && (this.cache[currentPage].loading = isShow);
        }
      }
      this.shiftLoadingState(isShow);
    }
  }, {
    key: "setNavigationBarBackground",
    value: function setNavigationBarBackground(backgroundColor) {
      var _a, _b, _c;
      if (!this.navigationBarElement) return;
      var currentPage = this.pageContext.originPathname;
      var color;
      if (typeof backgroundColor === 'string') {
        color = backgroundColor;
        this.cache[currentPage] && (this.cache[currentPage].backgroundColor = color);
      } else {
        var cacheValue = (_a = this.cache[currentPage]) === null || _a === void 0 ? void 0 : _a.backgroundColor;
        if (typeof cacheValue === 'string') {
          color = cacheValue;
        } else {
          color = ((_c = (_b = this.pageContext.config) === null || _b === void 0 ? void 0 : _b.window) === null || _c === void 0 ? void 0 : _c.navigationBarBackgroundColor) || '#000000';
          this.cache[currentPage] && (this.cache[currentPage].backgroundColor = color);
        }
      }
      this.navigationBarElement.style.background = color;
    }
  }, {
    key: "setNavigationBarTextStyle",
    value: function setNavigationBarTextStyle(fontColor) {
      var _a, _b, _c;
      if (!this.navigationBarElement) return;
      var currentPage = this.pageContext.originPathname;
      var color;
      if (typeof fontColor === 'string') {
        color = fontColor;
        this.cache[currentPage] && (this.cache[currentPage].fontColor = color);
      } else {
        var cacheValue = (_a = this.cache[currentPage]) === null || _a === void 0 ? void 0 : _a.fontColor;
        if (typeof cacheValue === 'string') {
          color = cacheValue;
        } else {
          color = ((_c = (_b = this.pageContext.config) === null || _b === void 0 ? void 0 : _b.window) === null || _c === void 0 ? void 0 : _c.navigationBarTextStyle) || 'white';
          this.cache[currentPage] && (this.cache[currentPage].fontColor = color);
        }
      }
      this.navigationBarElement.style.color = color;
    }
  }, {
    key: "setTitle",
    value: function setTitle(title) {
      var _a, _b, _c;
      var currentPage = this.pageContext.originPathname;
      var proceedTitle;
      if (typeof title === 'string') {
        proceedTitle = title;
        this.cache[currentPage] && (this.cache[currentPage].title = proceedTitle);
      } else {
        var cacheValue = (_a = this.cache[currentPage]) === null || _a === void 0 ? void 0 : _a.title;
        if (typeof cacheValue === 'string') {
          proceedTitle = cacheValue;
        } else {
          proceedTitle = (_c = (_b = this.pageContext.pageConfig) === null || _b === void 0 ? void 0 : _b.navigationBarTitleText) !== null && _c !== void 0 ? _c : document.title;
          this.cache[currentPage] && (this.cache[currentPage].title = proceedTitle);
        }
      }
      if (false) { var setDingTitle; }
      document.title = proceedTitle;
      if (!this.titleElement) return;
      this.titleElement.innerHTML = proceedTitle;
    }
  }, {
    key: "fnBtnToggleToHome",
    value: function fnBtnToggleToHome() {
      if (!this.navigationBarElement) return;
      this.navigationBarElement.classList.add('taro-navigation-bar-home-icon');
      this.navigationBarElement.classList.remove('taro-navigation-bar-back-icon');
    }
  }, {
    key: "fnBtnToggleToBack",
    value: function fnBtnToggleToBack() {
      if (!this.navigationBarElement) return;
      this.navigationBarElement.classList.remove('taro-navigation-bar-home-icon');
      this.navigationBarElement.classList.add('taro-navigation-bar-back-icon');
    }
  }, {
    key: "fnBtnToggleToNone",
    value: function fnBtnToggleToNone() {
      if (!this.navigationBarElement) return;
      this.navigationBarElement.classList.remove('taro-navigation-bar-home-icon');
      this.navigationBarElement.classList.remove('taro-navigation-bar-back-icon');
    }
  }, {
    key: "setNavigationBarVisible",
    value: function setNavigationBarVisible(show) {
      var _a, _b;
      if (!this.navigationBarElement) return;
      var shouldShow;
      if (typeof show === 'boolean') {
        shouldShow = show;
      } else {
        shouldShow = (_a = this.pageContext.config.window) === null || _a === void 0 ? void 0 : _a.navigationStyle;
        if (typeof ((_b = this.pageContext.pageConfig) === null || _b === void 0 ? void 0 : _b.navigationStyle) === 'string') {
          shouldShow = this.pageContext.pageConfig.navigationStyle;
        }
      }
      if (shouldShow === 'default') {
        this.navigationBarElement.classList.add('taro-navigation-bar-show');
        this.navigationBarElement.classList.remove('taro-navigation-bar-hide');
      } else {
        this.navigationBarElement.classList.add('taro-navigation-bar-hide');
        this.navigationBarElement.classList.remove('taro-navigation-bar-show');
      }
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/router/page.js














/* eslint-disable dot-notation */
var PageHandler = /*#__PURE__*/function () {
  function PageHandler(config, history) {
    (0,classCallCheck/* default */.A)(this, PageHandler);
    this.history = history;
    this.defaultAnimation = {
      duration: 300,
      delay: 50
    };
    this.config = config;
    this.homePage = (0,utils_router/* getHomePage */.rE)(this.routes[0].path, this.basename, this.customRoutes, this.config.entryPagePath);
    this.originHomePage = this.config.entryPagePath || this.routes[0].path || this.basename;
    this.mount();
    this.navigationBarHandler = new NavigationBarHandler(this);
  }
  return (0,createClass/* default */.A)(PageHandler, [{
    key: "currentPage",
    get: function get() {
      var routePath = (0,utils_router/* getCurrentPage */.p$)(this.routerMode, this.basename);
      return routePath === '/' ? this.homePage : routePath;
    }
  }, {
    key: "appId",
    get: function get() {
      return this.config.appId || 'app';
    }
  }, {
    key: "router",
    get: function get() {
      return this.config.router || {};
    }
  }, {
    key: "routerMode",
    get: function get() {
      return this.router.mode || 'hash';
    }
  }, {
    key: "customRoutes",
    get: function get() {
      return this.router.customRoutes || {};
    }
  }, {
    key: "routes",
    get: function get() {
      return this.config.routes || [];
    }
  }, {
    key: "tabBarList",
    get: function get() {
      var _a;
      return ((_a = this.config.tabBar) === null || _a === void 0 ? void 0 : _a.list) || [];
    }
  }, {
    key: "PullDownRefresh",
    get: function get() {
      return this.config.PullDownRefresh;
    }
  }, {
    key: "animation",
    get: function get() {
      var _a, _b;
      return (_b = (_a = this.config) === null || _a === void 0 ? void 0 : _a.animation) !== null && _b !== void 0 ? _b : this.defaultAnimation;
    }
  }, {
    key: "animationDelay",
    get: function get() {
      var _a;
      return ((0,esm_typeof/* default */.A)(this.animation) === 'object' ? this.animation.delay : this.animation ? (_a = this.defaultAnimation) === null || _a === void 0 ? void 0 : _a.delay : 0) || 0;
    }
  }, {
    key: "animationDuration",
    get: function get() {
      var _a;
      return ((0,esm_typeof/* default */.A)(this.animation) === 'object' ? this.animation.duration : this.animation ? (_a = this.defaultAnimation) === null || _a === void 0 ? void 0 : _a.duration : 0) || 0;
    }
  }, {
    key: "pathname",
    get: function get() {
      return this.router.pathname;
    }
    // Note: 把 pathname 转换为原始路径，主要是处理 customRoutes 和 basename
    ,
    set: function set(p) {
      this.router.pathname = p;
    }
  }, {
    key: "originPathname",
    get: function get() {
      return dist_utils/* routesAlias */.V.getOrigin((0,utils_router/* addLeadingSlash */.tb)((0,utils_router/* stripBasename */.pb)(this.pathname, this.basename)));
    }
  }, {
    key: "basename",
    get: function get() {
      return this.router.basename || '';
    }
  }, {
    key: "pageConfig",
    get: function get() {
      var _this = this;
      var homePage = (0,utils_router/* addLeadingSlash */.tb)(this.homePage);
      return this.routes.find(function (r) {
        var pagePath = (0,utils_router/* addLeadingSlash */.tb)(r.path);
        return [pagePath, homePage].includes(_this.originPathname);
      });
    }
  }, {
    key: "isTabBar",
    value: function isTabBar(pathname) {
      var _a;
      var routePath = (0,utils_router/* addLeadingSlash */.tb)((0,utils_router/* stripBasename */.pb)(pathname, this.basename)).split('?')[0];
      var pagePath = ((_a = Object.entries(this.customRoutes).find(function (_ref) {
        var _ref2 = (0,slicedToArray/* default */.A)(_ref, 2),
          target = _ref2[1];
        if (typeof target === 'string') {
          return target === routePath;
        } else if ((target === null || target === void 0 ? void 0 : target.length) > 0) {
          return target.includes(routePath);
        }
        return false;
      })) === null || _a === void 0 ? void 0 : _a[0]) || routePath;
      return !!pagePath && this.tabBarList.some(function (t) {
        return (0,utils_router/* stripTrailing */.Hl)(t.pagePath) === pagePath;
      });
    }
  }, {
    key: "isDefaultNavigationStyle",
    value: function isDefaultNavigationStyle() {
      var _a, _b;
      var style = (_a = this.config.window) === null || _a === void 0 ? void 0 : _a.navigationStyle;
      if (typeof ((_b = this.pageConfig) === null || _b === void 0 ? void 0 : _b.navigationStyle) === 'string') {
        style = this.pageConfig.navigationStyle;
      }
      return style !== 'custom';
    }
  }, {
    key: "isSamePage",
    value: function isSamePage(page) {
      var routePath = (0,utils_router/* stripBasename */.pb)(this.pathname, this.basename);
      var pagePath = (0,utils_router/* stripBasename */.pb)(page === null || page === void 0 ? void 0 : page.path, this.basename);
      return pagePath.startsWith(routePath + '?');
    }
  }, {
    key: "search",
    get: function get() {
      var search = '?';
      if (this.routerMode === 'hash') {
        var idx = location.hash.indexOf('?');
        if (idx > -1) {
          search = location.hash.slice(idx);
        }
      } else {
        search = location.search;
      }
      return search.substring(1);
    }
  }, {
    key: "usingWindowScroll",
    get: function get() {
      var _a;
      var usingWindowScroll = false;
      if (typeof ((_a = this.pageConfig) === null || _a === void 0 ? void 0 : _a.usingWindowScroll) === 'boolean') {
        usingWindowScroll = this.pageConfig.usingWindowScroll;
      }
      var win = window;
      win.__taroAppConfig || (win.__taroAppConfig = {});
      win.__taroAppConfig.usingWindowScroll = usingWindowScroll;
      return usingWindowScroll;
    }
  }, {
    key: "getQuery",
    value: function getQuery() {
      var stamp = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      var search = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
      var options = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : {};
      search = search ? "".concat(search, "&").concat(this.search) : this.search;
      var query = search ? query_string/* default */.A.parse(search, {
        decode: false
      }) : {};
      query.stamp = stamp;
      return Object.assign(Object.assign({}, query), options);
    }
  }, {
    key: "mount",
    value: function mount() {
      (0,dist_history/* setHistory */.Dh)(this.history, this.basename);
      this.pathname = dist_history/* history */.b6.location.pathname;
      // Note: 注入页面样式
      this.animation && (0,style/* loadAnimateStyle */.Ru)(this.animationDuration);
      (0,style/* loadRouterStyle */.LZ)(this.tabBarList.length > 1, this.usingWindowScroll, this.router.enhanceAnimation);
    }
  }, {
    key: "onReady",
    value: function onReady(page) {
      var onLoad = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : true;
      var _a;
      var pageEl = this.getPageContainer(page);
      if (pageEl && !(pageEl === null || pageEl === void 0 ? void 0 : pageEl['__isReady'])) {
        var el = pageEl.firstElementChild;
        var componentOnReady = el === null || el === void 0 ? void 0 : el['componentOnReady'];
        if (componentOnReady) {
          componentOnReady === null || componentOnReady === void 0 ? void 0 : componentOnReady().then(function () {
            (0,raf/* raf */.er)(function () {
              var _a;
              (_a = page.onReady) === null || _a === void 0 ? void 0 : _a.call(page);
              pageEl['__isReady'] = true;
            });
          });
        } else {
          (_a = page.onReady) === null || _a === void 0 ? void 0 : _a.call(page);
          pageEl['__isReady'] = true;
        }
        onLoad && (pageEl['__page'] = page);
      }
    }
  }, {
    key: "load",
    value: function load(page) {
      var _this2 = this;
      var pageConfig = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      var stampId = arguments.length > 2 ? arguments[2] : undefined;
      var pageNo = arguments.length > 3 && arguments[3] !== undefined ? arguments[3] : 0;
      var _a, _b;
      if (!page) return;
      // NOTE: 页面栈推入太晚可能导致 getCurrentPages 无法获取到当前页面实例
      stack/* default */.A.push(page);
      var param = this.getQuery(stampId, '', page.options);
      var pageEl = this.getPageContainer(page);
      if (pageEl) {
        pageEl.classList.remove('taro_page_shade');
        this.isTabBar(this.pathname) && pageEl.classList.add('taro_tabbar_page');
        this.isDefaultNavigationStyle() && pageEl.classList.add('taro_navigation_page');
        this.addAnimation(pageEl, pageNo === 0);
        (_a = page.onShow) === null || _a === void 0 ? void 0 : _a.call(page);
        this.navigationBarHandler.load();
        this.bindPageEvents(page, pageConfig);
        this.triggerRouterChange();
      } else {
        // FIXME 在 iOS 端快速切换页面时，可能不会执行回调注入对应类名导致 TabBar 白屏
        (_b = page.onLoad) === null || _b === void 0 ? void 0 : _b.call(page, param, function () {
          var _a;
          pageEl = _this2.getPageContainer(page);
          _this2.isTabBar(_this2.pathname) && (pageEl === null || pageEl === void 0 ? void 0 : pageEl.classList.add('taro_tabbar_page'));
          _this2.isDefaultNavigationStyle() && (pageEl === null || pageEl === void 0 ? void 0 : pageEl.classList.add('taro_navigation_page'));
          _this2.addAnimation(pageEl, pageNo === 0);
          (_a = page.onShow) === null || _a === void 0 ? void 0 : _a.call(page);
          _this2.navigationBarHandler.load();
          _this2.onReady(page, true);
          _this2.bindPageEvents(page, pageConfig);
          _this2.triggerRouterChange();
        });
      }
    }
  }, {
    key: "unload",
    value: function unload(page) {
      var _this3 = this;
      var delta = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 1;
      var top = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : false;
      var _a, _b, _c;
      if (!page) return;
      stack/* default */.A.delta = --delta;
      stack/* default */.A.pop();
      if (this.animation && top) {
        if (this.unloadTimer) {
          clearTimeout(this.unloadTimer);
          (_b = (_a = this.lastUnloadPage) === null || _a === void 0 ? void 0 : _a.onUnload) === null || _b === void 0 ? void 0 : _b.call(_a);
          this.unloadTimer = null;
        }
        this.lastUnloadPage = page;
        var pageEl = this.getPageContainer(page);
        pageEl === null || pageEl === void 0 ? void 0 : pageEl.classList.remove('taro_page_stationed');
        pageEl === null || pageEl === void 0 ? void 0 : pageEl.classList.remove('taro_page_show');
        if (pageEl) {
          pageEl.style.zIndex = '1';
        }
        this.unloadTimer = setTimeout(function () {
          var _a, _b;
          _this3.unloadTimer = null;
          (_b = (_a = _this3.lastUnloadPage) === null || _a === void 0 ? void 0 : _a.onUnload) === null || _b === void 0 ? void 0 : _b.call(_a);
          emitter/* eventCenter */.k.trigger('__taroPageOnShowAfterDestroyed');
        }, this.animationDuration);
      } else {
        var _pageEl = this.getPageContainer(page);
        _pageEl === null || _pageEl === void 0 ? void 0 : _pageEl.classList.remove('taro_page_stationed');
        _pageEl === null || _pageEl === void 0 ? void 0 : _pageEl.classList.remove('taro_page_show');
        (_c = page === null || page === void 0 ? void 0 : page.onUnload) === null || _c === void 0 ? void 0 : _c.call(page);
        setTimeout(function () {
          emitter/* eventCenter */.k.trigger('__taroPageOnShowAfterDestroyed');
        }, 0);
      }
      if (delta >= 1) this.unload(stack/* default */.A.last, delta);
    }
  }, {
    key: "show",
    value: function show(page) {
      var _this4 = this;
      var pageConfig = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      var pageNo = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : 0;
      var _a, _b;
      if (!page) return;
      var param = this.getQuery(page['$taroParams']['stamp'], '', page.options);
      var pageEl = this.getPageContainer(page);
      if (pageEl) {
        pageEl.classList.remove('taro_page_shade');
        this.addAnimation(pageEl, pageNo === 0);
        (_a = page.onShow) === null || _a === void 0 ? void 0 : _a.call(page);
        this.navigationBarHandler.load();
        this.bindPageEvents(page, pageConfig);
        this.triggerRouterChange();
      } else {
        (_b = page.onLoad) === null || _b === void 0 ? void 0 : _b.call(page, param, function () {
          var _a;
          pageEl = _this4.getPageContainer(page);
          _this4.addAnimation(pageEl, pageNo === 0);
          (_a = page.onShow) === null || _a === void 0 ? void 0 : _a.call(page);
          _this4.navigationBarHandler.load();
          _this4.onReady(page, false);
          _this4.bindPageEvents(page, pageConfig);
          _this4.triggerRouterChange();
        });
      }
    }
  }, {
    key: "hide",
    value: function hide(page) {
      var _this5 = this;
      var animation = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : false;
      var _a, _b, _c, _d, _e, _f, _g, _h;
      if (!page) return;
      // NOTE: 修复多页并发问题，此处可能因为路由跳转过快，执行时页面可能还没有创建成功
      var pageEl = this.getPageContainer(page);
      if (pageEl) {
        if (animation) {
          if (this.hideTimer) {
            clearTimeout(this.hideTimer);
            this.hideTimer = null;
            (_c = (_b = (_a = this.lastHidePage) === null || _a === void 0 ? void 0 : _a.classList) === null || _b === void 0 ? void 0 : _b.add) === null || _c === void 0 ? void 0 : _c.call(_b, 'taro_page_shade');
          }
          this.lastHidePage = pageEl;
          this.hideTimer = setTimeout(function () {
            _this5.hideTimer = null;
            pageEl.classList.add('taro_page_shade');
          }, this.animationDuration + this.animationDelay);
          (_d = page.onHide) === null || _d === void 0 ? void 0 : _d.call(page);
        } else {
          if (this.hideTimer) {
            clearTimeout(this.hideTimer);
            this.hideTimer = null;
            (_g = (_f = (_e = this.lastHidePage) === null || _e === void 0 ? void 0 : _e.classList) === null || _f === void 0 ? void 0 : _f.add) === null || _g === void 0 ? void 0 : _g.call(_f, 'taro_page_shade');
          }
          (_h = page.onHide) === null || _h === void 0 ? void 0 : _h.call(page);
          pageEl.classList.add('taro_page_shade');
          this.lastHidePage = pageEl;
        }
      } else {
        setTimeout(function () {
          return _this5.hide(page);
        }, 0);
      }
    }
  }, {
    key: "addAnimation",
    value: function addAnimation(pageEl) {
      var _this6 = this;
      var first = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : false;
      if (!pageEl) return;
      if (this.animation && !first) {
        setTimeout(function () {
          pageEl.classList.add('taro_page_show');
          setTimeout(function () {
            pageEl.classList.add('taro_page_stationed');
          }, _this6.animationDuration);
        }, this.animationDelay);
      } else {
        pageEl.classList.add('taro_page_show');
        pageEl.classList.add('taro_page_stationed');
      }
    }
  }, {
    key: "getPageContainer",
    value: function getPageContainer(page) {
      var _a;
      var path = page ? page === null || page === void 0 ? void 0 : page.path : (_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path;
      var id = path === null || path === void 0 ? void 0 : path.replace(/([^a-z0-9\u00a0-\uffff_-])/ig, '\\$1');
      if (page) {
        return document.querySelector(".taro_page#".concat(id));
      }
      var el = id ? document.querySelector(".taro_page#".concat(id)) : document.querySelector('.taro_page') || document.querySelector('.taro_router');
      return el;
    }
  }, {
    key: "getScrollingElement",
    value: function getScrollingElement(page) {
      if (this.usingWindowScroll) return window;
      return this.getPageContainer(page) || window;
    }
  }, {
    key: "bindPageEvents",
    value: function bindPageEvents(page) {
      var config = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      var _a;
      var scrollEl = this.getScrollingElement(page);
      var distance = config.onReachBottomDistance || ((_a = this.config.window) === null || _a === void 0 ? void 0 : _a.onReachBottomDistance) || 50;
      bindPageScroll(page, scrollEl, distance);
      bindPageResize(page);
    }
  }, {
    key: "triggerRouterChange",
    value: function triggerRouterChange() {
      var _this7 = this;
      /**
       * @tarojs/runtime 中生命周期跑在 promise 中，所以这里需要 setTimeout 延迟事件调用
       * TODO 考虑将生命周期返回 Promise，用于处理相关事件调用顺序
       */
      setTimeout(function () {
        emitter/* eventCenter */.k.trigger('__afterTaroRouterChange', {
          toLocation: {
            path: _this7.pathname
          }
        });
      }, 0);
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/router/spa.js











var createStampId = (0,utils/* incrementId */.F$)();
var launchStampId = createStampId();
function createRouter(history, app, config, framework) {
  var _this = this;
  var _a, _b;
  if (typeof app.onUnhandledRejection === 'function') {
    window.addEventListener('unhandledrejection', app.onUnhandledRejection);
  }
  RouterConfig.config = config;
  var handler = new PageHandler(config, history);
  // Note: 弱网情况下，快速切换 tab，会造成同个页面实例被多次挂在到页面上，原因是资源请求是异步的，短时间内发起多个请求，
  // 会在资源加载完成后，同时走到挂载的逻辑，造成 pageStampId 更新不及时，两个 page 的Id 相同，后面很多操作是通过 getElementById 来进行的
  // 所以需要加一个锁来应对这个情况
  var pageLock = {};
  dist_utils/* routesAlias */.V.set(handler.router.customRoutes);
  var basename = handler.router.basename;
  var routes = handler.routes.map(function (route) {
    var routePath = (0,utils_router/* addLeadingSlash */.tb)(route.path);
    var paths = dist_utils/* routesAlias */.V.getAll(routePath);
    return {
      path: paths.length < 1 ? routePath : paths,
      action: route.load
    };
  });
  var router = new universal_router_module/* default */.A(routes, {
    baseUrl: basename || ''
  });
  var launchParam = {
    path: handler.currentPage,
    query: handler.getQuery(launchStampId),
    scene: 0,
    shareTicket: '',
    referrerInfo: {}
  };
  emitter/* eventCenter */.k.trigger('__taroRouterLaunch', launchParam);
  (_a = app.onLaunch) === null || _a === void 0 ? void 0 : _a.call(app, launchParam);
  app.onError && window.addEventListener('error', function (e) {
    var _a;
    return (_a = app.onError) === null || _a === void 0 ? void 0 : _a.call(app, e.message);
  });
  var render = function render(_c) {
    return (0,tslib_es6/* __awaiter */.sH)(_this, [_c], void 0, function (_ref) {
      var location = _ref.location,
        action = _ref.action;
      return /*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee() {
        var _d, _e, _f, _g, _h, _j, _k, _l, currentPathname, element, context, params, routerPath, currentLock, postLock, result, _yield$Promise$all, _yield$Promise$all2, notFoundEvent, pathname, pageConfig, enablePullDownRefresh, navigationStyle, navigationBarTextStyle, navigationBarBackgroundColor, currentPage, methodName, cacheTabs, shouldLoad, key, firstIns, prevIndex, delta, _delta, el, loadConfig, stacksIndex, pageStampId, page, _t;
        return (0,regenerator/* default */.A)().w(function (_context) {
          while (1) switch (_context.p = _context.n) {
            case 0:
              // Note: 由于下面有异步加载操作 先不要在这里去设置 handler.pathname
              currentPathname = decodeURI(location.pathname);
              if ((_d = window.__taroAppConfig) === null || _d === void 0 ? void 0 : _d.usingWindowScroll) window.scrollTo(0, 0);
              emitter/* eventCenter */.k.trigger('__taroRouterChange', {
                toLocation: {
                  path: currentPathname
                }
              });
              routerPath = handler.router.forcePath || currentPathname;
              pageLock[routerPath] = typeof pageLock[routerPath] === 'number' ? pageLock[routerPath] + 1 : 1;
              currentLock = pageLock[routerPath];
              _context.p = 1;
              _context.n = 2;
              return router.resolve(routerPath);
            case 2:
              result = _context.v;
              _context.n = 3;
              return Promise.all(result);
            case 3:
              _yield$Promise$all = _context.v;
              _yield$Promise$all2 = (0,slicedToArray/* default */.A)(_yield$Promise$all, 3);
              element = _yield$Promise$all2[0];
              context = _yield$Promise$all2[1];
              params = _yield$Promise$all2[2];
              postLock = pageLock[routerPath];
              _context.n = 7;
              break;
            case 4:
              _context.p = 4;
              _t = _context.v;
              if (!(_t.status === 404)) {
                _context.n = 5;
                break;
              }
              notFoundEvent = {
                isEntryPage: stack/* default */.A.length === 0,
                path: currentPathname,
                query: handler.getQuery(createStampId())
              };
              (_e = app.onPageNotFound) === null || _e === void 0 ? void 0 : _e.call(app, notFoundEvent);
              emitter/* eventCenter */.k.trigger('__taroRouterNotFound', notFoundEvent);
              _context.n = 7;
              break;
            case 5:
              if (!/Loading hot update .* failed./.test(_t.message)) {
                _context.n = 6;
                break;
              }
              // NOTE: webpack5 与 prebundle 搭配使用时，开发环境下初次启动时偶发错误，由于 HMR 加载 chunk hash 错误，导致热更新失败
              window.location.reload();
              _context.n = 7;
              break;
            case 6:
              throw _t;
            case 7:
              if (!(!element || currentLock !== postLock)) {
                _context.n = 8;
                break;
              }
              return _context.a(2);
            case 8:
              // Note: 异步结束后，在设置 handler.pathname
              // context.pathname 在 universal-router 被处理过了，是发起资源请求的时候传入的 pathname，即 await router.resolve(routerPath) 这个 routerPath
              handler.pathname = context.pathname;
              pathname = handler.pathname, pageConfig = handler.pageConfig;
              enablePullDownRefresh = ((_f = config === null || config === void 0 ? void 0 : config.window) === null || _f === void 0 ? void 0 : _f.enablePullDownRefresh) || false;
              navigationStyle = ((_g = config === null || config === void 0 ? void 0 : config.window) === null || _g === void 0 ? void 0 : _g.navigationStyle) || 'default';
              navigationBarTextStyle = ((_h = config === null || config === void 0 ? void 0 : config.window) === null || _h === void 0 ? void 0 : _h.navigationBarTextStyle) || 'white';
              navigationBarBackgroundColor = ((_j = config === null || config === void 0 ? void 0 : config.window) === null || _j === void 0 ? void 0 : _j.navigationBarBackgroundColor) || '#000000';
              if (pageConfig) {
                if (typeof pageConfig.enablePullDownRefresh === 'boolean') {
                  enablePullDownRefresh = pageConfig.enablePullDownRefresh;
                }
                if (typeof pageConfig.navigationStyle === 'string') {
                  navigationStyle = pageConfig.navigationStyle;
                }
                if (typeof pageConfig.navigationBarTextStyle === 'string') {
                  navigationBarTextStyle = pageConfig.navigationBarTextStyle;
                }
                if (typeof pageConfig.navigationBarBackgroundColor === 'string') {
                  navigationBarBackgroundColor = pageConfig.navigationBarBackgroundColor;
                }
              }
              emitter/* eventCenter */.k.trigger('__taroSetNavigationStyle', navigationStyle, navigationBarTextStyle, navigationBarBackgroundColor);
              currentPage = current/* Current */.E.page;
              methodName = (_k = stack/* default */.A.method) !== null && _k !== void 0 ? _k : '';
              cacheTabs = stack/* default */.A.getTabs();
              shouldLoad = false;
              stack/* default */.A.method = '';
              if (!(methodName === 'reLaunch')) {
                _context.n = 9;
                break;
              }
              handler.unload(currentPage, stack/* default */.A.length);
              // NOTE: 同时卸载缓存在tabs里面的页面实例
              for (key in cacheTabs) {
                if (cacheTabs[key]) {
                  handler.unload(cacheTabs[key]);
                  stack/* default */.A.removeTab(key);
                }
              }
              shouldLoad = true;
              _context.n = 13;
              break;
            case 9:
              if (!(currentPage && handler.isTabBar(pathname))) {
                _context.n = 12;
                break;
              }
              if (!handler.isSamePage(currentPage)) {
                _context.n = 10;
                break;
              }
              return _context.a(2);
            case 10:
              if (handler.isTabBar(currentPage.path)) {
                // NOTE: 从 tabBar 页面切换到 tabBar 页面
                handler.hide(currentPage);
                stack/* default */.A.pushTab(currentPage.path.split('?')[0]);
              } else if (stack/* default */.A.length > 0) {
                firstIns = stack/* default */.A.getItem(0);
                if (handler.isTabBar(firstIns.path)) {
                  handler.unload(currentPage, stack/* default */.A.length - 1, true);
                  stack/* default */.A.pushTab(firstIns.path.split('?')[0]);
                } else {
                  handler.unload(currentPage, stack/* default */.A.length, true);
                }
              }
              if (!cacheTabs[pathname]) {
                _context.n = 11;
                break;
              }
              stack/* default */.A.popTab(pathname);
              return _context.a(2, handler.show(stack/* default */.A.getItem(0), pageConfig, 0));
            case 11:
              shouldLoad = true;
              _context.n = 13;
              break;
            case 12:
              if (action === 'POP') {
                // NOTE: 浏览器事件退后多次时，该事件只会被触发一次
                prevIndex = stack/* default */.A.getPrevIndex(pathname);
                delta = stack/* default */.A.getDelta(pathname); // NOTE: Safari 内核浏览器在非应用页面返回上一页时，会触发额外的 POP 事件，此处需避免当前页面被错误卸载
                if (currentPage !== stack/* default */.A.getItem(prevIndex)) {
                  handler.unload(currentPage, delta, prevIndex > -1);
                  if (prevIndex > -1) {
                    emitter/* eventCenter */.k.once('__taroPageOnShowAfterDestroyed', function () {
                      handler.show(stack/* default */.A.getItem(prevIndex), pageConfig, prevIndex);
                    });
                  } else {
                    shouldLoad = true;
                  }
                }
              } else if (action === 'REPLACE') {
                _delta = stack/* default */.A.getDelta(pathname); // NOTE: 页面路由记录并不会清空，只是移除掉缓存的 stack 以及页面
                handler.unload(currentPage, _delta);
                shouldLoad = true;
              } else if (action === 'PUSH') {
                handler.hide(currentPage, true);
                shouldLoad = true;
              }
            case 13:
              if (shouldLoad || stack/* default */.A.length < 1) {
                el = (_l = element.default) !== null && _l !== void 0 ? _l : element;
                loadConfig = Object.assign({}, pageConfig);
                stacksIndex = stack/* default */.A.length;
                delete loadConfig['path'];
                delete loadConfig['load'];
                pageStampId = '';
                if (launchStampId) {
                  pageStampId = launchStampId;
                  launchStampId = '';
                } else {
                  pageStampId = createStampId();
                }
                page = (0,common/* createPageConfig */.eU)(enablePullDownRefresh ? runtime_hooks/* hooks */.JL.call('createPullDownComponent', el, pathname, framework, handler.PullDownRefresh, pageStampId) : el, pathname + (0,common/* stringify */.As)(handler.getQuery(pageStampId)), {}, loadConfig);
                if (params) page.options = params;
                handler.load(page, pageConfig, pageStampId, stacksIndex);
              }
            case 14:
              return _context.a(2);
          }
        }, _callee, null, [[1, 4]]);
      })();
    });
  };
  var routePath = (0,utils_router/* addLeadingSlash */.tb)((0,utils_router/* stripBasename */.pb)(history.location.pathname, handler.basename));
  if (routePath === '/') {
    history.replace((0,dist_history/* prependBasename */.RW)(handler.homePage + history.location.search));
  }
  render({
    location: history.location,
    action: node_modules_history/* Action */.rc.Push
  });
  (_b = app.onShow) === null || _b === void 0 ? void 0 : _b.call(app, launchParam);
  window.addEventListener('visibilitychange', function () {
    var _a, _b, _c, _d, _e, _f, _g;
    var currentPath = ((_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path) || '';
    var path = currentPath.substring(0, currentPath.indexOf('?'));
    var param = {};
    // app的 onShow/onHide 生命周期的路径信息为当前页面的路径
    Object.assign(param, launchParam, {
      path: path
    });
    if (document.visibilityState === 'visible') {
      (_b = app.onShow) === null || _b === void 0 ? void 0 : _b.call(app, param);
      // 单页面app显示后一刻会触发当前 page.onShow 生命周期函数
      (_d = (_c = current/* Current */.E.page) === null || _c === void 0 ? void 0 : _c.onShow) === null || _d === void 0 ? void 0 : _d.call(_c);
    } else {
      // 单页面app隐藏前一刻会触发当前 page.onHide 生命周期函数
      if ((_e = current/* Current */.E.page) === null || _e === void 0 ? void 0 : _e.path) {
        (0,common/* safeExecute */.V5)((_f = current/* Current */.E.page) === null || _f === void 0 ? void 0 : _f.path, 'onHide');
      }
      (_g = app.onHide) === null || _g === void 0 ? void 0 : _g.call(app, param);
    }
  });
  return history.listen(render);
}


/***/ }),

/***/ 7519:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   A: function() { return /* binding */ stacks; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(6769);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(2901);



var Stacks = /*#__PURE__*/function () {
  function Stacks() {
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, Stacks);
    this.stacks = [];
    this.backDelta = 0;
    this.tabs = {};
    this.methodName = '';
  }
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(Stacks, [{
    key: "delta",
    get: function get() {
      return this.backDelta;
    },
    set: function set(delta) {
      if (delta > 0) {
        this.backDelta = delta;
      } else if (this.backDelta > 0) {
        --this.backDelta;
      } else {
        this.backDelta = 0;
      }
    }
  }, {
    key: "method",
    get: function get() {
      return this.methodName;
    },
    set: function set(methodName) {
      this.methodName = methodName;
    }
  }, {
    key: "length",
    get: function get() {
      return this.stacks.length;
    }
  }, {
    key: "last",
    get: function get() {
      return this.stacks[this.length - 1];
    }
  }, {
    key: "get",
    value: function get() {
      return this.stacks;
    }
  }, {
    key: "getItem",
    value: function getItem(index) {
      return this.stacks[index];
    }
  }, {
    key: "getLastIndex",
    value: function getLastIndex(pathname) {
      var stateWith = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 1;
      var list = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(this.stacks).reverse();
      return list.findIndex(function (page, i) {
        var _a;
        return i >= stateWith && ((_a = page.path) === null || _a === void 0 ? void 0 : _a.replace(/\?.*/g, '')) === pathname;
      });
    }
  }, {
    key: "getDelta",
    value: function getDelta(pathname) {
      if (this.backDelta >= 1) {
        return this.backDelta;
      }
      var index = this.getLastIndex(pathname);
      // NOTE: 此处为了修复浏览器后退多级页面，在大量重复路由状况下可能出现判断错误的情况 （增强判断能力只能考虑在 query 中新增参数来判断，暂时搁置）
      return index > 0 ? index : 1;
    }
  }, {
    key: "getPrevIndex",
    value: function getPrevIndex(pathname) {
      var stateWith = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 1;
      var lastIndex = this.getLastIndex(pathname, stateWith);
      if (lastIndex < 0) {
        return -1;
      }
      return this.length - 1 - lastIndex;
    }
  }, {
    key: "pop",
    value: function pop() {
      return this.stacks.pop();
    }
  }, {
    key: "push",
    value: function push(page) {
      return this.stacks.push(page);
    }
  }, {
    key: "getTabs",
    value: function getTabs() {
      return this.tabs;
    }
  }, {
    key: "pushTab",
    value: function pushTab(path) {
      this.tabs[path] = this.last;
      this.pop();
    }
  }, {
    key: "popTab",
    value: function popTab(path) {
      this.push(this.tabs[path]);
      delete this.tabs[path];
    }
  }, {
    key: "removeTab",
    value: function removeTab(path) {
      delete this.tabs[path];
    }
  }]);
}();
var stacks = new Stacks();


/***/ }),

/***/ 400:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   LZ: function() { return /* binding */ loadRouterStyle; },
/* harmony export */   Ru: function() { return /* binding */ loadAnimateStyle; },
/* harmony export */   rP: function() { return /* binding */ loadNavigationBarStyle; }
/* harmony export */ });
/* unused harmony export addStyle */
/**
 * 插入页面动画需要的样式
 */
function loadAnimateStyle() {
  var ms = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 300;
  var css = "\nbody {\n  /* \u9632\u6B62 iOS \u9875\u9762\u6EDA\u52A8 */\n  overflow: hidden;\n}\n.taro_router > .taro_page {\n  position: absolute;\n  left: 0;\n  top: 0;\n  width: 100%;\n  height: 100%;\n  background-color: #fff;\n  transform: translate(100%, 0);\n  transition: transform ".concat(ms, "ms;\n  z-index: 0;\n}\n\n.taro_router > .taro_page.taro_tabbar_page,\n.taro_router > .taro_page.taro_page_show.taro_page_stationed {\n  transform: none;\n  transition: none;\n}\n\n.taro_router > .taro_page.taro_page_show {\n  transform: translate(0, 0);\n}\n");
  addStyle(css);
}
/**
 * 插入路由相关样式
 */
function loadRouterStyle(enableTabBar, enableWindowScroll, enhanceAnimation) {
  var css = "\n  .taro_router {\n    position: relative;\n    width: 100%;\n    height: 100%;\n  }\n\n  .taro_page {\n    width: 100%;\n    height: 100%;\n".concat(enableWindowScroll ? '' : "\n    overflow-x: hidden;\n    overflow-y: scroll;\n    max-height: 100vh;\n", "\n  }\n").concat(enableTabBar ? "\n  .taro-tabbar__container {\n      height:100%;\n  }\n  .taro-tabbar__panel {\n      height: 100%;\n  }\n  .taro-tabbar__container > .taro-tabbar__panel {\n    overflow: hidden;\n  }\n\n  .taro-tabbar__container > .taro-tabbar__panel > .taro_page.taro_tabbar_page {\n    max-height: calc(100vh - var(--taro-tabbar-height) - constant(safe-area-inset-bottom));\n    max-height: calc(100vh - var(--taro-tabbar-height) - env(safe-area-inset-bottom));\n  }\n\n" : '', "\n").concat(enhanceAnimation ? ".taro_page_shade:has(+.taro_page_stationed),\n  .taro_page_shade.taro_tabbar_page,\n  .taro_router > .taro_page.taro_page_show.taro_page_stationed:not(.taro_page_shade):not(.taro_tabbar_page):not(:last-child):has(+.taro_page_stationed) {\n    display: none;\n  }" : " .taro_page_shade,\n  .taro_router > .taro_page.taro_page_show.taro_page_stationed:not(.taro_page_shade):not(.taro_tabbar_page):not(:last-child) {\n    display: none;\n  }", "\n");
  addStyle(css);
}
/**
 * 插入导航栏相关的样式
*/
function loadNavigationBarStyle() {
  var css = "\n  .taro-navigation-bar-show {\n    display: flex;\n    background: white;\n    position: sticky;\n    z-index: 500;\n    top: 0;\n    padding-bottom: 8px;\n    padding-top: calc(env(safe-area-inset-top) + 8px);\n    justify-content: center;\n    align-items: center;\n  }\n\n  .taro-navigation-bar-hide {\n    display: none;\n  }\n\n  .taro-navigation-bar-title-wrap {\n    display: flex;\n    height: 24px;\n  }\n\n  .taro-navigation-bar-title-wrap > .taro-navigation-bar-loading {\n    display: none;\n    animation: loading 2s linear infinite;\n  }\n\n  .taro-navigation-bar-title-wrap .taro-navigation-bar-loading.taro-navigation-bar-loading-show {\n    display: flex;\n  }\n\n  .taro-navigation-bar-title-wrap > .taro-navigation-bar-title {\n    font-size: 24px;\n    height: 24px;\n    line-height: 24px;\n    max-width: 100px;\n    white-space: nowrap;\n    overflow: hidden;\n    line-height: 24px;\n    text-overflow: ellipsis;\n  }\n\n  @keyframes loading {\n    from {\n      transform: rotate(0deg);\n    }\n    to {\n      transform: rotate(360deg);\n    }\n  }\n\n  @keyframes loading {\n    from {\n      transform: rotate(0deg);\n    }\n    to {\n      transform: rotate(360deg);\n    }\n  }\n\n  .taro-navigation-bar-no-icon > .taro-navigation-bar-home {\n    display: none;\n  }\n\n  .taro-navigation-bar-no-icon > .taro-navigation-bar-back {\n    display: none;\n  }\n\n  .taro-navigation-bar-home-icon > .taro-navigation-bar-home {\n    display: flex;\n    left: 8px;\n    position: absolute;\n    width: 24px;\n    height: 24px;\n  }\n\n  .taro-navigation-bar-back-icon > .taro-navigation-bar-back {\n    display: flex;\n    left: 8px;\n    position: absolute;\n    width: 24px;\n    height: 24px;\n  }\n";
  addStyle(css);
}
function addStyle(css) {
  if (!css) return;
  var style = document.createElement('style');
  style.innerHTML = css;
  document.getElementsByTagName('head')[0].appendChild(style);
}


/***/ }),

/***/ 287:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   V: function() { return /* binding */ routesAlias; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSpread_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(8018);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(6769);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(2901);
/* harmony import */ var _tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(5445);





var RoutesAlias = /*#__PURE__*/function () {
  function RoutesAlias() {
    var _this = this;
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, RoutesAlias);
    this.conf = [];
    this.getConfig = function () {
      var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      var customRoute = _this.conf.filter(function (arr) {
        return arr.includes(url);
      });
      return customRoute[0];
    };
    this.getOrigin = function () {
      var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      var _a;
      return ((_a = _this.getConfig(url)) === null || _a === void 0 ? void 0 : _a[0]) || url;
    };
    this.getAlias = function () {
      var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      var _a;
      return ((_a = _this.getConfig(url)) === null || _a === void 0 ? void 0 : _a[1]) || url;
    };
    this.getAll = function () {
      var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
      return _this.conf.filter(function (arr) {
        return arr.includes(url);
      }).reduceRight(function (p, a) {
        p.unshift(a[1]);
        return p;
      }, []);
    };
  }
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(RoutesAlias, [{
    key: "set",
    value: function set() {
      var _this2 = this;
      var customRoutes = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      var _loop = function _loop(key) {
        var path = customRoutes[key];
        key = (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .addLeadingSlash */ .tb)(key);
        if (typeof path === 'string') {
          _this2.conf.push([key, (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .addLeadingSlash */ .tb)(path)]);
        } else if ((path === null || path === void 0 ? void 0 : path.length) > 0) {
          var _this2$conf;
          (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSpread_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)((_this2$conf = _this2.conf).push, _this2$conf, (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(path.map(function (p) {
            return [key, (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_2__/* .addLeadingSlash */ .tb)(p)];
          })));
        }
      };
      for (var key in customRoutes) {
        _loop(key);
      }
    }
  }]);
}();
var routesAlias = new RoutesAlias();


/***/ }),

/***/ 2208:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   er: function() { return /* binding */ _raf; }
/* harmony export */ });
/* unused harmony exports caf, now */
// https://github.com/myrne/performance-now
var now;
(function () {
  var loadTime;
  if (typeof performance !== 'undefined' && performance !== null && performance.now) {
    now = function now() {
      return performance.now();
    };
  } else if (Date.now) {
    loadTime = Date.now();
    now = function now() {
      return Date.now() - loadTime;
    };
  } else {
    loadTime = new Date().getTime();
    now = function now() {
      return new Date().getTime() - loadTime;
    };
  }
})();
var lastTime = 0;
// https://gist.github.com/paulirish/1579671
// https://gist.github.com/jalbam/5fe05443270fa6d8136238ec72accbc0
var _raf =  true ? requestAnimationFrame : 0;
var _caf = (/* unused pure expression or super */ null && ( true ? cancelAnimationFrame : 0));


/***/ }),

/***/ 1453:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   fC: function() { return /* binding */ taroLocationProvider; },
/* harmony export */   mw: function() { return /* binding */ taroWindowProvider; }
/* harmony export */ });
/* unused harmony exports TaroWindow, taroHistoryProvider */
/* harmony import */ var _env_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(4527);














var TaroWindow = /*#__PURE__*/(/* unused pure expression or super */ null && (function (_Events) {
  function TaroWindow() {
    var _this;
    _classCallCheck(this, TaroWindow);
    _this = _callSuper(this, TaroWindow);
    _this.navigator = nav;
    _this.requestAnimationFrame = _raf;
    _this.cancelAnimationFrame = _caf;
    _this.getComputedStyle = taroGetComputedStyleProvider;
    var globalProperties = [].concat(_toConsumableArray(Object.getOwnPropertyNames(__webpack_require__.g || {})), _toConsumableArray(Object.getOwnPropertySymbols(__webpack_require__.g || {})));
    globalProperties.forEach(function (property) {
      if (property === 'atob' || property === 'document') return;
      if (!Object.prototype.hasOwnProperty.call(_this, property)) {
        // 防止小程序环境下，window 上的某些 get 属性在赋值时报错
        try {
          _this[property] = __webpack_require__.g[property];
        } catch (e) {
          if (false) {}
        }
      }
    });
    _this.Date || (_this.Date = Date);
    // 应用启动时，提供给需要读取历史信息的库使用
    _this.location = new Location({
      window: _this
    });
    // @ts-ignore
    _this.history = new History(_this.location, {
      window: _this
    });
    _this.initEvent();
    return _this;
  }
  _inherits(TaroWindow, _Events);
  return _createClass(TaroWindow, [{
    key: "initEvent",
    value: function initEvent() {
      var _location = this.location;
      var _history = this.history;
      this.on(CONTEXT_ACTIONS.INIT, function (pageId) {
        // 页面 onload，为该页面建立新的上下文信息
        _location.trigger(CONTEXT_ACTIONS.INIT, pageId);
      }, null);
      this.on(CONTEXT_ACTIONS.RECOVER, function (pageId) {
        // 页面 onshow，恢复当前页面的上下文信息
        _location.trigger(CONTEXT_ACTIONS.RECOVER, pageId);
        _history.trigger(CONTEXT_ACTIONS.RECOVER, pageId);
      }, null);
      this.on(CONTEXT_ACTIONS.RESTORE, function (pageId) {
        // 页面 onhide，缓存当前页面的上下文信息
        _location.trigger(CONTEXT_ACTIONS.RESTORE, pageId);
        _history.trigger(CONTEXT_ACTIONS.RESTORE, pageId);
      }, null);
      this.on(CONTEXT_ACTIONS.DESTROY, function (pageId) {
        // 页面 onunload，清除当前页面的上下文信息
        _location.trigger(CONTEXT_ACTIONS.DESTROY, pageId);
        _history.trigger(CONTEXT_ACTIONS.DESTROY, pageId);
      }, null);
    }
  }, {
    key: "document",
    get: function get() {
      return env.document;
    }
  }, {
    key: "addEventListener",
    value: function addEventListener(event, callback) {
      if (!isString(event)) return;
      this.on(event, callback, null);
    }
  }, {
    key: "removeEventListener",
    value: function removeEventListener(event, callback) {
      if (!isString(event)) return;
      this.off(event, callback, null);
    }
  }, {
    key: "setTimeout",
    value: function (_setTimeout) {
      function setTimeout() {
        return _setTimeout.apply(this, arguments);
      }
      setTimeout.toString = function () {
        return _setTimeout.toString();
      };
      return setTimeout;
    }(function () {
      return setTimeout.apply(void 0, arguments);
    })
  }, {
    key: "clearTimeout",
    value: function (_clearTimeout) {
      function clearTimeout() {
        return _clearTimeout.apply(this, arguments);
      }
      clearTimeout.toString = function () {
        return _clearTimeout.toString();
      };
      return clearTimeout;
    }(function () {
      return clearTimeout.apply(void 0, arguments);
    })
  }]);
}(Events))); // Note: 小程序端 vite 打包成 commonjs，const window = xxx 会报错，所以把 window 改为 taroWindowProvider，location 和 history 同理
var taroWindowProvider =  true ? _env_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A.window : 0;
var taroLocationProvider = taroWindowProvider.location;
var taroHistoryProvider = taroWindowProvider.history;


/***/ }),

/***/ 8850:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   GK: function() { return /* binding */ TIME_STAMP; },
/* harmony export */   HT: function() { return /* binding */ EVENT_CALLBACK_RESULT; },
/* harmony export */   IB: function() { return /* binding */ ON_READY; },
/* harmony export */   MR: function() { return /* binding */ CONTAINER; },
/* harmony export */   OC: function() { return /* binding */ KEY_CODE; },
/* harmony export */   Qn: function() { return /* binding */ TARGET; },
/* harmony export */   XT: function() { return /* binding */ ON_HIDE; },
/* harmony export */   ZE: function() { return /* binding */ TYPE; },
/* harmony export */   _0: function() { return /* binding */ ON_SHOW; },
/* harmony export */   bO: function() { return /* binding */ INPUT; },
/* harmony export */   m$: function() { return /* binding */ CURRENT_TARGET; },
/* harmony export */   nG: function() { return /* binding */ CONFIRM; },
/* harmony export */   r7: function() { return /* binding */ ROOT_STR; },
/* harmony export */   vx: function() { return /* binding */ TOUCHMOVE; },
/* harmony export */   zP: function() { return /* binding */ PAGE_INIT; },
/* harmony export */   zV: function() { return /* binding */ ON_LOAD; }
/* harmony export */ });
/* unused harmony exports A, APP, BEHAVIORS, BODY, CATCHMOVE, CATCH_VIEW, CHANGE, CLASS, CLICK_VIEW, COMMENT, COMPILE_MODE, CONTEXT_ACTIONS, CUSTOM_WRAPPER, DATASET, DATE, DOCUMENT_ELEMENT_NAME, DOCUMENT_FRAGMENT, EXTERNAL_CLASSES, FOCUS, HEAD, HOOKS_APP_ID, HTML, ID, OBJECT, OPTIONS, PROPERTY_THRESHOLD, PROPS, PURE_VIEW, SET_DATA, SET_TIMEOUT, STATIC_VIEW, STYLE, TARO_RUNTIME, UID, VALUE, VIEW */
var PROPERTY_THRESHOLD = 2046;
var TARO_RUNTIME = 'Taro runtime';
var HOOKS_APP_ID = 'taro-app';
var SET_DATA = '小程序 setData';
var PAGE_INIT = '页面初始化';
var ROOT_STR = 'root';
var HTML = 'html';
var HEAD = 'head';
var BODY = 'body';
var APP = 'app';
var CONTAINER = 'container';
var DOCUMENT_ELEMENT_NAME = '#document';
var DOCUMENT_FRAGMENT = 'document-fragment';
var ID = 'id';
var UID = 'uid';
var CLASS = 'class';
var STYLE = 'style';
var FOCUS = 'focus';
var VIEW = 'view';
var STATIC_VIEW = 'static-view';
var PURE_VIEW = 'pure-view';
var CLICK_VIEW = 'click-view';
var PROPS = 'props';
var DATASET = 'dataset';
var OBJECT = 'object';
var VALUE = 'value';
var INPUT = 'input';
var CHANGE = 'change';
var CUSTOM_WRAPPER = 'custom-wrapper';
var TARGET = 'target';
var CURRENT_TARGET = 'currentTarget';
var TYPE = 'type';
var CONFIRM = 'confirm';
var TIME_STAMP = 'timeStamp';
var KEY_CODE = 'keyCode';
var TOUCHMOVE = 'touchmove';
var DATE = 'Date';
var SET_TIMEOUT = 'setTimeout';
var COMPILE_MODE = 'compileMode';
var CATCHMOVE = 'catchMove';
var CATCH_VIEW = 'catch-view';
var COMMENT = 'comment';
var ON_LOAD = 'onLoad';
var ON_READY = 'onReady';
var ON_SHOW = 'onShow';
var ON_HIDE = 'onHide';
var OPTIONS = 'options';
var EXTERNAL_CLASSES = 'externalClasses';
var EVENT_CALLBACK_RESULT = 'e_result';
var BEHAVIORS = 'behaviors';
var A = 'a';
// 页面上下文切换时的行为
var CONTEXT_ACTIONS;
(function (CONTEXT_ACTIONS) {
  CONTEXT_ACTIONS["INIT"] = "0";
  CONTEXT_ACTIONS["RESTORE"] = "1";
  CONTEXT_ACTIONS["RECOVER"] = "2";
  CONTEXT_ACTIONS["DESTROY"] = "3";
})(CONTEXT_ACTIONS || (CONTEXT_ACTIONS = {}));


/***/ }),

/***/ 6273:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   E: function() { return /* binding */ Current; },
/* harmony export */   n: function() { return /* binding */ getCurrentInstance; }
/* harmony export */ });
var Current = {
  app: null,
  router: null,
  page: null
};
var getCurrentInstance = function getCurrentInstance() {
  return Current;
};


/***/ }),

/***/ 3663:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  eU: function() { return /* binding */ createPageConfig; },
  zk: function() { return /* binding */ getPageInstance; },
  wT: function() { return /* binding */ injectPageInstance; },
  V5: function() { return /* binding */ safeExecute; },
  As: function() { return /* binding */ stringify; }
});

// UNUSED EXPORTS: createComponentConfig, createRecursiveComponentConfig, getOnHideEventKey, getOnReadyEventKey, getOnShowEventKey, getPath, removePageInstance

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/toConsumableArray.js + 2 modules
var toConsumableArray = __webpack_require__(6769);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/callSpread.js
var callSpread = __webpack_require__(8018);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/defineProperty.js
var defineProperty = __webpack_require__(4467);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/slicedToArray.js + 2 modules
var slicedToArray = __webpack_require__(9831);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/runtime-hooks.js
var runtime_hooks = __webpack_require__(9340);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/is.js
var is = __webpack_require__(9517);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/utils.js
var utils = __webpack_require__(8920);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/event-channel.js
var event_channel = __webpack_require__(7547);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/bom/raf.js
var raf = __webpack_require__(2208);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/constants/index.js
var constants = __webpack_require__(8850);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/current.js
var current = __webpack_require__(6273);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/env.js
var dist_env = __webpack_require__(4527);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/index.js
var dist_utils = __webpack_require__(1878);
;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/dom/event.js







// Taro 事件对象。以 Web 标准的事件对象为基础，加入小程序事件对象中携带的部分信息，并模拟实现事件冒泡。
var TaroEvent = /*#__PURE__*/function () {
  function TaroEvent(type, opts, event) {
    (0,classCallCheck/* default */.A)(this, TaroEvent);
    this._stop = false;
    this._end = false;
    this.defaultPrevented = false;
    // Mouse Event botton property, it's used in 3rd lib, like react-router. default 0 in general
    this.button = 0;
    // timestamp can either be hi-res ( relative to page load) or low-res (relative to UNIX epoch)
    // here use hi-res timestamp
    this.timeStamp = Date.now();
    this.type = type.toLowerCase();
    this.mpEvent = event;
    this.bubbles = Boolean(opts && opts.bubbles);
    this.cancelable = Boolean(opts && opts.cancelable);
  }
  return (0,createClass/* default */.A)(TaroEvent, [{
    key: "stopPropagation",
    value: function stopPropagation() {
      this._stop = true;
    }
  }, {
    key: "stopImmediatePropagation",
    value: function stopImmediatePropagation() {
      this._end = this._stop = true;
    }
  }, {
    key: "preventDefault",
    value: function preventDefault() {
      this.defaultPrevented = true;
    }
  }, {
    key: "target",
    get: function get() {
      var _a, _b, _c, _d, _e;
      var cacheTarget = this.cacheTarget;
      if (!cacheTarget) {
        var target = Object.create(((_a = this.mpEvent) === null || _a === void 0 ? void 0 : _a.target) || null);
        var currentEle = dist_env/* default */.A.document.getElementById(((_b = target.dataset) === null || _b === void 0 ? void 0 : _b.sid) || target.id || null);
        // Note：优先判断冒泡场景alipay的targetDataset的sid, 不然冒泡场景target属性吐出不对，其余拿取当前绑定id
        var element = dist_env/* default */.A.document.getElementById(((_c = target.targetDataset) === null || _c === void 0 ? void 0 : _c.sid) || ((_d = target.dataset) === null || _d === void 0 ? void 0 : _d.sid) || target.id || null);
        target.dataset = Object.assign(Object.assign({}, currentEle !== null ? currentEle.dataset : utils/* EMPTY_OBJ */.MZ), element !== null ? element.dataset : utils/* EMPTY_OBJ */.MZ);
        for (var key in (_e = this.mpEvent) === null || _e === void 0 ? void 0 : _e.detail) {
          target[key] = this.mpEvent.detail[key];
        }
        this.cacheTarget = target;
        return target;
      } else {
        return cacheTarget;
      }
    }
  }, {
    key: "currentTarget",
    get: function get() {
      var _a, _b, _c, _d, _e, _f, _g, _h;
      var cacheCurrentTarget = this.cacheCurrentTarget;
      if (!cacheCurrentTarget) {
        var doc = dist_env/* default */.A.document;
        var currentTarget = Object.create(((_a = this.mpEvent) === null || _a === void 0 ? void 0 : _a.currentTarget) || null);
        var element = doc.getElementById(((_b = currentTarget.dataset) === null || _b === void 0 ? void 0 : _b.sid) || currentTarget.id || null);
        var targetElement = doc.getElementById(((_e = (_d = (_c = this.mpEvent) === null || _c === void 0 ? void 0 : _c.target) === null || _d === void 0 ? void 0 : _d.dataset) === null || _e === void 0 ? void 0 : _e.sid) || ((_g = (_f = this.mpEvent) === null || _f === void 0 ? void 0 : _f.target) === null || _g === void 0 ? void 0 : _g.id) || null);
        if (element === null || element && element === targetElement) {
          this.cacheCurrentTarget = this.target;
          return this.target;
        }
        currentTarget.dataset = element.dataset;
        for (var key in (_h = this.mpEvent) === null || _h === void 0 ? void 0 : _h.detail) {
          currentTarget[key] = this.mpEvent.detail[key];
        }
        this.cacheCurrentTarget = currentTarget;
        return currentTarget;
      } else {
        return cacheCurrentTarget;
      }
    }
  }]);
}();
function createEvent(event, node) {
  if (typeof event === 'string') {
    // For Vue3 using document.createEvent
    return new TaroEvent(event, {
      bubbles: true,
      cancelable: true
    });
  }
  var domEv = new TaroEvent(event.type, {
    bubbles: true,
    cancelable: true
  }, event);
  for (var key in event) {
    if (key === constants/* CURRENT_TARGET */.m$ || key === constants/* TARGET */.Qn || key === constants/* TYPE */.ZE || key === constants/* TIME_STAMP */.GK) {
      continue;
    } else {
      domEv[key] = event[key];
    }
  }
  if (domEv.type === constants/* CONFIRM */.nG && (node === null || node === void 0 ? void 0 : node.nodeName) === constants/* INPUT */.bO) {
    // eslint-disable-next-line dot-notation
    domEv[constants/* KEY_CODE */.OC] = 13;
  }
  return domEv;
}
var eventsBatch = {};
function getEventCBResult(event) {
  var result = event[constants/* EVENT_CALLBACK_RESULT */.HT];
  if (!(0,is/* isUndefined */.b0)(result)) {
    delete event[constants/* EVENT_CALLBACK_RESULT */.HT];
  }
  return result;
}
// 小程序的事件代理回调函数
function event_eventHandler(event) {
  var _a, _b;
  // Note: ohos 上事件没有设置 type、detail 类型 setter 方法，且部分事件（例如 load 等）缺失 target 导致事件错误
  event.type === undefined && Object.defineProperty(event, 'type', {
    value: event._type // ohos only
  });
  event.detail === undefined && Object.defineProperty(event, 'detail', {
    value: event._detail || Object.assign({}, event) // ohos only
  });
  event.currentTarget = event.currentTarget || event.target || Object.assign({}, event);
  runtime_hooks/* hooks */.JL.call('modifyMpEventImpl', event);
  var currentTarget = event.currentTarget;
  var id = ((_a = currentTarget.dataset) === null || _a === void 0 ? void 0 : _a.sid /** sid */) || currentTarget.id /** uid */ || ((_b = event.detail) === null || _b === void 0 ? void 0 : _b.id) || '';
  var node = dist_env/* default */.A.document.getElementById(id);
  if (node) {
    var dispatch = function dispatch() {
      var e = createEvent(event, node);
      runtime_hooks/* hooks */.JL.call('modifyTaroEvent', e, node);
      runtime_hooks/* hooks */.JL.call('dispatchTaroEvent', e, node);
      runtime_hooks/* hooks */.JL.call('dispatchTaroEventFinish', e, node);
    };
    if (runtime_hooks/* hooks */.JL.isExist('batchedEventUpdates')) {
      var type = event.type;
      if (!runtime_hooks/* hooks */.JL.call('isBubbleEvents', type) || !(0,dist_utils/* isParentBound */.Bv)(node, type) || type === constants/* TOUCHMOVE */.vx && !!node.props.catchMove) {
        // 最上层组件统一 batchUpdate
        runtime_hooks/* hooks */.JL.call('batchedEventUpdates', function () {
          if (eventsBatch[type]) {
            eventsBatch[type].forEach(function (fn) {
              return fn();
            });
            delete eventsBatch[type];
          }
          dispatch();
        });
        return getEventCBResult(event);
      } else {
        // 如果上层组件也有绑定同类型的组件，委托给上层组件调用事件回调
        (eventsBatch[type] || (eventsBatch[type] = [])).push(dispatch);
      }
    } else {
      dispatch();
      return getEventCBResult(event);
    }
  }
}

// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/emitter/emitter.js
var emitter = __webpack_require__(4671);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/perf.js + 1 modules
var dist_perf = __webpack_require__(5353);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/utils/router.js
var utils_router = __webpack_require__(5445);
;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/dsl/common.js
















/* eslint-disable dot-notation */
var instances = new Map();
var pageId = (0,dist_utils/* incrementId */.F$)();
function injectPageInstance(inst, id) {
  runtime_hooks/* hooks */.JL.call('mergePageInstance', instances.get(id), inst);
  instances.set(id, inst);
}
function getPageInstance(id) {
  return instances.get(id);
}
function removePageInstance(id) {
  instances.delete(id);
}
function safeExecute(path, lifecycle) {
  for (var _len = arguments.length, args = new Array(_len > 2 ? _len - 2 : 0), _key = 2; _key < _len; _key++) {
    args[_key - 2] = arguments[_key];
  }
  var instance = instances.get(path);
  if (instance == null) {
    return;
  }
  var func = runtime_hooks/* hooks */.JL.call('getLifecycle', instance, lifecycle);
  if ((0,is/* isArray */.cy)(func)) {
    var res = func.map(function (fn) {
      return fn.apply(instance, args);
    });
    return res[0];
  }
  if (!(0,is/* isFunction */.Tn)(func)) {
    return;
  }
  return func.apply(instance, args);
}
function stringify(obj) {
  if (obj == null) {
    return '';
  }
  var path = Object.keys(obj).map(function (key) {
    return key + '=' + obj[key];
  }).join('&');
  return path === '' ? path : '?' + path;
}
function getPath(id, options) {
  var idx = id.indexOf('?');
  if (true) {
    return "".concat(idx > -1 ? id.substring(0, idx) : id).concat(stringify((options === null || options === void 0 ? void 0 : options.stamp) ? {
      stamp: options.stamp
    } : {}));
  } else {}
}
function getOnReadyEventKey(path) {
  return path + '.' + constants/* ON_READY */.IB;
}
function getOnShowEventKey(path) {
  return path + '.' + constants/* ON_SHOW */._0;
}
function getOnHideEventKey(path) {
  return path + '.' + constants/* ON_HIDE */.XT;
}
function createPageConfig(component, pageName, data, pageConfig) {
  // 小程序 Page 构造器是一个傲娇小公主，不能把复杂的对象挂载到参数上
  var id = pageName !== null && pageName !== void 0 ? pageName : "taro_page_".concat(pageId());
  var _hooks$call$page = (0,slicedToArray/* default */.A)(runtime_hooks/* hooks */.JL.call('getMiniLifecycleImpl').page, 7),
    ONLOAD = _hooks$call$page[0],
    ONUNLOAD = _hooks$call$page[1],
    ONREADY = _hooks$call$page[2],
    ONSHOW = _hooks$call$page[3],
    ONHIDE = _hooks$call$page[4],
    LIFECYCLES = _hooks$call$page[5],
    SIDE_EFFECT_LIFECYCLES = _hooks$call$page[6];
  var pageElement = null;
  var unmounting = false;
  var prepareMountList = [];
  function setCurrentRouter(page) {
    var router =  true ? page.$taroPath : 0;
    current/* Current */.E.router = {
      params: page.$taroParams,
      path: (0,utils_router/* addLeadingSlash */.tb)(router),
      $taroPath: page.$taroPath,
      onReady: getOnReadyEventKey(id),
      onShow: getOnShowEventKey(id),
      onHide: getOnHideEventKey(id)
    };
    if (!(0,is/* isUndefined */.b0)(page.exitState)) {
      current/* Current */.E.router.exitState = page.exitState;
    }
  }
  var loadResolver;
  var hasLoaded;
  var config = (0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)((0,defineProperty/* default */.A)({}, ONLOAD, function () {
    var _this = this;
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var cb = arguments.length > 1 ? arguments[1] : undefined;
    hasLoaded = new Promise(function (resolve) {
      loadResolver = resolve;
    });
    dist_perf/* perf */.k.start(constants/* PAGE_INIT */.zP);
    current/* Current */.E.page = this;
    this.config = pageConfig || {};
    // this.$taroPath 是页面唯一标识
    var uniqueOptions = Object.assign({}, options, {
      $taroTimestamp: Date.now()
    });
    var $taroPath = this.$taroPath = getPath(id, uniqueOptions);
    if (true) {
      config.path = $taroPath;
    }
    // this.$taroParams 作为暴露给开发者的页面参数对象，可以被随意修改
    if (this.$taroParams == null) {
      this.$taroParams = uniqueOptions;
    }
    setCurrentRouter(this);
    // 初始化当前页面的上下文信息
    if (false) {}
    var mount = function mount() {
      current/* Current */.E.app.mount(component, $taroPath, function () {
        pageElement = dist_env/* default */.A.document.getElementById($taroPath);
        (0,utils/* ensure */.D8)(pageElement !== null, '没有找到页面实例。');
        safeExecute($taroPath, constants/* ON_LOAD */.zV, _this.$taroParams);
        loadResolver();
        if (false) {} else {
          (0,is/* isFunction */.Tn)(cb) && cb();
        }
      });
    };
    if (unmounting) {
      prepareMountList.push(mount);
    } else {
      mount();
    }
  }), ONUNLOAD, function () {
    var $taroPath = this.$taroPath;
    // 销毁当前页面的上下文信息
    if (false) {}
    // 触发onUnload生命周期
    safeExecute($taroPath, ONUNLOAD);
    unmounting = true;
    current/* Current */.E.app.unmount($taroPath, function () {
      unmounting = false;
      instances.delete($taroPath);
      if (pageElement) {
        pageElement.ctx = null;
        pageElement = null;
      }
      if (prepareMountList.length) {
        prepareMountList.forEach(function (fn) {
          return fn();
        });
        prepareMountList = [];
      }
    });
  }), ONREADY, function () {
    var _this2 = this;
    hasLoaded.then(function () {
      // 触发生命周期
      safeExecute(_this2.$taroPath, constants/* ON_READY */.IB);
      // 通过事件触发子组件的生命周期
      (0,raf/* raf */.er)(function () {
        return emitter/* eventCenter */.k.trigger(getOnReadyEventKey(id));
      });
      _this2.onReady.called = true;
    });
  }), ONSHOW, function () {
    var _this3 = this;
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    hasLoaded.then(function () {
      // 设置 Current 的 page 和 router
      current/* Current */.E.page = _this3;
      setCurrentRouter(_this3);
      // 恢复上下文信息
      if (false) {}
      // 触发生命周期
      safeExecute(_this3.$taroPath, constants/* ON_SHOW */._0, options);
      // 通过事件触发子组件的生命周期
      (0,raf/* raf */.er)(function () {
        return emitter/* eventCenter */.k.trigger(getOnShowEventKey(id));
      });
    });
  }), ONHIDE, function () {
    // 缓存当前页面上下文信息
    if (false) {}
    // 设置 Current 的 page 和 router
    if (current/* Current */.E.page === this) {
      current/* Current */.E.page = null;
      current/* Current */.E.router = null;
    }
    // 触发生命周期
    safeExecute(this.$taroPath, constants/* ON_HIDE */.XT);
    // 通过事件触发子组件的生命周期
    emitter/* eventCenter */.k.trigger(getOnHideEventKey(id));
  });
  if (true) {
    config.getOpenerEventChannel = function () {
      return event_channel/* EventChannel */.o.pageChannel;
    };
  }
  LIFECYCLES.forEach(function (lifecycle) {
    var isDefer = false;
    var isEvent = false;
    lifecycle = lifecycle.replace(/^defer:/, function () {
      isDefer = true;
      return '';
    });
    lifecycle = lifecycle.replace(/^events:/, function () {
      isEvent = true;
      return '';
    });
    if (isEvent && "h5" === 'alipay') {} else {
      config[lifecycle] = function () {
        var _arguments = arguments,
          _this4 = this;
        var exec = function exec() {
          return (0,callSpread/* default */.A)(safeExecute, void 0, [_this4.$taroPath, lifecycle].concat((0,toConsumableArray/* default */.A)(_arguments)));
        };
        if (isDefer) {
          hasLoaded.then(exec);
        } else {
          return exec();
        }
      };
    }
  });
  // onShareAppMessage 和 onShareTimeline 一样，会影响小程序右上方按钮的选项，因此不能默认注册。
  SIDE_EFFECT_LIFECYCLES.forEach(function (lifecycle) {
    var _a;
    if (component[lifecycle] || ((_a = component.prototype) === null || _a === void 0 ? void 0 : _a[lifecycle]) || component[lifecycle.replace(/^on/, 'enable')] || (pageConfig === null || pageConfig === void 0 ? void 0 : pageConfig[lifecycle.replace(/^on/, 'enable')])) {
      config[lifecycle] = function () {
        var _a;
        for (var _len2 = arguments.length, args = new Array(_len2), _key2 = 0; _key2 < _len2; _key2++) {
          args[_key2] = arguments[_key2];
        }
        var target = (_a = args[0]) === null || _a === void 0 ? void 0 : _a.target;
        if (target === null || target === void 0 ? void 0 : target.id) {
          var _id = target.id;
          var element = dist_env/* default */.A.document.getElementById(_id);
          if (element) {
            target.dataset = element.dataset;
          }
        }
        return (0,callSpread/* default */.A)(safeExecute, void 0, [this.$taroPath, lifecycle].concat(args));
      };
    }
  });
  config.eh = event_eventHandler;
  if (!(0,is/* isUndefined */.b0)(data)) {
    config.data = data;
  }
  runtime_hooks/* hooks */.JL.call('modifyPageObject', config);
  return config;
}
function createComponentConfig(component, componentName, data) {
  var id = componentName !== null && componentName !== void 0 ? componentName : "taro_component_".concat(pageId());
  var componentElement = null;
  var _hooks$call$component = _slicedToArray(hooks.call('getMiniLifecycleImpl').component, 2),
    ATTACHED = _hooks$call$component[0],
    DETACHED = _hooks$call$component[1];
  var config = _defineProperty(_defineProperty(_defineProperty({}, ATTACHED, function () {
    var _this5 = this;
    var _a;
    perf.start(PAGE_INIT);
    this.pageIdCache = ((_a = this.getPageId) === null || _a === void 0 ? void 0 : _a.call(this)) || pageId();
    var path = getPath(id, {
      id: this.pageIdCache
    });
    Current.app.mount(component, path, function () {
      componentElement = env.document.getElementById(path);
      ensure(componentElement !== null, '没有找到组件实例。');
      _this5.$taroInstances = instances.get(path);
      safeExecute(path, ON_LOAD);
      if (false) {}
    });
  }), DETACHED, function () {
    var path = getPath(id, {
      id: this.pageIdCache
    });
    Current.app.unmount(path, function () {
      instances.delete(path);
      if (componentElement) {
        componentElement.ctx = null;
      }
    });
  }), "methods", {
    eh: eventHandler
  });
  if (!isUndefined(data)) {
    config.data = data;
  }
  [OPTIONS, EXTERNAL_CLASSES, BEHAVIORS].forEach(function (key) {
    var _a;
    config[key] = (_a = component[key]) !== null && _a !== void 0 ? _a : EMPTY_OBJ;
  });
  return config;
}
function createRecursiveComponentConfig(componentName) {
  var isCustomWrapper = componentName === CUSTOM_WRAPPER;
  var _hooks$call$component2 = _slicedToArray(hooks.call('getMiniLifecycleImpl').component, 2),
    ATTACHED = _hooks$call$component2[0],
    DETACHED = _hooks$call$component2[1];
  var lifeCycles = isCustomWrapper ? _defineProperty(_defineProperty({}, ATTACHED, function () {
    var _a, _b;
    var componentId = ((_a = this.data.i) === null || _a === void 0 ? void 0 : _a.sid) || ((_b = this.props.i) === null || _b === void 0 ? void 0 : _b.sid);
    if (isString(componentId)) {
      customWrapperCache.set(componentId, this);
      var el = env.document.getElementById(componentId);
      if (el) {
        el.ctx = this;
      }
    }
  }), DETACHED, function () {
    var _a, _b;
    var componentId = ((_a = this.data.i) === null || _a === void 0 ? void 0 : _a.sid) || ((_b = this.props.i) === null || _b === void 0 ? void 0 : _b.sid);
    if (isString(componentId)) {
      customWrapperCache.delete(componentId);
      var el = env.document.getElementById(componentId);
      if (el) {
        el.ctx = null;
      }
    }
  }) : EMPTY_OBJ;
  // 不同平台的个性化配置
  var extraOptions = {};
  if (false) {}
  return hooks.call('modifyRecursiveComponentConfig', Object.assign({
    properties: {
      i: {
        type: Object,
        value: _defineProperty({}, "nn" /* Shortcuts.NodeName */, getComponentsAlias(internalComponents)[VIEW]._num)
      },
      l: {
        type: String,
        value: ''
      }
    },
    options: Object.assign(Object.assign({}, extraOptions), {
      virtualHost: !isCustomWrapper
    }),
    methods: {
      eh: eventHandler
    }
  }, lifeCycles), {
    isCustomWrapper: isCustomWrapper
  });
}


/***/ }),

/***/ 4671:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   k: function() { return /* binding */ eventCenter; }
/* harmony export */ });
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9340);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(7958);


var eventCenter = _tarojs_shared__WEBPACK_IMPORTED_MODULE_0__/* .hooks */ .JL.call('getEventCenter', _tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .Events */ .s);


/***/ }),

/***/ 4527:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   A: function() { return /* binding */ env; }
/* harmony export */ });

var env = {
  window:  true ? window : 0,
  document:  true ? document : 0
};


/***/ }),

/***/ 9978:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   f: function() { return /* binding */ options; }
/* harmony export */ });
var options = {
  prerender: true,
  debug: false
};


/***/ }),

/***/ 5353:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {


// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  k: function() { return /* binding */ perf; }
});

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
// EXTERNAL MODULE: ./node_modules/tslib/tslib.es6.mjs
var tslib_es6 = __webpack_require__(1635);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/options.js
var options = __webpack_require__(9978);
;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/utils/lodash.js
function throttle(fn) {
  var threshold = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 250;
  var scope = arguments.length > 2 ? arguments[2] : undefined;
  var lastTime = 0;
  var deferTimer;
  return function () {
    for (var _len = arguments.length, args = new Array(_len), _key = 0; _key < _len; _key++) {
      args[_key] = arguments[_key];
    }
    var context = scope || this;
    var now = Date.now();
    if (now - lastTime > threshold) {
      fn.apply(this, args);
      lastTime = now;
    } else {
      clearTimeout(deferTimer);
      deferTimer = setTimeout(function () {
        lastTime = now;
        fn.apply(context, args);
      }, threshold);
    }
  };
}
function debounce(fn) {
  var ms = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 250;
  var scope = arguments.length > 2 ? arguments[2] : undefined;
  var timer;
  return function () {
    for (var _len2 = arguments.length, args = new Array(_len2), _key2 = 0; _key2 < _len2; _key2++) {
      args[_key2] = arguments[_key2];
    }
    var context = scope || this;
    clearTimeout(timer);
    timer = setTimeout(function () {
      fn.apply(context, args);
    }, ms);
  };
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/runtime/dist/perf.js








var _Performance_instances, _Performance_parseTime;
var Performance = /*#__PURE__*/function () {
  function Performance() {
    (0,classCallCheck/* default */.A)(this, Performance);
    _Performance_instances.add(this);
    this.recorder = new Map();
  }
  return (0,createClass/* default */.A)(Performance, [{
    key: "start",
    value: function start(id) {
      if (!options/* options */.f.debug) {
        return;
      }
      this.recorder.set(id, Date.now());
    }
  }, {
    key: "stop",
    value: function stop(id) {
      var now = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : Date.now();
      if (!options/* options */.f.debug) {
        return;
      }
      var prev = this.recorder.get(id);
      if (!(prev >= 0)) return;
      this.recorder.delete(id);
      var time = now - prev;
      // eslint-disable-next-line no-console
      console.log("".concat(id, " \u65F6\u957F\uFF1A ").concat(time, "ms \u5F00\u59CB\u65F6\u95F4\uFF1A").concat((0,tslib_es6/* __classPrivateFieldGet */.gn)(this, _Performance_instances, "m", _Performance_parseTime).call(this, prev), " \u7ED3\u675F\u65F6\u95F4\uFF1A").concat((0,tslib_es6/* __classPrivateFieldGet */.gn)(this, _Performance_instances, "m", _Performance_parseTime).call(this, now)));
    }
  }, {
    key: "delayStop",
    value: function delayStop(id) {
      var _this = this;
      var delay = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 500;
      if (!options/* options */.f.debug) {
        return;
      }
      return debounce(function () {
        var now = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : Date.now();
        var cb = arguments.length > 1 ? arguments[1] : undefined;
        _this.stop(id, now);
        cb === null || cb === void 0 ? void 0 : cb();
      }, delay);
    }
  }]);
}();
_Performance_instances = new WeakSet(), _Performance_parseTime = function _Performance_parseTime(time) {
  var d = new Date(time);
  return "".concat(d.getHours(), ":").concat(d.getMinutes(), ":").concat(d.getSeconds(), ".").concat("".concat(d.getMilliseconds()).padStart(3, '0'));
};
var perf = new Performance();


/***/ }),

/***/ 1878:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Bv: function() { return /* binding */ isParentBound; },
/* harmony export */   F$: function() { return /* binding */ incrementId; },
/* harmony export */   Vg: function() { return /* binding */ isHasExtractProp; }
/* harmony export */ });
/* unused harmony exports convertNumber2PX, customWrapperCache, extend, getComponentsAlias, isComment, isElement, isText, shortcutAttr */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(6769);
/* harmony import */ var _constants_index_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(8850);




var incrementId = function incrementId() {
  var chatCodes = [];
  // A-Z
  for (var i = 65; i <= 90; i++) {
    chatCodes.push(i);
  }
  // a-z
  for (var _i = 97; _i <= 122; _i++) {
    chatCodes.push(_i);
  }
  var chatCodesLen = chatCodes.length - 1;
  var list = [0, 0];
  return function () {
    var target = list.map(function (item) {
      return chatCodes[item];
    });
    var res = String.fromCharCode.apply(String, (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(target));
    var tailIdx = list.length - 1;
    list[tailIdx]++;
    while (list[tailIdx] > chatCodesLen) {
      list[tailIdx] = 0;
      tailIdx = tailIdx - 1;
      if (tailIdx < 0) {
        list.push(0);
        break;
      }
      list[tailIdx]++;
    }
    return res;
  };
};
function isElement(node) {
  return node.nodeType === 1 /* NodeType.ELEMENT_NODE */;
}
function isText(node) {
  return node.nodeType === 3 /* NodeType.TEXT_NODE */;
}
function isComment(node) {
  return node.nodeName === COMMENT;
}
function isHasExtractProp(el) {
  var res = Object.keys(el.props).find(function (prop) {
    return !(/^(class|style|id)$/.test(prop) || prop.startsWith('data-'));
  });
  return Boolean(res);
}
/**
 * 往上寻找组件树直到 root，寻找是否有祖先组件绑定了同类型的事件
 * @param node 当前组件
 * @param type 事件类型
 */
function isParentBound(node, type) {
  var _a;
  while (node = (node === null || node === void 0 ? void 0 : node.parentElement) || null) {
    if (!node || node.nodeName === _constants_index_js__WEBPACK_IMPORTED_MODULE_1__/* .ROOT_STR */ .r7 || node.nodeName === 'root-portal') {
      return false;
    } else if ((_a = node.__handlers[type]) === null || _a === void 0 ? void 0 : _a.length) {
      return true;
    }
  }
  return false;
}
function shortcutAttr(key) {
  switch (key) {
    case STYLE:
      return "st" /* Shortcuts.Style */;
    case ID:
      return UID;
    case CLASS:
      return "cl" /* Shortcuts.Class */;
    default:
      return key;
  }
}
var customWrapperCache = new Map();
function extend(ctor, methodName, options) {
  if (isFunction(options)) {
    options = {
      value: options
    };
  }
  Object.defineProperty(ctor.prototype, methodName, Object.assign({
    configurable: true,
    enumerable: true
  }, options));
}
var componentsAlias;
function getComponentsAlias() {
  if (!componentsAlias) {
    componentsAlias = getComponentsAlias$1(internalComponents);
  }
  return componentsAlias;
}
function convertNumber2PX(value) {
  return value + 'px';
}


/***/ }),

/***/ 5445:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Hl: function() { return /* binding */ stripTrailing; },
/* harmony export */   p$: function() { return /* binding */ getCurrentPage; },
/* harmony export */   pb: function() { return /* binding */ stripBasename; },
/* harmony export */   rE: function() { return /* binding */ getHomePage; },
/* harmony export */   tb: function() { return /* binding */ addLeadingSlash; },
/* harmony export */   yK: function() { return /* binding */ stripSuffix; }
/* harmony export */ });
/* unused harmony export hasBasename */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9831);
/* harmony import */ var _bom_window_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(1453);



// export const removeLeadingSlash = (str = '') => str.replace(/^\.?\//, '')
// export const removeTrailingSearch = (str = '') => str.replace(/\?[\s\S]*$/, '')
var addLeadingSlash = function addLeadingSlash() {
  var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  return url.charAt(0) === '/' ? url : '/' + url;
};
var hasBasename = function hasBasename() {
  var path = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var prefix = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  return new RegExp('^' + prefix + '(\\/|\\?|#|$)', 'i').test(path) || path === prefix;
};
var stripBasename = function stripBasename() {
  var path = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var prefix = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  return hasBasename(path, prefix) ? path.substring(prefix.length) : path;
};
var stripTrailing = function stripTrailing() {
  var str = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  return str.replace(/[?#][\s\S]*$/, '');
};
var stripSuffix = function stripSuffix() {
  var path = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var suffix = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  return path.includes(suffix) ? path.substring(0, path.length - suffix.length) : path;
};
var getHomePage = function getHomePage() {
  var path = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var basename = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  var customRoutes = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : {};
  var entryPagePath = arguments.length > 3 && arguments[3] !== undefined ? arguments[3] : '';
  var _a;
  var routePath = addLeadingSlash(stripBasename(path, basename));
  var alias = ((_a = Object.entries(customRoutes).find(function (_ref) {
    var _ref2 = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(_ref, 1),
      key = _ref2[0];
    return key === routePath;
  })) === null || _a === void 0 ? void 0 : _a[1]) || routePath;
  return entryPagePath || (typeof alias === 'string' ? alias : alias[0]) || basename;
};
var getCurrentPage = function getCurrentPage() {
  var routerMode = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 'hash';
  var basename = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '/';
  var pagePath = routerMode === 'hash' ? _bom_window_js__WEBPACK_IMPORTED_MODULE_1__/* .taroLocationProvider */ .fC.hash.slice(1).split('?')[0] : _bom_window_js__WEBPACK_IMPORTED_MODULE_1__/* .taroLocationProvider */ .fC.pathname;
  return addLeadingSlash(stripBasename(pagePath, basename));
};


/***/ }),

/***/ 7547:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   o: function() { return /* binding */ EventChannel; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_6__ = __webpack_require__(2284);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(2901);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(6899);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_superPropGet_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(5182);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(5361);
/* harmony import */ var _event_emitter_js__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(7958);







var PageEvts = /*#__PURE__*/function (_Events) {
  function PageEvts() {
    var _this;
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, PageEvts);
    _this = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(this, PageEvts, arguments);
    _this.exeList = [];
    return _this;
  }
  (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(PageEvts, _Events);
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(PageEvts, [{
    key: "on",
    value: function on(eventName, callback) {
      var _this2 = this;
      (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_superPropGet_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(PageEvts, "on", this, 3)([eventName, callback, this]);
      this.exeList = this.exeList.reduce(function (prev, item) {
        if (item.eventName === eventName) {
          (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_superPropGet_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(PageEvts, "trigger", _this2, 3)([item.eventName, item.data]);
        } else {
          prev.push(item);
        }
        return prev;
      }, []);
      return this;
    }
  }, {
    key: "emit",
    value: function emit(events, data) {
      // eslint-disable-next-line
      routeChannel.trigger(events, data);
    }
  }]);
}(_event_emitter_js__WEBPACK_IMPORTED_MODULE_5__/* .Events */ .s);
var pageChannel = new PageEvts();
var RouteEvts = /*#__PURE__*/function (_Events2) {
  function RouteEvts() {
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, RouteEvts);
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(this, RouteEvts, arguments);
  }
  (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(RouteEvts, _Events2);
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(RouteEvts, [{
    key: "emit",
    value: function emit(events, data) {
      pageChannel.off(events);
      pageChannel.exeList.push({
        eventName: events,
        data: data
      });
    }
  }, {
    key: "addEvents",
    value: function addEvents(events) {
      var _this3 = this;
      if (!events || (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_6__/* ["default"] */ .A)(events) !== 'object') return;
      Object.keys(events).forEach(function (key) {
        _this3.off(key);
        _this3.on(key, events[key], _this3);
      });
    }
  }]);
}(_event_emitter_js__WEBPACK_IMPORTED_MODULE_5__/* .Events */ .s);
var routeChannel = new RouteEvts();
var EventChannel = {
  pageChannel: pageChannel,
  routeChannel: routeChannel
};


/***/ }),

/***/ 7958:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   s: function() { return /* binding */ Events; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(2284);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(2901);



var Events = /*#__PURE__*/function () {
  function Events(opts) {
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, Events);
    var _a;
    this.callbacks = (_a = opts === null || opts === void 0 ? void 0 : opts.callbacks) !== null && _a !== void 0 ? _a : {};
  }
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(Events, [{
    key: "on",
    value: function on(eventName, callback, context) {
      var event, tail, _eventName;
      if (!callback) {
        return this;
      }
      if ((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(eventName) === 'symbol') {
        _eventName = [eventName];
      } else {
        _eventName = eventName.split(Events.eventSplitter);
      }
      this.callbacks || (this.callbacks = {});
      var calls = this.callbacks;
      while (event = _eventName.shift()) {
        var list = calls[event];
        var node = list ? list.tail : {};
        node.next = tail = {};
        node.context = context;
        node.callback = callback;
        calls[event] = {
          tail: tail,
          next: list ? list.next : node
        };
      }
      return this;
    }
  }, {
    key: "once",
    value: function once(events, callback, context) {
      var _this = this;
      var _wrapper = function wrapper() {
        for (var _len = arguments.length, args = new Array(_len), _key = 0; _key < _len; _key++) {
          args[_key] = arguments[_key];
        }
        callback.apply(_this, args);
        _this.off(events, _wrapper, context);
      };
      this.on(events, _wrapper, context);
      return this;
    }
  }, {
    key: "off",
    value: function off(events, callback, context) {
      var event, calls, _events;
      if (!(calls = this.callbacks)) {
        return this;
      }
      if (!(events || callback || context)) {
        delete this.callbacks;
        return this;
      }
      if ((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(events) === 'symbol') {
        _events = [events];
      } else {
        _events = events ? events.split(Events.eventSplitter) : Object.keys(calls);
      }
      while (event = _events.shift()) {
        var node = calls[event];
        delete calls[event];
        if (!node || !(callback || context)) {
          continue;
        }
        var tail = node.tail;
        while ((node = node.next) !== tail) {
          var cb = node.callback;
          var ctx = node.context;
          if (callback && cb !== callback || context && ctx !== context) {
            this.on(event, cb, ctx);
          }
        }
      }
      return this;
    }
  }, {
    key: "trigger",
    value: function trigger(events) {
      var event, node, calls, _events;
      if (!(calls = this.callbacks)) {
        return this;
      }
      if ((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(events) === 'symbol') {
        _events = [events];
      } else {
        _events = events.split(Events.eventSplitter);
      }
      for (var _len2 = arguments.length, args = new Array(_len2 > 1 ? _len2 - 1 : 0), _key2 = 1; _key2 < _len2; _key2++) {
        args[_key2 - 1] = arguments[_key2];
      }
      while (event = _events.shift()) {
        if (node = calls[event]) {
          var tail = node.tail;
          while ((node = node.next) !== tail) {
            node.callback.apply(node.context || this, args);
          }
        }
      }
      return this;
    }
  }]);
}();
Events.eventSplitter = ','; // Note: Harmony ACE API 8 开发板不支持使用正则 split 字符串 /\s+/



/***/ }),

/***/ 9517:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Gv: function() { return /* binding */ isObject; },
/* harmony export */   Kg: function() { return /* binding */ isString; },
/* harmony export */   Tn: function() { return /* binding */ isFunction; },
/* harmony export */   b0: function() { return /* binding */ isUndefined; },
/* harmony export */   cy: function() { return /* binding */ isArray; }
/* harmony export */ });
/* unused harmony exports isBoolean, isBooleanStringLiteral, isNull, isNumber, isObjectStringLiteral, isWebPlatform */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(2284);

function isString(o) {
  return typeof o === 'string';
}
function isUndefined(o) {
  return typeof o === 'undefined';
}
function isNull(o) {
  return o === null;
}
function isObject(o) {
  return o !== null && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(o) === 'object';
}
function isBoolean(o) {
  return o === true || o === false;
}
function isFunction(o) {
  return typeof o === 'function';
}
function isNumber(o) {
  if (Number.isFinite) return Number.isFinite(o);
  return typeof o === 'number';
}
function isBooleanStringLiteral(o) {
  return o === 'true' || o === 'false' || o === '!0' || o === '!1';
}
function isObjectStringLiteral(o) {
  return o === '{}';
}
var isArray = Array.isArray;
var isWebPlatform = function isWebPlatform() {
  return  true || 0;
};


/***/ }),

/***/ 9340:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   JL: function() { return /* binding */ hooks; }
/* harmony export */ });
/* unused harmony exports HOOK_TYPE, TaroHook, TaroHooks */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(2901);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(6899);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(5361);
/* harmony import */ var _event_emitter_js__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(7958);
/* harmony import */ var _is_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(9517);






var HOOK_TYPE;
(function (HOOK_TYPE) {
  HOOK_TYPE[HOOK_TYPE["SINGLE"] = 0] = "SINGLE";
  HOOK_TYPE[HOOK_TYPE["MULTI"] = 1] = "MULTI";
  HOOK_TYPE[HOOK_TYPE["WATERFALL"] = 2] = "WATERFALL";
})(HOOK_TYPE || (HOOK_TYPE = {}));
var defaultMiniLifecycle = {
  app: ['onLaunch', 'onShow', 'onHide'],
  page: ['onLoad', 'onUnload', 'onReady', 'onShow', 'onHide', ['onPullDownRefresh', 'onReachBottom', 'onPageScroll', 'onResize', 'defer:onTabItemTap',
  // defer: 需要等页面组件挂载后再调用
  'onTitleClick', 'onOptionMenuClick', 'events:onKeyboardHeight',
  // events: 支付宝平台需要挂载到 config.events 上
  'onPopMenuClick', 'onPullIntercept', 'onAddToFavorites'], ['onShareAppMessage', 'onShareTimeline']],
  component: ['attached', 'detached']
};
function TaroHook(type, initial) {
  return {
    type: type,
    initial: initial || null
  };
}
_c = TaroHook;
var TaroHooks = /*#__PURE__*/function (_Events) {
  function TaroHooks(hooks, opts) {
    var _this;
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, TaroHooks);
    _this = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_callSuper_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(this, TaroHooks, [opts]);
    _this.hooks = hooks;
    for (var hookName in hooks) {
      var initial = hooks[hookName].initial;
      if ((0,_is_js__WEBPACK_IMPORTED_MODULE_2__/* .isFunction */ .Tn)(initial)) {
        _this.on(hookName, initial);
      }
    }
    return _this;
  }
  (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_inherits_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(TaroHooks, _Events);
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)(TaroHooks, [{
    key: "tapOneOrMany",
    value: function tapOneOrMany(hookName, callback) {
      var _this2 = this;
      var list = (0,_is_js__WEBPACK_IMPORTED_MODULE_2__/* .isFunction */ .Tn)(callback) ? [callback] : callback;
      list.forEach(function (cb) {
        return _this2.on(hookName, cb);
      });
    }
  }, {
    key: "tap",
    value: function tap(hookName, callback) {
      var hooks = this.hooks;
      var _hooks$hookName = hooks[hookName],
        type = _hooks$hookName.type,
        initial = _hooks$hookName.initial;
      if (type === HOOK_TYPE.SINGLE) {
        this.off(hookName);
        this.on(hookName, (0,_is_js__WEBPACK_IMPORTED_MODULE_2__/* .isFunction */ .Tn)(callback) ? callback : callback[callback.length - 1]);
      } else {
        initial && this.off(hookName, initial);
        this.tapOneOrMany(hookName, callback);
      }
    }
  }, {
    key: "call",
    value: function call(hookName) {
      var _a;
      var hook = this.hooks[hookName];
      if (!hook) return;
      var type = hook.type;
      var calls = this.callbacks;
      if (!calls) return;
      var list = calls[hookName];
      if (list) {
        var tail = list.tail;
        var node = list.next;
        for (var _len = arguments.length, rest = new Array(_len > 1 ? _len - 1 : 0), _key = 1; _key < _len; _key++) {
          rest[_key - 1] = arguments[_key];
        }
        var args = rest;
        var res;
        while (node !== tail) {
          res = (_a = node.callback) === null || _a === void 0 ? void 0 : _a.apply(node.context || this, args);
          if (type === HOOK_TYPE.WATERFALL) {
            var params = [res];
            args = params;
          }
          node = node.next;
        }
        return res;
      }
    }
  }, {
    key: "isExist",
    value: function isExist(hookName) {
      var _a;
      return Boolean((_a = this.callbacks) === null || _a === void 0 ? void 0 : _a[hookName]);
    }
  }]);
}(_event_emitter_js__WEBPACK_IMPORTED_MODULE_5__/* .Events */ .s);
var hooks = new TaroHooks({
  getMiniLifecycle: TaroHook(HOOK_TYPE.SINGLE, function (defaultConfig) {
    return defaultConfig;
  }),
  getMiniLifecycleImpl: TaroHook(HOOK_TYPE.SINGLE, function () {
    return this.call('getMiniLifecycle', defaultMiniLifecycle);
  }),
  getLifecycle: TaroHook(HOOK_TYPE.SINGLE, function (instance, lifecycle) {
    return instance[lifecycle];
  }),
  modifyRecursiveComponentConfig: TaroHook(HOOK_TYPE.SINGLE, function (defaultConfig) {
    return defaultConfig;
  }),
  getPathIndex: TaroHook(HOOK_TYPE.SINGLE, function (indexOfNode) {
    return "[".concat(indexOfNode, "]");
  }),
  getEventCenter: TaroHook(HOOK_TYPE.SINGLE, function (Events) {
    return new Events();
  }),
  isBubbleEvents: TaroHook(HOOK_TYPE.SINGLE, function (eventName) {
    /**
     * 支持冒泡的事件, 除 支付宝小程序外，其余的可冒泡事件都和微信保持一致
     * 详见 见 https://developers.weixin.qq.com/miniprogram/dev/framework/view/wxml/event.html
     */
    var BUBBLE_EVENTS = new Set(['touchstart', 'touchmove', 'touchcancel', 'touchend', 'touchforcechange', 'tap', 'longpress', 'longtap', 'transitionend', 'animationstart', 'animationiteration', 'animationend']);
    return BUBBLE_EVENTS.has(eventName);
  }),
  getSpecialNodes: TaroHook(HOOK_TYPE.SINGLE, function () {
    return ['view', 'text', 'image'];
  }),
  onRemoveAttribute: TaroHook(HOOK_TYPE.SINGLE),
  batchedEventUpdates: TaroHook(HOOK_TYPE.SINGLE),
  mergePageInstance: TaroHook(HOOK_TYPE.SINGLE),
  modifyPageObject: TaroHook(HOOK_TYPE.SINGLE),
  createPullDownComponent: TaroHook(HOOK_TYPE.SINGLE),
  getDOMNode: TaroHook(HOOK_TYPE.SINGLE),
  modifyHydrateData: TaroHook(HOOK_TYPE.SINGLE),
  transferHydrateData: TaroHook(HOOK_TYPE.SINGLE),
  modifySetAttrPayload: TaroHook(HOOK_TYPE.SINGLE),
  modifyRmAttrPayload: TaroHook(HOOK_TYPE.SINGLE),
  onAddEvent: TaroHook(HOOK_TYPE.SINGLE),
  proxyToRaw: TaroHook(HOOK_TYPE.SINGLE, function (proxyObj) {
    return proxyObj;
  }),
  modifyMpEvent: TaroHook(HOOK_TYPE.MULTI),
  modifyMpEventImpl: TaroHook(HOOK_TYPE.SINGLE, function (e) {
    try {
      // 有些小程序的事件对象的某些属性只读
      this.call('modifyMpEvent', e);
    } catch (error) {
      console.warn('[Taro modifyMpEvent hook Error]: ' + (error === null || error === void 0 ? void 0 : error.message));
    }
  }),
  injectNewStyleProperties: TaroHook(HOOK_TYPE.SINGLE),
  modifyTaroEvent: TaroHook(HOOK_TYPE.MULTI),
  dispatchTaroEvent: TaroHook(HOOK_TYPE.SINGLE, function (e, node) {
    node.dispatchEvent(e);
  }),
  dispatchTaroEventFinish: TaroHook(HOOK_TYPE.MULTI),
  modifyTaroEventReturn: TaroHook(HOOK_TYPE.SINGLE, function () {
    return undefined;
  }),
  modifyDispatchEvent: TaroHook(HOOK_TYPE.MULTI),
  initNativeApi: TaroHook(HOOK_TYPE.MULTI),
  patchElement: TaroHook(HOOK_TYPE.MULTI),
  modifyAddEventListener: TaroHook(HOOK_TYPE.SINGLE),
  modifyRemoveEventListener: TaroHook(HOOK_TYPE.SINGLE),
  getMemoryLevel: TaroHook(HOOK_TYPE.SINGLE)
});

var _c;
$RefreshReg$(_c, "TaroHook");

/***/ }),

/***/ 8920:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Cb: function() { return /* binding */ toCamelCase; },
/* harmony export */   D8: function() { return /* binding */ ensure; },
/* harmony export */   MZ: function() { return /* binding */ EMPTY_OBJ; }
/* harmony export */ });
/* unused harmony exports EMPTY_ARR, box, cacheDataGet, cacheDataHas, cacheDataSet, capitalize, getComponentsAlias, getPlatformType, getUniqueKey, hasOwn, indent, mergeInternalComponents, mergeReconciler, nonsupport, noop, queryToJson, setUniqueKeyToRoute, toDashed, toKebabCase, unbox, warn */



var EMPTY_OBJ = {};
var EMPTY_ARR = (/* unused pure expression or super */ null && ([]));
var noop = function noop() {};
/**
 * box creates a boxed value.
 *
 * @typeparam T Value type.
 * @param v Value.
 * @returns Boxed value.
 */
var box = function box(v) {
  return {
    v: v
  };
};
/**
 * box creates a boxed value.
 *
 * @typeparam T Value type.
 * @param b Boxed value.
 * @returns Value.
 */
var unbox = function unbox(b) {
  return b.v;
};
function toDashed(s) {
  return s.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase();
}
function toCamelCase(s) {
  var camel = '';
  var nextCap = false;
  for (var i = 0; i < s.length; i++) {
    if (s[i] !== '-') {
      camel += nextCap ? s[i].toUpperCase() : s[i];
      nextCap = false;
    } else {
      nextCap = true;
    }
  }
  return camel;
}
var toKebabCase = function toKebabCase(string) {
  return string.replace(/([a-z])([A-Z])/g, '$1-$2').toLowerCase();
};
function capitalize(s) {
  return s.charAt(0).toUpperCase() + s.slice(1);
}
var hasOwnProperty = Object.prototype.hasOwnProperty;
var hasOwn = function hasOwn(val, key) {
  return hasOwnProperty.call(val, key);
};
/**
 * ensure takes a condition and throw a error if the condition fails,
 * like failure::ensure: https://docs.rs/failure/0.1.1/failure/macro.ensure.html
 * @param condition condition.
 * @param msg error message.
 */
function ensure(condition, msg) {
  if (!condition) {
    if (false) { var reportIssue; } else {
      throw new Error(msg);
    }
  }
}
function warn(condition, msg) {
  if (false) {}
}
function queryToJson(str) {
  var dec = decodeURIComponent;
  var qp = str.split('&');
  var ret = {};
  var name;
  var val;
  for (var i = 0, l = qp.length, item; i < l; ++i) {
    item = qp[i];
    if (item.length) {
      var s = item.indexOf('=');
      if (s < 0) {
        name = dec(item);
        val = '';
      } else {
        name = dec(item.slice(0, s));
        val = dec(item.slice(s + 1));
      }
      if (typeof ret[name] === 'string') {
        // inline'd type check
        ret[name] = [ret[name]];
      }
      if (Array.isArray(ret[name])) {
        ret[name].push(val);
      } else {
        ret[name] = val;
      }
    }
  }
  return ret; // Object
}
var _uniqueId = 1;
var _loadTime = new Date().getTime().toString();
function getUniqueKey() {
  return _loadTime + _uniqueId++;
}
var cacheData = {};
function cacheDataSet(key, val) {
  cacheData[key] = val;
}
function cacheDataGet(key, delelteAfterGet) {
  var temp = cacheData[key];
  delelteAfterGet && delete cacheData[key];
  return temp;
}
function cacheDataHas(key) {
  return key in cacheData;
}
function mergeInternalComponents(components) {
  Object.keys(components).forEach(function (name) {
    if (name in internalComponents) {
      Object.assign(internalComponents[name], components[name]);
    } else {
      internalComponents[name] = components[name];
    }
  });
  return internalComponents;
}
function getComponentsAlias(origin) {
  var mapping = {};
  var viewAttrs = origin.View;
  var extraList = {
    '#text': {},
    StaticView: viewAttrs,
    StaticImage: origin.Image,
    StaticText: origin.Text,
    PureView: viewAttrs,
    CatchView: viewAttrs,
    ClickView: viewAttrs
  };
  origin = Object.assign(Object.assign({}, origin), extraList);
  Object.keys(origin).sort(function (a, b) {
    var reg = /^(Static|Pure|Catch|Click)*(View|Image|Text)$/;
    var isACommonly = reg.test(a);
    var isBCommonly = reg.test(b);
    if (isACommonly && isBCommonly) {
      return a > b ? 1 : -1;
    } else if (isACommonly) {
      return -1;
    } else if (isBCommonly) {
      return 1;
    } else {
      return a >= b ? 1 : -1;
    }
  }).forEach(function (key, num) {
    var obj = {
      _num: String(num)
    };
    Object.keys(origin[key]).filter(function (attr) {
      return !/^bind/.test(attr) && !['focus', 'blur', '$duplicateFromComponent'].includes(attr);
    }).sort().forEach(function (attr, index) {
      obj[toCamelCase(attr)] = 'p' + index;
    });
    mapping[toDashed(key)] = obj;
  });
  return mapping;
}
function getPlatformType() {
  var platform = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 'weapp';
  var configNameOrType = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : PLATFORM_TYPE.MINI;
  if (Object.keys(PLATFORM_CONFIG_MAP).includes(platform)) {
    configNameOrType = platform;
  }
  var param = PLATFORM_CONFIG_MAP[configNameOrType] || {};
  return param.type || configNameOrType;
}
function mergeReconciler(hostConfig, hooksForTest) {
  var obj = hooksForTest || hooks;
  var keys = Object.keys(hostConfig);
  keys.forEach(function (key) {
    obj.tap(key, hostConfig[key]);
  });
}
function nonsupport(api) {
  return function () {
    console.warn("\u5C0F\u7A0B\u5E8F\u6682\u4E0D\u652F\u6301 ".concat(api));
  };
}
function setUniqueKeyToRoute(key, obj) {
  var routerParamsPrivateKey = '__key_';
  var useDataCacheApis = ['navigateTo', 'redirectTo', 'reLaunch', 'switchTab'];
  if (useDataCacheApis.indexOf(key) > -1) {
    var url = obj.url = obj.url || '';
    var hasMark = url.indexOf('?') > -1;
    var cacheKey = getUniqueKey();
    obj.url += (hasMark ? '&' : '?') + "".concat(routerParamsPrivateKey, "=").concat(cacheKey);
  }
}
function indent(str, size) {
  return str.split('\n').map(function (line, index) {
    var indent = index === 0 ? '' : Array(size).fill(' ').join('');
    return indent + line;
  }).join('\n');
}


/***/ }),

/***/ 194:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   _: function() { return /* binding */ MethodHandler; }
/* harmony export */ });
/* unused harmony export CallbackManager */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(3029);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(2901);
/* harmony import */ var _tarojs_shared__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(9517);



var MethodHandler = /*#__PURE__*/function () {
  function MethodHandler(_ref) {
    var name = _ref.name,
      success = _ref.success,
      fail = _ref.fail,
      complete = _ref.complete;
    (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_classCallCheck_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(this, MethodHandler);
    this.isHandlerError = false;
    this.methodName = name;
    this.__success = success;
    this.__fail = fail;
    this.__complete = complete;
    this.isHandlerError = (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__complete) || (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__fail);
  }
  return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_createClass_js__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A)(MethodHandler, [{
    key: "success",
    value: function success() {
      var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      var promise = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      if (!res.errMsg) {
        res.errMsg = "".concat(this.methodName, ":ok");
      }
      (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__success) && this.__success(res);
      (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__complete) && this.__complete(res);
      var _promise$resolve = promise.resolve,
        resolve = _promise$resolve === void 0 ? Promise.resolve.bind(Promise) : _promise$resolve;
      return resolve(res);
    }
  }, {
    key: "fail",
    value: function fail() {
      var res = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      var promise = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
      if (!res.errMsg) {
        res.errMsg = "".concat(this.methodName, ":fail");
      } else {
        res.errMsg = "".concat(this.methodName, ":fail ").concat(res.errMsg);
      }
      (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__fail) && this.__fail(res);
      (0,_tarojs_shared__WEBPACK_IMPORTED_MODULE_1__/* .isFunction */ .Tn)(this.__complete) && this.__complete(res);
      var _promise$resolve2 = promise.resolve,
        resolve = _promise$resolve2 === void 0 ? Promise.resolve.bind(Promise) : _promise$resolve2,
        _promise$reject = promise.reject,
        reject = _promise$reject === void 0 ? Promise.reject.bind(Promise) : _promise$reject;
      return this.isHandlerError ? resolve(res) : reject(res);
    }
  }]);
}();
var CallbackManager = /*#__PURE__*/(/* unused pure expression or super */ null && (_createClass(function CallbackManager() {
  var _this = this;
  _classCallCheck(this, CallbackManager);
  this.callbacks = [];
  /** 添加回调 */
  this.add = function (opt) {
    if (opt) _this.callbacks.push(opt);
  };
  /** 移除回调 */
  this.remove = function (opt) {
    if (opt) {
      var pos = -1;
      _this.callbacks.forEach(function (callback, k) {
        if (callback === opt) {
          pos = k;
        }
      });
      if (pos > -1) {
        _this.callbacks.splice(pos, 1);
      }
    } else {
      // Note: 参数为空，则取消所有的事件监听
      _this.callbacks = [];
    }
  };
  /** 获取回调函数数量 */
  this.count = function () {
    return _this.callbacks.length;
  };
  /** 触发回调 */
  this.trigger = function () {
    for (var _len = arguments.length, args = new Array(_len), _key = 0; _key < _len; _key++) {
      args[_key] = arguments[_key];
    }
    _this.callbacks.forEach(function (opt) {
      if (isFunction(opt)) {
        opt.apply(void 0, args);
      } else {
        var callback = opt.callback,
          ctx = opt.ctx;
        isFunction(callback) && callback.call.apply(callback, [ctx].concat(args));
      }
    });
  };
  /** 清空所有回调 */
  this.clear = function () {
    _this.callbacks = [];
  };
})));


/***/ }),

/***/ 9806:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   BM: function() { return /* binding */ setTransform; },
/* harmony export */   CD: function() { return /* binding */ permanentlyNotSupport; },
/* harmony export */   Rq: function() { return /* binding */ inlineStyle; },
/* harmony export */   Ti: function() { return /* binding */ getCurrentPath; },
/* harmony export */   _S: function() { return /* binding */ shouldBeObject; },
/* harmony export */   hD: function() { return /* binding */ serializeParams; },
/* harmony export */   m2: function() { return /* binding */ getParameterError; },
/* harmony export */   x7: function() { return /* binding */ temporarilyNotSupport; }
/* harmony export */ });
/* unused harmony exports findDOM, processOpenApi, upperCaseFirstLetter, weixinCorpSupport */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(2284);
/* harmony import */ var _tarojs_api__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(2083);
/* harmony import */ var _tarojs_runtime__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(5445);
/* harmony import */ var _handler_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(194);









/* eslint-disable prefer-promise-reject-errors */
function shouldBeObject(target) {
  if (target && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(target) === 'object') return {
    flag: true
  };
  return {
    flag: false,
    msg: getParameterError({
      correct: 'Object',
      wrong: target
    })
  };
}
function findDOM(inst) {
  if (inst && hooks.isExist('getDOMNode')) {
    return hooks.call('getDOMNode', inst);
  }
  var page = Current.page;
  var path = page === null || page === void 0 ? void 0 : page.path;
  var msg = '没有找到已经加载了的页面，请在页面加载完成后使用此 API。';
  if (path == null) {
    throw new Error(msg);
  }
  var el = document.getElementById(path);
  if (el == null) {
    throw new Error('在已加载页面中没有找到对应的容器元素。');
  }
  return el;
}
function getParameterError(_ref) {
  var _ref$name = _ref.name,
    name = _ref$name === void 0 ? '' : _ref$name,
    para = _ref.para,
    correct = _ref.correct,
    wrong = _ref.wrong,
    _ref$level = _ref.level,
    level = _ref$level === void 0 ? 'error' : _ref$level;
  var parameter = para ? "parameter.".concat(para) : 'parameter';
  var errorType = upperCaseFirstLetter(wrong === null ? 'Null' : (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(wrong));
  return "".concat(name ? "".concat(name, ":fail ") : '', "parameter ").concat(level, ": ").concat(parameter, " should be ").concat(correct, " instead of ").concat(errorType);
}
function upperCaseFirstLetter(string) {
  if (typeof string !== 'string') return string;
  string = string.replace(/^./, function (match) {
    return match.toUpperCase();
  });
  return string;
}
function inlineStyle(style) {
  var res = '';
  for (var attr in style) res += "".concat(attr, ": ").concat(style[attr], ";");
  if (res.indexOf('display: flex;') >= 0) res += 'display: -webkit-box;display: -webkit-flex;';
  res = res.replace(/transform:(.+?);/g, function (s, $1) {
    return "".concat(s, "-webkit-transform:").concat($1, ";");
  });
  res = res.replace(/flex-direction:(.+?);/g, function (s, $1) {
    return "".concat(s, "-webkit-flex-direction:").concat($1, ";");
  });
  return res;
}
function setTransform(el, val) {
  el.style.webkitTransform = val;
  el.style.transform = val;
}
function serializeParams(params) {
  if (!params) {
    return '';
  }
  return Object.keys(params).map(function (key) {
    return "".concat(encodeURIComponent(key), "=").concat((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(params[key]) === 'object' ? encodeURIComponent(JSON.stringify(params[key])) : encodeURIComponent(params[key]));
  }).join('&');
}
function temporarilyNotSupport() {
  var name = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  return function () {
    var option = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var success = option.success,
      fail = option.fail,
      complete = option.complete;
    var handle = new _handler_js__WEBPACK_IMPORTED_MODULE_1__/* .MethodHandler */ ._({
      name: name,
      success: success,
      fail: fail,
      complete: complete
    });
    var errMsg = '暂时不支持 API';
    for (var _len = arguments.length, args = new Array(_len > 1 ? _len - 1 : 0), _key = 1; _key < _len; _key++) {
      args[_key - 1] = arguments[_key];
    }
    _tarojs_api__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A.eventCenter.trigger('__taroNotSupport', {
      name: name,
      args: [option].concat(args),
      type: 'method',
      category: 'temporarily'
    });
    if (true) {
      console.warn(errMsg);
      return handle.success({
        errMsg: errMsg
      });
    } else {}
  };
}
function weixinCorpSupport(name) {
  return function () {
    var option = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var success = option.success,
      fail = option.fail,
      complete = option.complete;
    var handle = new MethodHandler({
      name: name,
      success: success,
      fail: fail,
      complete: complete
    });
    var errMsg = 'h5 端当前仅在微信公众号 JS-SDK 环境下支持此 API';
    for (var _len2 = arguments.length, args = new Array(_len2 > 1 ? _len2 - 1 : 0), _key2 = 1; _key2 < _len2; _key2++) {
      args[_key2 - 1] = arguments[_key2];
    }
    Taro.eventCenter.trigger('__taroNotSupport', {
      name: name,
      args: [option].concat(args),
      type: 'method',
      category: 'weixin_corp'
    });
    if (true) {
      console.warn(errMsg);
      return handle.success({
        errMsg: errMsg
      });
    } else {}
  };
}
function permanentlyNotSupport() {
  var name = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  return function () {
    var option = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var success = option.success,
      fail = option.fail,
      complete = option.complete;
    var handle = new _handler_js__WEBPACK_IMPORTED_MODULE_1__/* .MethodHandler */ ._({
      name: name,
      success: success,
      fail: fail,
      complete: complete
    });
    var errMsg = '不支持 API';
    for (var _len3 = arguments.length, args = new Array(_len3 > 1 ? _len3 - 1 : 0), _key3 = 1; _key3 < _len3; _key3++) {
      args[_key3 - 1] = arguments[_key3];
    }
    _tarojs_api__WEBPACK_IMPORTED_MODULE_2__/* ["default"] */ .A.eventCenter.trigger('__taroNotSupport', {
      name: name,
      args: [option].concat(args),
      type: 'method',
      category: 'permanently'
    });
    if (true) {
      console.warn(errMsg);
      return handle.success({
        errMsg: errMsg
      });
    } else {}
  };
}
function processOpenApi(_ref2) {
  var name = _ref2.name,
    defaultOptions = _ref2.defaultOptions,
    standardMethod = _ref2.standardMethod,
    _ref2$formatOptions = _ref2.formatOptions,
    formatOptions = _ref2$formatOptions === void 0 ? function (options) {
      return options;
    } : _ref2$formatOptions,
    _ref2$formatResult = _ref2.formatResult,
    formatResult = _ref2$formatResult === void 0 ? function (res) {
      return res;
    } : _ref2$formatResult;
  var notSupported = weixinCorpSupport(name);
  return function () {
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    var _a;
    // @ts-ignore
    var targetApi = (_a = window === null || window === void 0 ? void 0 : window.wx) === null || _a === void 0 ? void 0 : _a[name];
    var opts = formatOptions(Object.assign({}, defaultOptions, options));
    if (isFunction(targetApi)) {
      return new Promise(function (resolve, reject) {
        ['fail', 'success', 'complete'].forEach(function (k) {
          opts[k] = function (preRef) {
            var res = formatResult(preRef);
            options[k] && options[k](res);
            if (k === 'success') {
              resolve(res);
            } else if (k === 'fail') {
              reject(res);
            }
          };
          return targetApi(opts);
        });
      });
    } else if (isFunction(standardMethod)) {
      return standardMethod(opts);
    } else {
      for (var _len4 = arguments.length, args = new Array(_len4 > 1 ? _len4 - 1 : 0), _key4 = 1; _key4 < _len4; _key4++) {
        args[_key4 - 1] = arguments[_key4];
      }
      return notSupported.apply(void 0, [options].concat(args));
    }
  };
}
/**
 * 获取当前页面路径
 * @returns
 */
function getCurrentPath() {
  var _a, _b, _c, _d, _e, _f;
  var appConfig = window.__taroAppConfig || {};
  var routePath = (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_3__/* .getCurrentPage */ .p$)((_a = appConfig.router) === null || _a === void 0 ? void 0 : _a.mode, (_b = appConfig.router) === null || _b === void 0 ? void 0 : _b.basename);
  var homePath = (0,_tarojs_runtime__WEBPACK_IMPORTED_MODULE_3__/* .getHomePage */ .rE)((_d = (_c = appConfig.routes) === null || _c === void 0 ? void 0 : _c[0]) === null || _d === void 0 ? void 0 : _d.path, (_e = appConfig.router) === null || _e === void 0 ? void 0 : _e.basename, (_f = appConfig.router) === null || _f === void 0 ? void 0 : _f.customRoutes, appConfig.entryPagePath);
  /**
   * createPageConfig 时根据 stack 的长度来设置 stamp 以保证页面 path 的唯一，此函数是在 createPageConfig 之前调用，预先设置 stamp=1
   * url 上没有指定应用的启动页面时使用 homePath
   */
  return "".concat(routePath === '/' ? homePath : routePath, "?stamp=1");
}


/***/ }),

/***/ 8780:
/***/ (function(module, __webpack_exports__, __webpack_require__) {

/* harmony import */ var _css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(1601);
/* harmony import */ var _css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0___default = /*#__PURE__*/__webpack_require__.n(_css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0__);
/* harmony import */ var _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(6314);
/* harmony import */ var _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1___default = /*#__PURE__*/__webpack_require__.n(_css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1__);
/* harmony import */ var _css_loader_dist_runtime_getUrl_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(4417);
/* harmony import */ var _css_loader_dist_runtime_getUrl_js__WEBPACK_IMPORTED_MODULE_2___default = /*#__PURE__*/__webpack_require__.n(_css_loader_dist_runtime_getUrl_js__WEBPACK_IMPORTED_MODULE_2__);
// Imports



var ___CSS_LOADER_URL_IMPORT_0___ = new URL(/* asset import */ __webpack_require__(1839), __webpack_require__.b);
var ___CSS_LOADER_EXPORT___ = _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1___default()((_css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0___default()));
var ___CSS_LOADER_URL_REPLACEMENT_0___ = _css_loader_dist_runtime_getUrl_js__WEBPACK_IMPORTED_MODULE_2___default()(___CSS_LOADER_URL_IMPORT_0___);
// Module
___CSS_LOADER_EXPORT___.push([module.id, ".taro-app-wrap{-webkit-text-size-adjust:100%;-ms-text-size-adjust:100%;-webkit-tap-highlight-color:transparent;-webkit-user-select:none;-moz-user-select:none;-ms-user-select:none;user-select:none;margin:0;padding:0;font-family:-apple-system-font,Helvetica Neue,sans-serif;line-height:1.6}.taro-app-wrap *{margin:0;padding:0}.taro-app-wrap a{-webkit-tap-highlight-color:transparent;text-decoration:none}.taro-app-wrap a img{border:0}.taro-app-wrap input{text-overflow:clip;height:1.4rem;text-align:inherit;white-space:nowrap;display:block;overflow:hidden}@font-face{font-weight:400;font-style:normal;font-family:weui;src:url(" + ___CSS_LOADER_URL_REPLACEMENT_0___ + ")format(\"truetype\")}[class^=weui-icon-],[class*=\\ weui-icon-]{vertical-align:middle;font:14px/1 weui;font-size:inherit;text-rendering:auto;-webkit-font-smoothing:antialiased;display:inline-block}[class^=weui-icon-]:before,[class*=\\ weui-icon-]:before{margin-left:.2em;margin-right:.2em;display:inline-block}[class^=weui-icon_]:before,[class*=\\ weui-icon_]:before{margin:0}.weui-check__label{-webkit-tap-highlight-color:transparent}.weui-check__label:active{background-color:#ececec}.weui-check{position:absolute;left:-9999em}.weui-cells_radio .weui-cell__ft{padding-left:.35em}.weui-cells_radio .weui-check+.weui-icon-checked{min-width:16px}.weui-cells_radio .weui-check:checked+.weui-icon-checked:before{content:\"\";color:#09bb07;font-size:16px;display:block}.weui-cells_checkbox .weui-cell__hd{padding-right:.35em}.weui-cells_checkbox .weui-icon-checked:before{content:\"\";color:#c9c9c9;font-size:23px;display:block}.weui-cells_checkbox .weui-check:checked+.weui-icon-checked:before{content:\"\";color:#09bb07}", ""]);
// Exports
/* harmony default export */ __webpack_exports__.A = (___CSS_LOADER_EXPORT___);


/***/ }),

/***/ 2097:
/***/ (function(module, __webpack_exports__, __webpack_require__) {

/* harmony import */ var _css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(1601);
/* harmony import */ var _css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0___default = /*#__PURE__*/__webpack_require__.n(_css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0__);
/* harmony import */ var _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(6314);
/* harmony import */ var _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1___default = /*#__PURE__*/__webpack_require__.n(_css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1__);
// Imports


var ___CSS_LOADER_EXPORT___ = _css_loader_dist_runtime_api_js__WEBPACK_IMPORTED_MODULE_1___default()((_css_loader_dist_runtime_noSourceMaps_js__WEBPACK_IMPORTED_MODULE_0___default()));
// Module
___CSS_LOADER_EXPORT___.push([module.id, "html,body{width:100%;height:100%;}html{-webkit-text-size-adjust:100%;-ms-text-size-adjust:100%;-webkit-tap-highlight-color:transparent;-webkit-user-select:none;-moz-user-select:none;-ms-user-select:none;user-select:none;}body{font-family:-apple-system-font,Helvetica Neue,sans-serif;line-height:1.6}*{margin:0;padding:0;}a img{border:0;}a{-webkit-tap-highlight-color:transparent;text-decoration:none}input{text-overflow:clip;text-align:inherit;white-space:nowrap;height:1.4rem;display:block;overflow:hidden}", ""]);
// Exports
/* harmony default export */ __webpack_exports__.A = (___CSS_LOADER_EXPORT___);


/***/ }),

/***/ 1081:
/***/ (function(__unused_webpack_module, __unused_webpack___webpack_exports__, __webpack_require__) {

/* harmony import */ var _style_loader_dist_runtime_injectStylesIntoStyleTag_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(5072);
/* harmony import */ var _style_loader_dist_runtime_injectStylesIntoStyleTag_js__WEBPACK_IMPORTED_MODULE_0___default = /*#__PURE__*/__webpack_require__.n(_style_loader_dist_runtime_injectStylesIntoStyleTag_js__WEBPACK_IMPORTED_MODULE_0__);
/* harmony import */ var _style_loader_dist_runtime_styleDomAPI_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(7825);
/* harmony import */ var _style_loader_dist_runtime_styleDomAPI_js__WEBPACK_IMPORTED_MODULE_1___default = /*#__PURE__*/__webpack_require__.n(_style_loader_dist_runtime_styleDomAPI_js__WEBPACK_IMPORTED_MODULE_1__);
/* harmony import */ var _style_loader_dist_runtime_setAttributesWithoutAttributes_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(5056);
/* harmony import */ var _style_loader_dist_runtime_setAttributesWithoutAttributes_js__WEBPACK_IMPORTED_MODULE_2___default = /*#__PURE__*/__webpack_require__.n(_style_loader_dist_runtime_setAttributesWithoutAttributes_js__WEBPACK_IMPORTED_MODULE_2__);
/* harmony import */ var _style_loader_dist_runtime_insertStyleElement_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(540);
/* harmony import */ var _style_loader_dist_runtime_insertStyleElement_js__WEBPACK_IMPORTED_MODULE_3___default = /*#__PURE__*/__webpack_require__.n(_style_loader_dist_runtime_insertStyleElement_js__WEBPACK_IMPORTED_MODULE_3__);
/* harmony import */ var _style_loader_dist_runtime_styleTagTransform_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(1113);
/* harmony import */ var _style_loader_dist_runtime_styleTagTransform_js__WEBPACK_IMPORTED_MODULE_4___default = /*#__PURE__*/__webpack_require__.n(_style_loader_dist_runtime_styleTagTransform_js__WEBPACK_IMPORTED_MODULE_4__);
/* harmony import */ var _css_loader_dist_cjs_js_ruleSet_1_rules_2_oneOf_2_use_0_global_css__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(2097);

      
      
      
      
      
      
      
      
      

var options = {};

options.styleTagTransform = (_style_loader_dist_runtime_styleTagTransform_js__WEBPACK_IMPORTED_MODULE_4___default());
options.setAttributes = (_style_loader_dist_runtime_setAttributesWithoutAttributes_js__WEBPACK_IMPORTED_MODULE_2___default());
options.insert = function insertAtTop(element) {
                // eslint-disable-next-line no-var
                var parent = document.querySelector('head');
                if (parent) {
                    // eslint-disable-next-line no-var
                    var lastInsertedElement = window._lastElementInsertedByStyleLoader;
                    if (!lastInsertedElement) {
                        parent.insertBefore(element, parent.firstChild);
                    }
                    else if (lastInsertedElement.nextSibling) {
                        parent.insertBefore(element, lastInsertedElement.nextSibling);
                    }
                    else {
                        parent.appendChild(element);
                    }
                    window._lastElementInsertedByStyleLoader = element;
                }
            };
options.domAPI = (_style_loader_dist_runtime_styleDomAPI_js__WEBPACK_IMPORTED_MODULE_1___default());
options.insertStyleElement = (_style_loader_dist_runtime_insertStyleElement_js__WEBPACK_IMPORTED_MODULE_3___default());

var update = _style_loader_dist_runtime_injectStylesIntoStyleTag_js__WEBPACK_IMPORTED_MODULE_0___default()(_css_loader_dist_cjs_js_ruleSet_1_rules_2_oneOf_2_use_0_global_css__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A, options);




       /* unused harmony default export */ var __WEBPACK_DEFAULT_EXPORT__ = (_css_loader_dist_cjs_js_ruleSet_1_rules_2_oneOf_2_use_0_global_css__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A && _css_loader_dist_cjs_js_ruleSet_1_rules_2_oneOf_2_use_0_global_css__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A.locals ? _css_loader_dist_cjs_js_ruleSet_1_rules_2_oneOf_2_use_0_global_css__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A.locals : undefined);


/***/ })

}]);