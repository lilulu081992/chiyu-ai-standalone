/* =============================================================================
   齿语 AI · 官网交互
   无依赖，纯原生；所有动效在 prefers-reduced-motion 下自动降级
   ============================================================================= */
(function () {
  'use strict';

  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* ---------------------------------------------------------------- 导航 */
  var nav = document.getElementById('nav');
  var burger = document.getElementById('burger');
  var navLinks = document.getElementById('navLinks');
  var progress = document.getElementById('progress');

  function onScroll() {
    var y = window.pageYOffset || document.documentElement.scrollTop;
    if (nav) nav.classList.toggle('scrolled', y > 24);

    if (progress) {
      var docH = document.documentElement.scrollHeight - window.innerHeight;
      var pct = docH > 0 ? Math.min(100, (y / docH) * 100) : 0;
      progress.style.width = pct.toFixed(2) + '%';
    }
  }

  var ticking = false;
  window.addEventListener('scroll', function () {
    if (ticking) return;
    ticking = true;
    window.requestAnimationFrame(function () {
      onScroll();
      ticking = false;
    });
  }, { passive: true });
  onScroll();

  /* 移动端菜单 */
  function closeMenu() {
    if (!navLinks || !burger) return;
    navLinks.classList.remove('open');
    burger.setAttribute('aria-expanded', 'false');
  }

  if (burger && navLinks) {
    burger.addEventListener('click', function () {
      var open = navLinks.classList.toggle('open');
      burger.setAttribute('aria-expanded', open ? 'true' : 'false');
    });

    navLinks.addEventListener('click', function (e) {
      if (e.target.closest('a')) closeMenu();
    });

    document.addEventListener('click', function (e) {
      if (!navLinks.classList.contains('open')) return;
      if (navLinks.contains(e.target) || burger.contains(e.target)) return;
      closeMenu();
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') closeMenu();
    });

    window.addEventListener('resize', function () {
      if (window.innerWidth > 900) closeMenu();
    });
  }

  /* ---------------------------------------------------------------- 逐块入场 */
  var revealItems = Array.prototype.slice.call(document.querySelectorAll('.reveal'));

  if (reduceMotion || !('IntersectionObserver' in window)) {
    revealItems.forEach(function (el) { el.classList.add('in'); });
  } else {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        var el = entry.target;
        // 同组元素按顺序错开，避免整块同时弹入
        var siblings = el.parentElement
          ? Array.prototype.slice.call(el.parentElement.querySelectorAll(':scope > .reveal'))
          : [];
        var idx = Math.max(0, siblings.indexOf(el));
        el.style.transitionDelay = Math.min(idx * 70, 350) + 'ms';
        el.classList.add('in');
        io.unobserve(el);
      });
    }, { rootMargin: '0px 0px -8% 0px', threshold: 0.08 });

    revealItems.forEach(function (el) {
      // 首屏内容直接显示，不等观察器回调——否则慢一点的设备上首屏会空白一秒
      if (el.getBoundingClientRect().top < window.innerHeight * 0.92) {
        el.classList.add('in');
      } else {
        io.observe(el);
      }
    });

    // 兜底：加载后仍在视口内却还没入场的（锚点直达、视口变化等），强制显示
    setTimeout(function () {
      revealItems.forEach(function (el) {
        if (el.classList.contains('in')) return;
        var r = el.getBoundingClientRect();
        if (r.top < window.innerHeight && r.bottom > 0) {
          el.style.transitionDelay = '0ms';
          el.classList.add('in');
        }
      });
    }, 1600);
  }

  /* ---------------------------------------------------------------- FAQ 手风琴 */
  var details = Array.prototype.slice.call(document.querySelectorAll('.faq details'));
  details.forEach(function (item) {
    item.addEventListener('toggle', function () {
      if (!item.open) return;
      details.forEach(function (other) {
        if (other !== item) other.open = false;
      });
    });
  });

  /* ---------------------------------------------------------------- 复制微信号 */
  var copyBtn = document.getElementById('copyWx');
  var copyAct = document.getElementById('copyAct');

  function legacyCopy(text) {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.top = '-1000px';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    var ok = false;
    try { ok = document.execCommand('copy'); } catch (err) { ok = false; }
    document.body.removeChild(ta);
    return ok;
  }

  if (copyBtn) {
    copyBtn.addEventListener('click', function () {
      var wx = copyBtn.getAttribute('data-wx') || '';
      var done = function (ok) {
        if (!copyAct) return;
        copyAct.textContent = ok ? '已复制' : '请手动复制';
        copyAct.classList.add('done');
        setTimeout(function () {
          copyAct.textContent = '复制';
          copyAct.classList.remove('done');
        }, 1800);
      };

      if (navigator.clipboard && window.isSecureContext) {
        navigator.clipboard.writeText(wx).then(function () { done(true); },
          function () { done(legacyCopy(wx)); });
      } else {
        done(legacyCopy(wx));
      }
    });
  }

  /* ---------------------------------------------------------------- 锚点平滑滚动（带固定导航偏移） */
  document.addEventListener('click', function (e) {
    var link = e.target.closest('a[href^="#"]');
    if (!link) return;
    var id = link.getAttribute('href');
    if (!id || id === '#') return;
    var target = document.querySelector(id);
    if (!target) return;

    e.preventDefault();
    closeMenu();
    var top = target.getBoundingClientRect().top + window.pageYOffset - 76;
    window.scrollTo({ top: top, behavior: reduceMotion ? 'auto' : 'smooth' });
  });
})();
