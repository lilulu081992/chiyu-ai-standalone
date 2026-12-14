(self["webpackJsonp"] = self["webpackJsonp"] || []).push([[39],{

/***/ 7847:
/***/ (function(module, exports, __webpack_require__) {

var __WEBPACK_AMD_DEFINE_FACTORY__, __WEBPACK_AMD_DEFINE_RESULT__;(function (factory) {
   true ? !(__WEBPACK_AMD_DEFINE_FACTORY__ = (factory),
		__WEBPACK_AMD_DEFINE_RESULT__ = (typeof __WEBPACK_AMD_DEFINE_FACTORY__ === 'function' ?
		(__WEBPACK_AMD_DEFINE_FACTORY__.call(exports, __webpack_require__, exports, module)) :
		__WEBPACK_AMD_DEFINE_FACTORY__),
		__WEBPACK_AMD_DEFINE_RESULT__ !== undefined && (module.exports = __WEBPACK_AMD_DEFINE_RESULT__)) :
  0;
})((function () { 'use strict';

  function _arrayLikeToArray(r, a) {
    (null == a || a > r.length) && (a = r.length);
    for (var e = 0, n = Array(a); e < a; e++) n[e] = r[e];
    return n;
  }
  function _assertThisInitialized(e) {
    if (void 0 === e) throw new ReferenceError("this hasn't been initialised - super() hasn't been called");
    return e;
  }
  function _callSuper(t, o, e) {
    return o = _getPrototypeOf(o), _possibleConstructorReturn(t, _isNativeReflectConstruct() ? Reflect.construct(o, e || [], _getPrototypeOf(t).constructor) : o.apply(t, e));
  }
  function _classCallCheck(a, n) {
    if (!(a instanceof n)) throw new TypeError("Cannot call a class as a function");
  }
  function _defineProperties(e, r) {
    for (var t = 0; t < r.length; t++) {
      var o = r[t];
      o.enumerable = o.enumerable || !1, o.configurable = !0, "value" in o && (o.writable = !0), Object.defineProperty(e, _toPropertyKey(o.key), o);
    }
  }
  function _createClass(e, r, t) {
    return r && _defineProperties(e.prototype, r), t && _defineProperties(e, t), Object.defineProperty(e, "prototype", {
      writable: !1
    }), e;
  }
  function _createForOfIteratorHelper(r, e) {
    var t = "undefined" != typeof Symbol && r[Symbol.iterator] || r["@@iterator"];
    if (!t) {
      if (Array.isArray(r) || (t = _unsupportedIterableToArray(r)) || e && r && "number" == typeof r.length) {
        t && (r = t);
        var n = 0,
          F = function () {};
        return {
          s: F,
          n: function () {
            return n >= r.length ? {
              done: !0
            } : {
              done: !1,
              value: r[n++]
            };
          },
          e: function (r) {
            throw r;
          },
          f: F
        };
      }
      throw new TypeError("Invalid attempt to iterate non-iterable instance.\nIn order to be iterable, non-array objects must have a [Symbol.iterator]() method.");
    }
    var o,
      a = !0,
      u = !1;
    return {
      s: function () {
        t = t.call(r);
      },
      n: function () {
        var r = t.next();
        return a = r.done, r;
      },
      e: function (r) {
        u = !0, o = r;
      },
      f: function () {
        try {
          a || null == t.return || t.return();
        } finally {
          if (u) throw o;
        }
      }
    };
  }
  function _get() {
    return _get = "undefined" != typeof Reflect && Reflect.get ? Reflect.get.bind() : function (e, t, r) {
      var p = _superPropBase(e, t);
      if (p) {
        var n = Object.getOwnPropertyDescriptor(p, t);
        return n.get ? n.get.call(arguments.length < 3 ? e : r) : n.value;
      }
    }, _get.apply(null, arguments);
  }
  function _getPrototypeOf(t) {
    return _getPrototypeOf = Object.setPrototypeOf ? Object.getPrototypeOf.bind() : function (t) {
      return t.__proto__ || Object.getPrototypeOf(t);
    }, _getPrototypeOf(t);
  }
  function _inherits(t, e) {
    if ("function" != typeof e && null !== e) throw new TypeError("Super expression must either be null or a function");
    t.prototype = Object.create(e && e.prototype, {
      constructor: {
        value: t,
        writable: !0,
        configurable: !0
      }
    }), Object.defineProperty(t, "prototype", {
      writable: !1
    }), e && _setPrototypeOf(t, e);
  }
  function _isNativeReflectConstruct() {
    try {
      var t = !Boolean.prototype.valueOf.call(Reflect.construct(Boolean, [], function () {}));
    } catch (t) {}
    return (_isNativeReflectConstruct = function () {
      return !!t;
    })();
  }
  function _possibleConstructorReturn(t, e) {
    if (e && ("object" == typeof e || "function" == typeof e)) return e;
    if (void 0 !== e) throw new TypeError("Derived constructors may only return object or undefined");
    return _assertThisInitialized(t);
  }
  function _setPrototypeOf(t, e) {
    return _setPrototypeOf = Object.setPrototypeOf ? Object.setPrototypeOf.bind() : function (t, e) {
      return t.__proto__ = e, t;
    }, _setPrototypeOf(t, e);
  }
  function _superPropBase(t, o) {
    for (; !{}.hasOwnProperty.call(t, o) && null !== (t = _getPrototypeOf(t)););
    return t;
  }
  function _superPropGet(t, o, e, r) {
    var p = _get(_getPrototypeOf(1 & r ? t.prototype : t), o, e);
    return 2 & r && "function" == typeof p ? function (t) {
      return p.apply(e, t);
    } : p;
  }
  function _toPrimitive(t, r) {
    if ("object" != typeof t || !t) return t;
    var e = t[Symbol.toPrimitive];
    if (void 0 !== e) {
      var i = e.call(t, r || "default");
      if ("object" != typeof i) return i;
      throw new TypeError("@@toPrimitive must return a primitive value.");
    }
    return ("string" === r ? String : Number)(t);
  }
  function _toPropertyKey(t) {
    var i = _toPrimitive(t, "string");
    return "symbol" == typeof i ? i : i + "";
  }
  function _unsupportedIterableToArray(r, a) {
    if (r) {
      if ("string" == typeof r) return _arrayLikeToArray(r, a);
      var t = {}.toString.call(r).slice(8, -1);
      return "Object" === t && r.constructor && (t = r.constructor.name), "Map" === t || "Set" === t ? Array.from(r) : "Arguments" === t || /^(?:Ui|I)nt(?:8|16|32)(?:Clamped)?Array$/.test(t) ? _arrayLikeToArray(r, a) : void 0;
    }
  }

  (function (self) {
      return {
        NativeAbortSignal: self.AbortSignal,
        NativeAbortController: self.AbortController
      };
    })(typeof self !== 'undefined' ? self : __webpack_require__.g);

  /**
   * @param {any} reason abort reason
   */
  function createAbortEvent(reason) {
    var event;
    try {
      event = new Event('abort');
    } catch (e) {
      if (typeof document !== 'undefined') {
        if (!document.createEvent) {
          // For Internet Explorer 8:
          event = document.createEventObject();
          event.type = 'abort';
        } else {
          // For Internet Explorer 11:
          event = document.createEvent('Event');
          event.initEvent('abort', false, false);
        }
      } else {
        // Fallback where document isn't available:
        event = {
          type: 'abort',
          bubbles: false,
          cancelable: false
        };
      }
    }
    event.reason = reason;
    return event;
  }

  /**
   * @param {any} reason abort reason
   */
  function normalizeAbortReason(reason) {
    if (reason === undefined) {
      if (typeof document === 'undefined') {
        reason = new Error('This operation was aborted');
        reason.name = 'AbortError';
      } else {
        try {
          reason = new DOMException('signal is aborted without reason');
          // The DOMException does not support setting the name property directly.
          Object.defineProperty(reason, 'name', {
            value: 'AbortError'
          });
        } catch (err) {
          // IE 11 does not support calling the DOMException constructor, use a
          // regular error object on it instead.
          reason = new Error('This operation was aborted');
          reason.name = 'AbortError';
        }
      }
    }
    return reason;
  }

  var Emitter = /*#__PURE__*/function () {
    function Emitter() {
      _classCallCheck(this, Emitter);
      Object.defineProperty(this, 'listeners', {
        value: {},
        writable: true,
        configurable: true
      });
    }
    return _createClass(Emitter, [{
      key: "addEventListener",
      value: function addEventListener(type, callback, options) {
        if (!(type in this.listeners)) {
          this.listeners[type] = [];
        }
        this.listeners[type].push({
          callback: callback,
          options: options
        });
      }
    }, {
      key: "removeEventListener",
      value: function removeEventListener(type, callback) {
        if (!(type in this.listeners)) {
          return;
        }
        var stack = this.listeners[type];
        for (var i = 0, l = stack.length; i < l; i++) {
          if (stack[i].callback === callback) {
            stack.splice(i, 1);
            return;
          }
        }
      }
    }, {
      key: "dispatchEvent",
      value: function dispatchEvent(event) {
        var _this = this;
        if (!(event.type in this.listeners)) {
          return;
        }
        var stack = this.listeners[event.type];
        var stackToCall = stack.slice();
        var _loop = function _loop() {
          var listener = stackToCall[i];
          try {
            listener.callback.call(_this, event);
          } catch (e) {
            Promise.resolve().then(function () {
              throw e;
            });
          }
          if (listener.options && listener.options.once) {
            _this.removeEventListener(event.type, listener.callback);
          }
        };
        for (var i = 0, l = stackToCall.length; i < l; i++) {
          _loop();
        }
        return !event.defaultPrevented;
      }
    }]);
  }();
  var AbortSignal = /*#__PURE__*/function (_Emitter) {
    function AbortSignal() {
      var _this2;
      _classCallCheck(this, AbortSignal);
      _this2 = _callSuper(this, AbortSignal);
      // Some versions of babel does not transpile super() correctly for IE <= 10, if the parent
      // constructor has failed to run, then "this.listeners" will still be undefined and then we call
      // the parent constructor directly instead as a workaround. For general details, see babel bug:
      // https://github.com/babel/babel/issues/3041
      // This hack was added as a fix for the issue described here:
      // https://github.com/Financial-Times/polyfill-library/pull/59#issuecomment-477558042
      if (!_this2.listeners) {
        Emitter.call(_this2);
      }

      // Compared to assignment, Object.defineProperty makes properties non-enumerable by default and
      // we want Object.keys(new AbortController().signal) to be [] for compat with the native impl
      Object.defineProperty(_this2, 'aborted', {
        value: false,
        writable: true,
        configurable: true
      });
      Object.defineProperty(_this2, 'onabort', {
        value: null,
        writable: true,
        configurable: true
      });
      Object.defineProperty(_this2, 'reason', {
        value: undefined,
        writable: true,
        configurable: true
      });
      return _this2;
    }
    _inherits(AbortSignal, _Emitter);
    return _createClass(AbortSignal, [{
      key: "toString",
      value: function toString() {
        return '[object AbortSignal]';
      }
    }, {
      key: "dispatchEvent",
      value: function dispatchEvent(event) {
        if (event.type === 'abort') {
          this.aborted = true;
          if (typeof this.onabort === 'function') {
            this.onabort.call(this, event);
          }
        }
        _superPropGet(AbortSignal, "dispatchEvent", this, 3)([event]);
      }

      /**
       * @see {@link https://developer.mozilla.org/zh-CN/docs/Web/API/AbortSignal/throwIfAborted}
       */
    }, {
      key: "throwIfAborted",
      value: function throwIfAborted() {
        var aborted = this.aborted,
          _this$reason = this.reason,
          reason = _this$reason === void 0 ? 'Aborted' : _this$reason;
        if (!aborted) return;
        throw reason;
      }

      /**
       * @see {@link https://developer.mozilla.org/zh-CN/docs/Web/API/AbortSignal/timeout_static}
       * @param {number} time The "active" time in milliseconds before the returned {@link AbortSignal} will abort.
       *                      The value must be within range of 0 and {@link Number.MAX_SAFE_INTEGER}.
       * @returns {AbortSignal} The signal will abort with its {@link AbortSignal.reason} property set to a `TimeoutError` {@link DOMException} on timeout,
       *                        or an `AbortError` {@link DOMException} if the operation was user-triggered.
       */
    }], [{
      key: "timeout",
      value: function timeout(time) {
        var controller = new AbortController();
        setTimeout(function () {
          return controller.abort(new DOMException("This signal is timeout in ".concat(time, "ms"), 'TimeoutError'));
        }, time);
        return controller.signal;
      }

      /**
       * @see {@link https://developer.mozilla.org/en-US/docs/Web/API/AbortSignal/any_static}
       * @param {Iterable<AbortSignal>} iterable An {@link Iterable} (such as an {@link Array}) of abort signals.
       * @returns {AbortSignal} - **Already aborted**, if any of the abort signals given is already aborted.
       *                          The returned {@link AbortSignal}'s reason will be already set to the `reason` of the first abort signal that was already aborted.
       *                        - **Asynchronously aborted**, when any abort signal in `iterable` aborts.
       *                          The `reason` will be set to the reason of the first abort signal that is aborted.
       */
    }, {
      key: "any",
      value: function any(iterable) {
        var controller = new AbortController();
        /**
         * @this AbortSignal
         */
        function abort() {
          controller.abort(this.reason);
          clean();
        }
        function clean() {
          var _iterator = _createForOfIteratorHelper(iterable),
            _step;
          try {
            for (_iterator.s(); !(_step = _iterator.n()).done;) {
              var signal = _step.value;
              signal.removeEventListener('abort', abort);
            }
          } catch (err) {
            _iterator.e(err);
          } finally {
            _iterator.f();
          }
        }
        var _iterator2 = _createForOfIteratorHelper(iterable),
          _step2;
        try {
          for (_iterator2.s(); !(_step2 = _iterator2.n()).done;) {
            var signal = _step2.value;
            if (signal.aborted) {
              controller.abort(signal.reason);
              break;
            } else signal.addEventListener('abort', abort);
          }
        } catch (err) {
          _iterator2.e(err);
        } finally {
          _iterator2.f();
        }
        return controller.signal;
      }
    }]);
  }(Emitter);
  var AbortController = /*#__PURE__*/function () {
    function AbortController() {
      _classCallCheck(this, AbortController);
      // Compared to assignment, Object.defineProperty makes properties non-enumerable by default and
      // we want Object.keys(new AbortController()) to be [] for compat with the native impl
      Object.defineProperty(this, 'signal', {
        value: new AbortSignal(),
        writable: true,
        configurable: true
      });
    }
    return _createClass(AbortController, [{
      key: "abort",
      value: function abort(reason) {
        var signalReason = normalizeAbortReason(reason);
        var event = createAbortEvent(signalReason);
        this.signal.reason = signalReason;
        this.signal.dispatchEvent(event);
      }
    }, {
      key: "toString",
      value: function toString() {
        return '[object AbortController]';
      }
    }]);
  }();
  if (typeof Symbol !== 'undefined' && Symbol.toStringTag) {
    // These are necessary to make sure that we get correct output for:
    // Object.prototype.toString.call(new AbortController())
    AbortController.prototype[Symbol.toStringTag] = 'AbortController';
    AbortSignal.prototype[Symbol.toStringTag] = 'AbortSignal';
  }

  function polyfillNeeded(self) {
    if (self.__FORCE_INSTALL_ABORTCONTROLLER_POLYFILL) {
      console.log('__FORCE_INSTALL_ABORTCONTROLLER_POLYFILL=true is set, will force install polyfill');
      return true;
    }

    // Note that the "unfetch" minimal fetch polyfill defines fetch() without
    // defining window.Request, and this polyfill need to work on top of unfetch
    // so the below feature detection needs the !self.AbortController part.
    // The Request.prototype check is also needed because Safari versions 11.1.2
    // up to and including 12.1.x has a window.AbortController present but still
    // does NOT correctly implement abortable fetch:
    // https://bugs.webkit.org/show_bug.cgi?id=174980#c2
    return typeof self.Request === 'function' && !self.Request.prototype.hasOwnProperty('signal') || !self.AbortController;
  }

  (function (self) {

    if (!polyfillNeeded(self)) {
      return;
    }
    self.AbortController = AbortController;
    self.AbortSignal = AbortSignal;
  })(typeof self !== 'undefined' ? self : __webpack_require__.g);

}));


/***/ }),

/***/ 4639:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  $n: function() { return /* binding */ components_Button; },
  _V: function() { return /* binding */ components_Image; },
  pd: function() { return /* binding */ components_Input; },
  BM: function() { return /* binding */ components_ScrollView; },
  dO: function() { return /* binding */ components_Switch; },
  EY: function() { return /* binding */ components_Text; },
  Ss: function() { return /* binding */ components_View; }
});

// UNUSED EXPORTS: Ad, AdCustom, AnimationVideo, AnimationView, ArCamera, Audio, AwemeData, Block, Camera, Canvas, ChannelLive, ChannelVideo, Checkbox, CheckboxGroup, CommentDetail, CommentList, ContactButton, CoverImage, CoverView, CustomWrapper, DoubleTapGestureHandler, DraggableSheet, Editor, FollowSwan, ForcePressGestureHandler, Form, FunctionalPageNavigator, GridBuilder, GridView, HorizontalDragGestureHandler, Icon, InlinePaymentPanel, KeyboardAccessory, Label, Lifestyle, Like, ListBuilder, ListView, LivePlayer, LivePusher, Login, LongPressGestureHandler, Lottie, Map, MatchMedia, MovableArea, MovableView, NativeSlot, NavigationBar, Navigator, NestedScrollBody, NestedScrollHeader, OfficialAccount, OpenContainer, OpenData, PageContainer, PageMeta, PanGestureHandler, Picker, PickerGroup, PickerView, PickerViewColumn, Progress, PullToRefresh, Radio, RadioGroup, RichText, RootPortal, RtcRoom, RtcRoomItem, ScaleGestureHandler, Script, ShareElement, Slider, Slot, Snapshot, Span, StickyHeader, StickySection, Swiper, SwiperItem, TabItem, Tabbar, Tabs, TapGestureHandler, Textarea, VerticalDragGestureHandler, Video, VideoControl, VideoDanmu, VoipRoom, WebView

// EXTERNAL MODULE: ./node_modules/react/index.js
var react = __webpack_require__(6540);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/helper.js
var helper_manipulatePropsFunction = function manipulatePropsFunction(originalProps) {
  var propsToPass = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
  var dangerouslySetInnerHTML = originalProps.dangerouslySetInnerHTML,
    style = originalProps.style;
  if (typeof style !== 'string') {
    propsToPass.style = style;
  }
  return Object.assign(Object.assign({}, propsToPass), {
    dangerouslySetInnerHTML: dangerouslySetInnerHTML
  });
};

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/defineProperty.js
var defineProperty = __webpack_require__(4467);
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
// EXTERNAL MODULE: ./node_modules/@tarojs/components/dist/components/index2.js
var index2 = __webpack_require__(6349);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-button-core.js







var indexCss = ".weui-loading{vertical-align:middle;background:url(\"data:image/svg+xml;charset=utf8, %3Csvg xmlns='http://www.w3.org/2000/svg' width='120' height='120' viewBox='0 0 100 100'%3E%3Cpath fill='none' d='M0 0h100v100H0z'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23E9E9E9' rx='5' ry='5' transform='translate(0 -30)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23989697' rx='5' ry='5' transform='rotate(30 105.98 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%239B999A' rx='5' ry='5' transform='rotate(60 75.98 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23A3A1A2' rx='5' ry='5' transform='rotate(90 65 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23ABA9AA' rx='5' ry='5' transform='rotate(120 58.66 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23B2B2B2' rx='5' ry='5' transform='rotate(150 54.02 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23BAB8B9' rx='5' ry='5' transform='rotate(180 50 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23C2C0C1' rx='5' ry='5' transform='rotate(-150 45.98 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23CBCBCB' rx='5' ry='5' transform='rotate(-120 41.34 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23D2D2D2' rx='5' ry='5' transform='rotate(-90 35 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23DADADA' rx='5' ry='5' transform='rotate(-60 24.02 65)'/%3E%3Crect width='7' height='20' x='46.5' y='40' fill='%23E2E2E2' rx='5' ry='5' transform='rotate(-30 -5.98 65)'/%3E%3C/svg%3E\") 0 0/100% no-repeat;width:20px;height:20px;animation:1s steps(12,end) infinite weuiLoading;display:inline-block}@-webkit-keyframes weuiLoading{0%{transform:rotate(0)}to{transform:rotate(360deg)}}@keyframes weuiLoading{0%{transform:rotate(0)}to{transform:rotate(360deg)}}.weui-btn_loading .weui-loading{margin:-.2em .34em 0 0}.weui-btn_loading.weui-btn_primary,.weui-btn_loading.weui-btn_warn{color:rgba(255,255,255,.6)}.weui-btn_loading.weui-btn_primary{background-color:#179b16}.weui-btn_loading.weui-btn_warn{background-color:#ce3c39}taro-button-core{box-sizing:border-box;appearance:none;text-align:center;color:#000;-webkit-tap-highlight-color:transparent;background-color:#f8f8f8;border-width:0;border-radius:5px;outline:0;width:100%;margin-left:auto;margin-right:auto;padding-left:14px;padding-right:14px;font-size:18px;line-height:2.55556;text-decoration:none;display:block;position:relative;overflow:hidden}taro-button-core:focus{outline:0}taro-button-core:not([disabled]):active{color:rgba(0,0,0,.6);background-color:#dedede}taro-button-core:after{box-sizing:border-box;content:\" \";transform-origin:0 0;border:1px solid rgba(0,0,0,.2);border-radius:10px;width:200%;height:200%;position:absolute;top:0;left:0;transform:scale(.5)}taro-button-core+taro-button-core{margin-top:15px}taro-button-core[type=default]{color:#000;background-color:#f8f8f8}taro-button-core[type=default]:not([disabled]):visited{color:#000}taro-button-core[type=default]:not([disabled]):active{color:rgba(0,0,0,.6);background-color:#dedede}taro-button-core[size=mini]{width:auto;padding:0 1.32em;font-size:13px;line-height:2.3;display:inline-block}taro-button-core[plain],taro-button-core[plain][type=default],taro-button-core[plain][type=primary]{background-color:transparent;border-width:1px}taro-button-core[disabled]{color:rgba(255,255,255,.6)}taro-button-core[disabled][type=default]{color:rgba(0,0,0,.3);background-color:#f7f7f7}taro-button-core[disabled][type=primary]{background-color:#9ed99d}taro-button-core[disabled][type=warn]{background-color:#ec8b89}taro-button-core[loading] .weui-loading{margin:-.2em .34em 0 0}taro-button-core[loading][type=primary],taro-button-core[loading][type=warn]{color:rgba(255,255,255,.6)}taro-button-core[loading][type=primary]{background-color:#179b16}taro-button-core[loading][type=warn]{background-color:#ce3c39}taro-button-core[plain][type=primary]{color:#1aad19;border:1px solid #1aad19}taro-button-core[plain][type=primary]:not([disabled]):active{color:rgba(26,173,25,.6);background-color:transparent;border-color:rgba(26,173,25,.6)}taro-button-core[plain][type=primary]:after{border-width:0}taro-button-core[plain][type=warn]{color:#e64340;border:1px solid #e64340}taro-button-core[plain][type=warn]:not([disabled]):active{color:rgba(230,67,64,.6);background-color:transparent;border-color:rgba(230,67,64,.6)}taro-button-core[plain][type=warn]:after{border-width:0}taro-button-core[plain],taro-button-core[plain][type=default]{color:#353535;border:1px solid #353535}taro-button-core[plain]:not([disabled]):active,taro-button-core[plain][type=default]:not([disabled]):active{color:rgba(53,53,53,.6);background-color:transparent;border-color:rgba(53,53,53,.6)}taro-button-core[plain]:after,taro-button-core[plain][type=default]:after{border-width:0}taro-button-core[type=primary]{color:#fff;background-color:#1aad19}taro-button-core[type=primary]:not([disabled]):visited{color:#fff}taro-button-core[type=primary]:not([disabled]):active{color:rgba(255,255,255,.6);background-color:#179b16}taro-button-core[type=warn]{color:#fff;background-color:#e64340}taro-button-core[type=warn]:not([disabled]):visited{color:#fff}taro-button-core[type=warn]:not([disabled]):active{color:rgba(255,255,255,.6);background-color:#ce3c39}taro-button-core[plain][disabled],taro-button-core[plain][disabled][type=primary]{color:rgba(0,0,0,.3);background-color:#f7f7f7;border:1px solid rgba(0,0,0,.2)}";
var Button = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onSubmit = (0,client/* createEvent */.lh)(_this, "tarobuttonsubmit", 7);
    _this.onReset = (0,client/* createEvent */.lh)(_this, "tarobuttonreset", 7);
    _this.disabled = undefined;
    _this.hoverClass = 'button-hover';
    _this.type = '';
    _this.hoverStartTime = 20;
    _this.hoverStayTime = 70;
    _this.size = undefined;
    _this.plain = undefined;
    _this.loading = false;
    _this.formType = null;
    _this.hover = false;
    _this.touch = false;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "onClick",
    value: function onClick(e) {
      if (this.disabled) {
        e.stopPropagation();
      }
    }
  }, {
    key: "onTouchStart",
    value: function onTouchStart() {
      var _this2 = this;
      if (this.disabled) {
        return;
      }
      this.touch = true;
      if (this.hoverClass && !this.disabled) {
        setTimeout(function () {
          if (_this2.touch) {
            _this2.hover = true;
          }
        }, this.hoverStartTime);
      }
    }
  }, {
    key: "onTouchEnd",
    value: function onTouchEnd() {
      var _this3 = this;
      if (this.disabled) {
        return;
      }
      this.touch = false;
      if (this.hoverClass && !this.disabled) {
        setTimeout(function () {
          if (!_this3.touch) {
            _this3.hover = false;
          }
        }, this.hoverStayTime);
      }
      if (this.formType === 'submit') {
        this.onSubmit.emit();
      } else if (this.formType === 'reset') {
        this.onReset.emit();
      }
    }
  }, {
    key: "render",
    value: function render() {
      var disabled = this.disabled,
        hoverClass = this.hoverClass,
        type = this.type,
        size = this.size,
        plain = this.plain,
        loading = this.loading,
        hover = this.hover;
      var cls = (0,index2.c)((0,defineProperty/* default */.A)({}, "".concat(hoverClass), hover && !disabled));
      return (0,client.h)(client/* Host */.xr, {
        class: cls,
        type: type,
        plain: plain,
        loading: loading,
        size: size,
        disabled: disabled
      }, loading && (0,client.h)("i", {
        class: 'weui-loading'
      }), (0,client.h)("slot", null));
    }
  }, {
    key: "el",
    get: function get() {
      return this;
    }
  }], [{
    key: "style",
    get: function get() {
      return indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [4, "taro-button-core", {
  "disabled": [4],
  "hoverClass": [1, "hover-class"],
  "type": [1],
  "hoverStartTime": [2, "hover-start-time"],
  "hoverStayTime": [2, "hover-stay-time"],
  "size": [1],
  "plain": [4],
  "loading": [4],
  "formType": [513, "form-type"],
  "hover": [32],
  "touch": [32]
}, [[0, "click", "onClick"], [1, "touchstart", "onTouchStart"], [1, "touchend", "onTouchEnd"]]]);
function defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-button-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-button-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Button);
        }
        break;
    }
  });
}
var TaroButtonCore = (/* unused pure expression or super */ null && (Button));
var defineCustomElement = defineCustomElement$1;

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-image-core.js







var taro_image_core_indexCss = "img[src=\"\"]{opacity:0}taro-image-core{width:320px;height:240px;font-size:0;display:inline-block;position:relative;overflow:hidden}.taro-img.taro-img__widthfix{height:100%}.taro-img__mode-scaletofill{width:100%;height:100%}.taro-img__mode-aspectfit{max-width:100%;max-height:100%;position:absolute;top:50%;transform:translateY(-50%)}.taro-img__mode-aspectfill{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%)}.taro-img__mode-aspectfill--width{min-width:100%;height:100%}.taro-img__mode-aspectfill--height{width:100%;min-height:100%}.taro-img__mode-widthfix{width:100%}.taro-img__mode-heightfix{height:100%}.taro-img__mode-top{position:absolute;left:50%;transform:translate(-50%)}.taro-img__mode-bottom{position:absolute;bottom:0;left:50%;transform:translate(-50%)}.taro-img__mode-center{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%)}.taro-img__mode-left{position:absolute;top:50%;transform:translateY(-50%)}.taro-img__mode-right{position:absolute;top:50%;right:0;transform:translateY(-50%)}.taro-img__mode-topright{position:absolute;right:0}.taro-img__mode-bottomleft{position:absolute;bottom:0}.taro-img__mode-bottomright{position:absolute;bottom:0;right:0}";
var Image = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onLoad = (0,client/* createEvent */.lh)(_this, "load", 7);
    _this.onError = (0,client/* createEvent */.lh)(_this, "error", 7);
    _this.src = undefined;
    _this.mode = 'scaleToFill';
    _this.lazyLoad = false;
    _this.nativeProps = {};
    _this.aspectFillMode = 'width';
    _this.didLoad = false;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "componentDidLoad",
    value: function componentDidLoad() {
      var _this2 = this;
      if (!this.lazyLoad) return;
      var lazyImg = new IntersectionObserver(function (entries) {
        // 异步 api 关系
        if (entries[entries.length - 1].isIntersecting) {
          lazyImg.unobserve(_this2.imgRef);
          _this2.didLoad = true;
        }
      }, {
        rootMargin: '300px 0px'
      });
      lazyImg.observe(this.imgRef);
    }
  }, {
    key: "imageOnLoad",
    value: function imageOnLoad() {
      var _this$imgRef = this.imgRef,
        width = _this$imgRef.width,
        height = _this$imgRef.height,
        naturalWidth = _this$imgRef.naturalWidth,
        naturalHeight = _this$imgRef.naturalHeight;
      this.onLoad.emit({
        width: width,
        height: height
      });
      this.aspectFillMode = naturalWidth > naturalHeight ? 'width' : 'height';
    }
  }, {
    key: "imageOnError",
    value: function imageOnError(e) {
      this.onError.emit(e);
    }
  }, {
    key: "render",
    value: function render() {
      var _this3 = this;
      var src = this.src,
        _this$lazyLoad = this.lazyLoad,
        lazyLoad = _this$lazyLoad === void 0 ? false : _this$lazyLoad,
        _this$aspectFillMode = this.aspectFillMode,
        aspectFillMode = _this$aspectFillMode === void 0 ? 'width' : _this$aspectFillMode,
        imageOnLoad = this.imageOnLoad,
        imageOnError = this.imageOnError,
        nativeProps = this.nativeProps,
        didLoad = this.didLoad;
      // mode="" 按默认值处理
      var mode = this.mode || 'scaleToFill';
      var cls = (0,index2.c)({
        'taro-img__widthfix': mode === 'widthFix'
      });
      var imgCls = (0,index2.c)("taro-img__mode-".concat(mode.toLowerCase().replace(/\s/g, '')), (0,defineProperty/* default */.A)({}, "taro-img__mode-aspectfill--".concat(aspectFillMode), mode === 'aspectFill'));
      return (0,client.h)(client/* Host */.xr, {
        class: cls
      }, src ? (0,client.h)("img", Object.assign({
        ref: function ref(img) {
          return _this3.imgRef = img;
        },
        class: imgCls,
        src: lazyLoad && !didLoad ? undefined : src,
        onLoad: imageOnLoad.bind(this),
        onError: imageOnError.bind(this)
      }, nativeProps)) : '');
    }
  }], [{
    key: "style",
    get: function get() {
      return taro_image_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [0, "taro-image-core", {
  "src": [1],
  "mode": [1],
  "lazyLoad": [4, "lazy-load"],
  "nativeProps": [16],
  "aspectFillMode": [32],
  "didLoad": [32]
}]);
function taro_image_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-image-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-image-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Image);
        }
        break;
    }
  });
}
var TaroImageCore = (/* unused pure expression or super */ null && (Image));
var taro_image_core_defineCustomElement = taro_image_core_defineCustomElement$1;

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/regenerator.js + 1 modules
var regenerator = __webpack_require__(1212);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/asyncToGenerator.js
var asyncToGenerator = __webpack_require__(467);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-input-core.js







var taro_input_core_indexCss = ".weui-input{-webkit-appearance:none;width:100%;font-size:inherit;color:inherit;background-color:transparent;border:0;outline:0;height:1.47059em;line-height:1.47059}.weui-input::-webkit-outer-spin-button,.weui-input::-webkit-inner-spin-button{-webkit-appearance:none;margin:0}taro-input-core{display:block}";
function getTrueType(type, confirmType, password) {
  if (confirmType === 'search') type = 'search';
  if (password) type = 'password';
  if (typeof type === 'undefined') {
    return 'text';
  }
  if (!type) {
    throw new Error('unexpected type');
  }
  if (type === 'digit') type = 'number';
  return type;
}
function fixControlledValue(value) {
  return value !== null && value !== void 0 ? value : '';
}
var Input = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onInput = (0,client/* createEvent */.lh)(_this, "input", 7);
    _this.onPaste = (0,client/* createEvent */.lh)(_this, "paste", 7);
    _this.onFocus = (0,client/* createEvent */.lh)(_this, "focus", 7);
    _this.onBlur = (0,client/* createEvent */.lh)(_this, "blur", 7);
    _this.onConfirm = (0,client/* createEvent */.lh)(_this, "confirm", 7);
    _this.onChange = (0,client/* createEvent */.lh)(_this, "change", 7);
    _this.onKeyDown = (0,client/* createEvent */.lh)(_this, "keydown", 7);
    _this.isOnComposition = false;
    _this.isOnPaste = false;
    _this.onInputExcuted = false;
    _this.handleInput = function (e) {
      e.stopPropagation();
      var _this2 = _this,
        type = _this2.type,
        maxlength = _this2.maxlength,
        confirmType = _this2.confirmType,
        password = _this2.password;
      if (!_this.isOnComposition && !_this.onInputExcuted) {
        var value = e.target.value;
        var inputType = getTrueType(type, confirmType, password);
        _this.onInputExcuted = true;
        /* 修复 number 类型 maxlength 无效 */
        if (inputType === 'number' && value && maxlength > -1 && maxlength <= value.length) {
          value = value.substring(0, maxlength);
          e.target.value = value;
        }
        // 修复 IOS 光标跳转问题
        // if (!(['number', 'file'].indexOf(inputType) >= 0)) {
        //   const pos = e.target.selectionEnd
        //   setTimeout(
        //     () => {
        //       e.target.selectionStart = pos
        //       e.target.selectionEnd = pos
        //     }
        //   )
        // }
        _this.value = value;
        _this.onInput.emit({
          value: value,
          cursor: value.length
        });
        _this.onInputExcuted = false;
      }
    };
    _this.handlePaste = function (e) {
      e.stopPropagation();
      _this.isOnPaste = true;
      _this.onPaste.emit({
        value: e.target.value
      });
    };
    _this.handleFocus = function (e) {
      e.stopPropagation();
      _this.onInputExcuted = false;
      _this.onFocus.emit({
        value: e.target.value
      });
    };
    _this.handleBlur = function (e) {
      e.stopPropagation();
      _this.onBlur.emit({
        value: e.target.value
      });
    };
    _this.handleChange = function (e) {
      e.stopPropagation();
      _this.onChange.emit({
        value: e.target.value
      });
      if (_this.isOnPaste) {
        _this.isOnPaste = false;
        _this.value = e.target.value;
        _this.onInput.emit({
          value: e.target.value,
          cursor: e.target.value.length
        });
      }
    };
    _this.handleKeyDown = function (e) {
      e.stopPropagation();
      var value = e.target.value;
      var keyCode = e.keyCode || e.code;
      _this.onInputExcuted = false;
      _this.onKeyDown.emit({
        value: value,
        cursor: value.length,
        keyCode: keyCode
      });
      keyCode === 13 && _this.onConfirm.emit({
        value: value
      });
    };
    _this.handleComposition = function (e) {
      e.stopPropagation();
      if (!(e.target instanceof HTMLInputElement)) return;
      if (e.type === 'compositionend') {
        _this.isOnComposition = false;
        _this.value = e.target.value;
        _this.onInput.emit({
          value: e.target.value,
          cursor: e.target.value.length
        });
      } else {
        _this.isOnComposition = true;
      }
    };
    _this.handleBeforeInput = function (e) {
      if (!e.data) return;
      var isNumber = e.data && /[0-9]/.test(e.data);
      if (_this.type === 'number' && !isNumber) {
        e.preventDefault();
      }
      if (_this.type === 'digit' && !isNumber) {
        if (e.data !== '.' || e.data === '.' && e.target.value.indexOf('.') > -1) {
          e.preventDefault();
        }
      }
    };
    _this.value = '';
    _this.type = undefined;
    _this.password = false;
    _this.placeholder = undefined;
    _this.disabled = false;
    _this.maxlength = 140;
    _this.autoFocus = false;
    _this.confirmType = 'done';
    _this.name = undefined;
    _this.readonly = false;
    _this.nativeProps = {};
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "focus",
    value: function () {
      var _focus = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee() {
        return (0,regenerator/* default */.A)().w(function (_context) {
          while (1) switch (_context.n) {
            case 0:
              this.inputRef.focus();
            case 1:
              return _context.a(2);
          }
        }, _callee, this);
      }));
      function focus() {
        return _focus.apply(this, arguments);
      }
      return focus;
    }()
  }, {
    key: "watchAutoFocus",
    value: function watchAutoFocus(newValue, oldValue) {
      var _a;
      if (!oldValue && newValue) {
        (_a = this.inputRef) === null || _a === void 0 ? void 0 : _a.focus();
      }
    }
  }, {
    key: "watchValue",
    value: function watchValue(newValue) {
      var value = fixControlledValue(newValue);
      if (this.inputRef.value !== value) {
        this.inputRef.value = value;
      }
    }
  }, {
    key: "componentDidLoad",
    value: function componentDidLoad() {
      var _this3 = this;
      var _a, _b, _c, _d, _e;
      if (this.type === 'file') {
        this.fileListener = function () {
          _this3.onInput.emit();
        };
        (_a = this.inputRef) === null || _a === void 0 ? void 0 : _a.addEventListener('change', this.fileListener);
      } else {
        (_b = this.inputRef) === null || _b === void 0 ? void 0 : _b.addEventListener('compositionstart', this.handleComposition);
        (_c = this.inputRef) === null || _c === void 0 ? void 0 : _c.addEventListener('compositionend', this.handleComposition);
        (_d = this.inputRef) === null || _d === void 0 ? void 0 : _d.addEventListener('beforeinput', this.handleBeforeInput);
        (_e = this.inputRef) === null || _e === void 0 ? void 0 : _e.addEventListener('textInput', this.handleBeforeInput);
      }
    }
  }, {
    key: "disconnectedCallback",
    value: function disconnectedCallback() {
      var _a, _b, _c, _d, _e;
      if (this.type === 'file') {
        (_a = this.inputRef) === null || _a === void 0 ? void 0 : _a.removeEventListener('change', this.fileListener);
      } else {
        (_b = this.inputRef) === null || _b === void 0 ? void 0 : _b.removeEventListener('compositionstart', this.handleComposition);
        (_c = this.inputRef) === null || _c === void 0 ? void 0 : _c.removeEventListener('compositionend', this.handleComposition);
        (_d = this.inputRef) === null || _d === void 0 ? void 0 : _d.removeEventListener('beforeinput', this.handleBeforeInput);
        (_e = this.inputRef) === null || _e === void 0 ? void 0 : _e.removeEventListener('textInput', this.handleBeforeInput);
      }
    }
  }, {
    key: "render",
    value: function render() {
      var _this4 = this;
      var value = this.value,
        type = this.type,
        password = this.password,
        placeholder = this.placeholder,
        autoFocus = this.autoFocus,
        disabled = this.disabled,
        maxlength = this.maxlength,
        confirmType = this.confirmType,
        name = this.name,
        readonly = this.readonly,
        nativeProps = this.nativeProps;
      return (0,client.h)("input", Object.assign({
        ref: function ref(input) {
          _this4.inputRef = input;
          if (autoFocus && input) input.focus();
        },
        class: 'weui-input',
        type: getTrueType(type, confirmType, password),
        placeholder: placeholder,
        autoFocus: autoFocus,
        disabled: disabled,
        maxlength: maxlength,
        name: name,
        readonly: readonly ? 'readonly' : undefined,
        onInput: this.handleInput,
        onFocus: this.handleFocus,
        onBlur: this.handleBlur,
        onChange: this.handleChange,
        onKeyDown: this.handleKeyDown,
        onPaste: this.handlePaste,
        onCompositionStart: this.handleComposition,
        onCompositionEnd: this.handleComposition
      }, nativeProps, {
        value: fixControlledValue(value)
      }));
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
        "autoFocus": ["watchAutoFocus"],
        "value": ["watchValue"]
      };
    }
  }, {
    key: "style",
    get: function get() {
      return taro_input_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [0, "taro-input-core", {
  "value": [1025],
  "type": [1],
  "password": [4],
  "placeholder": [1],
  "disabled": [4],
  "maxlength": [2],
  "autoFocus": [4, "focus"],
  "confirmType": [1, "confirm-type"],
  "name": [1],
  "readonly": [4],
  "nativeProps": [16],
  "focus": [64]
}]);
function taro_input_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-input-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-input-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Input);
        }
        break;
    }
  });
}
var TaroInputCore = (/* unused pure expression or super */ null && (Input));
var taro_input_core_defineCustomElement = taro_input_core_defineCustomElement$1;

// EXTERNAL MODULE: ./node_modules/@tarojs/components/dist/components/index3.js
var index3 = __webpack_require__(6782);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/helper.js

function notSupport() {
  var name = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var instance = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : {};
  console.error("H5 \u6682\u4E0D\u652F\u6301 ".concat(name, " \u7EC4\u4EF6\uFF01"));
  _eventCenter.trigger('__taroNotSupport', {
    name: name,
    instance: instance,
    type: 'component',
    category: 'temporarily'
  });
}
function handleStencilNodes(el) {
  var _a;
  (_a = el === null || el === void 0 ? void 0 : el.childNodes) === null || _a === void 0 ? void 0 : _a.forEach(function (item) {
    // Note: ['s-cn'] Content Reference Node
    if (item.nodeType === document.COMMENT_NODE && item['s-cn']) item['s-cn'] = false;
    // Note: ['s-sr'] Is a slot reference node (渲染完成后禁用 slotRelocation 特性, 避免 Stencil 组件相互调用时内置排序与第三方 UI 框架冲突导致组件顺序混乱)
    if (item.nodeType !== document.COMMENT_NODE && item['s-sr']) item['s-sr'] = false;
  });
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-scroll-view-core.js










var taro_scroll_view_core_indexCss = "taro-scroll-view-core{-webkit-overflow-scrolling:touch;width:100%;display:block}.taro-scroll-view__scroll-x{overflow:scroll hidden}.taro-scroll-view__scroll-y{overflow:hidden scroll}.taro-scroll--hidebar::-webkit-scrollbar{display:none}";
function easeOutScroll(from, to) {
  var duration = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : 500;
  var callback = arguments.length > 3 ? arguments[3] : undefined;
  if (from === to || typeof from !== 'number') {
    return;
  }
  var change = to - from;
  var sTime = Date.now();
  var isLarger = to >= from;
  function linear(t, b, c, d) {
    return c * t / d + b;
  }
  function step() {
    from = linear(Date.now() - sTime, from, change, duration);
    if (isLarger && from >= to || !isLarger && to >= from) {
      callback(to);
      return;
    }
    callback(from);
    requestAnimationFrame(step);
  }
  step();
}
var ScrollView = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onScroll = (0,client/* createEvent */.lh)(_this, "scroll", 3);
    _this.onScrollToUpper = (0,client/* createEvent */.lh)(_this, "scrolltoupper", 3);
    _this.onScrollToLower = (0,client/* createEvent */.lh)(_this, "scrolltolower", 3);
    _this._scrollLeft = 0;
    _this._scrollTop = 0;
    _this.upperAndLower = (0,index3.d)(function () {
      var _this$el = _this.el,
        offsetWidth = _this$el.offsetWidth,
        offsetHeight = _this$el.offsetHeight,
        scrollLeft = _this$el.scrollLeft,
        scrollTop = _this$el.scrollTop,
        scrollHeight = _this$el.scrollHeight,
        scrollWidth = _this$el.scrollWidth;
      var lowerThreshold = Number(_this.lowerThreshold);
      var upperThreshold = Number(_this.upperThreshold);
      if (!isNaN(lowerThreshold) && (_this.scrollY && offsetHeight + scrollTop + lowerThreshold >= scrollHeight || _this.scrollX && offsetWidth + scrollLeft + lowerThreshold >= scrollWidth)) {
        _this.onScrollToLower.emit({
          direction: _this.scrollX ? 'right' : _this.scrollY ? 'bottom' : ''
        });
      }
      if (!isNaN(upperThreshold) && (_this.scrollY && scrollTop <= upperThreshold || _this.scrollX && scrollLeft <= upperThreshold)) {
        _this.onScrollToUpper.emit({
          direction: _this.scrollX ? 'left' : _this.scrollY ? 'top' : ''
        });
      }
    }, 200);
    _this.scrollX = false;
    _this.scrollY = false;
    _this.upperThreshold = 50;
    _this.lowerThreshold = 50;
    _this.mpScrollTop = undefined;
    _this.mpScrollLeft = undefined;
    _this.mpScrollIntoView = undefined;
    _this.mpScrollIntoViewAlignment = undefined;
    _this.animated = false;
    _this.enhanced = false;
    _this.showScrollbar = true;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "watchScrollLeft",
    value: function watchScrollLeft(newVal) {
      var left = Number(newVal);
      var animated = this.animated;
      this.mpScrollToMethod({
        left: left,
        animated: animated
      });
    }
  }, {
    key: "watchScrollTop",
    value: function watchScrollTop(newVal) {
      var top = Number(newVal);
      var animated = this.animated;
      this.mpScrollToMethod({
        top: top,
        animated: animated
      });
    }
  }, {
    key: "watchScrollIntoView",
    value: function watchScrollIntoView(newVal) {
      this.mpScrollIntoViewMethod(newVal);
    }
  }, {
    key: "handleScroll",
    value: function handleScroll(e) {
      var _a;
      if (e instanceof CustomEvent) return;
      e.stopPropagation();
      (_a = e.stopImmediatePropagation) === null || _a === void 0 ? void 0 : _a.call(e);
      var _this$el2 = this.el,
        scrollLeft = _this$el2.scrollLeft,
        scrollTop = _this$el2.scrollTop,
        scrollHeight = _this$el2.scrollHeight,
        scrollWidth = _this$el2.scrollWidth;
      this._scrollLeft = scrollLeft;
      this._scrollTop = scrollTop;
      this.upperAndLower();
      this.onScroll.emit({
        scrollLeft: scrollLeft,
        scrollTop: scrollTop,
        scrollHeight: scrollHeight,
        scrollWidth: scrollWidth
      });
    }
  }, {
    key: "handleTouchMove",
    value: function handleTouchMove(e) {
      if (e instanceof CustomEvent) return;
      e.stopPropagation();
    }
  }, {
    key: "mpScrollToMethod",
    value: function () {
      var _mpScrollToMethod = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee(object) {
        var _this2 = this;
        var top, left, duration, _object$animated, animated;
        return (0,regenerator/* default */.A)().w(function (_context) {
          while (1) switch (_context.n) {
            case 0:
              top = object.top, left = object.left, duration = object.duration, _object$animated = object.animated, animated = _object$animated === void 0 ? false : _object$animated;
              if (this.scrollY && typeof top === 'number' && !isNaN(top) && top !== this._scrollTop) {
                if (animated) {
                  easeOutScroll(this._scrollTop, top, duration, function (pos) {
                    return _this2.el.scrollTop = pos;
                  });
                } else {
                  this.el.scrollTop = top;
                }
                this._scrollTop = top;
              }
              if (this.scrollX && typeof left === 'number' && !isNaN(left) && left !== this._scrollLeft) {
                if (animated) {
                  easeOutScroll(this._scrollLeft, left, duration, function (pos) {
                    return _this2.el.scrollLeft = pos;
                  });
                } else {
                  this.el.scrollLeft = left;
                }
                this._scrollLeft = left;
              }
            case 1:
              return _context.a(2);
          }
        }, _callee, this);
      }));
      function mpScrollToMethod(_x) {
        return _mpScrollToMethod.apply(this, arguments);
      }
      return mpScrollToMethod;
    }()
  }, {
    key: "mpScrollIntoViewMethod",
    value: function () {
      var _mpScrollIntoViewMethod = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee2(selector) {
        var _a;
        return (0,regenerator/* default */.A)().w(function (_context2) {
          while (1) switch (_context2.n) {
            case 0:
              if (typeof selector === 'string' && selector) {
                (_a = document.querySelector("#".concat(selector))) === null || _a === void 0 ? void 0 : _a.scrollIntoView({
                  behavior: this.animated ? 'smooth' : 'auto',
                  block: this.scrollY ? this.mpScrollIntoViewAlignment || 'center' : 'center',
                  inline: this.scrollX ? this.mpScrollIntoViewAlignment || 'start' : 'start'
                });
              }
            case 1:
              return _context2.a(2);
          }
        }, _callee2, this);
      }));
      function mpScrollIntoViewMethod(_x2) {
        return _mpScrollIntoViewMethod.apply(this, arguments);
      }
      return mpScrollIntoViewMethod;
    }()
  }, {
    key: "componentDidLoad",
    value: function componentDidLoad() {
      var top = Number(this.mpScrollTop);
      var left = Number(this.mpScrollLeft);
      var animated = this.animated;
      this.mpScrollToMethod({
        top: top,
        left: left,
        animated: animated
      });
    }
  }, {
    key: "componentDidRender",
    value: function componentDidRender() {
      handleStencilNodes(this.el);
    }
  }, {
    key: "render",
    value: function render() {
      var scrollX = this.scrollX,
        scrollY = this.scrollY,
        enhanced = this.enhanced,
        showScrollbar = this.showScrollbar;
      var cls = (0,index2.c)({
        'taro-scroll-view__scroll-x': scrollX,
        'taro-scroll-view__scroll-y': scrollY,
        'taro-scroll--hidebar': enhanced === true && showScrollbar === false,
        'taro-scroll--enhanced': enhanced === true
      });
      return (0,client.h)(client/* Host */.xr, {
        class: cls
      }, (0,client.h)("slot", null));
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
        "mpScrollLeft": ["watchScrollLeft"],
        "mpScrollTop": ["watchScrollTop"],
        "mpScrollIntoView": ["watchScrollIntoView"]
      };
    }
  }, {
    key: "style",
    get: function get() {
      return taro_scroll_view_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [4, "taro-scroll-view-core", {
  "scrollX": [4, "scroll-x"],
  "scrollY": [4, "scroll-y"],
  "upperThreshold": [8, "upper-threshold"],
  "lowerThreshold": [8, "lower-threshold"],
  "mpScrollTop": [520, "scroll-top"],
  "mpScrollLeft": [520, "scroll-left"],
  "mpScrollIntoView": [513, "scroll-into-view"],
  "mpScrollIntoViewAlignment": [1, "scroll-into-view-alignment"],
  "animated": [4, "scroll-with-animation"],
  "enhanced": [4],
  "showScrollbar": [4, "show-scrollbar"],
  "mpScrollToMethod": [64],
  "mpScrollIntoViewMethod": [64]
}, [[1, "scroll", "handleScroll"], [1, "touchmove", "handleTouchMove"]]]);
function taro_scroll_view_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-scroll-view-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-scroll-view-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, ScrollView);
        }
        break;
    }
  });
}
var TaroScrollViewCore = (/* unused pure expression or super */ null && (ScrollView));
var taro_scroll_view_core_defineCustomElement = taro_scroll_view_core_defineCustomElement$1;

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-switch-core.js





var taro_switch_core_indexCss = ".weui-cell_switch{padding-top:6.5px;padding-bottom:6.5px}.weui-switch{appearance:none}.weui-switch,.weui-switch-cp__box{box-sizing:border-box;background-color:#dfdfdf;border:1px solid #dfdfdf;border-radius:16px;outline:0;width:52px;height:32px;transition:background-color .1s,border .1s;position:relative}.weui-switch:before,.weui-switch-cp__box:before{content:\" \";background-color:#fdfdfd;border-radius:15px;width:50px;height:30px;transition:transform .35s cubic-bezier(.45,1,.4,1);position:absolute;top:0;left:0}.weui-switch:after,.weui-switch-cp__box:after{content:\" \";background-color:#fff;border-radius:15px;width:30px;height:30px;transition:transform .35s cubic-bezier(.4,.4,.25,1.35);position:absolute;top:0;left:0;box-shadow:0 1px 3px rgba(0,0,0,.4)}.weui-switch:checked,.weui-switch-cp__input:checked~.weui-switch-cp__box{background-color:#04be02;border-color:#04be02}.weui-switch:checked:before,.weui-switch-cp__input:checked~.weui-switch-cp__box:before{transform:scale(0)}.weui-switch:checked:after,.weui-switch-cp__input:checked~.weui-switch-cp__box:after{transform:translate(20px)}.weui-switch-cp__input{position:absolute;left:-9999px}.weui-switch-cp__box{display:block}taro-switch-core{width:52px;height:32px;display:inline-block}taro-switch-core .weui-switch{width:100%;height:100%;display:block}";
var Switch = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onChange = (0,client/* createEvent */.lh)(_this, "change", 7);
    _this.switchChange = function (e) {
      e.stopPropagation();
      var value = e.target.checked;
      _this.checked = value;
      _this.onChange.emit({
        value: value
      });
    };
    _this.type = 'switch';
    _this.checked = false;
    _this.color = '#04BE02';
    _this.name = undefined;
    _this.disabled = false;
    _this.nativeProps = {};
    _this.isWillLoadCalled = false;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "function",
    value: function _function(newValue) {
      if (!this.isWillLoadCalled) return;
      if (this.inputRef.checked !== newValue) {
        this.inputRef.checked = newValue;
      }
    }
  }, {
    key: "componentWillLoad",
    value: function componentWillLoad() {
      this.isWillLoadCalled = true;
    }
  }, {
    key: "componentDidLoad",
    value: function componentDidLoad() {
      var _this2 = this;
      Object.defineProperty(this.el, 'value', {
        get: function get() {
          return _this2.checked;
        },
        configurable: true
      });
    }
  }, {
    key: "render",
    value: function render() {
      var _this3 = this;
      var type = this.type,
        color = this.color,
        checked = this.checked,
        name = this.name,
        disabled = this.disabled,
        nativeProps = this.nativeProps;
      var style = checked ? {
        borderColor: color || '04BE02',
        backgroundColor: color || '04BE02'
      } : {};
      return (0,client.h)("input", Object.assign({
        ref: function ref(input) {
          _this3.inputRef = input;
        },
        type: 'checkbox',
        class: "weui-".concat(type),
        style: style,
        checked: checked,
        name: name,
        disabled: disabled,
        onChange: this.switchChange
      }, nativeProps));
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
        "checked": ["function"]
      };
    }
  }, {
    key: "style",
    get: function get() {
      return taro_switch_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [0, "taro-switch-core", {
  "type": [1],
  "checked": [1028],
  "color": [1],
  "name": [1],
  "disabled": [4],
  "nativeProps": [16],
  "isWillLoadCalled": [32]
}]);
function taro_switch_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-switch-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-switch-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Switch);
        }
        break;
    }
  });
}
var TaroSwitchCore = (/* unused pure expression or super */ null && (Switch));
var taro_switch_core_defineCustomElement = taro_switch_core_defineCustomElement$1;

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-text-core.js





var taro_text_core_indexCss = "taro-text-core{user-select:none;display:inline}taro-text-core[selectable=true],taro-text-core[user-select=true]{user-select:text;display:inline-block}taro-text-core[space]{white-space:pre-wrap}taro-text-core[space=ensp]{word-spacing:.5em}taro-text-core[space=nbsp]{word-spacing:1em}taro-text-core[number-of-lines]{--line-clamp:2;word-wrap:break-word;text-overflow:ellipsis;-webkit-line-clamp:var(--line-clamp);-webkit-box-orient:vertical;display:-webkit-box;overflow:hidden}";
var Text = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.selectable = false;
    _this.userSelect = false;
    _this.space = undefined;
    _this.numberOfLines = undefined;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "render",
    value: function render() {
      var style = {};
      if (typeof this.numberOfLines === 'number') {
        style['--line-clamp'] = this.numberOfLines;
      }
      return (0,client.h)(client/* Host */.xr, {
        style: style
      }, (0,client.h)("slot", null));
    }
  }], [{
    key: "style",
    get: function get() {
      return taro_text_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [4, "taro-text-core", {
  "selectable": [1028],
  "userSelect": [1028, "user-select"],
  "space": [1025],
  "numberOfLines": [2, "number-of-lines"]
}]);
function taro_text_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-text-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-text-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, Text);
        }
        break;
    }
  });
}
var TaroTextCore = (/* unused pure expression or super */ null && (Text));
var taro_text_core_defineCustomElement = taro_text_core_defineCustomElement$1;

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/dist/components/taro-view-core.js








var taro_view_core_indexCss = "taro-view-core{display:block}";
var View = /*@__PURE__*/(0,client/* proxyCustomElement */.w$)(/*#__PURE__*/function (_HTMLElement) {
  function _class() {
    var _this;
    (0,classCallCheck/* default */.A)(this, _class);
    _this = (0,callSuper/* default */.A)(this, _class);
    _this.__registerHost();
    _this.onLongPress = (0,client/* createEvent */.lh)(_this, "longpress", 7);
    _this.startTime = 0;
    _this.animation = undefined;
    _this.hoverClass = undefined;
    _this.hoverStartTime = 50;
    _this.hoverStayTime = 400;
    _this.hover = false;
    _this.touch = false;
    return _this;
  }
  (0,inherits/* default */.A)(_class, _HTMLElement);
  return (0,createClass/* default */.A)(_class, [{
    key: "onTouchStart",
    value: function onTouchStart() {
      var _this2 = this;
      if (this.hoverClass) {
        this.touch = true;
        setTimeout(function () {
          if (_this2.touch) {
            _this2.hover = true;
          }
        }, this.hoverStartTime);
      }
      this.timeoutEvent = setTimeout(function () {
        _this2.onLongPress.emit();
      }, 350);
      this.startTime = Date.now();
    }
  }, {
    key: "onTouchMove",
    value: function onTouchMove() {
      clearTimeout(this.timeoutEvent);
    }
  }, {
    key: "onTouchEnd",
    value: function onTouchEnd() {
      var _this3 = this;
      var spanTime = Date.now() - this.startTime;
      if (spanTime < 350) {
        clearTimeout(this.timeoutEvent);
      }
      if (this.hoverClass) {
        this.touch = false;
        setTimeout(function () {
          if (!_this3.touch) {
            _this3.hover = false;
          }
        }, this.hoverStayTime);
      }
    }
  }, {
    key: "componentDidRender",
    value: function componentDidRender() {
      handleStencilNodes(this.el);
    }
  }, {
    key: "render",
    value: function render() {
      var cls = (0,index2.c)((0,defineProperty/* default */.A)({}, "".concat(this.hoverClass), this.hover));
      var attr = {};
      if (!!this.animation) {
        attr['animation'] = this.animation;
        attr['data-animation'] = this.animation;
      }
      return (0,client.h)(client/* Host */.xr, Object.assign({
        class: cls
      }, attr), (0,client.h)("slot", null));
    }
  }, {
    key: "el",
    get: function get() {
      return this;
    }
  }], [{
    key: "style",
    get: function get() {
      return taro_view_core_indexCss;
    }
  }]);
}(client/* HTMLElement */.wt), [4, "taro-view-core", {
  "animation": [1],
  "hoverClass": [1, "hover-class"],
  "hoverStartTime": [2, "hover-start-time"],
  "hoverStayTime": [2, "hover-stay-time"],
  "hover": [32],
  "touch": [32]
}, [[1, "touchstart", "onTouchStart"], [1, "touchmove", "onTouchMove"], [1, "touchend", "onTouchEnd"]]]);
function taro_view_core_defineCustomElement$1() {
  if (typeof customElements === "undefined") {
    return;
  }
  var components = ["taro-view-core"];
  components.forEach(function (tagName) {
    switch (tagName) {
      case "taro-view-core":
        if (!customElements.get(tagName)) {
          customElements.define(tagName, View);
        }
        break;
    }
  });
}
var TaroViewCore = (/* unused pure expression or super */ null && (View));
var taro_view_core_defineCustomElement = taro_view_core_defineCustomElement$1;

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/typeof.js
var esm_typeof = __webpack_require__(2284);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/node_modules/.pnpm/@rollup_plugin-typescript@11.1.6_rollup@4.39.0_tslib@2.8.1_typescript@5.4.5/node_modules/tslib/tslib.es6.js

/******************************************************************************
Copyright (c) Microsoft Corporation.

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH
REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY
AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT,
INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM
LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR
OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR
PERFORMANCE OF THIS SOFTWARE.
***************************************************************************** */
/* global Reflect, Promise, SuppressedError, Symbol, Iterator */

var _extendStatics = function extendStatics(d, b) {
  _extendStatics = Object.setPrototypeOf || {
    __proto__: []
  } instanceof Array && function (d, b) {
    d.__proto__ = b;
  } || function (d, b) {
    for (var p in b) if (Object.prototype.hasOwnProperty.call(b, p)) d[p] = b[p];
  };
  return _extendStatics(d, b);
};
function __extends(d, b) {
  if (typeof b !== "function" && b !== null) throw new TypeError("Class extends value " + String(b) + " is not a constructor or null");
  _extendStatics(d, b);
  function __() {
    this.constructor = d;
  }
  d.prototype = b === null ? Object.create(b) : (__.prototype = b.prototype, new __());
}
var _assign = function __assign() {
  _assign = Object.assign || function __assign(t) {
    for (var s, i = 1, n = arguments.length; i < n; i++) {
      s = arguments[i];
      for (var p in s) if (Object.prototype.hasOwnProperty.call(s, p)) t[p] = s[p];
    }
    return t;
  };
  return _assign.apply(this, arguments);
};
function __rest(s, e) {
  var t = {};
  for (var p in s) if (Object.prototype.hasOwnProperty.call(s, p) && e.indexOf(p) < 0) t[p] = s[p];
  if (s != null && typeof Object.getOwnPropertySymbols === "function") for (var i = 0, p = Object.getOwnPropertySymbols(s); i < p.length; i++) {
    if (e.indexOf(p[i]) < 0 && Object.prototype.propertyIsEnumerable.call(s, p[i])) t[p[i]] = s[p[i]];
  }
  return t;
}
function __decorate(decorators, target, key, desc) {
  var c = arguments.length,
    r = c < 3 ? target : desc === null ? desc = Object.getOwnPropertyDescriptor(target, key) : desc,
    d;
  if ((typeof Reflect === "undefined" ? "undefined" : (0,esm_typeof/* default */.A)(Reflect)) === "object" && typeof Reflect.decorate === "function") r = Reflect.decorate(decorators, target, key, desc);else for (var i = decorators.length - 1; i >= 0; i--) if (d = decorators[i]) r = (c < 3 ? d(r) : c > 3 ? d(target, key, r) : d(target, key)) || r;
  return c > 3 && r && Object.defineProperty(target, key, r), r;
}
function __param(paramIndex, decorator) {
  return function (target, key) {
    decorator(target, key, paramIndex);
  };
}
function __esDecorate(ctor, descriptorIn, decorators, contextIn, initializers, extraInitializers) {
  function accept(f) {
    if (f !== void 0 && typeof f !== "function") throw new TypeError("Function expected");
    return f;
  }
  var kind = contextIn.kind,
    key = kind === "getter" ? "get" : kind === "setter" ? "set" : "value";
  var target = !descriptorIn && ctor ? contextIn["static"] ? ctor : ctor.prototype : null;
  var descriptor = descriptorIn || (target ? Object.getOwnPropertyDescriptor(target, contextIn.name) : {});
  var _,
    done = false;
  for (var i = decorators.length - 1; i >= 0; i--) {
    var context = {};
    for (var p in contextIn) context[p] = p === "access" ? {} : contextIn[p];
    for (var p in contextIn.access) context.access[p] = contextIn.access[p];
    context.addInitializer = function (f) {
      if (done) throw new TypeError("Cannot add initializers after decoration has completed");
      extraInitializers.push(accept(f || null));
    };
    var result = (0, decorators[i])(kind === "accessor" ? {
      get: descriptor.get,
      set: descriptor.set
    } : descriptor[key], context);
    if (kind === "accessor") {
      if (result === void 0) continue;
      if (result === null || (0,esm_typeof/* default */.A)(result) !== "object") throw new TypeError("Object expected");
      if (_ = accept(result.get)) descriptor.get = _;
      if (_ = accept(result.set)) descriptor.set = _;
      if (_ = accept(result.init)) initializers.unshift(_);
    } else if (_ = accept(result)) {
      if (kind === "field") initializers.unshift(_);else descriptor[key] = _;
    }
  }
  if (target) Object.defineProperty(target, contextIn.name, descriptor);
  done = true;
}
;
function __runInitializers(thisArg, initializers, value) {
  var useValue = arguments.length > 2;
  for (var i = 0; i < initializers.length; i++) {
    value = useValue ? initializers[i].call(thisArg, value) : initializers[i].call(thisArg);
  }
  return useValue ? value : void 0;
}
;
function __propKey(x) {
  return (0,esm_typeof/* default */.A)(x) === "symbol" ? x : "".concat(x);
}
;
function __setFunctionName(f, name, prefix) {
  if ((0,esm_typeof/* default */.A)(name) === "symbol") name = name.description ? "[".concat(name.description, "]") : "";
  return Object.defineProperty(f, "name", {
    configurable: true,
    value: prefix ? "".concat(prefix, " ", name) : name
  });
}
;
function __metadata(metadataKey, metadataValue) {
  if ((typeof Reflect === "undefined" ? "undefined" : (0,esm_typeof/* default */.A)(Reflect)) === "object" && typeof Reflect.metadata === "function") return Reflect.metadata(metadataKey, metadataValue);
}
function __awaiter(thisArg, _arguments, P, generator) {
  function adopt(value) {
    return value instanceof P ? value : new P(function (resolve) {
      resolve(value);
    });
  }
  return new (P || (P = Promise))(function (resolve, reject) {
    function fulfilled(value) {
      try {
        step(generator.next(value));
      } catch (e) {
        reject(e);
      }
    }
    function rejected(value) {
      try {
        step(generator["throw"](value));
      } catch (e) {
        reject(e);
      }
    }
    function step(result) {
      result.done ? resolve(result.value) : adopt(result.value).then(fulfilled, rejected);
    }
    step((generator = generator.apply(thisArg, _arguments || [])).next());
  });
}
function __generator(thisArg, body) {
  var _ = {
      label: 0,
      sent: function sent() {
        if (t[0] & 1) throw t[1];
        return t[1];
      },
      trys: [],
      ops: []
    },
    f,
    y,
    t,
    g = Object.create((typeof Iterator === "function" ? Iterator : Object).prototype);
  return g.next = verb(0), g["throw"] = verb(1), g["return"] = verb(2), typeof Symbol === "function" && (g[Symbol.iterator] = function () {
    return this;
  }), g;
  function verb(n) {
    return function (v) {
      return step([n, v]);
    };
  }
  function step(op) {
    if (f) throw new TypeError("Generator is already executing.");
    while (g && (g = 0, op[0] && (_ = 0)), _) try {
      if (f = 1, y && (t = op[0] & 2 ? y["return"] : op[0] ? y["throw"] || ((t = y["return"]) && t.call(y), 0) : y.next) && !(t = t.call(y, op[1])).done) return t;
      if (y = 0, t) op = [op[0] & 2, t.value];
      switch (op[0]) {
        case 0:
        case 1:
          t = op;
          break;
        case 4:
          _.label++;
          return {
            value: op[1],
            done: false
          };
        case 5:
          _.label++;
          y = op[1];
          op = [0];
          continue;
        case 7:
          op = _.ops.pop();
          _.trys.pop();
          continue;
        default:
          if (!(t = _.trys, t = t.length > 0 && t[t.length - 1]) && (op[0] === 6 || op[0] === 2)) {
            _ = 0;
            continue;
          }
          if (op[0] === 3 && (!t || op[1] > t[0] && op[1] < t[3])) {
            _.label = op[1];
            break;
          }
          if (op[0] === 6 && _.label < t[1]) {
            _.label = t[1];
            t = op;
            break;
          }
          if (t && _.label < t[2]) {
            _.label = t[2];
            _.ops.push(op);
            break;
          }
          if (t[2]) _.ops.pop();
          _.trys.pop();
          continue;
      }
      op = body.call(thisArg, _);
    } catch (e) {
      op = [6, e];
      y = 0;
    } finally {
      f = t = 0;
    }
    if (op[0] & 5) throw op[1];
    return {
      value: op[0] ? op[1] : void 0,
      done: true
    };
  }
}
var __createBinding = Object.create ? function (o, m, k, k2) {
  if (k2 === undefined) k2 = k;
  var desc = Object.getOwnPropertyDescriptor(m, k);
  if (!desc || ("get" in desc ? !m.__esModule : desc.writable || desc.configurable)) {
    desc = {
      enumerable: true,
      get: function get() {
        return m[k];
      }
    };
  }
  Object.defineProperty(o, k2, desc);
} : function (o, m, k, k2) {
  if (k2 === undefined) k2 = k;
  o[k2] = m[k];
};
function __exportStar(m, o) {
  for (var p in m) if (p !== "default" && !Object.prototype.hasOwnProperty.call(o, p)) __createBinding(o, m, p);
}
function __values(o) {
  var s = typeof Symbol === "function" && Symbol.iterator,
    m = s && o[s],
    i = 0;
  if (m) return m.call(o);
  if (o && typeof o.length === "number") return {
    next: function next() {
      if (o && i >= o.length) o = void 0;
      return {
        value: o && o[i++],
        done: !o
      };
    }
  };
  throw new TypeError(s ? "Object is not iterable." : "Symbol.iterator is not defined.");
}
function __read(o, n) {
  var m = typeof Symbol === "function" && o[Symbol.iterator];
  if (!m) return o;
  var i = m.call(o),
    r,
    ar = [],
    e;
  try {
    while ((n === void 0 || n-- > 0) && !(r = i.next()).done) ar.push(r.value);
  } catch (error) {
    e = {
      error: error
    };
  } finally {
    try {
      if (r && !r.done && (m = i["return"])) m.call(i);
    } finally {
      if (e) throw e.error;
    }
  }
  return ar;
}

/** @deprecated */
function __spread() {
  for (var ar = [], i = 0; i < arguments.length; i++) ar = ar.concat(__read(arguments[i]));
  return ar;
}

/** @deprecated */
function __spreadArrays() {
  for (var s = 0, i = 0, il = arguments.length; i < il; i++) s += arguments[i].length;
  for (var r = Array(s), k = 0, i = 0; i < il; i++) for (var a = arguments[i], j = 0, jl = a.length; j < jl; j++, k++) r[k] = a[j];
  return r;
}
function __spreadArray(to, from, pack) {
  if (pack || arguments.length === 2) for (var i = 0, l = from.length, ar; i < l; i++) {
    if (ar || !(i in from)) {
      if (!ar) ar = Array.prototype.slice.call(from, 0, i);
      ar[i] = from[i];
    }
  }
  return to.concat(ar || Array.prototype.slice.call(from));
}
function __await(v) {
  return this instanceof __await ? (this.v = v, this) : new __await(v);
}
function __asyncGenerator(thisArg, _arguments, generator) {
  if (!Symbol.asyncIterator) throw new TypeError("Symbol.asyncIterator is not defined.");
  var g = generator.apply(thisArg, _arguments || []),
    i,
    q = [];
  return i = Object.create((typeof AsyncIterator === "function" ? AsyncIterator : Object).prototype), verb("next"), verb("throw"), verb("return", awaitReturn), i[Symbol.asyncIterator] = function () {
    return this;
  }, i;
  function awaitReturn(f) {
    return function (v) {
      return Promise.resolve(v).then(f, reject);
    };
  }
  function verb(n, f) {
    if (g[n]) {
      i[n] = function (v) {
        return new Promise(function (a, b) {
          q.push([n, v, a, b]) > 1 || resume(n, v);
        });
      };
      if (f) i[n] = f(i[n]);
    }
  }
  function resume(n, v) {
    try {
      step(g[n](v));
    } catch (e) {
      settle(q[0][3], e);
    }
  }
  function step(r) {
    r.value instanceof __await ? Promise.resolve(r.value.v).then(fulfill, reject) : settle(q[0][2], r);
  }
  function fulfill(value) {
    resume("next", value);
  }
  function reject(value) {
    resume("throw", value);
  }
  function settle(f, v) {
    if (f(v), q.shift(), q.length) resume(q[0][0], q[0][1]);
  }
}
function __asyncDelegator(o) {
  var i, p;
  return i = {}, verb("next"), verb("throw", function (e) {
    throw e;
  }), verb("return"), i[Symbol.iterator] = function () {
    return this;
  }, i;
  function verb(n, f) {
    i[n] = o[n] ? function (v) {
      return (p = !p) ? {
        value: __await(o[n](v)),
        done: false
      } : f ? f(v) : v;
    } : f;
  }
}
function __asyncValues(o) {
  if (!Symbol.asyncIterator) throw new TypeError("Symbol.asyncIterator is not defined.");
  var m = o[Symbol.asyncIterator],
    i;
  return m ? m.call(o) : (o = typeof __values === "function" ? __values(o) : o[Symbol.iterator](), i = {}, verb("next"), verb("throw"), verb("return"), i[Symbol.asyncIterator] = function () {
    return this;
  }, i);
  function verb(n) {
    i[n] = o[n] && function (v) {
      return new Promise(function (resolve, reject) {
        v = o[n](v), settle(resolve, reject, v.done, v.value);
      });
    };
  }
  function settle(resolve, reject, d, v) {
    Promise.resolve(v).then(function (v) {
      resolve({
        value: v,
        done: d
      });
    }, reject);
  }
}
function __makeTemplateObject(cooked, raw) {
  if (Object.defineProperty) {
    Object.defineProperty(cooked, "raw", {
      value: raw
    });
  } else {
    cooked.raw = raw;
  }
  return cooked;
}
;
var __setModuleDefault = Object.create ? function (o, v) {
  Object.defineProperty(o, "default", {
    enumerable: true,
    value: v
  });
} : function (o, v) {
  o["default"] = v;
};
var _ownKeys = function ownKeys(o) {
  _ownKeys = Object.getOwnPropertyNames || function (o) {
    var ar = [];
    for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) ar[ar.length] = k;
    return ar;
  };
  return _ownKeys(o);
};
function __importStar(mod) {
  if (mod && mod.__esModule) return mod;
  var result = {};
  if (mod != null) for (var k = _ownKeys(mod), i = 0; i < k.length; i++) if (k[i] !== "default") __createBinding(result, mod, k[i]);
  __setModuleDefault(result, mod);
  return result;
}
function __importDefault(mod) {
  return mod && mod.__esModule ? mod : {
    default: mod
  };
}
function __classPrivateFieldGet(receiver, state, kind, f) {
  if (kind === "a" && !f) throw new TypeError("Private accessor was defined without a getter");
  if (typeof state === "function" ? receiver !== state || !f : !state.has(receiver)) throw new TypeError("Cannot read private member from an object whose class did not declare it");
  return kind === "m" ? f : kind === "a" ? f.call(receiver) : f ? f.value : state.get(receiver);
}
function __classPrivateFieldSet(receiver, state, value, kind, f) {
  if (kind === "m") throw new TypeError("Private method is not writable");
  if (kind === "a" && !f) throw new TypeError("Private accessor was defined without a setter");
  if (typeof state === "function" ? receiver !== state || !f : !state.has(receiver)) throw new TypeError("Cannot write private member to an object whose class did not declare it");
  return kind === "a" ? f.call(receiver, value) : f ? f.value = value : state.set(receiver, value), value;
}
function __classPrivateFieldIn(state, receiver) {
  if (receiver === null || (0,esm_typeof/* default */.A)(receiver) !== "object" && typeof receiver !== "function") throw new TypeError("Cannot use 'in' operator on non-object");
  return typeof state === "function" ? receiver === state : state.has(receiver);
}
function __addDisposableResource(env, value, async) {
  if (value !== null && value !== void 0) {
    if ((0,esm_typeof/* default */.A)(value) !== "object" && typeof value !== "function") throw new TypeError("Object expected.");
    var dispose, inner;
    if (async) {
      if (!Symbol.asyncDispose) throw new TypeError("Symbol.asyncDispose is not defined.");
      dispose = value[Symbol.asyncDispose];
    }
    if (dispose === void 0) {
      if (!Symbol.dispose) throw new TypeError("Symbol.dispose is not defined.");
      dispose = value[Symbol.dispose];
      if (async) inner = dispose;
    }
    if (typeof dispose !== "function") throw new TypeError("Object not disposable.");
    if (inner) dispose = function dispose() {
      try {
        inner.call(this);
      } catch (e) {
        return Promise.reject(e);
      }
    };
    env.stack.push({
      value: value,
      dispose: dispose,
      async: async
    });
  } else if (async) {
    env.stack.push({
      async: true
    });
  }
  return value;
}
var _SuppressedError = typeof SuppressedError === "function" ? SuppressedError : function (error, suppressed, message) {
  var e = new Error(message);
  return e.name = "SuppressedError", e.error = error, e.suppressed = suppressed, e;
};
function __disposeResources(env) {
  function fail(e) {
    env.error = env.hasError ? new _SuppressedError(e, env.error, "An error was suppressed during disposal.") : e;
    env.hasError = true;
  }
  var r,
    s = 0;
  function next() {
    while (r = env.stack.pop()) {
      try {
        if (!r.async && s === 1) return s = 0, env.stack.push(r), Promise.resolve().then(next);
        if (r.dispose) {
          var result = r.dispose.call(r.value);
          if (r.async) return s |= 2, Promise.resolve(result).then(next, function (e) {
            fail(e);
            return next();
          });
        } else s |= 1;
      } catch (e) {
        fail(e);
      }
    }
    if (s === 1) return env.hasError ? Promise.reject(env.error) : Promise.resolve();
    if (env.hasError) throw env.error;
  }
  return next();
}
function __rewriteRelativeImportExtension(path, preserveJsx) {
  if (typeof path === "string" && /^\.\.?\//.test(path)) {
    return path.replace(/\.(tsx)$|((?:\.d)?)((?:\.[^./]+?)?)\.([cm]?)ts$/i, function (m, tsx, d, ext, cm) {
      return tsx ? preserveJsx ? ".jsx" : ".js" : d && (!ext || !cm) ? m : d + ext + "." + cm.toLowerCase() + "js";
    });
  }
  return path;
}
var tslib_es6 = {
  __extends: __extends,
  __assign: _assign,
  __rest: __rest,
  __decorate: __decorate,
  __param: __param,
  __esDecorate: __esDecorate,
  __runInitializers: __runInitializers,
  __propKey: __propKey,
  __setFunctionName: __setFunctionName,
  __metadata: __metadata,
  __awaiter: __awaiter,
  __generator: __generator,
  __createBinding: __createBinding,
  __exportStar: __exportStar,
  __values: __values,
  __read: __read,
  __spread: __spread,
  __spreadArrays: __spreadArrays,
  __spreadArray: __spreadArray,
  __await: __await,
  __asyncGenerator: __asyncGenerator,
  __asyncDelegator: __asyncDelegator,
  __asyncValues: __asyncValues,
  __makeTemplateObject: __makeTemplateObject,
  __importStar: __importStar,
  __importDefault: __importDefault,
  __classPrivateFieldGet: __classPrivateFieldGet,
  __classPrivateFieldSet: __classPrivateFieldSet,
  __classPrivateFieldIn: __classPrivateFieldIn,
  __addDisposableResource: __addDisposableResource,
  __disposeResources: __disposeResources,
  __rewriteRelativeImportExtension: __rewriteRelativeImportExtension
};

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/react-component-lib/utils/index.js




/**
 * Modify from https://github.com/ionic-team/stencil-ds-output-targets/blob/main/packages/react-output-target/react-component-lib/utils/index.ts
 * MIT License https://github.com/ionic-team/stencil-ds-output-targets/blob/main/LICENSE
 */
var setRef = function setRef(ref, value) {
  if (typeof ref === 'function') {
    ref(value);
  } else if (ref != null) {
    // Cast as a MutableRef so we can assign current
    ref.current = value;
  }
};
var mergeRefs = function mergeRefs() {
  for (var _len = arguments.length, refs = new Array(_len), _key = 0; _key < _len; _key++) {
    refs[_key] = arguments[_key];
  }
  return function (value) {
    refs.forEach(function (ref) {
      setRef(ref, value);
    });
  };
};
var createForwardRef = function createForwardRef(ReactComponent, displayName) {
  var forwardRef = function forwardRef(props, ref) {
    return /*#__PURE__*/react.createElement(ReactComponent, Object.assign({}, props, {
      forwardedRef: ref
    }));
  };
  forwardRef.displayName = displayName;
  return /*#__PURE__*/react.forwardRef(forwardRef);
};
var utils_defineCustomElement = function defineCustomElement(tagName, customElement) {
  if (customElement !== undefined && typeof customElements !== 'undefined' && !customElements.get(tagName)) {
    customElements.define(tagName, customElement);
  }
};

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/react-component-lib/utils/case.js
/**
 * Modify from https://github.com/ionic-team/stencil-ds-output-targets/blob/main/packages/react-output-target/react-component-lib/utils/case.ts
 * MIT License https://github.com/ionic-team/stencil-ds-output-targets/blob/main/LICENSE
 */
var dashToPascalCase = function dashToPascalCase(str) {
  return str.toLowerCase().split('-').map(function (segment) {
    return segment.charAt(0).toUpperCase() + segment.slice(1);
  }).join('');
};
var camelToDashCase = function camelToDashCase(str) {
  return str.replace(/([A-Z])/g, function (m) {
    return "-".concat(m[0].toLowerCase());
  });
};

// EXTERNAL MODULE: ./node_modules/react-dom/index.js
var react_dom = __webpack_require__(961);
;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/react-component-lib/utils/attachProps.js




/**
 * Modify from https://github.com/ionic-team/stencil-ds-output-targets/blob/main/packages/react-output-target/react-component-lib/utils/attachProps.ts
 * MIT License https://github.com/ionic-team/stencil-ds-output-targets/blob/main/LICENSE
 */
var arrayToMap = function arrayToMap(arr) {
  var map = new Map();
  arr.forEach(function (s) {
    return map.set(s, s);
  });
  return map;
};
var getClassName = function getClassName(classList, newProps, oldProps) {
  var newClassProp = newProps.className || newProps.class;
  var oldClassProp = oldProps.className || oldProps.class;
  // map the classes to Maps for performance
  var currentClasses = arrayToMap(classList);
  var incomingPropClasses = arrayToMap(newClassProp ? newClassProp.split(' ') : []);
  var oldPropClasses = arrayToMap(oldClassProp ? oldClassProp.split(' ') : []);
  var finalClassNames = [];
  // loop through each of the current classes on the component
  // to see if it should be a part of the classNames added
  currentClasses.forEach(function (currentClass) {
    if (incomingPropClasses.has(currentClass)) {
      // add it as its already included in classnames coming in from newProps
      finalClassNames.push(currentClass);
      incomingPropClasses.delete(currentClass);
    } else if (!oldPropClasses.has(currentClass)) {
      // add it as it has NOT been removed by user
      finalClassNames.push(currentClass);
    }
  });
  incomingPropClasses.forEach(function (s) {
    return finalClassNames.push(s);
  });
  return finalClassNames.join(' ');
};
// Note(taro): 禁用 react 合成事件抛出 (避免自定义事件属性调用问题, 例如: event.detail.value 等)
var isCoveredByReact = function isCoveredByReact(__eventNameSuffix) {
  return false;
};
function getComponentName(node) {
  return node.tagName.replace(/^TARO-/, '').replace(/-CORE$/, '');
}
function getControlledValue(node) {
  var componentName = getComponentName(node);
  if (['INPUT', 'TEXTAREA', 'SLIDER', 'PICKER'].includes(componentName)) {
    return 'value';
  } else if (componentName === 'SWITCH') {
    // Radio、Checkbox 受 RadioGroup、CheckboxGroup 控制，不支持受控
    return 'checked';
  } else {
    return null;
  }
}
function getPropsAfterReactUpdate(node) {
  var key = Object.keys(node).find(function (key) {
    return key.includes('__reactProps');
  });
  if (key) {
    return node[key];
  } else {
    return null;
  }
}
function finishedEventHandler(node) {
  var controlledValue = getControlledValue(node);
  // 不是可以受控的表单组件，直接返回
  if (!controlledValue) return;
  // 立即执行事件回调中用户可能触发了的 React 更新
  (0,react_dom.flushSync)(function () {});
  // 组件在 React 更新后的 React props
  var newProps = getPropsAfterReactUpdate(node);
  if ((newProps === null || newProps === void 0 ? void 0 : newProps.hasOwnProperty(controlledValue)) && newProps[controlledValue] !== node[controlledValue]) {
    // 如果 React Props 的 value 和 DOM 上的 value 不一致，以 React Props 为准（受控）
    node[controlledValue] = newProps[controlledValue];
    node.setAttribute(controlledValue, newProps[controlledValue]);
  }
}
var syncEvent = function syncEvent(node, eventName, newEventHandler) {
  var eventStore = node.__events || (node.__events = {});
  var oldEventHandler = eventStore[eventName];
  if (!newEventHandler) {
    oldEventHandler && node.removeEventListener(eventName, oldEventHandler);
  } else {
    if (oldEventHandler) {
      if (oldEventHandler.fn === newEventHandler) {
        return;
      } else {
        // 删除旧的，绑定新的
        node.removeEventListener(eventName, oldEventHandler);
      }
    }
    var listener = eventStore[eventName] = function (e) {
      var _this = this;
      // React batch event updates
      (0,react_dom.unstable_batchedUpdates)(function () {
        return newEventHandler.call(_this, e);
      });
      // 控制是否更新受控组件的 value 值
      finishedEventHandler(node);
    };
    listener.fn = newEventHandler;
    node.addEventListener(eventName, listener);
  }
};
// TODO(performace): ReactComponent 已更新了一次，这里手动更新可能存在重复设置属性的问题
var attachProps = function attachProps(node, newProps) {
  var oldProps = arguments.length > 2 && arguments[2] !== undefined ? arguments[2] : {};
  // some test frameworks don't render DOM elements, so we test here to make sure we are dealing with DOM first
  if (node instanceof Element) {
    Object.keys(oldProps).forEach(function (name) {
      if (['style', 'children', 'ref', 'class', 'className', 'forwardedRef'].includes(name)) {
        return;
      }
      // Note: 移除节点上冗余事件、属性
      if (!newProps.hasOwnProperty(name)) {
        if (/^on([A-Z].*)/.test(name)) {
          var eventName = name.substring(2);
          var eventNameLc = eventName.toLowerCase();
          if (!isCoveredByReact(eventNameLc)) {
            syncEvent(node, eventNameLc);
          }
        } else {
          node[name] = null;
          node.removeAttribute(camelToDashCase(name));
        }
      }
    });
    // add any classes in className to the class list
    node.className = getClassName(node.classList, newProps, oldProps);
    Object.keys(newProps).forEach(function (name) {
      /** Note(taro): 优化 style 属性的处理
       * 1. 考虑到兼容旧版本项目，支持使用字符串配置 style 属性，但这并非推荐写法，且不考虑优化在 style 移除时同步删除属性
       * 2. style 属性应当交与前端 UI 框架自行处理，不考虑实现类似于 reactify-wc 的更新策略
       */
      if (name === 'style' && typeof newProps[name] !== 'string' || ['children', 'ref', 'class', 'className', 'forwardedRef'].includes(name)) {
        return;
      }
      if (/^on([A-Z].*)/.test(name)) {
        var eventName = name.substring(2);
        var eventNameLc = eventName.toLowerCase();
        if (!isCoveredByReact(eventNameLc)) {
          syncEvent(node, eventNameLc, newProps[name]);
        }
      } else {
        node[name] = newProps[name];
        var propType = (0,esm_typeof/* default */.A)(newProps[name]);
        if (propType === 'string') {
          node.setAttribute(camelToDashCase(name), newProps[name]);
        }
      }
    });
    // 保证受控组件会被默认绑定一个空事件，用于触发 finishedEventHandler 中的受控逻辑
    var controlledValue = getControlledValue(node);
    if (controlledValue && newProps.hasOwnProperty(controlledValue)) {
      var handleChangeEvent = ['INPUT', 'TEXTAREA'].includes(getComponentName(node)) ? 'input' : 'change';
      node.__events || (node.__events = {});
      if (!node.__events.hasOwnProperty(handleChangeEvent)) {
        syncEvent(node, handleChangeEvent, function () {});
      }
    }
  }
};
function applyUnControlledDefaultValue(node, props) {
  var controlledValue = getControlledValue(node);
  // 不是可以受控的表单组件，直接返回
  if (!controlledValue) return;
  var defaultValueName = 'default' + controlledValue.charAt(0).toUpperCase() + controlledValue.slice(1);
  if (!props.hasOwnProperty(controlledValue) && props.hasOwnProperty(defaultValueName)) {
    // 如果是可以受控的表单组件，当没有传入 value/checked 而是传入 defaultValue/defaultChecked 时，把表单值初始化为 defaultValue/defaultChecked
    node[controlledValue] = props[defaultValueName];
    node.setAttribute(controlledValue, props[defaultValueName]);
  }
}

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/react-component-lib/createComponent.js










var createComponent_createReactComponent = function createReactComponent(tagName, ReactComponentContext, manipulatePropsFunction, defineCustomElement) {
  if ( true && defineCustomElement !== undefined) {
    defineCustomElement();
  }
  var displayName = dashToPascalCase(tagName);
  var ReactComponent = /*#__PURE__*/function (_React$Component) {
    // eslint-disable-next-line no-useless-constructor
    function ReactComponent(props) {
      var _this;
      (0,classCallCheck/* default */.A)(this, ReactComponent);
      _this = (0,callSuper/* default */.A)(this, ReactComponent, [props]);
      _this.setComponentElRef = function (element) {
        _this.componentEl = element;
      };
      return _this;
    }
    (0,inherits/* default */.A)(ReactComponent, _React$Component);
    return (0,createClass/* default */.A)(ReactComponent, [{
      key: "componentDidMount",
      value: function componentDidMount() {
        applyUnControlledDefaultValue(this.componentEl, this.props);
        this.componentDidUpdate(this.props);
      }
    }, {
      key: "componentDidUpdate",
      value: function componentDidUpdate(prevProps) {
        attachProps(this.componentEl, this.props, prevProps);
      }
    }, {
      key: "render",
      value: function render() {
        // eslint-disable-next-line @typescript-eslint/no-unused-vars
        var _a = this.props,
          children = _a.children,
          forwardedRef = _a.forwardedRef,
          className = _a.className,
          ref = _a.ref,
          style = _a.style,
          cProps = __rest(_a, ["children", "forwardedRef", "className", "ref", "style"]);
        var propsToPass = Object.keys(cProps).reduce(function (acc, name) {
          var value = cProps[name];
          if (name.indexOf('on') === 0 && name[2] === name[2].toUpperCase()) {
            var eventName = name.substring(2).toLowerCase();
            if (typeof document !== 'undefined' && isCoveredByReact(eventName)) {
              acc[name] = value;
            }
          } else {
            // we should only render strings, booleans, and numbers as attrs in html.
            // objects, functions, arrays etc get synced via properties on mount.
            var type = (0,esm_typeof/* default */.A)(value);
            if (['string', 'boolean', 'number'].includes(type)) {
              acc[camelToDashCase(name)] = value;
            }
          }
          return acc;
        }, {});
        if (manipulatePropsFunction) {
          propsToPass = manipulatePropsFunction(this.props, propsToPass);
        }
        var newProps = Object.assign(Object.assign({}, propsToPass), {
          ref: mergeRefs(forwardedRef, this.setComponentElRef)
        });
        /**
         * We use createElement here instead of
         * React.createElement to work around a
         * bug in Vite (https://github.com/vitejs/vite/issues/6104).
         * React.createElement causes all elements to be rendered
         * as <tagname> instead of the actual Web Component.
         */
        return /*#__PURE__*/(0,react.createElement)(tagName, newProps, children);
      }
    }], [{
      key: "displayName",
      get: function get() {
        return displayName;
      }
    }]);
  }(react.Component);
  // If context was passed to createReactComponent then conditionally add it to the Component Class
  if (ReactComponentContext) {
    ReactComponent.contextType = ReactComponentContext;
  }
  return createForwardRef(ReactComponent, displayName);
};

;// CONCATENATED MODULE: ./node_modules/@tarojs/components/lib/react/components.js






/* eslint-disable */
/* tslint:disable */
/* auto-generated react proxies */
var Ad = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-ad-core', undefined, manipulatePropsFunction, defineCustomElementTaroAdCore)));
var AdCustom = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-ad-custom-core', undefined, manipulatePropsFunction, defineCustomElementTaroAdCustomCore)));
var AnimationVideo = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-animation-video-core', undefined, manipulatePropsFunction, defineCustomElementTaroAnimationVideoCore)));
var AnimationView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-animation-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroAnimationViewCore)));
var ArCamera = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-ar-camera-core', undefined, manipulatePropsFunction, defineCustomElementTaroArCameraCore)));
var Audio = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-audio-core', undefined, manipulatePropsFunction, defineCustomElementTaroAudioCore)));
var AwemeData = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-aweme-data-core', undefined, manipulatePropsFunction, defineCustomElementTaroAwemeDataCore)));
var Block = (/* unused pure expression or super */ null && (Fragment));
var components_Button = /*@__PURE__*/createComponent_createReactComponent('taro-button-core', undefined, helper_manipulatePropsFunction, defineCustomElement);
var Camera = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-camera-core', undefined, manipulatePropsFunction, defineCustomElementTaroCameraCore)));
var Canvas = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-canvas-core', undefined, manipulatePropsFunction, defineCustomElementTaroCanvasCore)));
var ChannelLive = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-channel-live-core', undefined, manipulatePropsFunction, defineCustomElementTaroChannelLiveCore)));
var ChannelVideo = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-channel-video-core', undefined, manipulatePropsFunction, defineCustomElementTaroChannelVideoCore)));
var Checkbox = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-checkbox-core', undefined, manipulatePropsFunction, defineCustomElementTaroCheckboxCore)));
var CheckboxGroup = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-checkbox-group-core', undefined, manipulatePropsFunction, defineCustomElementTaroCheckboxGroupCore)));
var CommentDetail = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-comment-detail-core', undefined, manipulatePropsFunction, defineCustomElementTaroCommentDetailCore)));
var CommentList = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-comment-list-core', undefined, manipulatePropsFunction, defineCustomElementTaroCommentListCore)));
var ContactButton = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-contact-button-core', undefined, manipulatePropsFunction, defineCustomElementTaroContactButtonCore)));
var CoverImage = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-cover-image-core', undefined, manipulatePropsFunction, defineCustomElementTaroCoverImageCore)));
var CoverView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-cover-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroCoverViewCore)));
var CustomWrapper = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-custom-wrapper-core', undefined, manipulatePropsFunction, defineCustomElementTaroCustomWrapperCore)));
var DoubleTapGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-double-tap-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroDoubleTapGestureHandlerCore)));
var DraggableSheet = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-draggable-sheet-core', undefined, manipulatePropsFunction, defineCustomElementTaroDraggableSheetCore)));
var Editor = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-editor-core', undefined, manipulatePropsFunction, defineCustomElementTaroEditorCore)));
var FollowSwan = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-follow-swan-core', undefined, manipulatePropsFunction, defineCustomElementTaroFollowSwanCore)));
var ForcePressGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-force-press-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroForcePressGestureHandlerCore)));
var Form = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-form-core', undefined, manipulatePropsFunction, defineCustomElementTaroFormCore)));
var FunctionalPageNavigator = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-functional-page-navigator-core', undefined, manipulatePropsFunction, defineCustomElementTaroFunctionalPageNavigatorCore)));
var GridBuilder = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-grid-builder-core', undefined, manipulatePropsFunction, defineCustomElementTaroGridBuilderCore)));
var GridView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-grid-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroGridViewCore)));
var HorizontalDragGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-horizontal-drag-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroHorizontalDragGestureHandlerCore)));
var Icon = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-icon-core', undefined, manipulatePropsFunction, defineCustomElementTaroIconCore)));
var components_Image = /*@__PURE__*/createComponent_createReactComponent('taro-image-core', undefined, helper_manipulatePropsFunction, taro_image_core_defineCustomElement);
var InlinePaymentPanel = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-inline-payment-panel-core', undefined, manipulatePropsFunction, defineCustomElementTaroInlinePaymentPanelCore)));
var components_Input = /*@__PURE__*/createComponent_createReactComponent('taro-input-core', undefined, helper_manipulatePropsFunction, taro_input_core_defineCustomElement);
var KeyboardAccessory = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-keyboard-accessory-core', undefined, manipulatePropsFunction, defineCustomElementTaroKeyboardAccessoryCore)));
var Label = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-label-core', undefined, manipulatePropsFunction, defineCustomElementTaroLabelCore)));
var Lifestyle = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-lifestyle-core', undefined, manipulatePropsFunction, defineCustomElementTaroLifestyleCore)));
var Like = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-like-core', undefined, manipulatePropsFunction, defineCustomElementTaroLikeCore)));
var ListBuilder = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-list-builder-core', undefined, manipulatePropsFunction, defineCustomElementTaroListBuilderCore)));
var ListView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-list-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroListViewCore)));
var LivePlayer = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-live-player-core', undefined, manipulatePropsFunction, defineCustomElementTaroLivePlayerCore)));
var LivePusher = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-live-pusher-core', undefined, manipulatePropsFunction, defineCustomElementTaroLivePusherCore)));
var Login = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-login-core', undefined, manipulatePropsFunction, defineCustomElementTaroLoginCore)));
var LongPressGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-long-press-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroLongPressGestureHandlerCore)));
var Lottie = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-lottie-core', undefined, manipulatePropsFunction, defineCustomElementTaroLottieCore)));
var components_Map = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-map-core', undefined, manipulatePropsFunction, defineCustomElementTaroMapCore)));
var MatchMedia = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-match-media-core', undefined, manipulatePropsFunction, defineCustomElementTaroMatchMediaCore)));
var MovableArea = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-movable-area-core', undefined, manipulatePropsFunction, defineCustomElementTaroMovableAreaCore)));
var MovableView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-movable-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroMovableViewCore)));
var NativeSlot = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-native-slot-core', undefined, manipulatePropsFunction, defineCustomElementTaroNativeSlotCore)));
var NavigationBar = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-navigation-bar-core', undefined, manipulatePropsFunction, defineCustomElementTaroNavigationBarCore)));
var Navigator = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-navigator-core', undefined, manipulatePropsFunction, defineCustomElementTaroNavigatorCore)));
var NestedScrollBody = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-nested-scroll-body-core', undefined, manipulatePropsFunction, defineCustomElementTaroNestedScrollBodyCore)));
var NestedScrollHeader = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-nested-scroll-header-core', undefined, manipulatePropsFunction, defineCustomElementTaroNestedScrollHeaderCore)));
var OfficialAccount = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-official-account-core', undefined, manipulatePropsFunction, defineCustomElementTaroOfficialAccountCore)));
var OpenContainer = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-open-container-core', undefined, manipulatePropsFunction, defineCustomElementTaroOpenContainerCore)));
var OpenData = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-open-data-core', undefined, manipulatePropsFunction, defineCustomElementTaroOpenDataCore)));
var PageContainer = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-page-container-core', undefined, manipulatePropsFunction, defineCustomElementTaroPageContainerCore)));
var PageMeta = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-page-meta-core', undefined, manipulatePropsFunction, defineCustomElementTaroPageMetaCore)));
var PanGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-pan-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroPanGestureHandlerCore)));
var Picker = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-picker-core', undefined, manipulatePropsFunction, defineCustomElementTaroPickerCore)));
var PickerGroup = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-picker-group', undefined, manipulatePropsFunction, defineCustomElementTaroPickerGroup)));
var PickerViewColumn = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-picker-view-column-core', undefined, manipulatePropsFunction, defineCustomElementTaroPickerViewColumnCore)));
var PickerView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-picker-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroPickerViewCore)));
var Progress = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-progress-core', undefined, manipulatePropsFunction, defineCustomElementTaroProgressCore)));
var PullToRefresh = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-pull-to-refresh-core', undefined, manipulatePropsFunction, defineCustomElementTaroPullToRefreshCore)));
var Radio = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-radio-core', undefined, manipulatePropsFunction, defineCustomElementTaroRadioCore)));
var RadioGroup = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-radio-group-core', undefined, manipulatePropsFunction, defineCustomElementTaroRadioGroupCore)));
var RichText = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-rich-text-core', undefined, manipulatePropsFunction, defineCustomElementTaroRichTextCore)));
var RootPortal = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-root-portal-core', undefined, manipulatePropsFunction, defineCustomElementTaroRootPortalCore)));
var RtcRoom = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-rtc-room-core', undefined, manipulatePropsFunction, defineCustomElementTaroRtcRoomCore)));
var RtcRoomItem = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-rtc-room-item-core', undefined, manipulatePropsFunction, defineCustomElementTaroRtcRoomItemCore)));
var ScaleGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-scale-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroScaleGestureHandlerCore)));
var Script = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-script-core', undefined, manipulatePropsFunction, defineCustomElementTaroScriptCore)));
var components_ScrollView = /*@__PURE__*/createComponent_createReactComponent('taro-scroll-view-core', undefined, helper_manipulatePropsFunction, taro_scroll_view_core_defineCustomElement);
var ShareElement = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-share-element-core', undefined, manipulatePropsFunction, defineCustomElementTaroShareElementCore)));
var Slider = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-slider-core', undefined, manipulatePropsFunction, defineCustomElementTaroSliderCore)));
var Slot = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-slot-core', undefined, manipulatePropsFunction, defineCustomElementTaroSlotCore)));
var Snapshot = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-snapshot-core', undefined, manipulatePropsFunction, defineCustomElementTaroSnapshotCore)));
var Span = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-span-core', undefined, manipulatePropsFunction, defineCustomElementTaroSpanCore)));
var StickyHeader = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-sticky-header-core', undefined, manipulatePropsFunction, defineCustomElementTaroStickyHeaderCore)));
var StickySection = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-sticky-section-core', undefined, manipulatePropsFunction, defineCustomElementTaroStickySectionCore)));
var Swiper = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-swiper-core', undefined, manipulatePropsFunction, defineCustomElementTaroSwiperCore)));
var SwiperItem = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-swiper-item-core', undefined, manipulatePropsFunction, defineCustomElementTaroSwiperItemCore)));
var components_Switch = /*@__PURE__*/createComponent_createReactComponent('taro-switch-core', undefined, helper_manipulatePropsFunction, taro_switch_core_defineCustomElement);
var TabItem = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-tab-item-core', undefined, manipulatePropsFunction, defineCustomElementTaroTabItemCore)));
var Tabbar = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-tabbar', undefined, manipulatePropsFunction, defineCustomElementTaroTabbar)));
var Tabs = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-tabs-core', undefined, manipulatePropsFunction, defineCustomElementTaroTabsCore)));
var TapGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-tap-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroTapGestureHandlerCore)));
var components_Text = /*@__PURE__*/createComponent_createReactComponent('taro-text-core', undefined, helper_manipulatePropsFunction, taro_text_core_defineCustomElement);
var Textarea = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-textarea-core', undefined, manipulatePropsFunction, defineCustomElementTaroTextareaCore)));
var VerticalDragGestureHandler = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-vertical-drag-gesture-handler-core', undefined, manipulatePropsFunction, defineCustomElementTaroVerticalDragGestureHandlerCore)));
var VideoControl = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-video-control', undefined, manipulatePropsFunction, defineCustomElementTaroVideoControl)));
var Video = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-video-core', undefined, manipulatePropsFunction, defineCustomElementTaroVideoCore)));
var VideoDanmu = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-video-danmu', undefined, manipulatePropsFunction, defineCustomElementTaroVideoDanmu)));
var components_View = /*@__PURE__*/createComponent_createReactComponent('taro-view-core', undefined, helper_manipulatePropsFunction, taro_view_core_defineCustomElement);
var VoipRoom = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-voip-room-core', undefined, manipulatePropsFunction, defineCustomElementTaroVoipRoomCore)));
var WebView = /*@__PURE__*/(/* unused pure expression or super */ null && (createReactComponent('taro-web-view-core', undefined, manipulatePropsFunction, defineCustomElementTaroWebViewCore)));


/***/ }),

/***/ 7842:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   V: function() { return /* binding */ makePhoneCall; }
/* harmony export */ });
/* harmony import */ var _utils_index_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9806);
/* harmony import */ var _utils_handler_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(194);


var makePhoneCall = function makePhoneCall(options) {
  // options must be an Object
  var isObject = (0,_utils_index_js__WEBPACK_IMPORTED_MODULE_0__/* .shouldBeObject */ ._S)(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "makePhoneCall:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var phoneNumber = options.phoneNumber,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new _utils_handler_js__WEBPACK_IMPORTED_MODULE_1__/* .MethodHandler */ ._({
    name: 'makePhoneCall',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof phoneNumber !== 'string') {
    return handle.fail({
      errMsg: (0,_utils_index_js__WEBPACK_IMPORTED_MODULE_0__/* .getParameterError */ .m2)({
        para: 'phoneNumber',
        correct: 'String',
        wrong: phoneNumber
      })
    });
  }
  window.location.href = "tel:".concat(phoneNumber);
  return handle.success();
};


/***/ }),

/***/ 3188:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  Em: function() { return /* binding */ request; }
});

// UNUSED EXPORTS: addInterceptor, cleanInterceptors

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/unsupportedIterableToArray.js
var unsupportedIterableToArray = __webpack_require__(7800);
;// CONCATENATED MODULE: ./node_modules/@babel/runtime/helpers/esm/createForOfIteratorHelper.js

function _createForOfIteratorHelper(r, e) {
  var t = "undefined" != typeof Symbol && r[Symbol.iterator] || r["@@iterator"];
  if (!t) {
    if (Array.isArray(r) || (t = (0,unsupportedIterableToArray/* default */.A)(r)) || e && r && "number" == typeof r.length) {
      t && (r = t);
      var _n = 0,
        F = function F() {};
      return {
        s: F,
        n: function n() {
          return _n >= r.length ? {
            done: !0
          } : {
            done: !1,
            value: r[_n++]
          };
        },
        e: function e(r) {
          throw r;
        },
        f: F
      };
    }
    throw new TypeError("Invalid attempt to iterate non-iterable instance.\nIn order to be iterable, non-array objects must have a [Symbol.iterator]() method.");
  }
  var o,
    a = !0,
    u = !1;
  return {
    s: function s() {
      t = t.call(r);
    },
    n: function n() {
      var r = t.next();
      return a = r.done, r;
    },
    e: function e(r) {
      u = !0, o = r;
    },
    f: function f() {
      try {
        a || null == t["return"] || t["return"]();
      } finally {
        if (u) throw o;
      }
    }
  };
}

// EXTERNAL MODULE: ./node_modules/tslib/tslib.es6.mjs
var tslib_es6 = __webpack_require__(1635);
;// CONCATENATED MODULE: ./node_modules/whatwg-fetch/fetch.js
/* eslint-disable no-prototype-builtins */
var g =
  (typeof globalThis !== 'undefined' && globalThis) ||
  (typeof self !== 'undefined' && self) ||
  // eslint-disable-next-line no-undef
  (typeof __webpack_require__.g !== 'undefined' && __webpack_require__.g) ||
  {}

var support = {
  searchParams: 'URLSearchParams' in g,
  iterable: 'Symbol' in g && 'iterator' in Symbol,
  blob:
    'FileReader' in g &&
    'Blob' in g &&
    (function() {
      try {
        new Blob()
        return true
      } catch (e) {
        return false
      }
    })(),
  formData: 'FormData' in g,
  arrayBuffer: 'ArrayBuffer' in g
}

function isDataView(obj) {
  return obj && DataView.prototype.isPrototypeOf(obj)
}

if (support.arrayBuffer) {
  var viewClasses = [
    '[object Int8Array]',
    '[object Uint8Array]',
    '[object Uint8ClampedArray]',
    '[object Int16Array]',
    '[object Uint16Array]',
    '[object Int32Array]',
    '[object Uint32Array]',
    '[object Float32Array]',
    '[object Float64Array]'
  ]

  var isArrayBufferView =
    ArrayBuffer.isView ||
    function(obj) {
      return obj && viewClasses.indexOf(Object.prototype.toString.call(obj)) > -1
    }
}

function normalizeName(name) {
  if (typeof name !== 'string') {
    name = String(name)
  }
  if (/[^a-z0-9\-#$%&'*+.^_`|~!]/i.test(name) || name === '') {
    throw new TypeError('Invalid character in header field name: "' + name + '"')
  }
  return name.toLowerCase()
}

function normalizeValue(value) {
  if (typeof value !== 'string') {
    value = String(value)
  }
  return value
}

// Build a destructive iterator for the value list
function iteratorFor(items) {
  var iterator = {
    next: function() {
      var value = items.shift()
      return {done: value === undefined, value: value}
    }
  }

  if (support.iterable) {
    iterator[Symbol.iterator] = function() {
      return iterator
    }
  }

  return iterator
}

function Headers(headers) {
  this.map = {}

  if (headers instanceof Headers) {
    headers.forEach(function(value, name) {
      this.append(name, value)
    }, this)
  } else if (Array.isArray(headers)) {
    headers.forEach(function(header) {
      if (header.length != 2) {
        throw new TypeError('Headers constructor: expected name/value pair to be length 2, found' + header.length)
      }
      this.append(header[0], header[1])
    }, this)
  } else if (headers) {
    Object.getOwnPropertyNames(headers).forEach(function(name) {
      this.append(name, headers[name])
    }, this)
  }
}

Headers.prototype.append = function(name, value) {
  name = normalizeName(name)
  value = normalizeValue(value)
  var oldValue = this.map[name]
  this.map[name] = oldValue ? oldValue + ', ' + value : value
}

Headers.prototype['delete'] = function(name) {
  delete this.map[normalizeName(name)]
}

Headers.prototype.get = function(name) {
  name = normalizeName(name)
  return this.has(name) ? this.map[name] : null
}

Headers.prototype.has = function(name) {
  return this.map.hasOwnProperty(normalizeName(name))
}

Headers.prototype.set = function(name, value) {
  this.map[normalizeName(name)] = normalizeValue(value)
}

Headers.prototype.forEach = function(callback, thisArg) {
  for (var name in this.map) {
    if (this.map.hasOwnProperty(name)) {
      callback.call(thisArg, this.map[name], name, this)
    }
  }
}

Headers.prototype.keys = function() {
  var items = []
  this.forEach(function(value, name) {
    items.push(name)
  })
  return iteratorFor(items)
}

Headers.prototype.values = function() {
  var items = []
  this.forEach(function(value) {
    items.push(value)
  })
  return iteratorFor(items)
}

Headers.prototype.entries = function() {
  var items = []
  this.forEach(function(value, name) {
    items.push([name, value])
  })
  return iteratorFor(items)
}

if (support.iterable) {
  Headers.prototype[Symbol.iterator] = Headers.prototype.entries
}

function consumed(body) {
  if (body._noBody) return
  if (body.bodyUsed) {
    return Promise.reject(new TypeError('Already read'))
  }
  body.bodyUsed = true
}

function fileReaderReady(reader) {
  return new Promise(function(resolve, reject) {
    reader.onload = function() {
      resolve(reader.result)
    }
    reader.onerror = function() {
      reject(reader.error)
    }
  })
}

function readBlobAsArrayBuffer(blob) {
  var reader = new FileReader()
  var promise = fileReaderReady(reader)
  reader.readAsArrayBuffer(blob)
  return promise
}

function readBlobAsText(blob) {
  var reader = new FileReader()
  var promise = fileReaderReady(reader)
  var match = /charset=([A-Za-z0-9_-]+)/.exec(blob.type)
  var encoding = match ? match[1] : 'utf-8'
  reader.readAsText(blob, encoding)
  return promise
}

function readArrayBufferAsText(buf) {
  var view = new Uint8Array(buf)
  var chars = new Array(view.length)

  for (var i = 0; i < view.length; i++) {
    chars[i] = String.fromCharCode(view[i])
  }
  return chars.join('')
}

function bufferClone(buf) {
  if (buf.slice) {
    return buf.slice(0)
  } else {
    var view = new Uint8Array(buf.byteLength)
    view.set(new Uint8Array(buf))
    return view.buffer
  }
}

function Body() {
  this.bodyUsed = false

  this._initBody = function(body) {
    /*
      fetch-mock wraps the Response object in an ES6 Proxy to
      provide useful test harness features such as flush. However, on
      ES5 browsers without fetch or Proxy support pollyfills must be used;
      the proxy-pollyfill is unable to proxy an attribute unless it exists
      on the object before the Proxy is created. This change ensures
      Response.bodyUsed exists on the instance, while maintaining the
      semantic of setting Request.bodyUsed in the constructor before
      _initBody is called.
    */
    // eslint-disable-next-line no-self-assign
    this.bodyUsed = this.bodyUsed
    this._bodyInit = body
    if (!body) {
      this._noBody = true;
      this._bodyText = ''
    } else if (typeof body === 'string') {
      this._bodyText = body
    } else if (support.blob && Blob.prototype.isPrototypeOf(body)) {
      this._bodyBlob = body
    } else if (support.formData && FormData.prototype.isPrototypeOf(body)) {
      this._bodyFormData = body
    } else if (support.searchParams && URLSearchParams.prototype.isPrototypeOf(body)) {
      this._bodyText = body.toString()
    } else if (support.arrayBuffer && support.blob && isDataView(body)) {
      this._bodyArrayBuffer = bufferClone(body.buffer)
      // IE 10-11 can't handle a DataView body.
      this._bodyInit = new Blob([this._bodyArrayBuffer])
    } else if (support.arrayBuffer && (ArrayBuffer.prototype.isPrototypeOf(body) || isArrayBufferView(body))) {
      this._bodyArrayBuffer = bufferClone(body)
    } else {
      this._bodyText = body = Object.prototype.toString.call(body)
    }

    if (!this.headers.get('content-type')) {
      if (typeof body === 'string') {
        this.headers.set('content-type', 'text/plain;charset=UTF-8')
      } else if (this._bodyBlob && this._bodyBlob.type) {
        this.headers.set('content-type', this._bodyBlob.type)
      } else if (support.searchParams && URLSearchParams.prototype.isPrototypeOf(body)) {
        this.headers.set('content-type', 'application/x-www-form-urlencoded;charset=UTF-8')
      }
    }
  }

  if (support.blob) {
    this.blob = function() {
      var rejected = consumed(this)
      if (rejected) {
        return rejected
      }

      if (this._bodyBlob) {
        return Promise.resolve(this._bodyBlob)
      } else if (this._bodyArrayBuffer) {
        return Promise.resolve(new Blob([this._bodyArrayBuffer]))
      } else if (this._bodyFormData) {
        throw new Error('could not read FormData body as blob')
      } else {
        return Promise.resolve(new Blob([this._bodyText]))
      }
    }
  }

  this.arrayBuffer = function() {
    if (this._bodyArrayBuffer) {
      var isConsumed = consumed(this)
      if (isConsumed) {
        return isConsumed
      } else if (ArrayBuffer.isView(this._bodyArrayBuffer)) {
        return Promise.resolve(
          this._bodyArrayBuffer.buffer.slice(
            this._bodyArrayBuffer.byteOffset,
            this._bodyArrayBuffer.byteOffset + this._bodyArrayBuffer.byteLength
          )
        )
      } else {
        return Promise.resolve(this._bodyArrayBuffer)
      }
    } else if (support.blob) {
      return this.blob().then(readBlobAsArrayBuffer)
    } else {
      throw new Error('could not read as ArrayBuffer')
    }
  }

  this.text = function() {
    var rejected = consumed(this)
    if (rejected) {
      return rejected
    }

    if (this._bodyBlob) {
      return readBlobAsText(this._bodyBlob)
    } else if (this._bodyArrayBuffer) {
      return Promise.resolve(readArrayBufferAsText(this._bodyArrayBuffer))
    } else if (this._bodyFormData) {
      throw new Error('could not read FormData body as text')
    } else {
      return Promise.resolve(this._bodyText)
    }
  }

  if (support.formData) {
    this.formData = function() {
      return this.text().then(decode)
    }
  }

  this.json = function() {
    return this.text().then(JSON.parse)
  }

  return this
}

// HTTP methods whose capitalization should be normalized
var methods = ['CONNECT', 'DELETE', 'GET', 'HEAD', 'OPTIONS', 'PATCH', 'POST', 'PUT', 'TRACE']

function normalizeMethod(method) {
  var upcased = method.toUpperCase()
  return methods.indexOf(upcased) > -1 ? upcased : method
}

function Request(input, options) {
  if (!(this instanceof Request)) {
    throw new TypeError('Please use the "new" operator, this DOM object constructor cannot be called as a function.')
  }

  options = options || {}
  var body = options.body

  if (input instanceof Request) {
    if (input.bodyUsed) {
      throw new TypeError('Already read')
    }
    this.url = input.url
    this.credentials = input.credentials
    if (!options.headers) {
      this.headers = new Headers(input.headers)
    }
    this.method = input.method
    this.mode = input.mode
    this.signal = input.signal
    if (!body && input._bodyInit != null) {
      body = input._bodyInit
      input.bodyUsed = true
    }
  } else {
    this.url = String(input)
  }

  this.credentials = options.credentials || this.credentials || 'same-origin'
  if (options.headers || !this.headers) {
    this.headers = new Headers(options.headers)
  }
  this.method = normalizeMethod(options.method || this.method || 'GET')
  this.mode = options.mode || this.mode || null
  this.signal = options.signal || this.signal || (function () {
    if ('AbortController' in g) {
      var ctrl = new AbortController();
      return ctrl.signal;
    }
  }());
  this.referrer = null

  if ((this.method === 'GET' || this.method === 'HEAD') && body) {
    throw new TypeError('Body not allowed for GET or HEAD requests')
  }
  this._initBody(body)

  if (this.method === 'GET' || this.method === 'HEAD') {
    if (options.cache === 'no-store' || options.cache === 'no-cache') {
      // Search for a '_' parameter in the query string
      var reParamSearch = /([?&])_=[^&]*/
      if (reParamSearch.test(this.url)) {
        // If it already exists then set the value with the current time
        this.url = this.url.replace(reParamSearch, '$1_=' + new Date().getTime())
      } else {
        // Otherwise add a new '_' parameter to the end with the current time
        var reQueryString = /\?/
        this.url += (reQueryString.test(this.url) ? '&' : '?') + '_=' + new Date().getTime()
      }
    }
  }
}

Request.prototype.clone = function() {
  return new Request(this, {body: this._bodyInit})
}

function decode(body) {
  var form = new FormData()
  body
    .trim()
    .split('&')
    .forEach(function(bytes) {
      if (bytes) {
        var split = bytes.split('=')
        var name = split.shift().replace(/\+/g, ' ')
        var value = split.join('=').replace(/\+/g, ' ')
        form.append(decodeURIComponent(name), decodeURIComponent(value))
      }
    })
  return form
}

function parseHeaders(rawHeaders) {
  var headers = new Headers()
  // Replace instances of \r\n and \n followed by at least one space or horizontal tab with a space
  // https://tools.ietf.org/html/rfc7230#section-3.2
  var preProcessedHeaders = rawHeaders.replace(/\r?\n[\t ]+/g, ' ')
  // Avoiding split via regex to work around a common IE11 bug with the core-js 3.6.0 regex polyfill
  // https://github.com/github/fetch/issues/748
  // https://github.com/zloirock/core-js/issues/751
  preProcessedHeaders
    .split('\r')
    .map(function(header) {
      return header.indexOf('\n') === 0 ? header.substr(1, header.length) : header
    })
    .forEach(function(line) {
      var parts = line.split(':')
      var key = parts.shift().trim()
      if (key) {
        var value = parts.join(':').trim()
        try {
          headers.append(key, value)
        } catch (error) {
          console.warn('Response ' + error.message)
        }
      }
    })
  return headers
}

Body.call(Request.prototype)

function Response(bodyInit, options) {
  if (!(this instanceof Response)) {
    throw new TypeError('Please use the "new" operator, this DOM object constructor cannot be called as a function.')
  }
  if (!options) {
    options = {}
  }

  this.type = 'default'
  this.status = options.status === undefined ? 200 : options.status
  if (this.status < 200 || this.status > 599) {
    throw new RangeError("Failed to construct 'Response': The status provided (0) is outside the range [200, 599].")
  }
  this.ok = this.status >= 200 && this.status < 300
  this.statusText = options.statusText === undefined ? '' : '' + options.statusText
  this.headers = new Headers(options.headers)
  this.url = options.url || ''
  this._initBody(bodyInit)
}

Body.call(Response.prototype)

Response.prototype.clone = function() {
  return new Response(this._bodyInit, {
    status: this.status,
    statusText: this.statusText,
    headers: new Headers(this.headers),
    url: this.url
  })
}

Response.error = function() {
  var response = new Response(null, {status: 200, statusText: ''})
  response.ok = false
  response.status = 0
  response.type = 'error'
  return response
}

var redirectStatuses = [301, 302, 303, 307, 308]

Response.redirect = function(url, status) {
  if (redirectStatuses.indexOf(status) === -1) {
    throw new RangeError('Invalid status code')
  }

  return new Response(null, {status: status, headers: {location: url}})
}

var DOMException = g.DOMException
try {
  new DOMException()
} catch (err) {
  DOMException = function(message, name) {
    this.message = message
    this.name = name
    var error = Error(message)
    this.stack = error.stack
  }
  DOMException.prototype = Object.create(Error.prototype)
  DOMException.prototype.constructor = DOMException
}

function fetch_fetch(input, init) {
  return new Promise(function(resolve, reject) {
    var request = new Request(input, init)

    if (request.signal && request.signal.aborted) {
      return reject(new DOMException('Aborted', 'AbortError'))
    }

    var xhr = new XMLHttpRequest()

    function abortXhr() {
      xhr.abort()
    }

    xhr.onload = function() {
      var options = {
        statusText: xhr.statusText,
        headers: parseHeaders(xhr.getAllResponseHeaders() || '')
      }
      // This check if specifically for when a user fetches a file locally from the file system
      // Only if the status is out of a normal range
      if (request.url.indexOf('file://') === 0 && (xhr.status < 200 || xhr.status > 599)) {
        options.status = 200;
      } else {
        options.status = xhr.status;
      }
      options.url = 'responseURL' in xhr ? xhr.responseURL : options.headers.get('X-Request-URL')
      var body = 'response' in xhr ? xhr.response : xhr.responseText
      setTimeout(function() {
        resolve(new Response(body, options))
      }, 0)
    }

    xhr.onerror = function() {
      setTimeout(function() {
        reject(new TypeError('Network request failed'))
      }, 0)
    }

    xhr.ontimeout = function() {
      setTimeout(function() {
        reject(new TypeError('Network request timed out'))
      }, 0)
    }

    xhr.onabort = function() {
      setTimeout(function() {
        reject(new DOMException('Aborted', 'AbortError'))
      }, 0)
    }

    function fixUrl(url) {
      try {
        return url === '' && g.location.href ? g.location.href : url
      } catch (e) {
        return url
      }
    }

    xhr.open(request.method, fixUrl(request.url), true)

    if (request.credentials === 'include') {
      xhr.withCredentials = true
    } else if (request.credentials === 'omit') {
      xhr.withCredentials = false
    }

    if ('responseType' in xhr) {
      if (support.blob) {
        xhr.responseType = 'blob'
      } else if (
        support.arrayBuffer
      ) {
        xhr.responseType = 'arraybuffer'
      }
    }

    if (init && typeof init.headers === 'object' && !(init.headers instanceof Headers || (g.Headers && init.headers instanceof g.Headers))) {
      var names = [];
      Object.getOwnPropertyNames(init.headers).forEach(function(name) {
        names.push(normalizeName(name))
        xhr.setRequestHeader(name, normalizeValue(init.headers[name]))
      })
      request.headers.forEach(function(value, name) {
        if (names.indexOf(name) === -1) {
          xhr.setRequestHeader(name, value)
        }
      })
    } else {
      request.headers.forEach(function(value, name) {
        xhr.setRequestHeader(name, value)
      })
    }

    if (request.signal) {
      request.signal.addEventListener('abort', abortXhr)

      xhr.onreadystatechange = function() {
        // DONE (success or failure)
        if (xhr.readyState === 4) {
          request.signal.removeEventListener('abort', abortXhr)
        }
      }
    }

    xhr.send(typeof request._bodyInit === 'undefined' ? null : request._bodyInit)
  })
}

fetch_fetch.polyfill = true

if (!g.fetch) {
  g.fetch = fetch_fetch
  g.Headers = Headers
  g.Request = Request
  g.Response = Response
}

// EXTERNAL MODULE: ./node_modules/abortcontroller-polyfill/dist/abortcontroller-polyfill-only.js
var abortcontroller_polyfill_only = __webpack_require__(7847);
// EXTERNAL MODULE: ./node_modules/@tarojs/api/dist/index.js + 6 modules
var dist = __webpack_require__(2083);
// EXTERNAL MODULE: ./node_modules/@tarojs/shared/dist/is.js
var is = __webpack_require__(9517);
;// CONCATENATED MODULE: ./node_modules/jsonp-retry/dist/jsonp.esm.js
/*
object-assign
(c) Sindre Sorhus
@license MIT
*/


/* eslint-disable no-unused-vars */
var getOwnPropertySymbols = Object.getOwnPropertySymbols;
var jsonp_esm_hasOwnProperty = Object.prototype.hasOwnProperty;
var propIsEnumerable = Object.prototype.propertyIsEnumerable;

function toObject(val) {
	if (val === null || val === undefined) {
		throw new TypeError('Object.assign cannot be called with null or undefined');
	}

	return Object(val);
}

function shouldUseNative() {
	try {
		if (!Object.assign) {
			return false;
		}

		// Detect buggy property enumeration order in older V8 versions.

		// https://bugs.chromium.org/p/v8/issues/detail?id=4118
		var test1 = new String('abc');  // eslint-disable-line no-new-wrappers
		test1[5] = 'de';
		if (Object.getOwnPropertyNames(test1)[0] === '5') {
			return false;
		}

		// https://bugs.chromium.org/p/v8/issues/detail?id=3056
		var test2 = {};
		for (var i = 0; i < 10; i++) {
			test2['_' + String.fromCharCode(i)] = i;
		}
		var order2 = Object.getOwnPropertyNames(test2).map(function (n) {
			return test2[n];
		});
		if (order2.join('') !== '0123456789') {
			return false;
		}

		// https://bugs.chromium.org/p/v8/issues/detail?id=3056
		var test3 = {};
		'abcdefghijklmnopqrst'.split('').forEach(function (letter) {
			test3[letter] = letter;
		});
		if (Object.keys(Object.assign({}, test3)).join('') !==
				'abcdefghijklmnopqrst') {
			return false;
		}

		return true;
	} catch (err) {
		// We don't expect any of the above to throw, but better to be safe.
		return false;
	}
}

var objectAssign$1 = shouldUseNative() ? Object.assign : function (target, source) {
	var from;
	var to = toObject(target);
	var symbols;

	for (var s = 1; s < arguments.length; s++) {
		from = Object(arguments[s]);

		for (var key in from) {
			if (jsonp_esm_hasOwnProperty.call(from, key)) {
				to[key] = from[key];
			}
		}

		if (getOwnPropertySymbols) {
			symbols = getOwnPropertySymbols(from);
			for (var i = 0; i < symbols.length; i++) {
				if (propIsEnumerable.call(from, symbols[i])) {
					to[symbols[i]] = from[symbols[i]];
				}
			}
		}
	}

	return to;
};

var enc = encodeURIComponent;

function serializeParams(params) {
  if (!params) {
    return '';
  }
  return Object.keys(params).map(function (item) {
    return item + '=' + enc(params[item]);
  }).join('&');
}

function isFunction(fn) {
  return typeof fn === 'function';
}

function getUrlQueryParamByName(url, name) {
  if (!url) {
    url = window.location.href;
  }
  name = name.replace(/[[]]/g, '\\$&');
  var regex = new RegExp('[?&]' + name + '(=([^&#]*)|&|#|$)');
  var results = regex.exec(url);
  if (!results) {
    return null;
  }
  if (!results[2]) {
    return '';
  }
  return decodeURIComponent(results[2].replace(/\+/g, ' '));
}

function updateQueryStringParamByName(url, name, value) {
  var re = new RegExp('([?&])' + name + '=.*?(&|$)', 'i');
  var separator = url.indexOf('?') !== -1 ? '&' : '?';
  if (url.match(re)) {
    return url.replace(re, '$1' + name + '=' + value + '$2');
  }
  return url + separator + name + '=' + value;
}

var win$1 = typeof window !== 'undefined' ? window : __webpack_require__.g;
var localStorageName = 'localStorage';
var storage = win$1[localStorageName];

var store = {
  disabled: false,
  set: function set(key, val) {
    if (val === void 666) {
      return store.remove(key);
    }
    storage.setItem(key, store.serialize(val));
    return val;
  },
  get: function get(key, defaultVal) {
    var val = store.deserialize(storage.getItem(key));
    return val === undefined ? defaultVal : val;
  },
  remove: function remove(key) {
    storage.removeItem(key);
  },
  clear: function clear() {
    storage.clear();
  },
  has: function has(key) {
    return store.get(key) !== void 666;
  },
  forEach: function forEach(callback) {
    for (var i = 0; i < storage.length; i++) {
      var key = storage.key(i);
      callback(key, store.get(key));
    }
  },
  getAll: function getAll() {
    var ret = {};
    store.forEach(function (key, val) {
      ret[key] = val;
    });
    return ret;
  },
  serialize: function serialize(value) {
    return JSON.stringify(value);
  },
  deserialize: function deserialize(value) {
    if (typeof value !== 'string') {
      return;
    }
    try {
      return JSON.parse(value);
    } catch (err) {
      return value || void 666;
    }
  }
};

try {
  var testKey = '__store__';
  store.set(testKey, testKey);
  if (store.get(testKey) !== testKey) {
    store.disabled = true;
  }
  store.remove(testKey);
} catch (err) {
  store.disabled = true;
}
store.enabled = !store.disabled;

var _typeof = typeof Symbol === "function" && typeof Symbol.iterator === "symbol" ? function (obj) { return typeof obj; } : function (obj) { return obj && typeof Symbol === "function" && obj.constructor === Symbol && obj !== Symbol.prototype ? "symbol" : typeof obj; };

var win = typeof window !== 'undefined' ? window : __webpack_require__.g;

var canUsePromise = function () {
  return 'Promise' in win && _typeof(isFunction(Promise));
}();

var noop = function noop() {};

var encodeC = encodeURIComponent;
var doc = win.document;
var head = doc ? doc.head || doc.getElementsByTagName('head')[0] : null;

var TIMEOUT_CONST = 2000;

var defaultConfig = {
  timeout: TIMEOUT_CONST,
  retryTimes: 2,
  backup: null,
  params: {},
  jsonp: 'callback',
  name: null,
  cache: false,
  useStore: false,
  storeCheck: null,
  storeSign: null,
  storeCheckKey: null,
  dataCheck: null,
  charset: 'UTF-8'
};

var timestamp = new Date().getTime();

function jsonp$1(url, opts, cb) {
  if (isFunction(url)) {
    cb = url;
    opts = {};
  } else if (url && (typeof url === 'undefined' ? 'undefined' : _typeof(url)) === 'object') {
    cb = opts;
    opts = url || {};
    url = opts.url;
  }
  if (isFunction(opts)) {
    cb = opts;
    opts = {};
  }
  if (!opts) {
    opts = {};
  }
  opts = objectAssign$1({}, defaultConfig, opts);
  url = url || opts.url;
  cb = cb || noop;
  if (!url || typeof url !== 'string') {
    cb(new Error('Param url is needed!'));
    if (!jsonp$1.promiseClose && canUsePromise) {
      return new Promise(function (resolve, reject) {
        return reject(new Error('Param url is needed!'));
      });
    }
    return;
  }
  var urlWithParams = generateJsonpUrlWithParams(url, opts.params);
  // first get data from store
  var datafromStore = getDataFromStore({
    useStore: opts.useStore,
    storeKey: urlWithParams,
    storeCheck: opts.storeCheck,
    storeCheckKey: opts.storeCheckKey,
    storeSign: opts.storeSign,
    dataCheck: opts.dataCheck
  });
  if (datafromStore) {
    cb(null, datafromStore);
    if (!jsonp$1.promiseClose && canUsePromise) {
      return new Promise(function (resolve) {
        return resolve(datafromStore);
      });
    }
    return;
  }
  opts.originalUrl = urlWithParams;
  if (!jsonp$1.promiseClose && canUsePromise) {
    return new Promise(function (resolve, reject) {
      fetchData(urlWithParams, opts, function (err, data) {
        if (err) {
          cb(err);
          return reject(err);
        }
        cb(null, data);
        resolve(data);
      });
    });
  }
  fetchData(urlWithParams, opts, cb);
}

function generateJsonpUrlWithParams(url, params) {
  params = typeof params === 'string' ? params : serializeParams(params);
  url += (~url.indexOf('?') ? '&' : '?') + ('' + params);
  url = url.replace('?&', '?');
  return url;
}

function fetchData(url, opts, cb) {
  var originalUrl = opts.originalUrl;
  var charset = opts.charset;
  var jsonpUrlQueryParam = getUrlQueryParamByName(url, opts.jsonp);
  var funcId = (jsonpUrlQueryParam === '?' ? false : jsonpUrlQueryParam) || opts.name || '__jsonp' + timestamp++;
  var gotoBackupInfo = arguments[3] || null;
  if (jsonpUrlQueryParam) {
    if (jsonpUrlQueryParam === '?') {
      url = updateQueryStringParamByName(url, opts.jsonp, encodeC(funcId));
    }
  } else {
    url += (url.split('').pop() === '&' ? '' : '&') + (opts.jsonp + '=' + encodeC(funcId));
  }
  if (!opts.cache) {
    url += (url.split('').pop() === '&' ? '' : '&') + ('_=' + new Date().getTime());
  }

  // move prev callback into next when fetch parallel with same funcId
  clearTimeout(win['timer_' + funcId]);
  var prevFunc = win[funcId];
  win[funcId] = function (data) {
    prevFunc && prevFunc(data);
    cleanup(funcId);
    if (gotoBackupInfo) {
      data.__$$backupCall = gotoBackupInfo;
    }
    if (opts.dataCheck) {
      if (opts.dataCheck(data) !== false) {
        // write data to store
        setDataToStore({
          useStore: opts.useStore,
          storeKey: originalUrl,
          data: data
        });
        return cb(null, data);
      }
      if (fallback(originalUrl, opts, cb) === false) {
        cb(new Error('Data check error, and no fallback'));
      }
    } else {
      // write data to store
      setDataToStore({
        useStore: opts.useStore,
        storeKey: originalUrl,
        data: data
      });
      cb(null, data);
    }
  };
  var script = appendScriptTagToHead({
    url: url,
    charset: charset
  });

  var timeout = opts.timeout != null ? opts.timeout : TIMEOUT_CONST;
  // when timeout, will try to retry
  win['timer_' + funcId] = setTimeout(function () {
    cleanup(funcId);
    // no retryTimes left, go to backup
    if (typeof opts.retryTimes === 'number' && opts.retryTimes > 0) {
      opts.retryTimes--;
      return fetchData(originalUrl, opts, cb);
    }
    if (fallback(originalUrl, opts, cb) === false) {
      return cb(new Error('Timeout and no data return'));
    }
  }, timeout);

  function cleanup(funcId) {
    if (script.parentNode) {
      script.parentNode.removeChild(script);
    }
    win[funcId] = noop;
    clearTimeout(win['timer_' + funcId]);
  }
}

function storeCheckFn(storeData, storeCheckKey, storeSign) {
  if (storeData && storeCheckKey && storeSign) {
    return storeData[storeCheckKey] && storeData[storeCheckKey] === storeSign;
  }
  return false;
}

function getDataFromStore(_ref) {
  var useStore = _ref.useStore,
      storeKey = _ref.storeKey,
      storeCheck = _ref.storeCheck,
      storeCheckKey = _ref.storeCheckKey,
      storeSign = _ref.storeSign,
      dataCheck = _ref.dataCheck;

  useStore = useStore ? store.enabled : false;
  if (useStore) {
    var storeData = store.get(storeKey);
    storeCheck = storeCheck || storeCheckFn;
    if (storeCheck(storeData, storeCheckKey, storeSign)) {
      if (!dataCheck || storeData && dataCheck && dataCheck(storeData) !== false) {
        return storeData;
      }
    }
  }
  return null;
}

function getDataFromStoreWithoutCheck(_ref2) {
  var useStore = _ref2.useStore,
      storeKey = _ref2.storeKey,
      dataCheck = _ref2.dataCheck;

  useStore = useStore ? store.enabled : false;
  if (useStore) {
    var storeData = store.get(storeKey);
    if (!dataCheck || storeData && dataCheck && dataCheck(storeData) !== false) {
      return storeData;
    }
  }
  return null;
}

function setDataToStore(_ref3) {
  var useStore = _ref3.useStore,
      storeKey = _ref3.storeKey,
      data = _ref3.data;

  useStore = useStore ? store.enabled : false;
  if (useStore) {
    store.set(storeKey, data);
  }
}

function fallback(url, opts, cb) {
  var backup = opts.backup;
  var backupWithParams = void 0;
  if (backup) {
    if (typeof backup === 'string') {
      delete opts.backup;
      backupWithParams = generateJsonpUrlWithParams(backup, opts.params);
      return fetchData(backupWithParams, opts, cb, {
        backup: backup
      });
    } else if (Array.isArray(backup)) {
      if (backup.length) {
        var backupUrl = backup.shift();
        backupWithParams = generateJsonpUrlWithParams(backupUrl, opts.params);
        return fetchData(backupWithParams, opts, cb, {
          backup: backupUrl
        });
      }
    }
  }
  // no backup to use, try to get data from store
  var dataFromStoreWithoutCheck = getDataFromStoreWithoutCheck({
    useStore: opts.useStore,
    storeKey: url,
    dataCheck: opts.dataCheck
  });
  if (dataFromStoreWithoutCheck) {
    cb(null, dataFromStoreWithoutCheck);
    return true;
  }
  return false;
}

function appendScriptTagToHead(_ref4) {
  var url = _ref4.url,
      charset = _ref4.charset;

  if (!doc) {
    return;
  }
  var script = doc.createElement('script');
  script.type = 'text/javascript';
  if (charset) {
    script.charset = charset;
  }
  script.src = url;
  head.appendChild(script);
  return script;
}

/* harmony default export */ var jsonp_esm = (jsonp$1);
//# sourceMappingURL=jsonp.esm.js.map

// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/index.js
var utils = __webpack_require__(9806);
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/network/utils.js
/**
 * HTTP Response Header 事件回调函数的参数
 * @typedef {Object} HeadersReceivedParam
 * @property {Object} header 开发者服务器返回的 HTTP Response Header
 */
/**
 * HTTP Response Header 事件的回调函数
 * @callback HeadersReceivedCallback
 * @param {HeadersReceivedParam} res 参数
 */
/**
 * 进度变化回调函数的参数
 * @typedef {Object} ProgressUpdateParam
 * @property {number} progress 进度百分比
 * @property {number} [totalBytesWritten] 已经下载的数据长度，单位 Bytes
 * @property {number} [totalBytesSent] 已经上传的数据长度，单位 Bytes
 * @property {number} [totalBytesExpectedToWrite] 预期需要下载的数据总长度，单位 Bytes
 * @property {number} [totalBytesExpectedToSend] 预期需要上传的数据总长度，单位 Bytes
 */
/**
 * 进度变化事件的回调函数
 * @callback ProgressUpdateCallback
 * @param {ProgressUpdateParam} res 参数
 */
var NETWORK_TIMEOUT = 60000;
var XHR_STATS = {
  UNSENT: 0,
  // Client has been created. open() not called yet.
  OPENED: 1,
  // open() has been called.
  HEADERS_RECEIVED: 2,
  // send() has been called, and headers and status are available.
  LOADING: 3,
  // Downloading; responseText holds partial data.
  DONE: 4 // The operation is complete.
};
/**
 * 设置xhr的header
 * @param {XMLHttpRequest} xhr
 * @param {Object} header
 */
var setHeader = function setHeader(xhr, header) {
  var headerKey;
  for (headerKey in header) {
    xhr.setRequestHeader(headerKey, header[headerKey]);
  }
};
/**
 * 将 blob url 转化为文件
 * @param {string} url 要转换的 blob url
 * @returns {Promise<File>}
 */
var convertObjectUrlToBlob = function convertObjectUrlToBlob(url) {
  return new Promise(function (resolve, reject) {
    var xhr = new XMLHttpRequest();
    xhr.open('GET', url, true);
    xhr.responseType = 'blob';
    xhr.withCredentials = true;
    xhr.onload = function () {
      if (this.status === 200) {
        resolve(this.response);
      } else {
        /* eslint-disable prefer-promise-reject-errors */
        reject({
          status: this.status
        });
      }
    };
    xhr.send();
  });
};

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/network/request/index.js










// @ts-ignore
var _Taro2 = dist/* default */.A,
  Link = _Taro2.Link;
function generateRequestUrlWithParams() {
  var url = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : '';
  var params = arguments.length > 1 ? arguments[1] : undefined;
  params = typeof params === 'string' ? params : (0,utils/* serializeParams */.hD)(params);
  if (params) {
    url += (~url.indexOf('?') ? '&' : '?') + params;
  }
  url = url.replace('?&', '?');
  return url;
}
function _request() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  var success = options.success,
    complete = options.complete,
    fail = options.fail;
  var params = {};
  var res = {};
  var _options$cache = options.cache,
    cache = _options$cache === void 0 ? 'default' : _options$cache,
    credentials = options.credentials,
    data = options.data,
    dataType = options.dataType,
    _options$header = options.header,
    header = _options$header === void 0 ? {} : _options$header,
    jsonp = options.jsonp,
    _options$method = options.method,
    method = _options$method === void 0 ? 'GET' : _options$method,
    mode = options.mode,
    responseType = options.responseType,
    signal = options.signal,
    timeout = options.timeout,
    _options$url = options.url,
    url = _options$url === void 0 ? '' : _options$url,
    opts = (0,tslib_es6/* __rest */.Tt)(options, ["cache", "credentials", "data", "dataType", "header", "jsonp", "method", "mode", "responseType", "signal", "timeout", "url"]);
  if (typeof timeout !== 'number') {
    timeout = NETWORK_TIMEOUT;
  }
  Object.assign(params, opts);
  if (jsonp) {
    var jsonpParams = Object.assign(Object.assign({}, params), {
      params: data,
      cache: opts.jsonpCache,
      timeout: timeout
    });
    if (typeof jsonp === 'string') {
      jsonpParams.name = jsonp;
    }
    // Note: https://github.com/luckyadam/jsonp-retry
    return jsonp_esm(url, jsonpParams).then(function (data) {
      res.statusCode = 200;
      res.data = data;
      (0,is/* isFunction */.Tn)(success) && success(res);
      (0,is/* isFunction */.Tn)(complete) && complete(res);
      return res;
    }).catch(function (err) {
      (0,is/* isFunction */.Tn)(fail) && fail(err);
      (0,is/* isFunction */.Tn)(complete) && complete(res);
      return Promise.reject(err);
    });
  }
  params.method = method;
  var methodUpper = params.method.toUpperCase();
  params.cache = cache;
  if (methodUpper === 'GET' || methodUpper === 'HEAD') {
    url = generateRequestUrlWithParams(url, data);
  } else if (['[object Array]', '[object Object]'].indexOf(Object.prototype.toString.call(data)) >= 0) {
    var keyOfContentType = Object.keys(header).find(function (item) {
      return item.toLowerCase() === 'content-type';
    });
    if (!keyOfContentType) {
      header['Content-Type'] = 'application/json';
    }
    var contentType = header[keyOfContentType || 'Content-Type'];
    if (contentType.indexOf('application/json') >= 0) {
      params.body = JSON.stringify(data);
    } else if (contentType.indexOf('application/x-www-form-urlencoded') >= 0) {
      params.body = (0,utils/* serializeParams */.hD)(data);
    } else {
      params.body = data;
    }
  } else {
    params.body = data;
  }
  if (header) {
    params.headers = header;
  }
  if (mode) {
    params.mode = mode;
  }
  var timeoutTimer = null;
  var controller = null;
  if (signal) {
    params.signal = signal;
  } else {
    controller = new window.AbortController();
    params.signal = controller.signal;
    timeoutTimer = setTimeout(function () {
      if (controller) controller.abort();
    }, timeout);
  }
  params.credentials = credentials;
  var p = fetch(url, params).then(function (response) {
    if (timeoutTimer) {
      clearTimeout(timeoutTimer);
      timeoutTimer = null;
    }
    if (controller) {
      controller = null;
    }
    if (!response) {
      var errorResponse = {
        ok: false
      };
      throw errorResponse;
    }
    res.statusCode = response.status;
    res.header = {};
    var _iterator = _createForOfIteratorHelper(response.headers.keys()),
      _step;
    try {
      for (_iterator.s(); !(_step = _iterator.n()).done;) {
        var key = _step.value;
        res.header[key] = response.headers.get(key);
      }
    } catch (err) {
      _iterator.e(err);
    } finally {
      _iterator.f();
    }
    if (responseType === 'arraybuffer') {
      return response.arrayBuffer();
    }
    if (res.statusCode !== 204) {
      if (dataType === 'json' || typeof dataType === 'undefined') {
        return response.json().catch(function () {
          return null;
        });
      }
    }
    if (responseType === 'text' || dataType === 'text') {
      return response.text();
    }
    return Promise.resolve(null);
  }).then(function (data) {
    res.data = data;
    (0,is/* isFunction */.Tn)(success) && success(res);
    (0,is/* isFunction */.Tn)(complete) && complete(res);
    return res;
  }).catch(function (err) {
    if (timeoutTimer) {
      clearTimeout(timeoutTimer);
      timeoutTimer = null;
    }
    if (controller) {
      controller = null;
    }
    (0,is/* isFunction */.Tn)(fail) && fail(err);
    (0,is/* isFunction */.Tn)(complete) && complete(res);
    err.statusCode = res.statusCode;
    err.errMsg = err.message;
    return Promise.reject(err);
  });
  if (!p.abort && controller) {
    p.abort = function (cb) {
      if (controller) {
        cb && cb();
        controller.abort();
        if (timeoutTimer) {
          clearTimeout(timeoutTimer);
          timeoutTimer = null;
        }
      }
    };
  }
  return p;
}
function taroInterceptor(chain) {
  return _request(chain.requestParams);
}
var request_link = new Link(taroInterceptor);
var request = function request() {
  for (var _len = arguments.length, args = new Array(_len), _key = 0; _key < _len; _key++) {
    args[_key] = arguments[_key];
  }
  var _args$ = args[0],
    url = _args$ === void 0 ? '' : _args$,
    _args$2 = args[1],
    options = _args$2 === void 0 ? {} : _args$2;
  if (typeof url === 'string') {
    options.url = url;
  } else {
    Object.assign(options, url);
  }
  return request_link.request(options);
};
var addInterceptor = request_link.addInterceptor.bind(request_link);
var cleanInterceptors = request_link.cleanInterceptors.bind(request_link);


/***/ }),

/***/ 9101:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   $c: function() { return /* binding */ setStorageSync; },
/* harmony export */   JF: function() { return /* binding */ getStorageSync; },
/* harmony export */   cT: function() { return /* binding */ setStorage; },
/* harmony export */   fB: function() { return /* binding */ removeStorageSync; }
/* harmony export */ });
/* unused harmony exports batchGetStorage, batchGetStorageSync, batchSetStorage, batchSetStorageSync, clearStorage, clearStorageSync, createBufferURL, getStorage, getStorageInfo, getStorageInfoSync, removeStorage, revokeBufferURL */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(2284);
/* harmony import */ var _utils_index_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(9806);
/* harmony import */ var _utils_handler_js__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(194);





function getItem(key) {
  var item;
  try {
    item = JSON.parse(localStorage.getItem(key) || '');
  } catch (e) {} // eslint-disable-line no-empty
  // 只返回使用 Taro.setStorage API 存储的数据
  if (item && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(item) === 'object' && item.hasOwnProperty('data')) {
    return {
      result: true,
      data: item.data
    };
  } else {
    return {
      result: false
    };
  }
}
// 数据缓存
var setStorageSync = function setStorageSync(key) {
  var data = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
  if (typeof key !== 'string') {
    console.error((0,_utils_index_js__WEBPACK_IMPORTED_MODULE_1__/* .getParameterError */ .m2)({
      name: 'setStorage',
      correct: 'String',
      wrong: key
    }));
    return;
  }
  var type = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(data);
  var obj = {};
  if (type === 'symbol') {
    obj = {
      data: ''
    };
  } else {
    obj = {
      data: data
    };
  }
  localStorage.setItem(key, JSON.stringify(obj));
};
var setStorage = function setStorage(options) {
  // options must be an Object
  var isObject = (0,_utils_index_js__WEBPACK_IMPORTED_MODULE_1__/* .shouldBeObject */ ._S)(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "setStorage:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var key = options.key,
    data = options.data,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new _utils_handler_js__WEBPACK_IMPORTED_MODULE_2__/* .MethodHandler */ ._({
    name: 'setStorage',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof key !== 'string') {
    return handle.fail({
      errMsg: (0,_utils_index_js__WEBPACK_IMPORTED_MODULE_1__/* .getParameterError */ .m2)({
        para: 'key',
        correct: 'String',
        wrong: key
      })
    });
  }
  setStorageSync(key, data);
  return handle.success();
};
var revokeBufferURL = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('revokeBufferURL')));
var removeStorageSync = function removeStorageSync(key) {
  if (typeof key !== 'string') {
    console.error((0,_utils_index_js__WEBPACK_IMPORTED_MODULE_1__/* .getParameterError */ .m2)({
      name: 'removeStorage',
      correct: 'String',
      wrong: key
    }));
    return;
  }
  localStorage.removeItem(key);
};
var removeStorage = function removeStorage(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "removeStorage:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var key = options.key,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'removeStorage',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof key !== 'string') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'key',
        correct: 'String',
        wrong: key
      })
    });
  }
  removeStorageSync(key);
  return handle.success();
};
var getStorageSync = function getStorageSync(key) {
  if (typeof key !== 'string') {
    console.error((0,_utils_index_js__WEBPACK_IMPORTED_MODULE_1__/* .getParameterError */ .m2)({
      name: 'getStorageSync',
      correct: 'String',
      wrong: key
    }));
    return;
  }
  var res = getItem(key);
  if (res.result) return res.data;
  return '';
};
var getStorageInfoSync = function getStorageInfoSync() {
  var res = {
    keys: Object.keys(localStorage),
    limitSize: NaN,
    currentSize: NaN
  };
  return res;
};
var getStorageInfo = function getStorageInfo() {
  var _ref = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {},
    success = _ref.success,
    fail = _ref.fail,
    complete = _ref.complete;
  var handle = new MethodHandler({
    name: 'getStorageInfo',
    success: success,
    fail: fail,
    complete: complete
  });
  return handle.success(getStorageInfoSync());
};
var getStorage = function getStorage(options) {
  // options must be an Object
  var isObject = shouldBeObject(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "getStorage:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var key = options.key,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'getStorage',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof key !== 'string') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'key',
        correct: 'String',
        wrong: key
      })
    });
  }
  var _getItem = getItem(key),
    result = _getItem.result,
    data = _getItem.data;
  if (result) {
    return handle.success({
      data: data
    });
  } else {
    return handle.fail({
      errMsg: 'data not found'
    });
  }
};
var createBufferURL = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('createBufferURL')));
var clearStorageSync = function clearStorageSync() {
  localStorage.clear();
};
var clearStorage = function clearStorage() {
  var _ref2 = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {},
    success = _ref2.success,
    fail = _ref2.fail,
    complete = _ref2.complete;
  var handle = new MethodHandler({
    name: 'clearStorage',
    success: success,
    fail: fail,
    complete: complete
  });
  clearStorageSync();
  return handle.success();
};
var batchSetStorageSync = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('batchSetStorageSync')));
var batchSetStorage = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('batchSetStorage')));
var batchGetStorageSync = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('batchGetStorageSync')));
var batchGetStorage = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('batchGetStorage')));


/***/ }),

/***/ 9958:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  to: function() { return /* binding */ showModal; },
  P0: function() { return /* binding */ showToast; }
});

// UNUSED EXPORTS: disableAlertBeforeUnload, enableAlertBeforeUnload, hideLoading, hideToast, showActionSheet, showLoading

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/regenerator.js + 1 modules
var regenerator = __webpack_require__(1212);
// EXTERNAL MODULE: ./node_modules/tslib/tslib.es6.mjs
var tslib_es6 = __webpack_require__(1635);
// EXTERNAL MODULE: ./node_modules/@tarojs/api/dist/index.js + 6 modules
var dist = __webpack_require__(2083);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/current.js
var current = __webpack_require__(6273);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/index.js
var utils = __webpack_require__(9806);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/handler.js
var handler = __webpack_require__(194);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/classCallCheck.js
var classCallCheck = __webpack_require__(3029);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/createClass.js
var createClass = __webpack_require__(2901);
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/interaction/actionSheet.js



var noop = function noop() {};
var ActionSheet = /*#__PURE__*/function () {
  function ActionSheet() {
    (0,classCallCheck/* default */.A)(this, ActionSheet);
    this.options = {
      alertText: '',
      itemList: [],
      itemColor: '#000000',
      success: noop,
      fail: noop,
      complete: noop
    };
    this.style = {
      maskStyle: {
        position: 'fixed',
        'z-index': '1000',
        top: '0',
        right: '0',
        left: '0',
        bottom: '0',
        background: 'rgba(0,0,0,0.6)'
      },
      actionSheetStyle: {
        'z-index': '4999',
        position: 'fixed',
        left: '0',
        bottom: '0',
        '-webkit-transform': 'translate(0, 100%)',
        transform: 'translate(0, 100%)',
        width: '100%',
        'line-height': '1.6',
        background: '#EFEFF4',
        '-webkit-transition': '-webkit-transform .3s',
        transition: 'transform .3s',
        'border-radius': '15px 15px 0 0'
      },
      menuStyle: {
        'background-color': '#FCFCFD',
        'border-radius': '15px 15px 0 0'
      },
      cellStyle: {
        position: 'relative',
        padding: '10px 0',
        'text-align': 'center',
        'font-size': '18px'
      },
      titleStyle: {
        position: 'relative',
        padding: '10px 0',
        'text-align': 'center',
        'font-size': '16px',
        color: 'rgba(0,0,0,0.8)',
        display: 'none'
      },
      cancelStyle: {
        'margin-top': '6px',
        padding: '10px 0',
        'text-align': 'center',
        'font-size': '18px',
        color: '#000000',
        'background-color': '#FCFCFD'
      }
    };
    this.lastConfig = {};
  }
  return (0,createClass/* default */.A)(ActionSheet, [{
    key: "create",
    value: function create() {
      var _this = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      return new Promise(function (resolve) {
        // style
        var _this$style = _this.style,
          maskStyle = _this$style.maskStyle,
          actionSheetStyle = _this$style.actionSheetStyle,
          menuStyle = _this$style.menuStyle,
          cellStyle = _this$style.cellStyle,
          titleStyle = _this$style.titleStyle,
          cancelStyle = _this$style.cancelStyle;
        // configuration
        var config = Object.assign(Object.assign({}, _this.options), options);
        _this.lastConfig = config;
        // wrapper
        _this.el = document.createElement('div');
        _this.el.className = 'taro__actionSheet';
        _this.el.style.opacity = '0';
        _this.el.style.transition = 'opacity 0.2s linear';
        // mask
        _this.mask = document.createElement('div');
        _this.mask.setAttribute('style', (0,utils/* inlineStyle */.Rq)(maskStyle));
        // actionSheet
        _this.actionSheet = document.createElement('div');
        _this.actionSheet.setAttribute('style', (0,utils/* inlineStyle */.Rq)(actionSheetStyle));
        // menu
        _this.menu = document.createElement('div');
        _this.menu.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, menuStyle), {
          color: config.itemColor
        })));
        // cells
        _this.cells = config.itemList.map(function (item, index) {
          var cell = document.createElement('div');
          cell.className = 'taro-actionsheet__cell';
          cell.setAttribute('style', (0,utils/* inlineStyle */.Rq)(cellStyle));
          cell.textContent = item;
          cell.dataset.tapIndex = "".concat(index);
          cell.onclick = function (e) {
            _this.hide();
            var target = e.currentTarget;
            var index = Number(target === null || target === void 0 ? void 0 : target.dataset.tapIndex) || 0;
            resolve(index);
          };
          return cell;
        });
        // title
        _this.title = document.createElement('div');
        _this.title.setAttribute('style', (0,utils/* inlineStyle */.Rq)(titleStyle));
        _this.title.className = 'taro-actionsheet__cell';
        _this.title.textContent = config.alertText;
        _this.title.style.display = config.alertText ? 'block' : 'none';
        // cancel
        _this.cancel = document.createElement('div');
        _this.cancel.setAttribute('style', (0,utils/* inlineStyle */.Rq)(cancelStyle));
        _this.cancel.textContent = '取消';
        // result
        _this.menu.appendChild(_this.title);
        _this.cells.forEach(function (item) {
          return _this.menu.appendChild(item);
        });
        _this.actionSheet.appendChild(_this.menu);
        _this.actionSheet.appendChild(_this.cancel);
        _this.el.appendChild(_this.mask);
        _this.el.appendChild(_this.actionSheet);
        // callbacks
        var cb = function cb() {
          _this.hide();
          resolve('cancel');
        };
        _this.mask.onclick = cb;
        _this.cancel.onclick = cb;
        // show immediately
        document.body.appendChild(_this.el);
        setTimeout(function () {
          _this.el.style.opacity = '1';
          (0,utils/* setTransform */.BM)(_this.actionSheet, 'translate(0, 0)');
        }, 0);
      });
    }
  }, {
    key: "show",
    value: function show() {
      var _this2 = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      return new Promise(function (resolve) {
        var config = Object.assign(Object.assign({}, _this2.options), options);
        _this2.lastConfig = config;
        if (_this2.hideOpacityTimer) clearTimeout(_this2.hideOpacityTimer);
        if (_this2.hideDisplayTimer) clearTimeout(_this2.hideDisplayTimer);
        // itemColor
        if (config.itemColor) _this2.menu.style.color = config.itemColor;
        // cells
        var cellStyle = _this2.style.cellStyle;
        config.itemList.forEach(function (item, index) {
          var cell;
          if (_this2.cells[index]) {
            // assign new content
            cell = _this2.cells[index];
          } else {
            // create new cell
            cell = document.createElement('div');
            cell.className = 'taro-actionsheet__cell';
            cell.setAttribute('style', (0,utils/* inlineStyle */.Rq)(cellStyle));
            cell.dataset.tapIndex = "".concat(index);
            _this2.cells.push(cell);
            _this2.menu.appendChild(cell);
          }
          cell.textContent = item;
          cell.onclick = function (e) {
            _this2.hide();
            var target = e.currentTarget;
            var index = Number(target === null || target === void 0 ? void 0 : target.dataset.tapIndex) || 0;
            resolve(index);
          };
        });
        var cellsLen = _this2.cells.length;
        var itemListLen = config.itemList.length;
        if (cellsLen > itemListLen) {
          for (var i = itemListLen; i < cellsLen; i++) {
            _this2.menu.removeChild(_this2.cells[i]);
          }
          _this2.cells.splice(itemListLen);
        }
        _this2.title.textContent = config.alertText;
        _this2.title.style.display = config.alertText ? 'block' : 'none';
        // callbacks
        var cb = function cb() {
          _this2.hide();
          resolve('cancel');
        };
        _this2.mask.onclick = cb;
        _this2.cancel.onclick = cb;
        // show
        _this2.el.style.display = 'block';
        setTimeout(function () {
          _this2.el.style.opacity = '1';
          (0,utils/* setTransform */.BM)(_this2.actionSheet, 'translate(0, 0)');
        }, 0);
      });
    }
  }, {
    key: "hide",
    value: function hide() {
      var _this3 = this;
      if (this.hideOpacityTimer) clearTimeout(this.hideOpacityTimer);
      if (this.hideDisplayTimer) clearTimeout(this.hideDisplayTimer);
      this.hideOpacityTimer = setTimeout(function () {
        _this3.el.style.opacity = '0';
        (0,utils/* setTransform */.BM)(_this3.actionSheet, 'translate(0, 100%)');
        _this3.hideDisplayTimer = setTimeout(function () {
          _this3.el.style.display = 'none';
        }, 200);
      }, 0);
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/interaction/modal.js




var Modal = /*#__PURE__*/function () {
  function Modal() {
    (0,classCallCheck/* default */.A)(this, Modal);
    this.options = {
      title: '',
      content: '',
      showCancel: true,
      cancelText: '取消',
      cancelColor: '#000000',
      confirmText: '确定',
      confirmColor: '#3CC51F'
    };
    this.style = {
      maskStyle: {
        position: 'fixed',
        'z-index': '1000',
        top: '0',
        right: '0',
        left: '0',
        bottom: '0',
        background: 'rgba(0,0,0,0.6)'
      },
      modalStyle: {
        'z-index': '4999',
        position: 'fixed',
        top: '50%',
        left: '50%',
        transform: 'translate(-50%, -50%)',
        width: '80%',
        'max-width': '300px',
        'border-radius': '3px',
        'text-align': 'center',
        'line-height': '1.6',
        overflow: 'hidden',
        background: '#FFFFFF'
      },
      titleStyle: {
        padding: '20px 24px 9px',
        'font-size': '18px'
      },
      textStyle: {
        padding: '0 24px 12px',
        'min-height': '40px',
        'font-size': '15px',
        'line-height': '1.3',
        color: '#808080',
        'word-wrap': 'break-word',
        'word-break': 'break-all'
      },
      footStyle: {
        position: 'relative',
        'line-height': '48px',
        'font-size': '18px',
        display: 'flex'
      },
      btnStyle: {
        position: 'relative',
        '-webkit-box-flex': '1',
        '-webkit-flex': '1',
        flex: '1'
      }
    };
  }
  return (0,createClass/* default */.A)(Modal, [{
    key: "create",
    value: function create() {
      var _this = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      return new Promise(function (resolve) {
        var _a, _b;
        // style
        var _this$style = _this.style,
          maskStyle = _this$style.maskStyle,
          modalStyle = _this$style.modalStyle,
          titleStyle = _this$style.titleStyle,
          textStyle = _this$style.textStyle,
          footStyle = _this$style.footStyle,
          btnStyle = _this$style.btnStyle;
        // configuration
        var config = Object.assign(Object.assign({}, _this.options), options);
        // wrapper
        _this.el = document.createElement('div');
        _this.el.className = 'taro__modal';
        _this.el.style.opacity = '0';
        _this.el.style.transition = 'opacity 0.2s linear';
        var eventHandler = function eventHandler(e) {
          e.stopPropagation();
          e.preventDefault();
        };
        // mask
        var mask = document.createElement('div');
        mask.className = 'taro-modal__mask';
        mask.setAttribute('style', (0,utils/* inlineStyle */.Rq)(maskStyle));
        mask.ontouchmove = eventHandler;
        // modal
        var modal = document.createElement('div');
        modal.className = 'taro-modal__content';
        modal.setAttribute('style', (0,utils/* inlineStyle */.Rq)(modalStyle));
        modal.ontouchmove = eventHandler;
        // title
        var titleCSS = config.title ? titleStyle : Object.assign(Object.assign({}, titleStyle), {
          display: 'none'
        });
        _this.title = document.createElement('div');
        _this.title.className = 'taro-modal__title';
        _this.title.setAttribute('style', (0,utils/* inlineStyle */.Rq)(titleCSS));
        _this.title.textContent = config.title;
        // text
        var textCSS = config.title ? textStyle : Object.assign(Object.assign({}, textStyle), {
          padding: '40px 20px 26px',
          color: '#353535'
        });
        _this.text = document.createElement('div');
        _this.text.className = 'taro-modal__text';
        _this.text.setAttribute('style', (0,utils/* inlineStyle */.Rq)(textCSS));
        _this.text.textContent = config.content;
        // foot
        var foot = document.createElement('div');
        foot.className = 'taro-modal__foot';
        foot.setAttribute('style', (0,utils/* inlineStyle */.Rq)(footStyle));
        // cancel button
        var cancelCSS = Object.assign(Object.assign({}, btnStyle), {
          color: config.cancelColor,
          display: config.showCancel ? 'block' : 'none'
        });
        _this.cancel = document.createElement('div');
        _this.cancel.className = 'taro-model__btn taro-model__cancel';
        _this.cancel.setAttribute('style', (0,utils/* inlineStyle */.Rq)(cancelCSS));
        _this.cancel.textContent = config.cancelText;
        _this.cancel.onclick = function () {
          _this.hide();
          resolve('cancel');
        };
        // confirm button
        _this.confirm = document.createElement('div');
        _this.confirm.className = 'taro-model__btn taro-model__confirm';
        _this.confirm.setAttribute('style', (0,utils/* inlineStyle */.Rq)(btnStyle));
        _this.confirm.style.color = config.confirmColor;
        _this.confirm.textContent = config.confirmText;
        _this.confirm.onclick = function () {
          _this.hide();
          resolve('confirm');
        };
        // result
        foot.appendChild(_this.cancel);
        foot.appendChild(_this.confirm);
        modal.appendChild(_this.title);
        modal.appendChild(_this.text);
        modal.appendChild(foot);
        _this.el.appendChild(mask);
        _this.el.appendChild(modal);
        // show immediately
        document.body.appendChild(_this.el);
        setTimeout(function () {
          _this.el.style.opacity = '1';
        }, 0);
        // Current.page不存在时说明路由还未挂载，此时需根据url来分配将要渲染的页面path
        _this.currentPath = (_b = (_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path) !== null && _b !== void 0 ? _b : (0,utils/* getCurrentPath */.Ti)();
      });
    }
  }, {
    key: "show",
    value: function show() {
      var _this2 = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      return new Promise(function (resolve) {
        var _a, _b;
        var config = Object.assign(Object.assign({}, _this2.options), options);
        if (_this2.hideOpacityTimer) clearTimeout(_this2.hideOpacityTimer);
        if (_this2.hideDisplayTimer) clearTimeout(_this2.hideDisplayTimer);
        // title & text
        var textStyle = _this2.style.textStyle;
        if (config.title) {
          _this2.title.textContent = config.title;
          // none => block
          _this2.title.style.display = 'block';
          _this2.text.setAttribute('style', (0,utils/* inlineStyle */.Rq)(textStyle));
        } else {
          _this2.title.textContent = '';
          // block => none
          _this2.title.style.display = 'none';
          var textCSS = Object.assign(Object.assign({}, textStyle), {
            padding: '40px 20px 26px',
            color: '#353535'
          });
          _this2.text.setAttribute('style', (0,utils/* inlineStyle */.Rq)(textCSS));
        }
        _this2.text.textContent = config.content || '';
        // showCancel
        _this2.cancel.style.display = config.showCancel ? 'block' : 'none';
        // cancelText
        _this2.cancel.textContent = config.cancelText || '';
        // cancelColor
        _this2.cancel.style.color = config.cancelColor || '';
        // confirmText
        _this2.confirm.textContent = config.confirmText || '';
        // confirmColor
        _this2.confirm.style.color = config.confirmColor || '';
        // cbs
        _this2.cancel.onclick = function () {
          _this2.hide();
          resolve('cancel');
        };
        _this2.confirm.onclick = function () {
          _this2.hide();
          resolve('confirm');
        };
        // show
        _this2.el.style.display = 'block';
        setTimeout(function () {
          _this2.el.style.opacity = '1';
        }, 0);
        // Current.page不存在时说明路由还未挂载，此时需根据url来分配将要渲染的页面path
        _this2.currentPath = (_b = (_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path) !== null && _b !== void 0 ? _b : (0,utils/* getCurrentPath */.Ti)();
      });
    }
  }, {
    key: "hide",
    value: function hide() {
      var _this3 = this;
      if (this.hideOpacityTimer) clearTimeout(this.hideOpacityTimer);
      if (this.hideDisplayTimer) clearTimeout(this.hideDisplayTimer);
      this.currentPath = null;
      this.hideOpacityTimer = setTimeout(function () {
        _this3.el.style.opacity = '0';
        _this3.hideDisplayTimer = setTimeout(function () {
          _this3.el.style.display = 'none';
        }, 200);
      }, 0);
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/interaction/toast.js




var Toast = /*#__PURE__*/function () {
  function Toast() {
    (0,classCallCheck/* default */.A)(this, Toast);
    this.options = {
      title: '',
      icon: 'none',
      image: '',
      duration: 1500,
      mask: false
    };
    this.style = {
      maskStyle: {
        position: 'fixed',
        'z-index': '1000',
        top: '0',
        right: '0',
        left: '0',
        bottom: '0'
      },
      toastStyle: {
        'z-index': '5000',
        'box-sizing': 'border-box',
        display: 'flex',
        'flex-direction': 'column',
        'justify-content': 'center',
        '-webkit-justify-content': 'center',
        position: 'fixed',
        top: '50%',
        left: '50%',
        'min-width': '120px',
        'max-width': '200px',
        'min-height': '120px',
        padding: '15px',
        transform: 'translate(-50%, -50%)',
        'border-radius': '5px',
        'text-align': 'center',
        'line-height': '1.6',
        color: '#FFFFFF',
        background: 'rgba(17, 17, 17, 0.7)'
      },
      successStyle: {
        margin: '6px auto',
        width: '38px',
        height: '38px',
        background: 'transparent url(data:image/svg+xml;base64,PHN2ZyB0PSIxNjM5NTQ4OTYzMjA0IiBjbGFzcz0iaWNvbiIgdmlld0JveD0iMCAwIDEwMjQgMTAyNCIgdmVyc2lvbj0iMS4xIiB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHAtaWQ9IjQzNDgiIHdpZHRoPSIyMDAiIGhlaWdodD0iMjAwIj48cGF0aCBkPSJNMjE5Ljk1MiA1MTIuNTc2bDIxMC40MzIgMjEwLjQzMi00NS4yNDggNDUuMjU2LTIxMC40MzItMjEwLjQzMnoiIHAtaWQ9IjQzNDkiIGZpbGw9IiNmZmZmZmYiPjwvcGF0aD48cGF0aCBkPSJNNzk5LjY3MiAyNjIuMjY0bDQ1LjI1NiA0NS4yNTYtNDYwLjQ2NCA0NjAuNDY0LTQ1LjI1Ni00NS4yNTZ6IiBwLWlkPSI0MzUwIiBmaWxsPSIjZmZmZmZmIj48L3BhdGg+PC9zdmc+) no-repeat',
        'background-size': '100%'
      },
      errrorStyle: {
        margin: '6px auto',
        width: '38px',
        height: '38px',
        background: 'transparent url(data:image/svg+xml;base64,PHN2ZyB0PSIxNjM5NTUxMDU1MTgzIiBjbGFzcz0iaWNvbiIgdmlld0JveD0iMCAwIDEwMjQgMTAyNCIgdmVyc2lvbj0iMS4xIiB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHAtaWQ9IjE0MDc2IiB3aWR0aD0iMjAwIiBoZWlnaHQ9IjIwMCI+PHBhdGggZD0iTTUxMiA2NEMyNjQuNTggNjQgNjQgMjY0LjU4IDY0IDUxMnMyMDAuNTggNDQ4IDQ0OCA0NDggNDQ4LTIwMC41OCA0NDgtNDQ4Uzc1OS40MiA2NCA1MTIgNjR6IG0wIDc1MmEzNiAzNiAwIDEgMSAzNi0zNiAzNiAzNiAwIDAgMS0zNiAzNnogbTUxLjgzLTU1MS45NUw1NDggNjM2YTM2IDM2IDAgMCAxLTcyIDBsLTE1LjgzLTM3MS45NWMtMC4xLTEuMzMtMC4xNy0yLjY4LTAuMTctNC4wNWE1MiA1MiAwIDAgMSAxMDQgMGMwIDEuMzctMC4wNyAyLjcyLTAuMTcgNC4wNXoiIHAtaWQ9IjE0MDc3IiBmaWxsPSIjZmZmZmZmIj48L3BhdGg+PC9zdmc+) no-repeat',
        'background-size': '100%'
      },
      loadingStyle: {
        margin: '6px auto',
        width: '38px',
        height: '38px',
        '-webkit-animation': 'taroLoading 1s steps(12, end) infinite',
        animation: 'taroLoading 1s steps(12, end) infinite',
        background: 'transparent url(data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHdpZHRoPSIxMjAiIGhlaWdodD0iMTIwIiB2aWV3Qm94PSIwIDAgMTAwIDEwMCI+PHBhdGggZmlsbD0ibm9uZSIgZD0iTTAgMGgxMDB2MTAwSDB6Ii8+PHJlY3Qgd2lkdGg9IjciIGhlaWdodD0iMjAiIHg9IjQ2LjUiIHk9IjQwIiBmaWxsPSIjRTlFOUU5IiByeD0iNSIgcnk9IjUiIHRyYW5zZm9ybT0idHJhbnNsYXRlKDAgLTMwKSIvPjxyZWN0IHdpZHRoPSI3IiBoZWlnaHQ9IjIwIiB4PSI0Ni41IiB5PSI0MCIgZmlsbD0iIzk4OTY5NyIgcng9IjUiIHJ5PSI1IiB0cmFuc2Zvcm09InJvdGF0ZSgzMCAxMDUuOTggNjUpIi8+PHJlY3Qgd2lkdGg9IjciIGhlaWdodD0iMjAiIHg9IjQ2LjUiIHk9IjQwIiBmaWxsPSIjOUI5OTlBIiByeD0iNSIgcnk9IjUiIHRyYW5zZm9ybT0icm90YXRlKDYwIDc1Ljk4IDY1KSIvPjxyZWN0IHdpZHRoPSI3IiBoZWlnaHQ9IjIwIiB4PSI0Ni41IiB5PSI0MCIgZmlsbD0iI0EzQTFBMiIgcng9IjUiIHJ5PSI1IiB0cmFuc2Zvcm09InJvdGF0ZSg5MCA2NSA2NSkiLz48cmVjdCB3aWR0aD0iNyIgaGVpZ2h0PSIyMCIgeD0iNDYuNSIgeT0iNDAiIGZpbGw9IiNBQkE5QUEiIHJ4PSI1IiByeT0iNSIgdHJhbnNmb3JtPSJyb3RhdGUoMTIwIDU4LjY2IDY1KSIvPjxyZWN0IHdpZHRoPSI3IiBoZWlnaHQ9IjIwIiB4PSI0Ni41IiB5PSI0MCIgZmlsbD0iI0IyQjJCMiIgcng9IjUiIHJ5PSI1IiB0cmFuc2Zvcm09InJvdGF0ZSgxNTAgNTQuMDIgNjUpIi8+PHJlY3Qgd2lkdGg9IjciIGhlaWdodD0iMjAiIHg9IjQ2LjUiIHk9IjQwIiBmaWxsPSIjQkFCOEI5IiByeD0iNSIgcnk9IjUiIHRyYW5zZm9ybT0icm90YXRlKDE4MCA1MCA2NSkiLz48cmVjdCB3aWR0aD0iNyIgaGVpZ2h0PSIyMCIgeD0iNDYuNSIgeT0iNDAiIGZpbGw9IiNDMkMwQzEiIHJ4PSI1IiByeT0iNSIgdHJhbnNmb3JtPSJyb3RhdGUoLTE1MCA0NS45OCA2NSkiLz48cmVjdCB3aWR0aD0iNyIgaGVpZ2h0PSIyMCIgeD0iNDYuNSIgeT0iNDAiIGZpbGw9IiNDQkNCQ0IiIHJ4PSI1IiByeT0iNSIgdHJhbnNmb3JtPSJyb3RhdGUoLTEyMCA0MS4zNCA2NSkiLz48cmVjdCB3aWR0aD0iNyIgaGVpZ2h0PSIyMCIgeD0iNDYuNSIgeT0iNDAiIGZpbGw9IiNEMkQyRDIiIHJ4PSI1IiByeT0iNSIgdHJhbnNmb3JtPSJyb3RhdGUoLTkwIDM1IDY1KSIvPjxyZWN0IHdpZHRoPSI3IiBoZWlnaHQ9IjIwIiB4PSI0Ni41IiB5PSI0MCIgZmlsbD0iI0RBREFEQSIgcng9IjUiIHJ5PSI1IiB0cmFuc2Zvcm09InJvdGF0ZSgtNjAgMjQuMDIgNjUpIi8+PHJlY3Qgd2lkdGg9IjciIGhlaWdodD0iMjAiIHg9IjQ2LjUiIHk9IjQwIiBmaWxsPSIjRTJFMkUyIiByeD0iNSIgcnk9IjUiIHRyYW5zZm9ybT0icm90YXRlKC0zMCAtNS45OCA2NSkiLz48L3N2Zz4=) no-repeat',
        'background-size': '100%'
      },
      imageStyle: {
        margin: '6px auto',
        width: '40px',
        height: '40px',
        background: 'transparent no-repeat',
        'background-size': '100%'
      },
      textStyle: {
        margin: '0',
        'font-size': '16px'
      }
    };
  }
  return (0,createClass/* default */.A)(Toast, [{
    key: "create",
    value: function create() {
      var _this = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      var _type = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 'toast';
      var _a, _b;
      // style
      var _this$style = this.style,
        maskStyle = _this$style.maskStyle,
        toastStyle = _this$style.toastStyle,
        successStyle = _this$style.successStyle,
        errrorStyle = _this$style.errrorStyle,
        loadingStyle = _this$style.loadingStyle,
        imageStyle = _this$style.imageStyle,
        textStyle = _this$style.textStyle;
      // configuration
      var config = Object.assign(Object.assign(Object.assign({}, this.options), options), {
        _type: _type
      });
      // wrapper
      this.el = document.createElement('div');
      this.el.className = 'taro__toast';
      this.el.style.opacity = '0';
      this.el.style.transition = 'opacity 0.1s linear';
      this.el.ontouchmove = function (e) {
        e.stopPropagation();
        e.preventDefault();
      };
      // mask
      this.mask = document.createElement('div');
      this.mask.setAttribute('style', (0,utils/* inlineStyle */.Rq)(maskStyle));
      this.mask.style.display = config.mask ? 'block' : 'none';
      // icon
      this.icon = document.createElement('p');
      if (config.image) {
        this.icon.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, imageStyle), {
          'background-image': "url(".concat(config.image, ")")
        })));
      } else {
        var iconStyle = config.icon === 'loading' ? loadingStyle : config.icon === 'error' ? errrorStyle : successStyle;
        this.icon.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, iconStyle), config.icon === 'none' ? {
          display: 'none'
        } : {})));
      }
      // toast
      this.toast = document.createElement('div');
      this.toast.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, toastStyle), config.icon === 'none' ? {
        'min-height': '0',
        padding: '10px 15px'
      } : {})));
      // title
      this.title = document.createElement('p');
      this.title.setAttribute('style', (0,utils/* inlineStyle */.Rq)(textStyle));
      this.title.textContent = config.title;
      // result
      this.toast.appendChild(this.icon);
      this.toast.appendChild(this.title);
      this.el.appendChild(this.mask);
      this.el.appendChild(this.toast);
      // show immediately
      document.body.appendChild(this.el);
      setTimeout(function () {
        _this.el.style.opacity = '1';
      }, 0);
      this.type = config._type;
      // disappear after duration
      config.duration >= 0 && this.hide(config.duration, this.type);
      // Current.page不存在时说明路由还未挂载，此时需根据url来分配将要渲染的页面path
      this.currentPath = (_b = (_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path) !== null && _b !== void 0 ? _b : (0,utils/* getCurrentPath */.Ti)();
      return '';
    }
  }, {
    key: "show",
    value: function show() {
      var _this2 = this;
      var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
      var _type = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 'toast';
      var _a, _b;
      var config = Object.assign(Object.assign(Object.assign({}, this.options), options), {
        _type: _type
      });
      if (this.hideOpacityTimer) clearTimeout(this.hideOpacityTimer);
      if (this.hideDisplayTimer) clearTimeout(this.hideDisplayTimer);
      // title
      this.title.textContent = config.title || '';
      // mask
      this.mask.style.display = config.mask ? 'block' : 'none';
      // image
      var _this$style2 = this.style,
        toastStyle = _this$style2.toastStyle,
        successStyle = _this$style2.successStyle,
        errrorStyle = _this$style2.errrorStyle,
        loadingStyle = _this$style2.loadingStyle,
        imageStyle = _this$style2.imageStyle;
      if (config.image) {
        this.icon.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, imageStyle), {
          'background-image': "url(".concat(config.image, ")")
        })));
      } else {
        if (!config.image && config.icon) {
          var iconStyle = config.icon === 'loading' ? loadingStyle : config.icon === 'error' ? errrorStyle : successStyle;
          this.icon.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, iconStyle), config.icon === 'none' ? {
            display: 'none'
          } : {})));
        }
      }
      // toast
      this.toast.setAttribute('style', (0,utils/* inlineStyle */.Rq)(Object.assign(Object.assign({}, toastStyle), config.icon === 'none' ? {
        'min-height': '0',
        padding: '10px 15px'
      } : {})));
      // show
      this.el.style.display = 'block';
      setTimeout(function () {
        _this2.el.style.opacity = '1';
      }, 0);
      this.type = config._type;
      // disappear after duration
      config.duration >= 0 && this.hide(config.duration, this.type);
      // Current.page不存在时说明路由还未挂载，此时需根据url来分配将要渲染的页面path
      this.currentPath = (_b = (_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path) !== null && _b !== void 0 ? _b : (0,utils/* getCurrentPath */.Ti)();
      return '';
    }
  }, {
    key: "hide",
    value: function hide() {
      var _this3 = this;
      var duration = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 0;
      var type = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : '';
      if (type && type !== this.type) return;
      if (this.hideOpacityTimer) clearTimeout(this.hideOpacityTimer);
      if (this.hideDisplayTimer) clearTimeout(this.hideDisplayTimer);
      this.currentPath = null;
      this.hideOpacityTimer = setTimeout(function () {
        _this3.el.style.opacity = '0';
        _this3.hideDisplayTimer = setTimeout(function () {
          _this3.el.style.display = 'none';
        }, 100);
      }, duration);
    }
  }]);
}();

;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/interaction/index.js










// 交互
var interaction_status = 'default';
// inject necessary style
function init(doc) {
  if (interaction_status === 'ready') return;
  var taroStyle = doc.createElement('style');
  taroStyle.textContent = '@font-face{font-weight:normal;font-style:normal;font-family:"taro";src:url("data:application/x-font-ttf;charset=utf-8;base64, AAEAAAALAIAAAwAwR1NVQrD+s+0AAAE4AAAAQk9TLzJWs0t/AAABfAAAAFZjbWFwqVgGvgAAAeAAAAGGZ2x5Zph7qG0AAANwAAAAdGhlYWQRFoGhAAAA4AAAADZoaGVhCCsD7AAAALwAAAAkaG10eAg0AAAAAAHUAAAADGxvY2EADAA6AAADaAAAAAhtYXhwAQ4AJAAAARgAAAAgbmFtZYrphEEAAAPkAAACVXBvc3S3shtSAAAGPAAAADUAAQAAA+gAAABaA+gAAAAAA+gAAQAAAAAAAAAAAAAAAAAAAAMAAQAAAAEAAADih+FfDzz1AAsD6AAAAADXB57LAAAAANcHnssAAP/sA+gDOgAAAAgAAgAAAAAAAAABAAAAAwAYAAEAAAAAAAIAAAAKAAoAAAD/AAAAAAAAAAEAAAAKAB4ALAABREZMVAAIAAQAAAAAAAAAAQAAAAFsaWdhAAgAAAABAAAAAQAEAAQAAAABAAgAAQAGAAAAAQAAAAAAAQK8AZAABQAIAnoCvAAAAIwCegK8AAAB4AAxAQIAAAIABQMAAAAAAAAAAAAAAAAAAAAAAAAAAAAAUGZFZABAAHjqCAPoAAAAWgPoABQAAAABAAAAAAAAA+gAAABkAAAD6AAAAAAABQAAAAMAAAAsAAAABAAAAV4AAQAAAAAAWAADAAEAAAAsAAMACgAAAV4ABAAsAAAABgAEAAEAAgB46gj//wAAAHjqCP//AAAAAAABAAYABgAAAAEAAgAAAQYAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAADAAAAAAAKAAAAAAAAAACAAAAeAAAAHgAAAABAADqCAAA6ggAAAACAAAAAAAAAAwAOgABAAD/7AAyABQAAgAANzMVFB4UKAAAAAABAAAAAAO7AzoAFwAAEy4BPwE+AR8BFjY3ATYWFycWFAcBBiInPQoGBwUHGgzLDCELAh0LHwsNCgr9uQoeCgGzCyEOCw0HCZMJAQoBvgkCCg0LHQv9sQsKAAAAAAAAEgDeAAEAAAAAAAAAHQAAAAEAAAAAAAEABAAdAAEAAAAAAAIABwAhAAEAAAAAAAMABAAoAAEAAAAAAAQABAAsAAEAAAAAAAUACwAwAAEAAAAAAAYABAA7AAEAAAAAAAoAKwA/AAEAAAAAAAsAEwBqAAMAAQQJAAAAOgB9AAMAAQQJAAEACAC3AAMAAQQJAAIADgC/AAMAAQQJAAMACADNAAMAAQQJAAQACADVAAMAAQQJAAUAFgDdAAMAAQQJAAYACADzAAMAAQQJAAoAVgD7AAMAAQQJAAsAJgFRCiAgQ3JlYXRlZCBieSBmb250LWNhcnJpZXIKICB3ZXVpUmVndWxhcndldWl3ZXVpVmVyc2lvbiAxLjB3ZXVpR2VuZXJhdGVkIGJ5IHN2ZzJ0dGYgZnJvbSBGb250ZWxsbyBwcm9qZWN0Lmh0dHA6Ly9mb250ZWxsby5jb20ACgAgACAAQwByAGUAYQB0AGUAZAAgAGIAeQAgAGYAbwBuAHQALQBjAGEAcgByAGkAZQByAAoAIAAgAHcAZQB1AGkAUgBlAGcAdQBsAGEAcgB3AGUAdQBpAHcAZQB1AGkAVgBlAHIAcwBpAG8AbgAgADEALgAwAHcAZQB1AGkARwBlAG4AZQByAGEAdABlAGQAIABiAHkAIABzAHYAZwAyAHQAdABmACAAZgByAG8AbQAgAEYAbwBuAHQAZQBsAGwAbwAgAHAAcgBvAGoAZQBjAHQALgBoAHQAdABwADoALwAvAGYAbwBuAHQAZQBsAGwAbwAuAGMAbwBtAAAAAAIAAAAAAAAACgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAwECAQMBBAABeAd1bmlFQTA4AAAAAAA=") format("truetype");}@-webkit-keyframes taroLoading{0%{-webkit-transform:rotate3d(0, 0, 1, 0deg);}100%{-webkit-transform:rotate3d(0, 0, 1, 360deg);transform:rotate3d(0, 0, 1, 360deg);}}@keyframes taroLoading{0%{-webkit-transform:rotate3d(0, 0, 1, 0deg);}100%{-webkit-transform:rotate3d(0, 0, 1, 360deg);transform:rotate3d(0, 0, 1, 360deg);}}.taro-modal__foot:after {content: "";position: absolute;left: 0;top: 0;right: 0;height: 1px;border-top: 1px solid #D5D5D6;color: #D5D5D6;-webkit-transform-origin: 0 0;transform-origin: 0 0;-webkit-transform: scaleY(0.5);transform: scaleY(0.5);} .taro-model__btn:active {background-color: #EEEEEE}.taro-model__btn:not(:first-child):after {content: "";position: absolute;left: 0;top: 0;width: 1px;bottom: 0;border-left: 1px solid #D5D5D6;color: #D5D5D6;-webkit-transform-origin: 0 0;transform-origin: 0 0;-webkit-transform: scaleX(0.5);transform: scaleX(0.5);}.taro-actionsheet__cell:not(:last-child):after {content: "";position: absolute;left: 0;bottom: 0;right: 0;height: 1px;border-top: 1px solid #e5e5e5;color: #e5e5e5;-webkit-transform-origin: 0 0;transform-origin: 0 0;-webkit-transform: scaleY(0.5);transform: scaleY(0.5);}';
  doc.querySelector('head').appendChild(taroStyle);
  interaction_status = 'ready';
}
var toast = new Toast();
var modal = new Modal();
var actionSheet = new ActionSheet();
var showToast = function showToast() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {
    title: ''
  };
  init(document);
  options = Object.assign({
    title: '',
    icon: 'success',
    image: '',
    duration: 1500,
    mask: false
  }, options);
  var _options = options,
    success = _options.success,
    fail = _options.fail,
    complete = _options.complete;
  var handle = new handler/* MethodHandler */._({
    name: 'showToast',
    success: success,
    fail: fail,
    complete: complete
  });
  if (typeof options.title !== 'string') {
    return handle.fail({
      errMsg: (0,utils/* getParameterError */.m2)({
        para: 'title',
        correct: 'String',
        wrong: options.title
      })
    });
  }
  if (typeof options.duration !== 'number') {
    return handle.fail({
      errMsg: (0,utils/* getParameterError */.m2)({
        para: 'duration',
        correct: 'Number',
        wrong: options.duration
      })
    });
  }
  if (options.image && typeof options.image !== 'string') options.image = '';
  options.mask = !!options.mask;
  var errMsg = '';
  if (!toast.el) {
    errMsg = toast.create(options, 'toast');
  } else {
    errMsg = toast.show(options, 'toast');
  }
  return handle.success({
    errMsg: errMsg
  });
};
var hideToast = function hideToast() {
  var _ref = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {},
    _ref$noConflict = _ref.noConflict,
    noConflict = _ref$noConflict === void 0 ? false : _ref$noConflict,
    success = _ref.success,
    fail = _ref.fail,
    complete = _ref.complete;
  var handle = new handler/* MethodHandler */._({
    name: 'hideToast',
    success: success,
    fail: fail,
    complete: complete
  });
  if (!toast.el) return handle.success();
  toast.hide(0, noConflict ? 'toast' : '');
  return handle.success();
};
var showLoading = function showLoading() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {
    title: ''
  };
  init(document);
  options = Object.assign({
    title: '',
    mask: false
  }, options);
  var _options2 = options,
    success = _options2.success,
    fail = _options2.fail,
    complete = _options2.complete;
  var handle = new MethodHandler({
    name: 'showLoading',
    success: success,
    fail: fail,
    complete: complete
  });
  var config = {
    icon: 'loading',
    image: '',
    duration: -1
  };
  options = Object.assign({}, options, config);
  if (typeof options.title !== 'string') {
    return handle.fail({
      errMsg: getParameterError({
        para: 'title',
        correct: 'String',
        wrong: options.title
      })
    });
  }
  options.mask = !!options.mask;
  var errMsg = '';
  if (!toast.el) {
    errMsg = toast.create(options, 'loading');
  } else {
    errMsg = toast.show(options, 'loading');
  }
  return handle.success({
    errMsg: errMsg
  });
};
var hideLoading = function hideLoading() {
  var _ref2 = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {},
    _ref2$noConflict = _ref2.noConflict,
    noConflict = _ref2$noConflict === void 0 ? false : _ref2$noConflict,
    success = _ref2.success,
    fail = _ref2.fail,
    complete = _ref2.complete;
  var handle = new handler/* MethodHandler */._({
    name: 'hideLoading',
    success: success,
    fail: fail,
    complete: complete
  });
  if (!toast.el) return handle.success();
  toast.hide(0, noConflict ? 'loading' : '');
  return handle.success();
};
var showModal = function showModal() {
  for (var _len = arguments.length, args_1 = new Array(_len), _key = 0; _key < _len; _key++) {
    args_1[_key] = arguments[_key];
  }
  return (0,tslib_es6/* __awaiter */.sH)(void 0, [].concat(args_1), void 0, function () {
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
    return /*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee() {
      var _options3, success, fail, complete, handle, result, res;
      return (0,regenerator/* default */.A)().w(function (_context) {
        while (1) switch (_context.n) {
          case 0:
            init(document);
            options = Object.assign({
              title: '',
              content: '',
              showCancel: true,
              cancelText: '取消',
              cancelColor: '#000000',
              confirmText: '确定',
              confirmColor: '#3CC51F'
            }, options);
            _options3 = options, success = _options3.success, fail = _options3.fail, complete = _options3.complete;
            handle = new handler/* MethodHandler */._({
              name: 'showModal',
              success: success,
              fail: fail,
              complete: complete
            });
            if (!(typeof options.title !== 'string')) {
              _context.n = 1;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'title',
                correct: 'String',
                wrong: options.title
              })
            }));
          case 1:
            if (!(typeof options.content !== 'string')) {
              _context.n = 2;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'content',
                correct: 'String',
                wrong: options.content
              })
            }));
          case 2:
            if (!(typeof options.cancelText !== 'string')) {
              _context.n = 3;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'cancelText',
                correct: 'String',
                wrong: options.cancelText
              })
            }));
          case 3:
            if (!(options.cancelText.replace(/[\u0391-\uFFE5]/g, 'aa').length > 8)) {
              _context.n = 4;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: 'cancelText length should not larger then 4 Chinese characters'
            }));
          case 4:
            if (!(typeof options.confirmText !== 'string')) {
              _context.n = 5;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'confirmText',
                correct: 'String',
                wrong: options.confirmText
              })
            }));
          case 5:
            if (!(options.confirmText.replace(/[\u0391-\uFFE5]/g, 'aa').length > 8)) {
              _context.n = 6;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: 'confirmText length should not larger then 4 Chinese characters'
            }));
          case 6:
            if (!(typeof options.cancelColor !== 'string')) {
              _context.n = 7;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'cancelColor',
                correct: 'String',
                wrong: options.cancelColor
              })
            }));
          case 7:
            if (!(typeof options.confirmColor !== 'string')) {
              _context.n = 8;
              break;
            }
            return _context.a(2, handle.fail({
              errMsg: (0,utils/* getParameterError */.m2)({
                para: 'confirmColor',
                correct: 'String',
                wrong: options.confirmColor
              })
            }));
          case 8:
            options.showCancel = !!options.showCancel;
            result = '';
            if (modal.el) {
              _context.n = 10;
              break;
            }
            _context.n = 9;
            return modal.create(options);
          case 9:
            result = _context.v;
            _context.n = 12;
            break;
          case 10:
            _context.n = 11;
            return modal.show(options);
          case 11:
            result = _context.v;
          case 12:
            res = {
              cancel: !1,
              confirm: !1
            };
            res[result] = !0;
            return _context.a(2, handle.success(res));
        }
      }, _callee);
    })();
  });
};
function hideModal() {
  if (!modal.el) return;
  modal.hide();
}
var showActionSheet = function showActionSheet() {
  for (var _len2 = arguments.length, args_2 = new Array(_len2), _key2 = 0; _key2 < _len2; _key2++) {
    args_2[_key2] = arguments[_key2];
  }
  return __awaiter(void 0, [].concat(args_2), void 0, function () {
    var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {
      itemList: []
    };
    var methodName = arguments.length > 1 && arguments[1] !== undefined ? arguments[1] : 'showActionSheet';
    return /*#__PURE__*/_regenerator().m(function _callee2() {
      var _options4, success, fail, complete, handle, i, result;
      return _regenerator().w(function (_context2) {
        while (1) switch (_context2.n) {
          case 0:
            init(document);
            options = Object.assign({
              itemColor: '#000000',
              itemList: []
            }, options);
            _options4 = options, success = _options4.success, fail = _options4.fail, complete = _options4.complete;
            handle = new MethodHandler({
              name: methodName,
              success: success,
              fail: fail,
              complete: complete
            }); // list item String
            if (Array.isArray(options.itemList)) {
              _context2.n = 1;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: getParameterError({
                para: 'itemList',
                correct: 'Array',
                wrong: options.itemList
              })
            }));
          case 1:
            if (!(options.itemList.length < 1)) {
              _context2.n = 2;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: 'parameter error: parameter.itemList should have at least 1 item'
            }));
          case 2:
            if (!(options.itemList.length > 6)) {
              _context2.n = 3;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: 'parameter error: parameter.itemList should not be large than 6'
            }));
          case 3:
            i = 0;
          case 4:
            if (!(i < options.itemList.length)) {
              _context2.n = 6;
              break;
            }
            if (!(typeof options.itemList[i] !== 'string')) {
              _context2.n = 5;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: getParameterError({
                para: "itemList[".concat(i, "]"),
                correct: 'String',
                wrong: options.itemList[i]
              })
            }));
          case 5:
            i++;
            _context2.n = 4;
            break;
          case 6:
            if (!(typeof options.itemColor !== 'string')) {
              _context2.n = 7;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: getParameterError({
                para: 'itemColor',
                correct: 'String',
                wrong: options.itemColor
              })
            }));
          case 7:
            result = '';
            if (actionSheet.el) {
              _context2.n = 9;
              break;
            }
            _context2.n = 8;
            return actionSheet.create(options);
          case 8:
            result = _context2.v;
            _context2.n = 11;
            break;
          case 9:
            _context2.n = 10;
            return actionSheet.show(options);
          case 10:
            result = _context2.v;
          case 11:
            if (!(typeof result === 'string')) {
              _context2.n = 12;
              break;
            }
            return _context2.a(2, handle.fail({
              errMsg: result
            }));
          case 12:
            return _context2.a(2, handle.success({
              tapIndex: result
            }));
          case 13:
            return _context2.a(2);
        }
      }, _callee2);
    })();
  });
};
dist/* default */.A.eventCenter.on('__afterTaroRouterChange', function () {
  var _a, _b;
  if (toast.currentPath && toast.currentPath !== ((_a = current/* Current */.E.page) === null || _a === void 0 ? void 0 : _a.path)) {
    hideToast();
    hideLoading();
  }
  if (modal.currentPath && modal.currentPath !== ((_b = current/* Current */.E.page) === null || _b === void 0 ? void 0 : _b.path)) {
    hideModal();
  }
});
var enableAlertBeforeUnload = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('enableAlertBeforeUnload')));
var disableAlertBeforeUnload = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('disableAlertBeforeUnload')));


/***/ }),

/***/ 1329:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  A: function() { return /* binding */ components_DoctorCard; }
});

// EXTERNAL MODULE: ./node_modules/react/index.js
var react = __webpack_require__(6540);
// EXTERNAL MODULE: ./node_modules/@tarojs/components/lib/react/components.js + 14 modules
var components = __webpack_require__(4639);
// EXTERNAL MODULE: ./src/utils/format.ts
var format = __webpack_require__(9501);
;// CONCATENATED MODULE: ./src/components/DoctorCard/index.module.scss
// extracted by mini-css-extract-plugin
/* harmony default export */ var index_module = ({"card":"index-module__card___bG4rM","avatar":"index-module__avatar___gQCNy","initial":"index-module__initial___cDf8P","info":"index-module__info___TKBI6","nameRow":"index-module__nameRow___fElyk","name":"index-module__name___rL5hO","title":"index-module__title___m4ypJ","specialty":"index-module__specialty___vTjqA","schedule":"index-module__schedule___ZkMej","action":"index-module__action___REU8d","actionText":"index-module__actionText___f689G"});
// EXTERNAL MODULE: ./node_modules/react/jsx-runtime.js
var jsx_runtime = __webpack_require__(4848);
;// CONCATENATED MODULE: ./src/components/DoctorCard/index.tsx





var DoctorCard = function DoctorCard(_ref) {
  var doctor = _ref.doctor,
    _onClick = _ref.onClick;
  return /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
    className: index_module.card,
    onClick: function onClick() {
      return _onClick && _onClick(doctor);
    },
    children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
      className: index_module.avatar,
      children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.initial,
        children: doctor.name.slice(0, 1)
      })
    }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
      className: index_module.info,
      children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
        className: index_module.nameRow,
        children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
          className: index_module.name,
          children: doctor.name
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
          className: index_module.title,
          children: doctor.title
        })]
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.specialty,
        children: doctor.specialty
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.schedule,
        children: (0,format/* weekdayText */.uP)(doctor.scheduleDays)
      })]
    }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
      className: index_module.action,
      children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.actionText,
        children: "\u9884\u7EA6"
      })
    })]
  });
};
_c = DoctorCard;
/* harmony default export */ var components_DoctorCard = (DoctorCard);
var _c;
$RefreshReg$(_c, "DoctorCard");

/***/ }),

/***/ 3187:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  A: function() { return /* binding */ components_SectionTitle; }
});

// EXTERNAL MODULE: ./node_modules/react/index.js
var react = __webpack_require__(6540);
// EXTERNAL MODULE: ./node_modules/@tarojs/components/lib/react/components.js + 14 modules
var components = __webpack_require__(4639);
;// CONCATENATED MODULE: ./src/components/SectionTitle/index.module.scss
// extracted by mini-css-extract-plugin
/* harmony default export */ var index_module = ({"row":"index-module__row___qLyjs","left":"index-module__left___bJMAm","bar":"index-module__bar___WH7v6","title":"index-module__title___JRq37","extra":"index-module__extra____JTDj"});
// EXTERNAL MODULE: ./node_modules/react/jsx-runtime.js
var jsx_runtime = __webpack_require__(4848);
;// CONCATENATED MODULE: ./src/components/SectionTitle/index.tsx




var SectionTitle = function SectionTitle(_ref) {
  var title = _ref.title,
    extra = _ref.extra,
    onExtra = _ref.onExtra;
  return /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
    className: index_module.row,
    children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
      className: index_module.left,
      children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
        className: index_module.bar
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.title,
        children: title
      })]
    }), extra ? /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
      className: index_module.extra,
      onClick: onExtra,
      children: extra
    }) : null]
  });
};
_c = SectionTitle;
/* harmony default export */ var components_SectionTitle = (SectionTitle);
var _c;
$RefreshReg$(_c, "SectionTitle");

/***/ }),

/***/ 9913:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   MU: function() { return /* binding */ mockCancelStaffAppointment; },
/* harmony export */   Pe: function() { return /* binding */ mock; },
/* harmony export */   t2: function() { return /* binding */ mockStaffAppointments; },
/* harmony export */   wd: function() { return /* binding */ mockStoreInfo; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_5__ = __webpack_require__(6769);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__ = __webpack_require__(1212);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__ = __webpack_require__(467);
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(2284);
/* harmony import */ var _tarojs_taro__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9101);
/* harmony import */ var _utils_id__WEBPACK_IMPORTED_MODULE_2__ = __webpack_require__(3591);







/**
 * H5 预览与无后端环境下的本地模拟实现。
 * 小程序（weapp）下不会走到这里，全部请求真实后端。
 * 数据落在本地缓存中，保证跨页面操作（登录 → 预约 → 我的预约）状态连贯。
 */

var STATE_KEY = 'mock_patient_state_v2';
var STORES = [{
  id: 1001,
  name: '齿语口腔（国贸店）',
  address: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
  businessHours: '每天 09:00–18:00，节假日 10:00–16:00',
  parking: '楼下地库 B2，就诊可领 2 小时免费停车券',
  publicPhone: '010-88880001'
}, {
  id: 1002,
  name: '齿语口腔（望京店）',
  address: '望京街 10 号院 3 号楼 1 层，地铁 14 号线望京站 A 口',
  businessHours: '每天 09:30–19:00，周日休息',
  parking: '商场地下停车场，消费满 200 免 3 小时',
  publicPhone: '010-88880002'
}, {
  id: 1003,
  name: '康乐齿科（三里屯店）',
  address: '三里屯路 19 号院 5 号楼底商',
  businessHours: '每天 09:00–17:30',
  parking: '路边停车位，工作日较紧张',
  publicPhone: '010-88880003'
}];
var SERVICES = {
  1001: [{
    id: 2001,
    name: '韩国进口种植牙',
    category: '种植',
    priceMin: 6800,
    priceMax: 9800,
    priceUnit: '颗'
  }, {
    id: 2002,
    name: '瑞典诺贝尔种植牙',
    category: '种植',
    priceMin: 12800,
    priceMax: 16800,
    priceUnit: '颗'
  }, {
    id: 2003,
    name: '隐形正畸初诊',
    category: '正畸',
    priceMin: 1200,
    priceMax: 1500,
    priceUnit: '次'
  }, {
    id: 2004,
    name: '超声波洁牙',
    category: '牙周',
    priceMin: 298,
    priceMax: 398,
    priceUnit: '次'
  }, {
    id: 2005,
    name: '儿童涂氟',
    category: '儿童',
    priceMin: 180,
    priceMax: 260,
    priceUnit: '次'
  }, {
    id: 2006,
    name: '全瓷冠修复',
    category: '修复',
    priceMin: 2600,
    priceMax: 4200,
    priceUnit: '颗'
  }, {
    id: 2007,
    name: '根管治疗',
    category: '牙周',
    priceMin: 1200,
    priceMax: 2200,
    priceUnit: '颗'
  }, {
    id: 2008,
    name: '智齿拔除',
    category: '外科',
    priceMin: 800,
    priceMax: 1500,
    priceUnit: '颗'
  }, {
    id: 2009,
    name: '牙齿美白',
    category: '美容',
    priceMin: 1980,
    priceMax: 2980,
    priceUnit: '次'
  }, {
    id: 2010,
    name: '儿童窝沟封闭',
    category: '儿童',
    priceMin: 150,
    priceMax: 220,
    priceUnit: '颗'
  }],
  1002: [{
    id: 2101,
    name: '韩国进口种植牙',
    category: '种植',
    priceMin: 7200,
    priceMax: 10200,
    priceUnit: '颗'
  }, {
    id: 2102,
    name: '超声波洁牙',
    category: '牙周',
    priceMin: 318,
    priceMax: 428,
    priceUnit: '次'
  }, {
    id: 2103,
    name: '全瓷冠修复',
    category: '修复',
    priceMin: 2800,
    priceMax: 4500,
    priceUnit: '颗'
  }, {
    id: 2104,
    name: '儿童涂氟',
    category: '儿童',
    priceMin: 200,
    priceMax: 280,
    priceUnit: '次'
  }],
  1003: [{
    id: 2201,
    name: '韩国进口种植牙',
    category: '种植',
    priceMin: 6500,
    priceMax: 9000,
    priceUnit: '颗'
  }, {
    id: 2202,
    name: '超声波洁牙',
    category: '牙周',
    priceMin: 268,
    priceMax: 368,
    priceUnit: '次'
  }, {
    id: 2203,
    name: '智齿拔除',
    category: '外科',
    priceMin: 700,
    priceMax: 1300,
    priceUnit: '颗'
  }]
};
var DOCTORS = {
  1001: [{
    id: 3001,
    name: '李主任',
    title: '主任医师',
    specialty: '种植修复',
    scheduleDays: '1,2,3,4,5',
    scheduleSlots: '09:00,10:00,11:00,14:00,15:00,16:00'
  }, {
    id: 3002,
    name: '陈医生',
    title: '主治医师',
    specialty: '牙周治疗',
    scheduleDays: '1,3,5,6',
    scheduleSlots: '09:00,10:00,14:00,15:00,16:00'
  }, {
    id: 3003,
    name: '周医生',
    title: '副主任医师',
    specialty: '隐形正畸',
    scheduleDays: '2,4,6',
    scheduleSlots: '10:00,11:00,14:00,15:00'
  }, {
    id: 3004,
    name: '吴医生',
    title: '主治医师',
    specialty: '儿童口腔',
    scheduleDays: '1,2,3,4,5,6',
    scheduleSlots: '09:00,10:00,11:00,14:00,15:00'
  }],
  1002: [{
    id: 3101,
    name: '赵医生',
    title: '主治医师',
    specialty: '综合治疗',
    scheduleDays: '1,2,3,4,5,6',
    scheduleSlots: '09:30,10:30,14:00,15:00,16:00'
  }, {
    id: 3102,
    name: '孙医生',
    title: '副主任医师',
    specialty: '种植修复',
    scheduleDays: '1,3,5',
    scheduleSlots: '09:30,10:30,14:00,15:00'
  }],
  1003: [{
    id: 3201,
    name: '钱医生',
    title: '主治医师',
    specialty: '综合治疗',
    scheduleDays: '1,2,3,4,5',
    scheduleSlots: '09:00,10:00,14:00,15:00,16:00'
  }]
};
function iso(offset) {
  var d = new Date();
  d.setDate(d.getDate() + offset);
  var m = "".concat(d.getMonth() + 1).padStart(2, '0');
  var day = "".concat(d.getDate()).padStart(2, '0');
  return "".concat(d.getFullYear(), "-").concat(m, "-").concat(day);
}
function seed() {
  return {
    profile: null,
    seq: 1200,
    appointments: [{
      id: 1001,
      storeId: 1001,
      storeName: '齿语口腔（国贸店）',
      doctorName: '李主任',
      serviceName: '超声波洁牙',
      date: iso(0),
      time: '10:00',
      status: 'CONFIRMED',
      createdAt: new Date().toISOString()
    }, {
      id: 1002,
      storeId: 1001,
      storeName: '齿语口腔（国贸店）',
      doctorName: '陈医生',
      serviceName: '根管治疗',
      date: iso(2),
      time: '15:00',
      status: 'CONFIRMED',
      createdAt: new Date().toISOString()
    }]
  };
}
function load() {
  var raw = (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .getStorageSync */ .JF)(STATE_KEY);
  if (raw && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(raw) === 'object' && Array.isArray(raw.appointments)) {
    return raw;
  }
  var initial = seed();
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(STATE_KEY, initial);
  return initial;
}
function save(state) {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(STATE_KEY, state);
}
function delay(value) {
  return new Promise(function (resolve) {
    setTimeout(function () {
      return resolve(value);
    }, 180);
  });
}
function findStore(storeId) {
  return STORES.find(function (s) {
    return (0,_utils_id__WEBPACK_IMPORTED_MODULE_2__/* .sameId */ .s)(s.id, storeId);
  });
}
function findDoctor(storeId, doctorId) {
  // mock 内 ID 都是小整数，索引回退到数字是安全的
  return (DOCTORS[Number(storeId)] || []).find(function (d) {
    return (0,_utils_id__WEBPACK_IMPORTED_MODULE_2__/* .sameId */ .s)(d.id, doctorId);
  });
}
function findService(storeId, serviceId) {
  if (!serviceId) {
    return undefined;
  }
  return (SERVICES[Number(storeId)] || []).find(function (s) {
    return (0,_utils_id__WEBPACK_IMPORTED_MODULE_2__/* .sameId */ .s)(s.id, serviceId);
  });
}
function slotList(storeId, doctorId, date, state) {
  var doctor = findDoctor(storeId, doctorId);
  if (!doctor) {
    return [];
  }
  var isoWeekday = new Date("".concat(date, "T00:00:00")).getDay() || 7;
  var days = doctor.scheduleDays.split(',').map(Number);
  if (days.length && !days.includes(isoWeekday)) {
    return [];
  }
  var taken = state.appointments.filter(function (a) {
    return a.date === date && a.doctorName === doctor.name && a.status === 'CONFIRMED';
  }).map(function (a) {
    return a.time;
  });
  return doctor.scheduleSlots.split(',').map(function (s) {
    return s.trim();
  }).filter(function (s) {
    return s && !taken.includes(s);
  });
}
var mock = {
  login: function login(payload) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee() {
      var state;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context) {
        while (1) switch (_context.n) {
          case 0:
            state = load();
            if (!state.profile) {
              state.profile = {
                id: 1,
                nickname: payload.nickname || '微信用户',
                avatarUrl: payload.avatarUrl || '',
                phoneMasked: '',
                phoneBound: false
              };
              save(state);
            }
            return _context.a(2, delay({
              token: 'mock-patient-token',
              expiresIn: 28800,
              patient: state.profile
            }));
        }
      }, _callee);
    }))();
  },
  me: function me() {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee2() {
      var state;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context2) {
        while (1) switch (_context2.n) {
          case 0:
            state = load();
            if (state.profile) {
              _context2.n = 1;
              break;
            }
            throw new Error('请先登录');
          case 1:
            return _context2.a(2, delay(state.profile));
        }
      }, _callee2);
    }))();
  },
  bindPhone: function bindPhone(payload) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee3() {
      var state, phone;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context3) {
        while (1) switch (_context3.n) {
          case 0:
            state = load();
            if (state.profile) {
              _context3.n = 1;
              break;
            }
            throw new Error('请先登录');
          case 1:
            phone = (payload.phone || '13800138000').replace(/[\s-]/g, '');
            if (/^1[3-9]\d{9}$/.test(phone)) {
              _context3.n = 2;
              break;
            }
            throw new Error('手机号格式不正确');
          case 2:
            state.profile.phoneMasked = "".concat(phone.slice(0, 3), "****").concat(phone.slice(7));
            state.profile.phoneBound = true;
            save(state);
            return _context3.a(2, delay(state.profile));
        }
      }, _callee3);
    }))();
  },
  listStores: function listStores() {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee4() {
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context4) {
        while (1) switch (_context4.n) {
          case 0:
            return _context4.a(2, delay(STORES));
        }
      }, _callee4);
    }))();
  },
  storeOverview: function storeOverview(storeId) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee5() {
      var store;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context5) {
        while (1) switch (_context5.n) {
          case 0:
            store = findStore(storeId);
            if (store) {
              _context5.n = 1;
              break;
            }
            throw new Error('门店不存在');
          case 1:
            return _context5.a(2, delay({
              store: store,
              services: SERVICES[Number(storeId)] || [],
              doctors: DOCTORS[Number(storeId)] || []
            }));
        }
      }, _callee5);
    }))();
  },
  slots: function slots(storeId, doctorId, date) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee6() {
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context6) {
        while (1) switch (_context6.n) {
          case 0:
            return _context6.a(2, delay(slotList(storeId, doctorId, date, load())));
        }
      }, _callee6);
    }))();
  },
  book: function book(payload) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee7() {
      var _findService;
      var state, store, doctor, free, existed, view;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context7) {
        while (1) switch (_context7.n) {
          case 0:
            state = load();
            if (!(!state.profile || !state.profile.phoneBound)) {
              _context7.n = 1;
              break;
            }
            throw new Error('请先绑定手机号再预约');
          case 1:
            store = findStore(payload.storeId);
            doctor = findDoctor(payload.storeId, payload.doctorId);
            if (!(!store || !doctor)) {
              _context7.n = 2;
              break;
            }
            throw new Error('医生信息不存在');
          case 2:
            free = slotList(payload.storeId, payload.doctorId, payload.date, state);
            if (free.includes(payload.time)) {
              _context7.n = 3;
              break;
            }
            throw new Error('这个时间刚被约走了');
          case 3:
            existed = state.appointments.find(function (a) {
              return a.date === payload.date && a.time === payload.time && a.doctorName === doctor.name && a.storeId === payload.storeId;
            });
            if (!existed) {
              _context7.n = 4;
              break;
            }
            return _context7.a(2, delay(existed));
          case 4:
            state.seq += 1;
            view = {
              id: state.seq,
              storeId: store.id,
              storeName: store.name,
              doctorName: doctor.name,
              serviceName: ((_findService = findService(payload.storeId, payload.serviceItemId)) === null || _findService === void 0 ? void 0 : _findService.name) || '到店咨询',
              date: payload.date,
              time: payload.time,
              status: 'CONFIRMED',
              createdAt: new Date().toISOString()
            };
            state.appointments.unshift(view);
            save(state);
            return _context7.a(2, delay(view));
        }
      }, _callee7);
    }))();
  },
  myAppointments: function myAppointments() {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee8() {
      var state;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context8) {
        while (1) switch (_context8.n) {
          case 0:
            state = load();
            return _context8.a(2, delay((0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_toConsumableArray_js__WEBPACK_IMPORTED_MODULE_5__/* ["default"] */ .A)(state.appointments).sort(function (a, b) {
              return "".concat(b.date).concat(b.time).localeCompare("".concat(a.date).concat(a.time));
            })));
        }
      }, _callee8);
    }))();
  },
  cancelAppointment: function cancelAppointment(id) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee9() {
      var state, target;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context9) {
        while (1) switch (_context9.n) {
          case 0:
            state = load();
            target = state.appointments.find(function (a) {
              return (0,_utils_id__WEBPACK_IMPORTED_MODULE_2__/* .sameId */ .s)(a.id, id);
            });
            if (target) {
              _context9.n = 1;
              break;
            }
            throw new Error('预约不存在');
          case 1:
            target.status = 'CANCELLED';
            save(state);
            return _context9.a(2, delay(undefined));
        }
      }, _callee9);
    }))();
  },
  chatOpen: function chatOpen(storeId) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee0() {
      var store;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context0) {
        while (1) switch (_context0.n) {
          case 0:
            store = findStore(storeId);
            return _context0.a(2, delay({
              sessionId: Math.floor(Date.now() / 1000) % 100000,
              reply: "\u60A8\u597D\uFF0C\u6211\u662F".concat(store ? store.name : '齿语口腔', "\u7684\u667A\u80FD\u52A9\u624B\u3002\u53EF\u4EE5\u95EE\u6211\u4EF7\u683C\u3001\u533B\u751F\u6392\u73ED\u3001\u5730\u5740\uFF0C\u4E5F\u53EF\u4EE5\u76F4\u63A5\u8BF4\u300C\u6211\u60F3\u9884\u7EA6\u6D17\u7259\u300D\u3002"),
              intent: 'GREETING',
              state: 'INTENT_DETECT',
              slots: {},
              appointmentId: null,
              needTransfer: false,
              source: 'RULE'
            }));
        }
      }, _callee0);
    }))();
  },
  chatTurn: function chatTurn(_sessionId, storeId, text) {
    return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_asyncToGenerator_js__WEBPACK_IMPORTED_MODULE_3__/* ["default"] */ .A)(/*#__PURE__*/(0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().m(function _callee1() {
      var store, reply, needTransfer;
      return (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_regenerator_js__WEBPACK_IMPORTED_MODULE_4__/* ["default"] */ .A)().w(function (_context1) {
        while (1) switch (_context1.n) {
          case 0:
            store = findStore(storeId);
            reply = '我没太听清，您可以问我「种植牙多少钱」「你们在哪」「我想约周三洗牙」。';
            needTransfer = false;
            if (/转人工|人工|前台/.test(text)) {
              reply = '好的，已为您转接前台同事，稍后会有工作人员联系您。';
              needTransfer = true;
            } else if (/多少钱|价格|费用/.test(text)) {
              reply = '我们韩国进口种植牙 6800–9800 元/颗，超声波洁牙 298–398 元/次。具体方案需要医生面诊后确定。';
            } else if (/地址|在哪|怎么走|停车/.test(text)) {
              reply = store ? "\u95E8\u5E97\u5730\u5740\uFF1A".concat(store.address, "\u3002\u505C\u8F66\uFF1A").concat(store.parking, "\u3002") : '门店信息暂时查询不到，建议转人工确认。';
            } else if (/预约|约|挂号/.test(text)) {
              reply = '好的，您可以在「预约」页选择门店、医生和时间，几步就能完成。需要我帮您介绍医生吗？';
            } else if (/医生|排班|出诊/.test(text)) {
              reply = '国贸店有李主任（种植修复）、陈医生（牙周）、周医生（正畸）、吴医生（儿童口腔），可按医生查看号源。';
            }
            return _context1.a(2, delay({
              sessionId: _sessionId,
              reply: reply,
              intent: 'UNKNOWN',
              state: 'INTENT_DETECT',
              slots: {},
              appointmentId: null,
              needTransfer: needTransfer,
              source: 'RULE'
            }));
        }
      }, _callee1);
    }))();
  }
};

// ==================== 门店员工端 mock ====================

function mockStaffAppointments(date) {
  var state = load();
  return state.appointments.filter(function (a) {
    return a.date === date && a.storeId === 1001;
  }).map(function (a, index) {
    var doctor = (DOCTORS[1001] || []).find(function (d) {
      return d.name === a.doctorName;
    });
    return {
      id: a.id,
      patientName: '到店患者',
      patientPhoneMasked: '138****0000',
      doctorId: doctor ? doctor.id : 0,
      doctorName: a.doctorName,
      serviceName: a.serviceName,
      appointDate: a.date,
      appointTime: a.time,
      status: a.status,
      notified: index === 0 ? 0 : 1
    };
  });
}
function mockCancelStaffAppointment(id) {
  var state = load();
  var target = state.appointments.find(function (a) {
    return (0,_utils_id__WEBPACK_IMPORTED_MODULE_2__/* .sameId */ .s)(a.id, id);
  });
  if (target) {
    target.status = 'CANCELLED';
    save(state);
  }
}
function mockStoreInfo(storeId) {
  return findStore(storeId);
}

/***/ }),

/***/ 39:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
// ESM COMPAT FLAG
__webpack_require__.r(__webpack_exports__);

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  "default": function() { return /* binding */ home; }
});

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/regenerator.js + 1 modules
var regenerator = __webpack_require__(1212);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/asyncToGenerator.js
var asyncToGenerator = __webpack_require__(467);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/slicedToArray.js + 2 modules
var slicedToArray = __webpack_require__(9831);
// EXTERNAL MODULE: ./node_modules/react/index.js
var react = __webpack_require__(6540);
// EXTERNAL MODULE: ./node_modules/@tarojs/components/lib/react/components.js + 14 modules
var components = __webpack_require__(4639);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/taro.js + 4 modules
var taro = __webpack_require__(3699);
// EXTERNAL MODULE: ./node_modules/@tarojs/runtime/dist/emitter/emitter.js
var emitter = __webpack_require__(4671);
;// CONCATENATED MODULE: ./node_modules/@tarojs/router/dist/utils/navigate.js

var isWeixin = function isWeixin() {
  return !!navigator.userAgent.match(/\bMicroMessenger\b/ig);
};
var isDingTalk = function isDingTalk() {
  return !!navigator.userAgent.match(/\bDingTalk\b/ig);
};
var preTitle = document.title;
var isLoadDdEntry = false;
function setMpaTitle(title) {
  if (preTitle === title) return;
  document.title = title;
  preTitle = title;
  if (false) { var setDingTitle; }
}
function setTitle(title) {
  emitter/* eventCenter */.k.trigger('__taroH5SetNavigationBarTitle', title);
}
function navigate_setNavigationBarStyle(option) {
  eventCenter.trigger('__taroH5setNavigationBarColor', option);
}
function navigate_setNavigationBarLoading(loading) {
  eventCenter.trigger('__taroH5setNavigationBarLoading', loading);
}

// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/index.js
var utils = __webpack_require__(9806);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/handler.js
var handler = __webpack_require__(194);
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/navigation-bar/index.js




// 导航栏
/**
 * 展示导航栏 loading 状态
*/
function showNavigationBarLoading() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  var success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'showNavigationBarLoading',
    success: success,
    fail: fail,
    complete: complete
  });
  setNavigationBarLoading(true);
  return handle.success();
}
function setNavigationBarTitle(options) {
  // options must be an Object
  var isObject = (0,utils/* shouldBeObject */._S)(options);
  if (!isObject.flag) {
    var res = {
      errMsg: "setNavigationBarTitle:fail ".concat(isObject.msg)
    };
    console.error(res.errMsg);
    return Promise.reject(res);
  }
  var title = options.title,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new handler/* MethodHandler */._({
    name: 'setNavigationBarTitle',
    success: success,
    fail: fail,
    complete: complete
  });
  if (!title || typeof title !== 'string') {
    return handle.fail({
      errMsg: (0,utils/* getParameterError */.m2)({
        para: 'title',
        correct: 'String',
        wrong: title
      })
    });
  }
  setTitle(title);
  return handle.success();
}
/**
 * 设置页面导航条颜色
 */
var setNavigationBarColor = function setNavigationBarColor(options) {
  var backgroundColor = options.backgroundColor,
    frontColor = options.frontColor,
    success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'setNavigationBarColor',
    success: success,
    fail: fail,
    complete: complete
  });
  var meta = document.createElement('meta');
  meta.setAttribute('name', 'theme-color');
  meta.setAttribute('content', backgroundColor);
  document.head.appendChild(meta);
  setNavigationBarStyle({
    frontColor: frontColor,
    backgroundColor: backgroundColor
  });
  return handle.success();
};
/**
 * 隐藏导航栏 loading 状态
*/
function hideNavigationBarLoading() {
  var options = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : {};
  var success = options.success,
    fail = options.fail,
    complete = options.complete;
  var handle = new MethodHandler({
    name: 'hideNavigationBarLoading',
    success: success,
    fail: fail,
    complete: complete
  });
  setNavigationBarLoading(false);
  return handle.success();
}
var hideHomeButton = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('hideHomeButton')));

// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/ui/interaction/index.js + 3 modules
var interaction = __webpack_require__(9958);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/device/phone.js
var device_phone = __webpack_require__(7842);
// EXTERNAL MODULE: ./src/components/DoctorCard/index.tsx + 1 modules
var DoctorCard = __webpack_require__(1329);
// EXTERNAL MODULE: ./src/components/SectionTitle/index.tsx + 1 modules
var SectionTitle = __webpack_require__(3187);
// EXTERNAL MODULE: ./src/services/api.ts + 2 modules
var api = __webpack_require__(8936);
// EXTERNAL MODULE: ./src/services/storage.ts
var storage = __webpack_require__(9458);
// EXTERNAL MODULE: ./src/utils/format.ts
var format = __webpack_require__(9501);
;// CONCATENATED MODULE: ./src/pages/home/index.module.scss
// extracted by mini-css-extract-plugin
/* harmony default export */ var index_module = ({"page":"index-module__page___QaRYa","header":"index-module__header___G9sSu","hello":"index-module__hello___z6BHV","brand":"index-module__brand___yRjcY","slogan":"index-module__slogan___QxOr6","headerOrb":"index-module__headerOrb___jRc0U","body":"index-module__body___X8eZf","storeScroll":"index-module__storeScroll___q2wQs","storeRow":"index-module__storeRow___SP0x2","storeChip":"index-module__storeChip___gr2Me","storeChipActive":"index-module__storeChipActive___Mn0u1","storeChipText":"index-module__storeChipText___It8YM","defaultCard":"index-module__defaultCard___Fz2oB","defaultTitle":"index-module__defaultTitle___C5LhU","defaultDesc":"index-module__defaultDesc___dGnoc","defaultStoreList":"index-module__defaultStoreList___dguAC","defaultStoreItem":"index-module__defaultStoreItem___yXFEQ","defaultStoreInfo":"index-module__defaultStoreInfo___NwrUZ","defaultStoreName":"index-module__defaultStoreName___ptnek","defaultStoreText":"index-module__defaultStoreText___jT1a7","defaultStoreAction":"index-module__defaultStoreAction___aVs3u","quickRow":"index-module__quickRow___NEED_","quickCard":"index-module__quickCard___li4GY","quickCardAlt":"index-module__quickCardAlt___b7L5G","quickIcon":"index-module__quickIcon___LuDMA","quickIconAlt":"index-module__quickIconAlt___TR4aN","quickIconText":"index-module__quickIconText___KzMpG","quickIconTextAlt":"index-module__quickIconTextAlt___c7feF","quickInfo":"index-module__quickInfo___RiIgn","quickTitle":"index-module__quickTitle___kVVKw","quickDesc":"index-module__quickDesc___fhhon","marketingCard":"index-module__marketingCard___icuCp","marketingMain":"index-module__marketingMain___fmxFY","marketingTag":"index-module__marketingTag___viVYm","marketingTitle":"index-module__marketingTitle___Mhtpz","marketingDesc":"index-module__marketingDesc___tjZO4","marketingCta":"index-module__marketingCta___c7ZDX","marketingCtaText":"index-module__marketingCtaText___E9U64","marketingRow":"index-module__marketingRow___FDNLU","marketingMini":"index-module__marketingMini___hLpxb","marketingMiniTitle":"index-module__marketingMiniTitle___YTbjT","marketingMiniDesc":"index-module__marketingMiniDesc___tiVJ_","loading":"index-module__loading___U4Bt2","loadingText":"index-module__loadingText___Npe_c","serviceGrid":"index-module__serviceGrid___w2UUq","serviceCard":"index-module__serviceCard___pNe7p","serviceHead":"index-module__serviceHead___CmLeU","serviceName":"index-module__serviceName___Ekkux","serviceTag":"index-module__serviceTag___KKiby","servicePrice":"index-module__servicePrice___FpgO8","storeCard":"index-module__storeCard___Zjl7q","storeName":"index-module__storeName___V7b9D","infoRow":"index-module__infoRow___RDrrf","infoLabel":"index-module__infoLabel___nJjKj","infoValue":"index-module__infoValue___wZ3ay","phoneRow":"index-module__phoneRow___sR5e6","phoneLabel":"index-module__phoneLabel___Xk6ds","phoneValue":"index-module__phoneValue___Ylj89"});
// EXTERNAL MODULE: ./src/utils/id.ts
var utils_id = __webpack_require__(3591);
// EXTERNAL MODULE: ./node_modules/react/jsx-runtime.js
var jsx_runtime = __webpack_require__(4848);
;// CONCATENATED MODULE: ./src/pages/home/index.tsx



var _s = $RefreshSig$();











function entryStoreId(options) {
  if (options.storeId && options.storeId.trim()) {
    return options.storeId.trim();
  }
  var scene = options.scene;
  if (!scene) {
    return 0;
  }
  try {
    var decoded = decodeURIComponent(scene);
    var matched = decoded.match(/(?:^|[&,?])storeId=([^&,?]+)/);
    if (matched) {
      return matched[1];
    }
    return /^\d+$/.test(decoded) ? decoded : 0;
  } catch (e) {
    console.warn('[Home] 无法解析小程序码 scene', scene, e);
    return 0;
  }
}

/**
 * 入口推荐短码。带 refCode 的小程序码 scene 只有 r=短码（微信 scene 上限 32 字符，
 * 放不下 19 位门店 ID），门店由服务端反查；分享卡片则直接把 r 放在页面 query 里。
 */
function entryRefCode(options) {
  var direct = options.r || options.ref;
  if (direct && direct.trim()) {
    return direct.trim();
  }
  var scene = options.scene;
  if (!scene) {
    return '';
  }
  try {
    var decoded = decodeURIComponent(scene);
    var matched = decoded.match(/(?:^|[&,?])r=([A-Za-z0-9]{4,16})/);
    return matched ? matched[1] : '';
  } catch (e) {
    console.warn('[Home] 无法解析分享 scene', scene, e);
    return '';
  }
}
var HomePage = function HomePage() {
  _s();
  var entryStoreIdRef = (0,react.useRef)(0);
  var entryRefRef = (0,react.useRef)('');
  var activeStoreIdRef = (0,react.useRef)(0);
  var _useState = (0,react.useState)(null),
    _useState2 = (0,slicedToArray/* default */.A)(_useState, 2),
    profile = _useState2[0],
    setProfile = _useState2[1];
  var _useState3 = (0,react.useState)([]),
    _useState4 = (0,slicedToArray/* default */.A)(_useState3, 2),
    stores = _useState4[0],
    setStores = _useState4[1];
  var _useState5 = (0,react.useState)(0),
    _useState6 = (0,slicedToArray/* default */.A)(_useState5, 2),
    storeId = _useState6[0],
    setStoreId = _useState6[1];
  var _useState7 = (0,react.useState)(null),
    _useState8 = (0,slicedToArray/* default */.A)(_useState7, 2),
    overview = _useState8[0],
    setOverview = _useState8[1];
  var _useState9 = (0,react.useState)([]),
    _useState0 = (0,slicedToArray/* default */.A)(_useState9, 2),
    campaigns = _useState0[0],
    setCampaigns = _useState0[1];
  var _useState1 = (0,react.useState)(true),
    _useState10 = (0,slicedToArray/* default */.A)(_useState1, 2),
    loading = _useState10[0],
    setLoading = _useState10[1];
  var storeCampaign = campaigns.find(function (c) {
    return c.rewardType === 'COUPON';
  }) || campaigns[0] || null;
  var activeStore = stores.find(function (store) {
    return (0,utils_id/* sameId */.s)(store.id, storeId);
  }) || null;
  taro/* default.useLoad */.Ay.useLoad(function (options) {
    entryStoreIdRef.current = entryStoreId(options);
    var ref = entryRefCode(options);
    entryRefRef.current = ref;
    // 先记下短码：ensureLogin 会在首次登录时把它透传给后端发放推荐人积分
    if (ref) {
      (0,api/* setPendingRef */.LQ)(ref);
    }
  });
  taro/* default.useDidShow */.Ay.useDidShow(function () {
    load();
  });
  var updateStore = function updateStore(id) {
    activeStoreIdRef.current = id;
    setStoreId(id);
  };
  var updateTitle = function updateTitle(id, list) {
    var selected = list.find(function (store) {
      return (0,utils_id/* sameId */.s)(store.id, id);
    });
    setNavigationBarTitle({
      title: selected ? selected.name : '齿语口腔'
    });
  };
  var loadStoreData = /*#__PURE__*/function () {
    var _ref = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee(id) {
      var _t, _t2, _t3;
      return (0,regenerator/* default */.A)().w(function (_context) {
        while (1) switch (_context.p = _context.n) {
          case 0:
            _t = setOverview;
            _context.n = 1;
            return api/* api */.FH.storeOverview(id);
          case 1:
            _t(_context.v);
            _context.p = 2;
            _t2 = setCampaigns;
            _context.n = 3;
            return api/* api */.FH.activeCampaigns(id);
          case 3:
            _t2(_context.v);
            _context.n = 5;
            break;
          case 4:
            _context.p = 4;
            _t3 = _context.v;
            console.warn('[Home] 营销活动加载失败', _t3);
            setCampaigns([]);
          case 5:
            return _context.a(2);
        }
      }, _callee, null, [[2, 4]]);
    }));
    return function loadStoreData(_x) {
      return _ref.apply(this, arguments);
    };
  }();
  var load = /*#__PURE__*/function () {
    var _ref2 = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee2() {
      var refCode, storedStoreId, _yield$Promise$all, _yield$Promise$all2, patient, list, resolved, requested, candidate, active, _t4;
      return (0,regenerator/* default */.A)().w(function (_context2) {
        while (1) switch (_context2.p = _context2.n) {
          case 0:
            _context2.p = 0;
            setLoading(true);
            refCode = entryRefRef.current;
            entryRefRef.current = '';
            storedStoreId = entryStoreIdRef.current;
            entryStoreIdRef.current = 0;
            _context2.n = 1;
            return Promise.all([(0,api/* ensureLogin */.oH)(), api/* api */.FH.listStores(),
            // 带短码的小程序码 scene 里没有门店 ID，公开解析一次拿到归属门店
            refCode && !storedStoreId ? api/* api */.FH.resolveShareLink(refCode).catch(function (e) {
              console.warn('[Home] 分享短码解析失败', e);
              return null;
            }) : Promise.resolve(null)]);
          case 1:
            _yield$Promise$all = _context2.v;
            _yield$Promise$all2 = (0,slicedToArray/* default */.A)(_yield$Promise$all, 3);
            patient = _yield$Promise$all2[0];
            list = _yield$Promise$all2[1];
            resolved = _yield$Promise$all2[2];
            setProfile(patient);
            setStores(list);
            requested = storedStoreId || (resolved ? resolved.storeId : 0);
            candidate = requested || activeStoreIdRef.current;
            active = candidate && list.some(function (store) {
              return (0,utils_id/* sameId */.s)(store.id, candidate);
            }) ? candidate : 0;
            if (candidate && !active) {
              (0,interaction/* showToast */.P0)({
                title: '门店不存在或已停用',
                icon: 'none'
              });
            }
            updateStore(active);
            updateTitle(active, list);
            if (!active) {
              _context2.n = 3;
              break;
            }
            (0,storage/* setSelectedStoreId */.gM)(active);
            _context2.n = 2;
            return loadStoreData(active);
          case 2:
            _context2.n = 4;
            break;
          case 3:
            setOverview(null);
            setCampaigns([]);
          case 4:
            _context2.n = 6;
            break;
          case 5:
            _context2.p = 5;
            _t4 = _context2.v;
            console.error('[Home] 加载首页失败', _t4);
            (0,interaction/* showToast */.P0)({
              title: _t4.message || '加载失败',
              icon: 'none'
            });
          case 6:
            _context2.p = 6;
            setLoading(false);
            return _context2.f(6);
          case 7:
            return _context2.a(2);
        }
      }, _callee2, null, [[0, 5, 6, 7]]);
    }));
    return function load() {
      return _ref2.apply(this, arguments);
    };
  }();
  var switchStore = /*#__PURE__*/function () {
    var _ref3 = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee3(id) {
      var _t5;
      return (0,regenerator/* default */.A)().w(function (_context3) {
        while (1) switch (_context3.p = _context3.n) {
          case 0:
            if (!(0,utils_id/* sameId */.s)(id, storeId)) {
              _context3.n = 1;
              break;
            }
            return _context3.a(2);
          case 1:
            updateStore(id);
            (0,storage/* setSelectedStoreId */.gM)(id);
            updateTitle(id, stores);
            setOverview(null);
            setCampaigns([]);
            _context3.p = 2;
            setLoading(true);
            _context3.n = 3;
            return loadStoreData(id);
          case 3:
            _context3.n = 5;
            break;
          case 4:
            _context3.p = 4;
            _t5 = _context3.v;
            console.error('[Home] 切换门店失败', _t5);
            (0,interaction/* showToast */.P0)({
              title: _t5.message || '切换失败',
              icon: 'none'
            });
          case 5:
            _context3.p = 5;
            setLoading(false);
            return _context3.f(5);
          case 6:
            return _context3.a(2);
        }
      }, _callee3, null, [[2, 4, 5, 6]]);
    }));
    return function switchStore(_x2) {
      return _ref3.apply(this, arguments);
    };
  }();
  var showDefault = function showDefault() {
    updateStore(0);
    (0,storage/* setSelectedStoreId */.gM)(0);
    setOverview(null);
    setCampaigns([]);
    setNavigationBarTitle({
      title: '齿语口腔'
    });
  };
  var requireStore = function requireStore() {
    if (storeId) {
      return true;
    }
    (0,interaction/* showToast */.P0)({
      title: '请先选择门店',
      icon: 'none'
    });
    return false;
  };
  var goStoreDetail = function goStoreDetail() {
    if (!requireStore()) {
      return;
    }
    taro/* default */.Ay.navigateTo({
      url: "/pages/store-detail/index?storeId=".concat(storeId)
    });
  };
  var goDoctor = function goDoctor(doctor) {
    if (!requireStore()) {
      return;
    }
    taro/* default */.Ay.navigateTo({
      url: "/pages/doctor-slots/index?storeId=".concat(storeId, "&doctorId=").concat(doctor.id)
    });
  };
  var goChat = function goChat() {
    if (!requireStore()) {
      return;
    }
    taro/* default */.Ay.navigateTo({
      url: "/pages/chat/index?storeId=".concat(storeId)
    });
  };
  var callStore = function callStore() {
    var phone = overview && overview.store.publicPhone;
    if (phone) {
      (0,device_phone/* makePhoneCall */.V)({
        phoneNumber: phone.replace(/[^\d]/g, '')
      });
    }
  };
  var goCampaignStore = function goCampaignStore() {
    if (!requireStore()) {
      return;
    }
    var query = storeCampaign ? "?id=".concat(storeCampaign.id, "&storeId=").concat(storeId, "&source=STORE") : "?storeId=".concat(storeId, "&source=STORE");
    taro/* default */.Ay.navigateTo({
      url: "/pages/campaign/index".concat(query)
    });
  };
  var goShare = function goShare() {
    if (!requireStore()) {
      return;
    }
    taro/* default */.Ay.navigateTo({
      url: "/pages/settings/index?storeId=".concat(storeId)
    });
  };
  var goRecords = function goRecords() {
    taro/* default */.Ay.navigateTo({
      url: '/pages/campaign-records/index'
    });
  };
  return /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
    className: index_module.page,
    children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
      className: index_module.header,
      children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* Text */.EY, {
        className: index_module.hello,
        children: ["\u60A8\u597D", profile ? "\uFF0C".concat(profile.nickname) : '']
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.brand,
        children: activeStore ? activeStore.name : '齿语口腔'
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
        className: index_module.slogan,
        children: activeStore ? activeStore.address : '让每一次看牙，都更安心一点'
      }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
        className: index_module.headerOrb
      })]
    }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
      className: index_module.body,
      children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* ScrollView */.BM, {
        scrollX: true,
        className: index_module.storeScroll,
        children: /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.storeRow,
          children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
            className: [index_module.storeChip, !storeId && index_module.storeChipActive].join(' '),
            onClick: showDefault,
            children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.storeChipText,
              children: "\u5E73\u53F0\u9996\u9875"
            })
          }), stores.map(function (store) {
            return /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
              className: [index_module.storeChip, (0,utils_id/* sameId */.s)(store.id, storeId) && index_module.storeChipActive].join(' '),
              onClick: function onClick() {
                return switchStore(store.id);
              },
              children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                className: index_module.storeChipText,
                children: store.name
              })
            }, store.id);
          })]
        })
      }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
        className: index_module.quickRow,
        children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.quickCard,
          onClick: goStoreDetail,
          children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
            className: index_module.quickIcon,
            children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickIconText,
              children: "\u7EA6"
            })
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.quickInfo,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickTitle,
              children: "\u5728\u7EBF\u9884\u7EA6"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickDesc,
              children: "\u9009\u533B\u751F \xB7 \u9009\u65F6\u95F4"
            })]
          })]
        }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.quickCardAlt,
          onClick: goChat,
          children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
            className: index_module.quickIconAlt,
            children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickIconTextAlt,
              children: "\u54A8"
            })
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.quickInfo,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickTitle,
              children: "\u5728\u7EBF\u54A8\u8BE2"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.quickDesc,
              children: "\u4EF7\u683C \xB7 \u6392\u73ED \xB7 \u5730\u5740"
            })]
          })]
        })]
      }), storeId ? /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
        children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.marketingCard,
          onClick: goCampaignStore,
          children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.marketingMain,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingTag,
              children: "\u5230\u5E97\u6709\u793C"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingTitle,
              children: storeCampaign ? "".concat(storeCampaign.title, " \xB7 ").concat(storeCampaign.rewardName) : '新客到店 · 领 50 元代金券'
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingDesc,
              children: storeCampaign ? storeCampaign.subtitle || storeCampaign.description : '填写资料即可领取，到店消费直接抵扣'
            })]
          }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
            className: index_module.marketingCta,
            children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingCtaText,
              children: storeCampaign && storeCampaign.claimed ? '已领取' : '立即领取'
            })
          })]
        }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.marketingRow,
          children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.marketingMini,
            onClick: goShare,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingMiniTitle,
              children: "\u5206\u4EAB\u5F97\u79EF\u5206"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingMiniDesc,
              children: "\u751F\u6210\u95E8\u5E97\u7801 \xB7 \u5206\u4EAB\u7ED9\u597D\u53CB"
            })]
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.marketingMini,
            onClick: goRecords,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingMiniTitle,
              children: "\u6211\u7684\u798F\u5229"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.marketingMiniDesc,
              children: "\u79EF\u5206 \xB7 \u4EE3\u91D1\u5238"
            })]
          })]
        })]
      }) : null, loading ? /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
        className: index_module.loading,
        children: /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
          className: index_module.loadingText,
          children: "\u6B63\u5728\u52A0\u8F7D\u95E8\u5E97\u4FE1\u606F\u2026"
        })
      }) : null, !loading && !storeId ? /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
        className: index_module.defaultCard,
        children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
          className: index_module.defaultTitle,
          children: "\u6B22\u8FCE\u6765\u5230\u9F7F\u8BED\u53E3\u8154"
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
          className: index_module.defaultDesc,
          children: "\u9009\u62E9\u4E00\u5BB6\u95E8\u5E97\uFF0C\u5373\u53EF\u67E5\u770B\u95E8\u5E97\u5730\u5740\u3001\u7535\u8BDD\u3001\u533B\u751F\u6392\u73ED\u4E0E\u5230\u5E97\u798F\u5229\u3002"
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
          className: index_module.defaultStoreList,
          children: stores.map(function (store) {
            return /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
              className: index_module.defaultStoreItem,
              onClick: function onClick() {
                return switchStore(store.id);
              },
              children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
                className: index_module.defaultStoreInfo,
                children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                  className: index_module.defaultStoreName,
                  children: store.name
                }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                  className: index_module.defaultStoreText,
                  children: store.address
                }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                  className: index_module.defaultStoreText,
                  children: store.businessHours
                })]
              }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                className: index_module.defaultStoreAction,
                children: "\u8FDB\u5165"
              })]
            }, store.id);
          })
        })]
      }) : null, overview ? /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
        children: [/*#__PURE__*/(0,jsx_runtime.jsx)(SectionTitle/* default */.A, {
          title: "\u8BCA\u7597\u9879\u76EE",
          extra: "\u4EF7\u683C\u900F\u660E"
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* View */.Ss, {
          className: index_module.serviceGrid,
          children: overview.services.map(function (service) {
            return /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
              className: index_module.serviceCard,
              onClick: goStoreDetail,
              children: [/*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
                className: index_module.serviceHead,
                children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                  className: index_module.serviceName,
                  children: service.name
                }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                  className: index_module.serviceTag,
                  children: service.category
                })]
              }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
                className: index_module.servicePrice,
                children: (0,format/* priceText */.BC)(service.priceMin, service.priceMax, service.priceUnit)
              })]
            }, service.id);
          })
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(SectionTitle/* default */.A, {
          title: "\u533B\u751F\u56E2\u961F",
          extra: "\u67E5\u770B\u5168\u90E8",
          onExtra: goStoreDetail
        }), overview.doctors.map(function (doctor) {
          return /*#__PURE__*/(0,jsx_runtime.jsx)(DoctorCard/* default */.A, {
            doctor: doctor,
            onClick: goDoctor
          }, doctor.id);
        }), /*#__PURE__*/(0,jsx_runtime.jsx)(SectionTitle/* default */.A, {
          title: "\u95E8\u5E97\u4FE1\u606F"
        }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
          className: index_module.storeCard,
          children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
            className: index_module.storeName,
            children: overview.store.name
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.infoRow,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoLabel,
              children: "\u5730\u5740"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoValue,
              children: overview.store.address
            })]
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.infoRow,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoLabel,
              children: "\u8425\u4E1A"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoValue,
              children: overview.store.businessHours
            })]
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.infoRow,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoLabel,
              children: "\u505C\u8F66"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.infoValue,
              children: overview.store.parking
            })]
          }), /*#__PURE__*/(0,jsx_runtime.jsxs)(components/* View */.Ss, {
            className: index_module.phoneRow,
            onClick: callStore,
            children: [/*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.phoneLabel,
              children: "\u95E8\u5E97\u7535\u8BDD"
            }), /*#__PURE__*/(0,jsx_runtime.jsx)(components/* Text */.EY, {
              className: index_module.phoneValue,
              children: overview.store.publicPhone
            })]
          })]
        })]
      }) : null]
    })]
  });
};
_s(HomePage, "j4fag4wk/E8VU7kW18w0LEjEse8=", false, function () {
  return [useLoad, useDidShow];
});
_c = HomePage;
/* harmony default export */ var home = (HomePage);
var _c;
$RefreshReg$(_c, "HomePage");

/***/ }),

/***/ 8936:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";

// EXPORTS
__webpack_require__.d(__webpack_exports__, {
  FH: function() { return /* binding */ api; },
  oH: function() { return /* binding */ ensureLogin; },
  XR: function() { return /* binding */ refreshProfile; },
  LQ: function() { return /* binding */ setPendingRef; }
});

// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/regenerator.js + 1 modules
var regenerator = __webpack_require__(1212);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/objectSpread2.js
var objectSpread2 = __webpack_require__(9379);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/asyncToGenerator.js
var asyncToGenerator = __webpack_require__(467);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/network/request/index.js + 4 modules
var request = __webpack_require__(3188);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/utils/index.js
var utils = __webpack_require__(9806);
;// CONCATENATED MODULE: ./node_modules/@tarojs/taro-h5/dist/api/open-api/login.js


// 帐号信息
var pluginLogin = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('pluginLogin')));
var login_login = /* @__PURE__ */(0,utils/* temporarilyNotSupport */.x7)('login');
var checkSession = /* @__PURE__ */(/* unused pure expression or super */ null && (temporarilyNotSupport('checkSession')));

// EXTERNAL MODULE: ./src/data/mock.ts
var mock = __webpack_require__(9913);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/toConsumableArray.js + 2 modules
var toConsumableArray = __webpack_require__(6769);
// EXTERNAL MODULE: ./node_modules/@babel/runtime/helpers/esm/typeof.js
var esm_typeof = __webpack_require__(2284);
// EXTERNAL MODULE: ./node_modules/@tarojs/taro-h5/dist/api/storage/index.js
var storage = __webpack_require__(9101);
// EXTERNAL MODULE: ./src/utils/id.ts
var utils_id = __webpack_require__(3591);
;// CONCATENATED MODULE: ./src/data/campaign.ts







/**
 * H5 预览下的营销活动模拟数据。
 * 领取记录落在本地缓存里，跨页面、跨刷新保持一致，
 * 用于验证「已领取后不再展示表单」和「我的福利」两条链路。
 */

var STATE_KEY = 'mock_campaign_state_v1';
var CAMPAIGNS = [{
  id: 6001,
  storeId: 1001,
  storeName: '齿语口腔（国贸店）',
  storeAddress: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
  storePhone: '010-88880001',
  title: '新客到店礼',
  subtitle: '到店即领 50 元代金券',
  description: '完成资料登记即可领取 50 元通用代金券，到店消费满 200 元直接抵扣。',
  rewardType: 'COUPON',
  rewardName: '50 元代金券',
  rewardValue: 50,
  rewardUnit: '元',
  rewardThreshold: '满 200 元可用，领取后 30 天内有效',
  totalStock: 500,
  claimedCount: 128,
  startAt: '2020-01-01T00:00:00',
  endAt: '2099-12-31T23:59:59'
}, {
  id: 6002,
  storeId: 1001,
  storeName: '齿语口腔（国贸店）',
  storeAddress: '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
  storePhone: '010-88880001',
  title: '分享有礼',
  subtitle: '邀请好友，双方各得 100 积分',
  description: '把活动分享给好友，好友领取后你也能获得积分，积分可兑换洁牙券。',
  rewardType: 'POINTS',
  rewardName: '100 积分',
  rewardValue: 100,
  rewardUnit: '积分',
  rewardThreshold: '积分可在门店兑换洁牙券或抵扣项目',
  totalStock: 1000,
  claimedCount: 356,
  startAt: '2020-01-01T00:00:00',
  endAt: '2099-12-31T23:59:59'
}];
function load() {
  var raw = (0,storage/* getStorageSync */.JF)(STATE_KEY);
  if (raw && (0,esm_typeof/* default */.A)(raw) === 'object' && Array.isArray(raw.claims)) {
    return raw;
  }
  var initial = {
    claims: [],
    seq: 9000
  };
  (0,storage/* setStorageSync */.$c)(STATE_KEY, initial);
  return initial;
}
function save(state) {
  (0,storage/* setStorageSync */.$c)(STATE_KEY, state);
}
function delay(value) {
  return new Promise(function (resolve) {
    setTimeout(function () {
      return resolve(value);
    }, 180);
  });
}
function isActive(campaign) {
  var now = Date.now();
  return Date.parse(campaign.startAt) <= now && now <= Date.parse(campaign.endAt);
}
function claimedCount(campaign, state) {
  return campaign.claimedCount + state.claims.filter(function (c) {
    return c.campaignId === campaign.id;
  }).length;
}
function toView(campaign, state) {
  var claim = state.claims.find(function (c) {
    return c.campaignId === campaign.id;
  }) || null;
  return {
    id: campaign.id,
    storeId: campaign.storeId,
    storeName: campaign.storeName,
    storeAddress: campaign.storeAddress,
    storePhone: campaign.storePhone,
    title: campaign.title,
    subtitle: campaign.subtitle,
    description: campaign.description,
    rewardType: campaign.rewardType,
    rewardName: campaign.rewardName,
    rewardValue: campaign.rewardValue,
    rewardUnit: campaign.rewardUnit,
    rewardThreshold: campaign.rewardThreshold,
    startAt: campaign.startAt,
    endAt: campaign.endAt,
    totalStock: campaign.totalStock,
    claimedCount: claimedCount(campaign, state),
    claimed: !!claim,
    claim: claim
  };
}
function findCampaign(id) {
  var campaign = CAMPAIGNS.find(function (c) {
    return (0,utils_id/* sameId */.s)(c.id, id);
  });
  if (!campaign) {
    throw new Error('活动不存在或已下线');
  }
  return campaign;
}
var campaignMock = {
  active: function active(storeId) {
    return (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee() {
      var campaign;
      return (0,regenerator/* default */.A)().w(function (_context) {
        while (1) switch (_context.n) {
          case 0:
            campaign = CAMPAIGNS.find(function (c) {
              return (0,utils_id/* sameId */.s)(c.storeId, storeId) && isActive(c);
            });
            if (campaign) {
              _context.n = 1;
              break;
            }
            throw new Error('当前门店暂无进行中的活动');
          case 1:
            return _context.a(2, delay(toView(campaign, load())));
        }
      }, _callee);
    }))();
  },
  listActive: function listActive(storeId) {
    return (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee2() {
      var state;
      return (0,regenerator/* default */.A)().w(function (_context2) {
        while (1) switch (_context2.n) {
          case 0:
            state = load();
            return _context2.a(2, delay(CAMPAIGNS.filter(function (c) {
              return (0,utils_id/* sameId */.s)(c.storeId, storeId) && isActive(c);
            }).sort(function (a, b) {
              return Number(b.id) - Number(a.id);
            }).map(function (c) {
              return toView(c, state);
            })));
        }
      }, _callee2);
    }))();
  },
  detail: function detail(id) {
    return (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee3() {
      var campaign;
      return (0,regenerator/* default */.A)().w(function (_context3) {
        while (1) switch (_context3.n) {
          case 0:
            campaign = findCampaign(id);
            return _context3.a(2, delay(toView(campaign, load())));
        }
      }, _callee3);
    }))();
  },
  claim: function claim(id, payload) {
    return (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee4() {
      var campaign, state, name, phone, claim;
      return (0,regenerator/* default */.A)().w(function (_context4) {
        while (1) switch (_context4.n) {
          case 0:
            campaign = findCampaign(id);
            if (isActive(campaign)) {
              _context4.n = 1;
              break;
            }
            throw new Error('活动已结束');
          case 1:
            state = load();
            if (!state.claims.some(function (c) {
              return (0,utils_id/* sameId */.s)(c.campaignId, id);
            })) {
              _context4.n = 2;
              break;
            }
            throw new Error('您已领取过该活动奖励，可在「我的福利」查看');
          case 2:
            name = (payload.name || '').trim();
            if (name) {
              _context4.n = 3;
              break;
            }
            throw new Error('请填写姓名');
          case 3:
            phone = (payload.phone || '').replace(/[\s-]/g, '');
            if (/^1[3-9]\d{9}$/.test(phone)) {
              _context4.n = 4;
              break;
            }
            throw new Error('手机号格式不正确');
          case 4:
            if (!(claimedCount(campaign, state) >= campaign.totalStock)) {
              _context4.n = 5;
              break;
            }
            throw new Error('活动奖励已领完');
          case 5:
            state.seq += 1;
            claim = {
              id: state.seq,
              campaignId: campaign.id,
              campaignTitle: campaign.title,
              storeName: campaign.storeName,
              rewardType: campaign.rewardType,
              rewardName: campaign.rewardName,
              rewardValue: campaign.rewardValue,
              rewardUnit: campaign.rewardUnit,
              rewardCode: "CY".concat(Date.now().toString(36).toUpperCase().slice(-10)),
              status: 'GRANTED',
              source: payload.source || 'DIRECT',
              createdAt: new Date().toISOString()
            };
            state.claims.unshift(claim);
            save(state);
            console.log('[CampaignMock] 奖励已发放', claim.rewardCode);
            return _context4.a(2, delay(claim));
        }
      }, _callee4);
    }))();
  },
  myClaims: function myClaims() {
    return (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee5() {
      return (0,regenerator/* default */.A)().w(function (_context5) {
        while (1) switch (_context5.n) {
          case 0:
            return _context5.a(2, delay((0,toConsumableArray/* default */.A)(load().claims)));
        }
      }, _callee5);
    }))();
  }
};
// EXTERNAL MODULE: ./src/services/storage.ts
var services_storage = __webpack_require__(9458);
// EXTERNAL MODULE: ./src/utils/platform.ts
var platform = __webpack_require__(8269);
;// CONCATENATED MODULE: ./src/services/api.ts









/** 由构建配置注入：开发环境默认 http://localhost:8080，体验版必须为 HTTPS 域名 */
var BASE_URL = "http://localhost:8080";
function api_request(_x, _x2, _x3) {
  return _request.apply(this, arguments);
}
function _request() {
  _request = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee(path, method, data) {
    var token, result, header, refreshed, body;
    return (0,regenerator/* default */.A)().w(function (_context) {
      while (1) switch (_context.n) {
        case 0:
          token = (0,services_storage/* getToken */.gf)();
          _context.n = 1;
          return (0,request/* request */.Em)({
            url: "".concat(BASE_URL).concat(path),
            method: method,
            data: data,
            timeout: 10000,
            header: (0,objectSpread2/* default */.A)({
              'Content-Type': 'application/json'
            }, token ? {
              Authorization: "Bearer ".concat(token)
            } : {})
          });
        case 1:
          result = _context.v;
          // 滑动会话：令牌快过期时后端会续签一张放在响应头里，这里立刻替换本地令牌，
          // 否则用户下次打开小程序就得重新 wx.login
          header = result.header || {};
          refreshed = header['X-Refresh-Token'] || header['x-refresh-token'];
          if (typeof refreshed === 'string' && refreshed) {
            (0,services_storage/* setToken */.WG)(refreshed);
          }
          body = result.data;
          if (!(!body || body.code !== 0)) {
            _context.n = 2;
            break;
          }
          console.error('[PatientAPI] 请求失败', path, result.statusCode, body);
          if (body && body.code === 40101) {
            (0,services_storage/* clearPatient */.df)();
          }
          throw new Error(body && body.message ? body.message : '请求失败，请稍后重试');
        case 2:
          return _context.a(2, body.data);
      }
    }, _callee);
  }));
  return _request.apply(this, arguments);
}
var api = {
  login: function login(payload) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.login(payload);
    }
    return api_request('/api/v1/public/patient/auth/login', 'POST', payload);
  },
  me: function me() {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.me();
    }
    return api_request('/api/v1/public/patient/auth/me', 'GET');
  },
  bindPhone: function bindPhone(payload) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.bindPhone(payload);
    }
    return api_request('/api/v1/public/patient/auth/bind-phone', 'POST', payload);
  },
  listStores: function listStores() {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.listStores();
    }
    return api_request('/api/v1/public/patient/stores', 'GET');
  },
  storeOverview: function storeOverview(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.storeOverview(storeId);
    }
    return api_request("/api/v1/public/patient/stores/".concat(storeId, "/overview"), 'GET');
  },
  slots: function slots(storeId, doctorId, date) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.slots(storeId, doctorId, date);
    }
    return api_request("/api/v1/public/patient/stores/".concat(storeId, "/doctors/").concat(doctorId, "/slots?date=").concat(date), 'GET');
  },
  book: function book(payload) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.book(payload);
    }
    return api_request('/api/v1/public/patient/appointments', 'POST', payload);
  },
  myAppointments: function myAppointments() {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.myAppointments();
    }
    return api_request('/api/v1/public/patient/appointments', 'GET');
  },
  cancelAppointment: function cancelAppointment(id) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.cancelAppointment(id);
    }
    return api_request("/api/v1/public/patient/appointments/".concat(id, "/cancel"), 'POST');
  },
  chatOpen: function chatOpen(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.chatOpen(storeId);
    }
    return api_request('/api/v1/public/patient/chat/sessions', 'POST', {
      storeId: storeId
    });
  },
  chatTurn: function chatTurn(sessionId, storeId, text) {
    if (!platform/* IS_WEAPP */.x) {
      return mock/* mock */.Pe.chatTurn(sessionId, storeId, text);
    }
    return api_request("/api/v1/public/patient/chat/sessions/".concat(sessionId, "/turns"), 'POST', {
      storeId: storeId,
      text: text
    });
  },
  activeCampaign: function activeCampaign(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return campaignMock.active(storeId);
    }
    return api_request("/api/v1/public/patient/campaigns/active?storeId=".concat(storeId), 'GET');
  },
  activeCampaigns: function activeCampaigns(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return campaignMock.listActive(storeId);
    }
    return api_request("/api/v1/public/patient/campaigns?storeId=".concat(storeId), 'GET');
  },
  campaign: function campaign(campaignId) {
    if (!platform/* IS_WEAPP */.x) {
      return campaignMock.detail(campaignId);
    }
    return api_request("/api/v1/public/patient/campaigns/".concat(campaignId), 'GET');
  },
  claimCampaign: function claimCampaign(campaignId, payload) {
    if (!platform/* IS_WEAPP */.x) {
      return campaignMock.claim(campaignId, payload);
    }
    return api_request("/api/v1/public/patient/campaigns/".concat(campaignId, "/claim"), 'POST', payload);
  },
  myCampaignClaims: function myCampaignClaims() {
    if (!platform/* IS_WEAPP */.x) {
      return campaignMock.myClaims();
    }
    return api_request('/api/v1/public/patient/campaigns/claims', 'GET');
  },
  myPoints: function myPoints() {
    if (!platform/* IS_WEAPP */.x) {
      return Promise.resolve([]);
    }
    return api_request('/api/v1/public/patient/points', 'GET');
  },
  /** 积分变动明细：不传 storeId 返回全部门店，按时间倒序 */myPointsTxns: function myPointsTxns(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return Promise.resolve([]);
    }
    var query = storeId ? "?storeId=".concat(encodeURIComponent(String(storeId))) : '';
    return api_request("/api/v1/public/patient/points/txns".concat(query), 'GET');
  },
  /** 创建/复用我在该门店的分享短链，并取回带推荐参数的小程序码 */myShareLink: function myShareLink(storeId) {
    if (!platform/* IS_WEAPP */.x) {
      return Promise.resolve(previewShareLink(storeId));
    }
    return api_request("/api/v1/public/patient/share/my?storeId=".concat(encodeURIComponent(String(storeId))), 'GET');
  },
  /** 公开解析短码：好友从小程序码 scene 或分享卡片进入时反查门店 */resolveShareLink: function resolveShareLink(code) {
    if (!platform/* IS_WEAPP */.x) {
      return Promise.resolve(previewShareLink(0));
    }
    return api_request("/api/v1/public/patient/share/".concat(encodeURIComponent(code)), 'GET');
  }
};

/** H5 预览降级：不请求后端也能把设置页跑起来 */
function previewShareLink(storeId) {
  return {
    code: 'PREVIEW1',
    storeId: storeId,
    storeName: '演示门店',
    shortUrl: 'https://example.com/s/PREVIEW1',
    scene: 'r=PREVIEW1',
    qrMimeType: '',
    qrImageBase64: '',
    qrError: '预览模式不生成小程序码，请用微信开发者工具体验',
    rewardPoints: 100
  };
}

/** 入口分享短码：任意页面 useLoad 解析到 r / ref 后暂存，首次登录时透传给后端 */
var pendingRefCode = '';

/**
 * 记录入口分享短码。后端只在「好友首次注册」时给推荐人发积分，
 * 老用户（已有令牌）进来不会触发奖励，短码会在 ensureLogin 中被丢弃。
 */
function setPendingRef(ref) {
  var value = typeof ref === 'string' ? ref.trim() : '';
  if (value) {
    pendingRefCode = value;
  }
}

/**
 * 页面进入前保证登录：有令牌直接复用，没有就 wx.login 换 code。
 * 登录态失效（40101）时服务层会清缓存，这里再兜底重登一次。
 */
function ensureLogin() {
  return _ensureLogin.apply(this, arguments);
}
function _ensureLogin() {
  _ensureLogin = (0,asyncToGenerator/* default */.A)(/*#__PURE__*/(0,regenerator/* default */.A)().m(function _callee2() {
    var token, cached, code, login, payload, result;
    return (0,regenerator/* default */.A)().w(function (_context2) {
      while (1) switch (_context2.n) {
        case 0:
          token = (0,services_storage/* getToken */.gf)();
          cached = (0,services_storage/* getProfile */.E$)();
          if (!(token && cached)) {
            _context2.n = 1;
            break;
          }
          pendingRefCode = '';
          return _context2.a(2, cached);
        case 1:
          code = 'h5-preview-user';
          if (!platform/* IS_WEAPP */.x) {
            _context2.n = 3;
            break;
          }
          _context2.n = 2;
          return login_login();
        case 2:
          login = _context2.v;
          code = login.code;
        case 3:
          payload = {
            code: code
          };
          if (pendingRefCode) {
            payload.ref = pendingRefCode;
          }
          _context2.n = 4;
          return api.login(payload);
        case 4:
          result = _context2.v;
          pendingRefCode = '';
          (0,services_storage/* setToken */.WG)(result.token);
          (0,services_storage/* setProfile */.gL)(result.patient);
          console.log('[PatientAPI] 登录成功', result.patient.id);
          return _context2.a(2, result.patient);
      }
    }, _callee2);
  }));
  return _ensureLogin.apply(this, arguments);
}
function refreshProfile(profile) {
  (0,services_storage/* setProfile */.gL)(profile);
}

/***/ }),

/***/ 9458:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   Dn: function() { return /* binding */ setStaffSession; },
/* harmony export */   E$: function() { return /* binding */ getProfile; },
/* harmony export */   SZ: function() { return /* binding */ getSelectedStoreId; },
/* harmony export */   WG: function() { return /* binding */ setToken; },
/* harmony export */   df: function() { return /* binding */ clearPatient; },
/* harmony export */   gL: function() { return /* binding */ setProfile; },
/* harmony export */   gM: function() { return /* binding */ setSelectedStoreId; },
/* harmony export */   gf: function() { return /* binding */ getToken; },
/* harmony export */   jn: function() { return /* binding */ getStaffSession; },
/* harmony export */   kl: function() { return /* binding */ clearStaffSession; }
/* harmony export */ });
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_1__ = __webpack_require__(2284);
/* harmony import */ var _tarojs_taro__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9101);


var TOKEN_KEY = 'patient_token';
var PROFILE_KEY = 'patient_profile';
var STORE_KEY = 'selected_store_id';
var STAFF_KEY = 'staff_session';
function getToken() {
  return (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .getStorageSync */ .JF)(TOKEN_KEY) || '';
}
function setToken(token) {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(TOKEN_KEY, token);
}
function getProfile() {
  var value = (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .getStorageSync */ .JF)(PROFILE_KEY);
  return value && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(value) === 'object' ? value : null;
}
function setProfile(profile) {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(PROFILE_KEY, profile);
}
function clearPatient() {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .removeStorageSync */ .fB)(TOKEN_KEY);
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .removeStorageSync */ .fB)(PROFILE_KEY);
}
function getSelectedStoreId() {
  // 原样返回：19 位门店 ID 一旦经过 Number() 就会丢精度
  var value = (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .getStorageSync */ .JF)(STORE_KEY);
  return value === null || value === undefined || value === '' ? 0 : value;
}
function setSelectedStoreId(storeId) {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(STORE_KEY, storeId);
}
function getStaffSession() {
  var value = (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .getStorageSync */ .JF)(STAFF_KEY);
  return value && (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_typeof_js__WEBPACK_IMPORTED_MODULE_1__/* ["default"] */ .A)(value) === 'object' ? value : null;
}
function setStaffSession(session) {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .setStorageSync */ .$c)(STAFF_KEY, session);
}
function clearStaffSession() {
  (0,_tarojs_taro__WEBPACK_IMPORTED_MODULE_0__/* .removeStorageSync */ .fB)(STAFF_KEY);
}

/***/ }),

/***/ 9501:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   BC: function() { return /* binding */ priceText; },
/* harmony export */   _$: function() { return /* binding */ isoDate; },
/* harmony export */   bV: function() { return /* binding */ dateParts; },
/* harmony export */   qS: function() { return /* binding */ statusText; },
/* harmony export */   uP: function() { return /* binding */ weekdayText; }
/* harmony export */ });
/* unused harmony export shortDate */
/* harmony import */ var D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(9831);

/** 通用展示格式化 */

var WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
function priceText(min, max, unit) {
  if (min == null && max == null) {
    return '到店咨询';
  }
  var suffix = unit ? "/".concat(unit) : '';
  if (min != null && max != null && min !== max) {
    return "\xA5".concat(min, "\u2013").concat(max).concat(suffix);
  }
  return "\xA5".concat(min != null ? min : max).concat(suffix);
}

/** "1,3,5" → "周一、周三、周五" */
function weekdayText(days) {
  if (!days) {
    return '每天出诊';
  }
  var names = days.split(',').map(function (d) {
    return WEEK[(Number(d) % 7 + 7) % 7];
  }).filter(Boolean);
  return names.length ? names.join('、') : '每天出诊';
}
function isoDate() {
  var offsetDays = arguments.length > 0 && arguments[0] !== undefined ? arguments[0] : 0;
  var d = new Date();
  d.setDate(d.getDate() + offsetDays);
  var month = "".concat(d.getMonth() + 1).padStart(2, '0');
  var day = "".concat(d.getDate()).padStart(2, '0');
  return "".concat(d.getFullYear(), "-").concat(month, "-").concat(day);
}
function dateParts(date) {
  if (!date) {
    return {
      month: '--',
      day: '--',
      week: ''
    };
  }
  var _date$split$map = date.split('-').map(Number),
    _date$split$map2 = (0,D_WorkSpace_2026_12_07_22_57_06_chiyu_ai_miniapp_node_modules_babel_runtime_helpers_esm_slicedToArray_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(_date$split$map, 3),
    y = _date$split$map2[0],
    m = _date$split$map2[1],
    d = _date$split$map2[2];
  var dateObj = new Date(y, (m || 1) - 1, d || 1);
  return {
    month: "".concat(m || 0).padStart(2, '0'),
    day: "".concat(d || 0).padStart(2, '0'),
    week: WEEK[dateObj.getDay()]
  };
}
function shortDate(date) {
  var p = dateParts(date);
  return "".concat(p.month, "-").concat(p.day, " ").concat(p.week);
}
function statusText(status) {
  switch (status) {
    case 'CONFIRMED':
      return '待就诊';
    case 'CANCELLED':
      return '已取消';
    case 'FAILED':
      return '预约失败';
    default:
      return status || '未知';
  }
}

/***/ }),

/***/ 3591:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   s: function() { return /* binding */ sameId; }
/* harmony export */ });
/* unused harmony exports queryId, hasId */
/**
 * 主键比较：后端雪花 ID 走字符串下发、自增 ID 走数字，两者可能同时出现在一处。
 * 统一按字符串比较，避免 19 位 ID 被 Number() 截断精度后匹配失败。
 */
function sameId(a, b) {
  if (a === null || a === undefined || b === null || b === undefined) {
    return false;
  }
  return String(a) === String(b);
}

/** 页面 query 里的 ID 原样保留为字符串，不要做数值转换 */
function queryId(value) {
  return value ? value : '';
}

/** 判断 ID 是否有效（0、空串、'0' 都视为无效） */
function hasId(value) {
  if (value === null || value === undefined) return false;
  var text = String(value);
  return text.length > 0 && text !== '0' && text !== 'undefined' && text !== 'null';
}

/***/ }),

/***/ 8269:
/***/ (function(__unused_webpack_module, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   x: function() { return /* binding */ IS_WEAPP; }
/* harmony export */ });
/** 当前是否运行在微信小程序端；H5 预览统一走本地 Mock */
var IS_WEAPP = "h5" === 'weapp';

/***/ }),

/***/ 1020:
/***/ (function(__unused_webpack_module, exports, __webpack_require__) {

"use strict";
/**
 * @license React
 * react-jsx-runtime.production.min.js
 *
 * Copyright (c) Facebook, Inc. and its affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */
var f=__webpack_require__(6540),k=Symbol.for("react.element"),l=Symbol.for("react.fragment"),m=Object.prototype.hasOwnProperty,n=f.__SECRET_INTERNALS_DO_NOT_USE_OR_YOU_WILL_BE_FIRED.ReactCurrentOwner,p={key:!0,ref:!0,__self:!0,__source:!0};
function q(c,a,g){var b,d={},e=null,h=null;void 0!==g&&(e=""+g);void 0!==a.key&&(e=""+a.key);void 0!==a.ref&&(h=a.ref);for(b in a)m.call(a,b)&&!p.hasOwnProperty(b)&&(d[b]=a[b]);if(c&&c.defaultProps)for(b in a=c.defaultProps,a)void 0===d[b]&&(d[b]=a[b]);return{$$typeof:k,type:c,key:e,ref:h,props:d,_owner:n.current}}exports.Fragment=l;exports.jsx=q;exports.jsxs=q;


/***/ }),

/***/ 4848:
/***/ (function(module, __unused_webpack_exports, __webpack_require__) {

"use strict";


if (true) {
  module.exports = __webpack_require__(1020);
} else {}


/***/ }),

/***/ 467:
/***/ (function(__unused_webpack___webpack_module__, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   A: function() { return /* binding */ _asyncToGenerator; }
/* harmony export */ });
function asyncGeneratorStep(n, t, e, r, o, a, c) {
  try {
    var i = n[a](c),
      u = i.value;
  } catch (n) {
    return void e(n);
  }
  i.done ? t(u) : Promise.resolve(u).then(r, o);
}
function _asyncToGenerator(n) {
  return function () {
    var t = this,
      e = arguments;
    return new Promise(function (r, o) {
      var a = n.apply(t, e);
      function _next(n) {
        asyncGeneratorStep(a, r, o, _next, _throw, "next", n);
      }
      function _throw(n) {
        asyncGeneratorStep(a, r, o, _next, _throw, "throw", n);
      }
      _next(void 0);
    });
  };
}


/***/ }),

/***/ 9379:
/***/ (function(__unused_webpack___webpack_module__, __webpack_exports__, __webpack_require__) {

"use strict";
/* harmony export */ __webpack_require__.d(__webpack_exports__, {
/* harmony export */   A: function() { return /* binding */ _objectSpread2; }
/* harmony export */ });
/* harmony import */ var _defineProperty_js__WEBPACK_IMPORTED_MODULE_0__ = __webpack_require__(4467);

function ownKeys(e, r) {
  var t = Object.keys(e);
  if (Object.getOwnPropertySymbols) {
    var o = Object.getOwnPropertySymbols(e);
    r && (o = o.filter(function (r) {
      return Object.getOwnPropertyDescriptor(e, r).enumerable;
    })), t.push.apply(t, o);
  }
  return t;
}
function _objectSpread2(e) {
  for (var r = 1; r < arguments.length; r++) {
    var t = null != arguments[r] ? arguments[r] : {};
    r % 2 ? ownKeys(Object(t), !0).forEach(function (r) {
      (0,_defineProperty_js__WEBPACK_IMPORTED_MODULE_0__/* ["default"] */ .A)(e, r, t[r]);
    }) : Object.getOwnPropertyDescriptors ? Object.defineProperties(e, Object.getOwnPropertyDescriptors(t)) : ownKeys(Object(t)).forEach(function (r) {
      Object.defineProperty(e, r, Object.getOwnPropertyDescriptor(t, r));
    });
  }
  return e;
}


/***/ })

}]);