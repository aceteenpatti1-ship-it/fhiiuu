package com.example.browser

import android.net.Uri

object MetaManagePassHelper {

    const val INSTAGRAM_LOGIN_URL = "https://www.instagram.com/accounts/login/?next=%2F&source=mobile_nav"
    const val INSTAGRAM_MANAGE_URL = "https://accountscenter.instagram.com/manage/"

    fun isInstagramManageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        if (host == "instagram.com" || host.endsWith(".instagram.com")) return true
        val lower = url.lowercase()
        return lower.startsWith("https://instagram.com") ||
            lower.startsWith("http://instagram.com") ||
            lower.contains(".instagram.com/")
    }

    fun buildToggleFlagScript(enabled: Boolean): String {
        return """
            (function() {
              try {
                window.__blastManagePassEnabled = Boolean($enabled);
                if (typeof window.__blastManagePassSyncEnabled === 'function') {
                  window.__blastManagePassSyncEnabled(Boolean($enabled));
                }
              } catch (_) {}
            })();
        """.trimIndent()
    }

    fun buildInstallScript(enabled: Boolean): String {
        return """
            (function() {
              'use strict';
              try {
                if (window.top !== window.self) return;
                window.__blastManagePassEnabled = Boolean($enabled);

                if (window.__blastManagePassInstalled) {
                  if (typeof window.__blastManagePassSyncEnabled === 'function') {
                    window.__blastManagePassSyncEnabled(Boolean($enabled));
                  }
                  return;
                }
                window.__blastManagePassInstalled = true;

                const LOGIN_URL = 'https://www.instagram.com/accounts/login/?next=%2F&source=mobile_nav';
                const MANAGE_URL = 'https://accountscenter.instagram.com/manage/';
                const DEFAULT_PASSWORD = '809090';

                const sleep = function(ms) {
                  return new Promise(function(resolve) { setTimeout(resolve, ms); });
                };

                function readBridgeState() {
                  try {
                    const bridge = window.BlastMetaBridge;
                    if (bridge && typeof bridge.getStateJson === 'function') {
                      const raw = bridge.getStateJson();
                      if (raw) return JSON.parse(raw);
                    }
                  } catch (e) {}
                  return {
                    managePassActive: Boolean(window.__blastManagePassEnabled),
                    generatedNumber: '',
                    password: DEFAULT_PASSWORD,
                    metaFullName: '',
                    manageUsername: '',
                    manageNewPassword: '',
                    manageIgCookies: '',
                    managePassCompleted: false,
                    stepLoginDone: false,
                    stepMetaPickDone: false,
                    stepNameDone: false,
                    stepUserDone: false,
                    stepS5Done: false,
                    stepS6Done: false,
                    stepRedirectManageDone: false,
                    stepManageClickDone: false,
                    stepMoveOutDone: false,
                    stepYesContinueDone: false,
                    stepLoseAccessDone: false,
                    stepNewPassDone: false,
                    stepFinishMovingDone: false,
                    stepOk14Done: false,
                    panelX: 0,
                    panelY: 0
                  };
                }

                function saveBridgePatch(patch) {
                  try {
                    const bridge = window.BlastMetaBridge;
                    if (bridge && typeof bridge.savePatchJson === 'function') {
                      bridge.savePatchJson(JSON.stringify(patch));
                    }
                  } catch (e) {}
                }

                function formatFullPhone(rawNum) {
                  const digits = String(rawNum || '').replace(/\D/g, '');
                  if (!digits) return '';
                  if (digits.indexOf('880') === 0 && digits.length >= 13) {
                    return '+' + digits.slice(0, 13);
                  }
                  if (digits.charAt(0) === '0' && digits.length >= 11) {
                    return '+880' + digits.slice(1, 11);
                  }
                  if (digits.length === 10) {
                    return '+880' + digits;
                  }
                  return '+' + digits;
                }

                function isRunning() {
                  if (!window.__blastManagePassEnabled) return false;
                  const st = readBridgeState();
                  return Boolean(st.managePassActive) && !Boolean(st.managePassCompleted);
                }

                // --- Navigation & BeforeUnload Guard ---
                let lastNavigatedUrl = '';
                let lastNavigatedAt = 0;

                function disableBeforeUnload() {
                  try { window.onbeforeunload = null; } catch (e) {}
                  if (!window.__mpBeforeUnloadPatched) {
                    window.__mpBeforeUnloadPatched = true;
                    try {
                      window.addEventListener('beforeunload', function(e) {
                        e.stopImmediatePropagation();
                      }, true);
                    } catch (e) {}
                    try {
                      const origAdd = window.EventTarget.prototype.addEventListener;
                      window.EventTarget.prototype.addEventListener = function(type, listener, options) {
                        if (type === 'beforeunload') return;
                        return origAdd.call(this, type, listener, options);
                      };
                    } catch (e) {}
                    try {
                      Object.defineProperty(window, 'onbeforeunload', {
                        configurable: true,
                        get: function() { return null; },
                        set: function() {}
                      });
                    } catch (e) {}
                  }
                }
                disableBeforeUnload();

                function navigateSameTab(url) {
                  const now = Date.now();
                  if (url === lastNavigatedUrl && now - lastNavigatedAt < 1800) return;
                  lastNavigatedUrl = url;
                  lastNavigatedAt = now;
                  disableBeforeUnload();
                  try {
                    window.location.href = url;
                  } catch (e) {}
                }

                function installSameTabGuard() {
                  if (window.__mpSameTabGuard) return;
                  window.__mpSameTabGuard = true;
                  try {
                    if (typeof window.open === 'function' && !window.__mpOpenWrapped) {
                      window.__mpOpenWrapped = true;
                      const origOpen = window.open;
                      window.open = function(url) {
                        const u = String(url || '');
                        if (window.__blastManagePassEnabled && /(?:instagram\.com|accountscenter\.instagram\.com)/i.test(u)) {
                          navigateSameTab(u);
                          return window;
                        }
                        return origOpen.apply(this, arguments);
                      };
                    }
                  } catch (e) {}
                  document.addEventListener('click', function(e) {
                    if (!window.__blastManagePassEnabled) return;
                    const a = e.target && e.target.closest ? e.target.closest('a[target="_blank"]') : null;
                    if (a) a.removeAttribute('target');
                  }, true);
                }
                installSameTabGuard();

                // --- Network POST Monitor (fetch + XHR) ---
                let netRequestCount = 0;
                function installNetworkSpy() {
                  if (window.__mpNetSpyInstalled) return;
                  window.__mpNetSpyInstalled = true;
                  const isNoiseUrl = function(u) {
                    return /\/ajax\/bz|logging_client_events|falco|qpl|telemetry|web_logs|sonar|ls_telemetry/i.test(String(u || ''));
                  };
                  try {
                    if (typeof window.fetch === 'function' && !window.__mpFetchWrapped) {
                      window.__mpFetchWrapped = true;
                      const origFetch = window.fetch;
                      window.fetch = function(input, init) {
                        const url = typeof input === 'string' ? input : ((input && input.url) || '');
                        const method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
                        if (method === 'POST' && url && !isNoiseUrl(url)) {
                          netRequestCount++;
                        }
                        return origFetch.apply(this, arguments);
                      };
                    }
                  } catch (e) {}
                  try {
                    const XHR = window.XMLHttpRequest;
                    if (XHR && XHR.prototype && !XHR.prototype.__mpXhrWrapped) {
                      XHR.prototype.__mpXhrWrapped = true;
                      const origOpen = XHR.prototype.open;
                      const origSend = XHR.prototype.send;
                      XHR.prototype.open = function(method, url) {
                        this.__mpMethod = String(method || 'GET').toUpperCase();
                        this.__mpUrl = String(url || '');
                        return origOpen.apply(this, arguments);
                      };
                      XHR.prototype.send = function() {
                        if (this.__mpMethod === 'POST' && this.__mpUrl && !isNoiseUrl(this.__mpUrl)) {
                          netRequestCount++;
                        }
                        return origSend.apply(this, arguments);
                      };
                    }
                  } catch (e) {}
                }
                installNetworkSpy();

                // --- Floating Compact HUD Panel ---
                let panelEl = null;
                let panelNumEl = null;
                let panelOldPassEl = null;
                let panelNewPassEl = null;
                let panelCopyCookiesBtn = null;
                let panelRestartBtn = null;
                let panelStatusEl = null;
                let panelDismissed = false;

                function copyTextWithFeedback(el, value, label, defaultText) {
                  if (!value) return;
                  let ok = false;
                  try {
                    if (window.BlastMetaBridge && typeof window.BlastMetaBridge.copyText === 'function') {
                      ok = Boolean(window.BlastMetaBridge.copyText(label || 'Meta Pass', value));
                    }
                  } catch (e) {}
                  if (!ok && navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
                    navigator.clipboard.writeText(value).catch(function() {});
                  }
                  if (el) {
                    el.textContent = 'Copied ✓';
                    setTimeout(function() {
                      syncPanelValues();
                    }, 900);
                  }
                }

                function setStatus(msg) {
                  if (panelStatusEl && msg) {
                    panelStatusEl.textContent = msg;
                  }
                }

                function syncPanelValues() {
                  const st = readBridgeState();
                  const fullPhone = formatFullPhone(st.generatedNumber);
                  const oldPass = String(st.password || DEFAULT_PASSWORD) || DEFAULT_PASSWORD;
                  const newPass = String(st.manageNewPassword || '');
                  const cookies = String(st.manageIgCookies || '');
                  if (panelNumEl) {
                    panelNumEl.textContent = fullPhone || 'No number';
                  }
                  if (panelOldPassEl) {
                    panelOldPassEl.textContent = 'Old: ' + oldPass;
                  }
                  if (panelNewPassEl) {
                    panelNewPassEl.textContent = newPass ? ('New: ' + newPass) : 'New: (pending)';
                    panelNewPassEl.style.borderColor = newPass ? 'rgba(74,222,128,.55)' : 'rgba(255,255,255,.16)';
                    panelNewPassEl.style.color = newPass ? '#bbf7d0' : '#cbd5e1';
                  }
                  if (panelCopyCookiesBtn) {
                    panelCopyCookiesBtn.textContent = cookies ? 'Copy Cookies ✓' : 'Copy Cookies';
                    panelCopyCookiesBtn.style.background = cookies ? '#15803d' : '#334155';
                  }
                  if (panelRestartBtn) {
                    panelRestartBtn.textContent = st.managePassCompleted ? 'Manage Again' : 'Restart Pass';
                    panelRestartBtn.style.background = st.managePassCompleted ? '#0284c7' : '#4f46e5';
                  }
                }

                function showPanel() {
                  if (!window.__blastManagePassEnabled || panelDismissed) return;
                  if (document.getElementById('meta-manage-pass-panel')) {
                    syncPanelValues();
                    return;
                  }
                  const target = document.body || document.documentElement;
                  if (!target) return;

                  panelEl = document.createElement('div');
                  panelEl.id = 'meta-manage-pass-panel';
                  panelEl.style.cssText = [
                    'position:fixed', 'top:10px', 'right:10px', 'z-index:2147483647',
                    'box-sizing:border-box', 'width:144px', 'padding:5px 6px',
                    'border-radius:8px', 'background:rgba(15,23,42,.92)',
                    'backdrop-filter:blur(10px)', '-webkit-backdrop-filter:blur(10px)',
                    'border:1px solid rgba(129,140,248,.45)',
                    'box-shadow:0 4px 14px rgba(0,0,0,.4)',
                    'color:#f8fafc', 'font:10px/1.22 Arial,sans-serif',
                    'user-select:none', '-webkit-user-select:none'
                  ].join(';');

                  const header = document.createElement('div');
                  header.textContent = 'MANAGE PASS';
                  header.style.cssText = [
                    'height:12px', 'margin:0 0 4px', 'padding:0 1px',
                    'display:flex', 'align-items:center', 'justify-content:space-between',
                    'color:#a5b4fc', 'font-size:8px', 'font-weight:700',
                    'letter-spacing:.8px', 'cursor:move', 'touch-action:none'
                  ].join(';');

                  const close = document.createElement('span');
                  close.textContent = '×';
                  close.setAttribute('role', 'button');
                  close.style.cssText = 'font-size:14px;line-height:10px;padding:0 2px;color:#fff;cursor:pointer;letter-spacing:0;';
                  close.addEventListener('pointerdown', function(e) { e.stopPropagation(); });
                  close.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    panelDismissed = true;
                    panelEl.remove();
                  });
                  header.appendChild(close);

                  panelRestartBtn = document.createElement('button');
                  panelRestartBtn.type = 'button';
                  panelRestartBtn.textContent = 'Restart Pass';
                  panelRestartBtn.style.cssText = [
                    'width:100%', 'padding:3px 4px', 'margin-bottom:3px',
                    'border:none', 'border-radius:5px', 'background:#4f46e5',
                    'color:#fff', 'font-size:9px', 'font-weight:700', 'cursor:pointer'
                  ].join(';');
                  panelRestartBtn.addEventListener('pointerdown', function(e) { e.stopPropagation(); });
                  panelRestartBtn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    setStatus('Restarting...');
                    try {
                      if (window.BlastMetaBridge && typeof window.BlastMetaBridge.requestManagePass === 'function') {
                        window.BlastMetaBridge.requestManagePass();
                      }
                    } catch (err) {}
                  });

                  const rowStyle = 'width:100%;box-sizing:border-box;padding:3px 4px;border-radius:5px;margin-bottom:3px;font-size:9px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;cursor:pointer;text-align:center;';

                  panelNumEl = document.createElement('div');
                  panelNumEl.style.cssText = rowStyle + 'background:rgba(56,189,248,.16);border:1px solid rgba(56,189,248,.32);color:#e0f2fe;';
                  panelNumEl.addEventListener('click', function() {
                    const st = readBridgeState();
                    const full = formatFullPhone(st.generatedNumber);
                    if (full) copyTextWithFeedback(panelNumEl, full, 'IG Phone');
                  });

                  panelOldPassEl = document.createElement('div');
                  panelOldPassEl.style.cssText = rowStyle + 'background:rgba(255,255,255,.09);border:1px solid rgba(255,255,255,.15);color:#e2e8f0;';
                  panelOldPassEl.addEventListener('click', function() {
                    const st = readBridgeState();
                    const oldP = String(st.password || DEFAULT_PASSWORD) || DEFAULT_PASSWORD;
                    copyTextWithFeedback(panelOldPassEl, oldP, 'Old Password');
                  });

                  panelNewPassEl = document.createElement('div');
                  panelNewPassEl.style.cssText = rowStyle + 'background:rgba(34,197,94,.12);border:1px solid rgba(255,255,255,.16);color:#cbd5e1;';
                  panelNewPassEl.addEventListener('click', function() {
                    const st = readBridgeState();
                    if (st.manageNewPassword) copyTextWithFeedback(panelNewPassEl, st.manageNewPassword, 'New Password');
                  });

                  panelCopyCookiesBtn = document.createElement('button');
                  panelCopyCookiesBtn.type = 'button';
                  panelCopyCookiesBtn.textContent = 'Copy Cookies';
                  panelCopyCookiesBtn.style.cssText = [
                    'width:100%', 'padding:3px 4px', 'margin-bottom:3px',
                    'border:none', 'border-radius:5px', 'background:#334155',
                    'color:#fff', 'font-size:9px', 'font-weight:700', 'cursor:pointer'
                  ].join(';');
                  panelCopyCookiesBtn.addEventListener('pointerdown', function(e) { e.stopPropagation(); });
                  panelCopyCookiesBtn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    try {
                      if (window.BlastMetaBridge && typeof window.BlastMetaBridge.copyInstagramCookies === 'function') {
                        const ok = Boolean(window.BlastMetaBridge.copyInstagramCookies());
                        panelCopyCookiesBtn.textContent = ok ? 'Copied Cookies ✓' : 'No cookies yet';
                        setTimeout(syncPanelValues, 1000);
                      }
                    } catch (err) {}
                  });

                  panelStatusEl = document.createElement('div');
                  panelStatusEl.textContent = 'Ready';
                  panelStatusEl.style.cssText = 'color:#93c5fd;font-size:8.5px;line-height:1.2;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;';

                  panelEl.append(header, panelRestartBtn, panelNumEl, panelOldPassEl, panelNewPassEl, panelCopyCookiesBtn, panelStatusEl);
                  target.appendChild(panelEl);
                  syncPanelValues();

                  let dragging = false;
                  let startX = 0, startY = 0;
                  const latestPos = readBridgeState();
                  let originX = Number(latestPos.panelX) || 0;
                  let originY = Number(latestPos.panelY) || 0;
                  panelEl.style.transform = 'translate3d(' + originX + 'px, ' + originY + 'px, 0)';

                  const beginDrag = function(e) {
                    if (e.target === close) return;
                    dragging = true;
                    startX = e.clientX - originX;
                    startY = e.clientY - originY;
                    try { panelEl.setPointerCapture(e.pointerId); } catch (err) {}
                    e.preventDefault();
                  };
                  const moveDrag = function(e) {
                    if (!dragging) return;
                    originX = Math.round(e.clientX - startX);
                    originY = Math.round(e.clientY - startY);
                    panelEl.style.transform = 'translate3d(' + originX + 'px, ' + originY + 'px, 0)';
                  };
                  const endDrag = function() {
                    if (!dragging) return;
                    dragging = false;
                    saveBridgePatch({ panelX: originX, panelY: originY });
                  };
                  header.addEventListener('pointerdown', beginDrag);
                  panelEl.addEventListener('pointermove', moveDrag);
                  panelEl.addEventListener('pointerup', endDrag);
                  panelEl.addEventListener('pointercancel', endDrag);
                }

                // --- DOM & Page-World Helpers ---
                function isVisible(el) {
                  if (!el || !el.isConnected) return false;
                  if (el.closest('#meta-manage-pass-panel')) return false;
                  const r = el.getBoundingClientRect();
                  if (r.width <= 0 || r.height <= 0) return false;
                  const cs = getComputedStyle(el);
                  return cs.display !== 'none' && cs.visibility !== 'hidden' && Number(cs.opacity) > 0.05;
                }

                function isEnabled(el) {
                  return Boolean(
                    el &&
                    !el.disabled &&
                    !el.hasAttribute('disabled') &&
                    el.getAttribute('aria-disabled') !== 'true'
                  );
                }

                function isBtnActive(el) {
                  if (!el || !isVisible(el) || !isEnabled(el)) return false;
                  const cs = getComputedStyle(el);
                  return Number(cs.opacity) >= 0.85 && cs.pointerEvents !== 'none';
                }

                function getElTextOnly(el) {
                  if (!el) return '';
                  if (el.tagName === 'INPUT') {
                    return (el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                  }
                  const txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                  if (txt) return txt;
                  return (el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                }

                function getElLabel(el) {
                  if (!el) return '';
                  if (el.tagName === 'INPUT') {
                    return (el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                  }
                  return ((el.innerText || el.textContent || '') + ' ' + (el.getAttribute('aria-label') || ''))
                    .replace(/\s+/g, ' ')
                    .trim();
                }

                function getLoginButtonPriority(el) {
                  const tag = el.tagName.toLowerCase();
                  if (tag === 'button' || tag === 'input') return 3;
                  if (el.getAttribute('role') === 'button') return 2;
                  return 1;
                }

                function getReactInfo(node) {
                  if (!node) return { props: null, fiberProps: null };
                  try {
                    const keys = Object.keys(node);
                    const propsKey = keys.find(function(k) { return k.indexOf('__reactProps') === 0; }) || null;
                    const fiberKey = keys.find(function(k) {
                      return k.indexOf('__reactFiber') === 0 || k.indexOf('__reactInternalInstance') === 0;
                    }) || null;
                    const props = propsKey ? node[propsKey] : null;
                    const fiberProps = (fiberKey && node[fiberKey]) ? node[fiberKey].memoizedProps : null;
                    return { props: props, fiberProps: fiberProps };
                  } catch (e) {
                    return { props: null, fiberProps: null };
                  }
                }

                function findBestReactClickable(rootEl) {
                  if (!rootEl) return null;
                  const chain = [];
                  let cur = rootEl;
                  for (let i = 0; i < 7 && cur && cur.tagName; i++) {
                    chain.push(cur);
                    cur = cur.parentElement;
                  }
                  try {
                    const kids = Array.from(rootEl.querySelectorAll('*')).slice(0, 12);
                    kids.forEach(function(k) { chain.push(k); });
                  } catch (e) {}
                  for (let i = 0; i < chain.length; i++) {
                    const node = chain[i];
                    const info = getReactInfo(node);
                    const src = info.props || info.fiberProps;
                    if (!src) continue;
                    const handlerNames = ['onClick', 'onPress', 'onPointerUp', 'onMouseUp', 'onTouchEnd'];
                    for (let h = 0; h < handlerNames.length; h++) {
                      const fnName = handlerNames[h];
                      if (typeof src[fnName] === 'function') {
                        return { node: node, fnName: fnName, fn: src[fnName] };
                      }
                    }
                  }
                  return null;
                }

                function triggerReactHandler(match) {
                  if (!match || typeof match.fn !== 'function') return false;
                  try {
                    const t = match.node;
                    const r = t.getBoundingClientRect();
                    const cx = r.left + r.width / 2;
                    const cy = r.top + r.height / 2;
                    const nat = new MouseEvent('click', { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 });
                    const syn = {
                      type: 'click',
                      target: t,
                      currentTarget: t,
                      nativeEvent: nat,
                      bubbles: true,
                      cancelable: true,
                      defaultPrevented: false,
                      isDefaultPrevented: function() { return false; },
                      isPropagationStopped: function() { return false; },
                      preventDefault: function() {},
                      stopPropagation: function() {},
                      persist: function() {},
                      clientX: cx,
                      clientY: cy,
                      button: 0
                    };
                    match.fn(syn);
                    return true;
                  } catch (e) {
                    return false;
                  }
                }

                function cleanClick(el, attemptMode) {
                  if (!el || !isEnabled(el)) return false;
                  const anchor = el.tagName === 'A' ? el : el.closest('a');
                  if (anchor && anchor.getAttribute('target') === '_blank') {
                    anchor.removeAttribute('target');
                  }
                  const rect = el.getBoundingClientRect();
                  const cx = rect.left + rect.width / 2;
                  const cy = rect.top + rect.height / 2;
                  const hit = document.elementFromPoint(cx, cy);
                  const sameOrChild = Boolean(hit && (hit === el || el.contains(hit) || hit.contains(el)));

                  try {
                    if (attemptMode === 2 && hit && sameOrChild) {
                      hit.click();
                      return true;
                    }
                    if (attemptMode === 3) {
                      el.focus({ preventScroll: true });
                      ['keydown', 'keypress', 'keyup'].forEach(function(ev) {
                        el.dispatchEvent(new KeyboardEvent(ev, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
                      });
                      el.click();
                      return true;
                    }
                    if (attemptMode === 4) {
                      const target = (hit && sameOrChild) ? hit : el;
                      const evOpts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0, buttons: 1 };
                      try { target.dispatchEvent(new PointerEvent('pointerdown', Object.assign({}, evOpts, { pointerId: 1, pointerType: 'mouse', isPrimary: true }))); } catch (_) {}
                      target.dispatchEvent(new MouseEvent('mousedown', evOpts));
                      try { target.dispatchEvent(new PointerEvent('pointerup', Object.assign({}, evOpts, { pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: 0 }))); } catch (_) {}
                      target.dispatchEvent(new MouseEvent('mouseup', Object.assign({}, evOpts, { buttons: 0 })));
                      target.click();
                      return true;
                    }
                    if (attemptMode === 5) {
                      const target = (hit && sameOrChild) ? hit : el;
                      try {
                        const touch = new Touch({ identifier: Date.now() % 10000, target: target, clientX: cx, clientY: cy, pageX: cx, pageY: cy });
                        target.dispatchEvent(new TouchEvent('touchstart', { bubbles: true, cancelable: true, touches: [touch], targetTouches: [touch], changedTouches: [touch] }));
                        target.dispatchEvent(new TouchEvent('touchend', { bubbles: true, cancelable: true, touches: [], targetTouches: [], changedTouches: [touch] }));
                      } catch (_) {}
                      target.click();
                      return true;
                    }
                    if (attemptMode === 6) {
                      const p = el.parentElement;
                      if (p && p.getBoundingClientRect().height <= 100) {
                        p.click();
                      }
                      el.click();
                      return true;
                    }
                    el.click();
                    return true;
                  } catch (err) {
                    try {
                      el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                      return true;
                    } catch (e2) {
                      return false;
                    }
                  }
                }

                const screenClickState = Object.create(null);

                async function smartClickElement(el, tag, didTransitionFn, extraFallbackFn) {
                  if (!el || !isVisible(el) || !isEnabled(el)) return { attempted: false, worked: false };

                  const now = Date.now();
                  const st = screenClickState[tag] || (screenClickState[tag] = { lastAttemptAt: 0, tries: 0 });
                  if (now - st.lastAttemptAt < 4200) {
                    return { attempted: false, worked: false, throttled: true };
                  }
                  st.lastAttemptAt = now;
                  st.tries++;

                  const anchor = el.tagName === 'A' ? el : el.closest('a');
                  if (anchor && anchor.getAttribute('target') === '_blank') {
                    anchor.removeAttribute('target');
                  }

                  const reactMatch = findBestReactClickable(el);
                  const bestDom = (reactMatch && reactMatch.node && reactMatch.node.getBoundingClientRect().height <= 200) ? reactMatch.node : el;

                  const didWork = function(netBefore) {
                    if (netRequestCount > netBefore) return true;
                    if (didTransitionFn && didTransitionFn()) return true;
                    if (document.querySelector('[role="progressbar"], svg[aria-label*="Loading" i]')) return true;
                    return false;
                  };

                  const steps = [];
                  if (reactMatch) {
                    steps.push(function() { triggerReactHandler(reactMatch); });
                  }
                  steps.push(function() { cleanClick(bestDom, 1); });
                  steps.push(function() { cleanClick(bestDom, 2); });
                  steps.push(function() { cleanClick(bestDom, 4); });
                  steps.push(function() { cleanClick(bestDom, 5); });
                  steps.push(function() {
                    cleanClick(el, 3);
                    cleanClick(el, 6);
                    if (typeof extraFallbackFn === 'function') extraFallbackFn();
                  });

                  const netInitial = netRequestCount;
                  let worked = false;
                  for (let i = 0; i < steps.length; i++) {
                    const netBefore = netRequestCount;
                    steps[i]();
                    for (let w = 0; w < 5; w++) {
                      await sleep(140);
                      if (didWork(netBefore)) {
                        worked = true;
                        break;
                      }
                    }
                    if (worked) break;
                  }

                  if (!worked) {
                    await sleep(300);
                    if (didWork(netInitial)) worked = true;
                  }
                  return { attempted: true, worked: worked };
                }

                const nativeInputSetter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')
                  ? Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set
                  : null;

                function setInputVal(el, val) {
                  if (!el || el.disabled) return false;
                  const strVal = String(val);
                  if (el.value === strVal) return true;

                  el.focus({ preventScroll: true });
                  try {
                    if (el._valueTracker && typeof el._valueTracker.setValue === 'function') {
                      el._valueTracker.setValue(strVal === '' ? ' ' : '');
                    }
                  } catch (e) {}

                  if (nativeInputSetter) {
                    nativeInputSetter.call(el, strVal);
                  } else {
                    el.value = strVal;
                  }

                  try {
                    el.dispatchEvent(new InputEvent('input', {
                      bubbles: true,
                      cancelable: true,
                      composed: true,
                      inputType: strVal === '' ? 'deleteContentBackward' : 'insertText',
                      data: strVal
                    }));
                  } catch (e) {
                    el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                  }
                  el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));

                  if (el.value !== strVal) {
                    try {
                      if (typeof el.select === 'function') el.select();
                      if (strVal === '') document.execCommand('delete', false);
                      else document.execCommand('insertText', false, strVal);
                      el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                      el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                    } catch (e) {}
                  }
                  return el.value === strVal;
                }

                async function smartFillOnce(inp, val) {
                  if (!inp) return false;
                  const strVal = String(val);
                  if (inp.value === strVal) return true;
                  setInputVal(inp, strVal);
                  try {
                    inp.dispatchEvent(new Event('blur', { bubbles: true }));
                    inp.blur();
                  } catch (e) {}
                  await sleep(180);
                  return inp.value === strVal;
                }

                function greenCheck(field) {
                  if (!field || !field.isConnected || !field.value.trim()) return false;
                  const rect = field.getBoundingClientRect();
                  const containers = [
                    field.parentElement,
                    field.parentElement && field.parentElement.parentElement,
                    field.parentElement && field.parentElement.parentElement && field.parentElement.parentElement.parentElement
                  ].filter(Boolean);
                  const reBad = /unavailable|not available|invalid|error|cross/i;
                  const reGood = /available|success|checkmark|check-icon|valid/i;

                  for (let c = 0; c < containers.length; c++) {
                    const icons = Array.from(containers[c].querySelectorAll('svg,[role="img"],[aria-label],[data-testid],[title]'));
                    for (let i = 0; i < icons.length; i++) {
                      const icon = icons[i];
                      if (!isVisible(icon)) continue;
                      const r = icon.getBoundingClientRect();
                      if (
                        r.width < 8 || r.height < 8 ||
                        Math.abs(r.top + r.height / 2 - (rect.top + rect.height / 2)) > 25 ||
                        r.left < rect.right - 45 ||
                        r.left > rect.right + 35
                      ) continue;

                      const desc = [
                        icon.getAttribute('aria-label'),
                        icon.getAttribute('data-testid'),
                        icon.getAttribute('title'),
                        icon.getAttribute('class'),
                        icon.getAttribute('color'),
                        icon.getAttribute('style')
                      ].join(' ').toLowerCase();

                      if (reBad.test(desc)) continue;
                      if (reGood.test(desc)) return true;

                      const svg = icon.tagName.toLowerCase() === 'svg' ? icon : (icon.querySelector ? icon.querySelector('svg') : null);
                      if (svg) {
                        const kids = Array.from(svg.querySelectorAll('*'));
                        const styleParts = [
                          getComputedStyle(svg).color,
                          getComputedStyle(svg).fill,
                          getComputedStyle(svg).stroke
                        ];
                        for (let k = 0; k < kids.length; k++) {
                          const s = getComputedStyle(kids[k]);
                          styleParts.push(s.color, s.fill, s.stroke);
                        }
                        const styleText = styleParts.join(' ').toLowerCase();
                        const green =
                          /rgb\(\s*(?:0|[0-9]{1,2})\s*,\s*(?:1[0-9]{1,2}|2[0-5][0-9])\s*,\s*(?:0|[0-9]{1,2})\s*\)/.test(styleText) ||
                          /#(?:008000|00a000|00a650|16a34a|22c55e)\b/i.test(styleText);
                        if (green) return true;
                      }
                    }
                  }
                  return false;
                }

                function findElementByText(regex, minW, minH, maxH) {
                  const mw = minW || 0;
                  const mh = minH || 0;
                  const xh = maxH || 200;
                  const primaryBtns = Array.from(
                    document.querySelectorAll('button, div[role="button"], [role="button"], div[tabindex="0"], a[role="button"], input[type="submit"], input[type="button"], a')
                  ).filter(function(el) { return isVisible(el) && isEnabled(el); });

                  const exactMatches = primaryBtns.filter(function(el) {
                    const txt = getElTextOnly(el);
                    const aria = (el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    if (!regex.test(txt) && !(aria && regex.test(aria))) return false;
                    const rect = el.getBoundingClientRect();
                    return rect.width >= mw && rect.height >= mh && rect.height <= xh;
                  });

                  if (exactMatches.length > 0) {
                    exactMatches.sort(function(a, b) {
                      const pDiff = getLoginButtonPriority(b) - getLoginButtonPriority(a);
                      if (pDiff !== 0) return pDiff;
                      return b.getBoundingClientRect().width - a.getBoundingClientRect().width;
                    });
                    return exactMatches[0];
                  }

                  const leafEls = Array.from(document.querySelectorAll('span, div, p, b, strong'))
                    .filter(function(el) { return isVisible(el) && el.children.length <= 2; });
                  const leafMatches = leafEls.filter(function(el) { return regex.test(getElTextOnly(el)); });
                  if (leafMatches.length > 0) {
                    leafMatches.sort(function(a, b) {
                      return b.getBoundingClientRect().top - a.getBoundingClientRect().top;
                    });
                    for (let i = 0; i < leafMatches.length; i++) {
                      const leaf = leafMatches[i];
                      let target = leaf.closest('button, div[role="button"], [role="button"], div[tabindex="0"], a, label');
                      if (!target) {
                        let cur = leaf;
                        for (let j = 0; j < 4 && cur && cur.parentElement; j++) {
                          const p = cur.parentElement;
                          const pr = p.getBoundingClientRect();
                          if (pr.width >= mw && pr.height >= mh && pr.height <= xh && pr.width < window.innerWidth * 0.98) {
                            target = p;
                          }
                          cur = p;
                        }
                        if (!target) target = leaf;
                      }
                      if (isVisible(target) && isEnabled(target)) {
                        const r = target.getBoundingClientRect();
                        if (r.width >= mw && r.height >= mh && r.height <= xh) {
                          return target;
                        }
                      }
                    }
                  }
                  return null;
                }

                function findLoginSubmitButton(passInp, userInp) {
                  const candidates = Array.from(
                    document.querySelectorAll('button, input[type="submit"], input[type="button"], div[role="button"], [role="button"], div[tabindex="0"]')
                  ).filter(isVisible);

                  const reLogin = /^log\s*in$/i;
                  const allNamed = candidates.filter(function(el) {
                    const txt = getElTextOnly(el);
                    const aria = (el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    const lbl = getElLabel(el);
                    if (!reLogin.test(txt) && !(aria && reLogin.test(aria)) && !reLogin.test(lbl)) return false;
                    const r = el.getBoundingClientRect();
                    return r.width >= 60 && r.height >= 24 && r.height <= 120;
                  });

                  const enabledMatches = allNamed.filter(isEnabled);
                  if (enabledMatches.length > 0) {
                    enabledMatches.sort(function(a, b) {
                      const pDiff = getLoginButtonPriority(b) - getLoginButtonPriority(a);
                      if (pDiff !== 0) return pDiff;
                      return b.getBoundingClientRect().width - a.getBoundingClientRect().width;
                    });
                    return { btn: enabledMatches[0] };
                  }

                  const form = (passInp && passInp.closest('form')) || (userInp && userInp.closest('form'));
                  if (form) {
                    const formBtn = Array.from(form.querySelectorAll('button[type="submit"], input[type="submit"], button, [role="button"]'))
                      .find(function(el) { return isVisible(el) && isEnabled(el); });
                    if (formBtn) return { btn: formBtn };
                  }
                  return { btn: null };
                }

                function findMarkedMetaOptionElement(fullPhone, username) {
                  const phoneKey = String(fullPhone || '').toLowerCase();
                  const userKey = String(username || '').toLowerCase();
                  const candidates = Array.from(
                    document.querySelectorAll('[role="button"], button, a, div[tabindex="0"], div')
                  ).filter(function(el) {
                    if (!isVisible(el)) return false;
                    const r = el.getBoundingClientRect();
                    if (r.width < 160 || r.height < 42 || r.height > 170) return false;
                    const txt = (el.innerText || '').trim().toLowerCase();
                    if (!txt || txt.length > 180) return false;
                    if (txt.indexOf('find another account') !== -1 || txt.indexOf('no instagram profile found') !== -1) return false;
                    if (phoneKey && txt.indexOf(phoneKey) !== -1) return true;
                    if (userKey && txt.indexOf(userKey) !== -1) return true;
                    if (/\+\d{6,}/.test(txt) || /[a-z0-9._]+_[0-9]+/.test(txt)) return true;
                    return false;
                  });

                  if (!candidates.length) return null;
                  candidates.sort(function(a, b) {
                    return (b.getBoundingClientRect().width * b.getBoundingClientRect().height) -
                      (a.getBoundingClientRect().width * a.getBoundingClientRect().height);
                  });
                  const chosen = candidates.find(function(el) { return el.getBoundingClientRect().height <= 150; }) ||
                    candidates[candidates.length - 1];
                  return chosen.closest('[role="button"], button, a, div[tabindex="0"]') || chosen;
                }

                function findInstagramVisibleError() {
                  const alertEls = Array.from(
                    document.querySelectorAll('[role="alert"], #slfErrorAlert, [data-testid="login-error-message"], p, span, div')
                  ).filter(function(el) { return isVisible(el) && el.children.length <= 2; });

                  const reErr = /sorry, your password|incorrect password|wrong password|problem logging you into|couldn't find an account|please wait a few minutes|try again later|something went wrong|invalid username|suspended|disabled/i;
                  for (let i = 0; i < alertEls.length; i++) {
                    const txt = (alertEls[i].innerText || alertEls[i].textContent || '').replace(/\s+/g, ' ').trim();
                    if (txt && txt.length <= 220 && reErr.test(txt)) return txt;
                  }
                  return '';
                }

                function generateRandomPassword() {
                  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#';
                  let out = 'Meta@';
                  for (let i = 0; i < 8; i++) {
                    out += chars.charAt(Math.floor(Math.random() * chars.length));
                  }
                  return out;
                }

                function generateFallbackName() {
                  const firsts = ['Rakibul', 'Tanvir', 'Mehedi', 'Sakib', 'Imran', 'Fahim', 'Nayeem', 'Rassel', 'Arman', 'Ashik'];
                  const lasts = ['Hasan', 'Ahmed', 'Khan', 'Chowdhury', 'Sarker', 'Talukdar', 'Bhuiyan', 'Mia', 'Rahman', 'Ali'];
                  return firsts[Math.floor(Math.random() * firsts.length)] + ' ' + lasts[Math.floor(Math.random() * lasts.length)];
                }

                function generateFallbackUsername(fullName) {
                  const base = String(fullName || 'user')
                    .toLowerCase()
                    .replace(/[^a-z0-9]+/g, '.')
                    .replace(/^\.+|\.+$/g, '') || 'meta.user';
                  const suffix = String(1000 + Math.floor(Math.random() * 9000));
                  return base + '_' + suffix;
                }

                // Local single-page flags (avoid repeating login/fill in same page instance)
                let pageLoginFilledOnce = false;
                let pageLoginSubmittedOnce = false;
                let stepNameFilledOnce = false;
                let stepUserFilledOnce = false;
                let stepUserSeenAt = 0;
                let stepNewPassFilledOnce = false;
                let igBusy = false;

                async function runExactFlow() {
                  if (!isRunning() || igBusy) return;
                  igBusy = true;
                  try {
                    const st = readBridgeState();
                    syncPanelValues();

                    const bodyText = document.body ? (document.body.innerText || '') : '';
                    if (/confirm you're human|confirm your identity|captcha/i.test(bodyText)) {
                      setStatus('Human check - solve to continue');
                      return;
                    }

                    const fullPhone = formatFullPhone(st.generatedNumber);
                    const oldPass = String(st.password || DEFAULT_PASSWORD) || DEFAULT_PASSWORD;
                    const href = location.href || '';

                    // =============================================================
                    // PART A: ACCOUNTS CENTER (accountscenter.instagram.com/manage/)
                    // Top-down: Screen 14 -> 13 -> 12 -> 11 -> 10 -> 9 -> 8
                    // =============================================================
                    if (href.indexOf('/manage/') !== -1 || href.indexOf('accountscenter.instagram.com') !== -1) {
                      // Screen 14: You're all set -> OK -> Capture IG cookies
                      if (/you['’]re all set/i.test(bodyText) && !st.stepOk14Done) {
                        const okBtn = findElementByText(/^ok$/i, 60, 26, 120);
                        if (okBtn && isBtnActive(okBtn)) {
                          setStatus('S14: Clicking OK...');
                          const res = await smartClickElement(
                            okBtn,
                            'S14',
                            function() { return !/you['’]re all set/i.test((document.body && document.body.innerText) || ''); }
                          );
                          if (res.worked) {
                            saveBridgePatch({ stepOk14Done: true });
                            await sleep(1500);
                            let capturedCookies = '';
                            try {
                              if (window.BlastMetaBridge && typeof window.BlastMetaBridge.captureInstagramCookies === 'function') {
                                capturedCookies = String(window.BlastMetaBridge.captureInstagramCookies() || '');
                              }
                            } catch (e) {}
                            saveBridgePatch({
                              manageIgCookies: capturedCookies,
                              managePassCompleted: true,
                              managePassActive: false
                            });
                            syncPanelValues();
                            setStatus(capturedCookies ? 'Done! Pass & Cookies ready' : 'Done! New Pass ready');
                          }
                        }
                        return;
                      }

                      // Screen 13: Finish moving -> Yes, finish moving
                      if (/finish moving/i.test(bodyText) && !/you['’]re all set/i.test(bodyText) && !st.stepFinishMovingDone) {
                        const finBtn = findElementByText(/^yes,?\s*finish moving$/i, 60, 26, 120);
                        if (finBtn && isBtnActive(finBtn)) {
                          setStatus('S13: Finish moving...');
                          const res = await smartClickElement(
                            finBtn,
                            'S13',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return /you['’]re all set/i.test(t) || !/finish moving/i.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            const t = (document.body && document.body.innerText) || '';
                            if (/you['’]re all set/i.test(t) || !/finish moving/i.test(t)) {
                              saveBridgePatch({ stepFinishMovingDone: true });
                            }
                          }
                        }
                        return;
                      }

                      // Screen 12: Create new password + Continue
                      const s12PassInp = Array.from(document.querySelectorAll('input'))
                        .filter(isVisible)
                        .find(function(i) {
                          return i.type === 'password' || /password/i.test((i.placeholder || '') + ' ' + (i.getAttribute('aria-label') || ''));
                        });
                      if (
                        s12PassInp &&
                        /create a password to set up|move\s+\S+\s+into a new meta account/i.test(bodyText) &&
                        !st.stepNewPassDone
                      ) {
                        if ((!stepNewPassFilledOnce && !s12PassInp.value) || !st.manageNewPassword) {
                          const newPass = st.manageNewPassword || generateRandomPassword();
                          await smartFillOnce(s12PassInp, newPass);
                          saveBridgePatch({ manageNewPassword: newPass });
                          syncPanelValues();
                          stepNewPassFilledOnce = true;
                        } else if (s12PassInp.value && !st.manageNewPassword) {
                          saveBridgePatch({ manageNewPassword: s12PassInp.value });
                          syncPanelValues();
                        }
                        const contBtn = findElementByText(/^continue$/i, 60, 26, 120);
                        if (contBtn && isBtnActive(contBtn)) {
                          setStatus('S12: Clicking Continue...');
                          const res = await smartClickElement(
                            contBtn,
                            'S12',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return /finish moving/i.test(t) || !document.body.contains(s12PassInp);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            const t = (document.body && document.body.innerText) || '';
                            if (/finish moving/i.test(t) || !isVisible(s12PassInp)) {
                              saveBridgePatch({ stepNewPassDone: true });
                            }
                          }
                        } else {
                          setStatus('S12: Waiting Continue...');
                        }
                        return;
                      }

                      // Screen 11: You will lose access to Meta Account features -> Continue
                      if (/you will lose access to meta account features/i.test(bodyText) && !st.stepLoseAccessDone) {
                        const contBtn = findElementByText(/^continue$/i, 60, 26, 120);
                        if (contBtn && isBtnActive(contBtn)) {
                          setStatus('S11: Clicking Continue...');
                          const res = await smartClickElement(
                            contBtn,
                            'S11',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return !/you will lose access to meta account features/i.test(t) || /create a password to set up/i.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            if (!/you will lose access to meta account features/i.test((document.body && document.body.innerText) || '')) {
                              saveBridgePatch({ stepLoseAccessDone: true });
                            }
                          }
                        }
                        return;
                      }

                      // Screen 10: Are you sure you want to move -> Yes, continue
                      if (
                        /are you sure you want to move/i.test(bodyText) &&
                        !/you will lose access to meta account features|create a password to set up|finish moving|you['’]re all set/i.test(bodyText) &&
                        !st.stepYesContinueDone
                      ) {
                        const yesBtn = findElementByText(/yes,?\s*continue/i, 80, 30, 180);
                        if (yesBtn && isBtnActive(yesBtn)) {
                          setStatus('S10: Yes, continue...');
                          const res = await smartClickElement(
                            yesBtn,
                            'S10',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return /you will lose access to meta account features/i.test(t) || !/are you sure you want to move/i.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            if (!/are you sure you want to move/i.test((document.body && document.body.innerText) || '')) {
                              saveBridgePatch({ stepYesContinueDone: true });
                            }
                          }
                        }
                        return;
                      }

                      // Screen 9: Move into a new Meta Account
                      const reScreen9 = /move (?:into a new|out of this) meta account|move your instagram profile (?:out of this|into a new) meta account/i;
                      if (
                        reScreen9.test(bodyText) &&
                        !/are you sure you want to move|you will lose access to meta account features|create a password to set up|finish moving|you['’]re all set/i.test(bodyText) &&
                        !st.stepMoveOutDone
                      ) {
                        const moveBtn =
                          findElementByText(/move (?:into a new|out of this) meta account/i, 100, 34, 220) ||
                          findElementByText(/move your instagram profile (?:out of this|into a new) meta account/i, 100, 34, 220);
                        if (moveBtn && isBtnActive(moveBtn)) {
                          setStatus('S9: Move Meta Account...');
                          const res = await smartClickElement(
                            moveBtn,
                            'S9',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return /are you sure you want to move/i.test(t) || !reScreen9.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            const t = (document.body && document.body.innerText) || '';
                            if (/are you sure you want to move/i.test(t) || !reScreen9.test(t)) {
                              saveBridgePatch({ stepMoveOutDone: true });
                            }
                          }
                        }
                        return;
                      }

                      // Screen 8: Manage account -> Manage button beside Instagram
                      if (/manage account/i.test(bodyText) && !st.stepManageClickDone) {
                        const igContainers = Array.from(document.querySelectorAll('div, section')).filter(function(el) {
                          if (!isVisible(el)) return false;
                          const txt = el.innerText || '';
                          if (!/\binstagram\b/i.test(txt) || !/\bmanage\b/i.test(txt)) return false;
                          if (/ai,\s*devices/i.test(txt) || /manage account/i.test(txt)) return false;
                          const r = el.getBoundingClientRect();
                          return r.height > 30 && r.height < 240;
                        });
                        igContainers.sort(function(a, b) {
                          return (a.getBoundingClientRect().width * a.getBoundingClientRect().height) -
                            (b.getBoundingClientRect().width * b.getBoundingClientRect().height);
                        });
                        for (let i = 0; i < igContainers.length; i++) {
                          const mgBtn = Array.from(
                            igContainers[i].querySelectorAll('button, div[role="button"], [role="button"], div[tabindex="0"], a')
                          )
                            .filter(function(el) { return isVisible(el) && isEnabled(el); })
                            .find(function(b) { return /^manage$/i.test((b.innerText || '').trim()); });
                          if (mgBtn && isBtnActive(mgBtn)) {
                            setStatus('S8: Clicking Manage...');
                            const res = await smartClickElement(
                              mgBtn,
                              'S8',
                              function() {
                                const t = (document.body && document.body.innerText) || '';
                                return reScreen9.test(t) || !/manage account/i.test(t);
                              }
                            );
                            if (res.worked) {
                              await sleep(700);
                              const t = (document.body && document.body.innerText) || '';
                              if (reScreen9.test(t) || !/manage account/i.test(t)) {
                                saveBridgePatch({ stepManageClickDone: true });
                              }
                            }
                            return;
                          }
                        }
                      }
                      return;
                    }

                    // =============================================================
                    // PART B: INSTAGRAM ONBOARDING & LOGIN (www.instagram.com)
                    // Top-down: Screen 7 -> 6 -> 5 -> 4 -> 3 -> 2 -> 1
                    // =============================================================
                    const hasScreen2To7Overlay =
                      /no instagram profile found|find another account|what's your name|create a username|finish creating your instagram profile|agree to instagram's terms|connect to facebook/i.test(bodyText);

                    if (hasScreen2To7Overlay && !st.stepLoginDone) {
                      saveBridgePatch({ stepLoginDone: true });
                    }

                    // Screen 7: Connect to Facebook / Logged in Home -> same-tab redirect to /manage/
                    if (
                      !st.stepRedirectManageDone &&
                      (/connect to facebook/i.test(bodyText) ||
                        (st.stepS6Done && Boolean(document.querySelector('nav, svg[aria-label="Home"]'))))
                    ) {
                      setStatus('S7 -> Opening Manage...');
                      saveBridgePatch({ stepRedirectManageDone: true });
                      await sleep(400);
                      navigateSameTab(MANAGE_URL);
                      return;
                    }

                    // Screen 6: Agree to Instagram's terms -> I agree
                    if (/agree to instagram's terms/i.test(bodyText) && !st.stepS6Done) {
                      const agreeBtn = findElementByText(/^i agree$/i, 60, 26, 120);
                      if (agreeBtn && isBtnActive(agreeBtn)) {
                        setStatus('S6: Clicking I agree...');
                        const res = await smartClickElement(
                          agreeBtn,
                          'S6',
                          function() {
                            const t = (document.body && document.body.innerText) || '';
                            return !/agree to instagram's terms/i.test(t) || /connect to facebook/i.test(t);
                          }
                        );
                        if (res.worked) {
                          await sleep(700);
                          if (!/agree to instagram's terms/i.test((document.body && document.body.innerText) || '')) {
                            saveBridgePatch({ stepS6Done: true });
                          }
                        }
                      }
                      return;
                    }

                    // Screen 5: Finish creating your Instagram profile -> Allow and create
                    if (/finish creating your instagram profile/i.test(bodyText) && !st.stepS5Done) {
                      const allowBtn = findElementByText(/allow and create/i, 60, 26, 120);
                      if (allowBtn && isBtnActive(allowBtn)) {
                        setStatus('S5: Allow and create...');
                        const res = await smartClickElement(
                          allowBtn,
                          'S5',
                          function() {
                            const t = (document.body && document.body.innerText) || '';
                            return !/finish creating your instagram profile/i.test(t) || /agree to instagram's terms/i.test(t);
                          }
                        );
                        if (res.worked) {
                          await sleep(700);
                          if (!/finish creating your instagram profile/i.test((document.body && document.body.innerText) || '')) {
                            saveBridgePatch({ stepS5Done: true });
                          }
                        }
                      }
                      return;
                    }

                    // Screen 4: Create a username -> Keep prefilled valid OR set clean random username + Next
                    if (/create a username/i.test(bodyText) && !st.stepUserDone) {
                      if (!stepUserSeenAt) stepUserSeenAt = Date.now();
                      const userInp = Array.from(document.querySelectorAll('input'))
                        .filter(isVisible)
                        .find(function(i) { return i.type !== 'password'; });
                      if (userInp) {
                        const existingVal = String(userInp.value || '').trim();
                        let targetUser = String(st.manageUsername || '').trim();
                        if (!targetUser) {
                          if (existingVal.length >= 3 && (greenCheck(userInp) || Date.now() - stepUserSeenAt < 1800)) {
                            // Keep IG's auto-suggested username if valid/checking
                            targetUser = existingVal;
                          } else {
                            targetUser = generateFallbackUsername(st.metaFullName);
                          }
                        }
                        if (targetUser && (!stepUserFilledOnce || userInp.value !== targetUser)) {
                          if (userInp.value !== targetUser) {
                            setStatus('S4: Username ' + targetUser);
                            await smartFillOnce(userInp, '');
                            await sleep(120);
                            await smartFillOnce(userInp, targetUser);
                            for (let g = 0; g < 12; g++) {
                              await sleep(200);
                              if (greenCheck(userInp)) break;
                            }
                          }
                          saveBridgePatch({ manageUsername: targetUser });
                          stepUserFilledOnce = true;
                        }
                        const nextBtn = findElementByText(/^next$/i, 60, 26, 120);
                        if (nextBtn && isBtnActive(nextBtn)) {
                          setStatus('S4: Clicking Next...');
                          const res = await smartClickElement(
                            nextBtn,
                            'S4',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return !/create a username/i.test(t) || /finish creating your instagram profile/i.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            if (!/create a username/i.test((document.body && document.body.innerText) || '')) {
                              saveBridgePatch({ stepUserDone: true, manageUsername: userInp.value.trim() || targetUser });
                            }
                          }
                        } else {
                          setStatus('S4: Waiting Next...');
                        }
                      }
                      return;
                    }

                    // Screen 3: What's your name? -> Use saved metaFullName (or prefilled or random BD name) + Next
                    if (/what's your name/i.test(bodyText) && !st.stepNameDone) {
                      const nameInp = Array.from(document.querySelectorAll('input'))
                        .filter(isVisible)
                        .find(function(i) { return i.type !== 'password'; });
                      if (nameInp) {
                        const existingName = String(nameInp.value || '').trim();
                        const targetName = String(st.metaFullName || '').trim() || existingName || generateFallbackName();
                        if (!stepNameFilledOnce || nameInp.value !== targetName) {
                          if (nameInp.value !== targetName) {
                            setStatus('S3: Name ' + targetName);
                            await smartFillOnce(nameInp, targetName);
                          }
                          saveBridgePatch({ metaFullName: targetName });
                          stepNameFilledOnce = true;
                        }
                        const nextBtn = findElementByText(/^next$/i, 60, 26, 120);
                        if (nextBtn && isBtnActive(nextBtn)) {
                          setStatus('S3: Clicking Next...');
                          const res = await smartClickElement(
                            nextBtn,
                            'S3',
                            function() {
                              const t = (document.body && document.body.innerText) || '';
                              return !/what's your name/i.test(t) || /create a username/i.test(t);
                            }
                          );
                          if (res.worked) {
                            await sleep(700);
                            if (!/what's your name/i.test((document.body && document.body.innerText) || '')) {
                              saveBridgePatch({ stepNameDone: true, metaFullName: targetName });
                            }
                          }
                        } else {
                          setStatus('S3: Waiting Next...');
                        }
                      }
                      return;
                    }

                    // Screen 2: No Instagram profile found -> click Meta profile option
                    if (/no instagram profile found|find another account/i.test(bodyText) && !st.stepMetaPickDone) {
                      const metaOpt = findMarkedMetaOptionElement(fullPhone, st.manageUsername);
                      if (metaOpt) {
                        setStatus('S2: Clicking profile...');
                        const res = await smartClickElement(
                          metaOpt,
                          'S2',
                          function() {
                            const t = (document.body && document.body.innerText) || '';
                            return !/no instagram profile found/i.test(t) || /what's your name|create a username/i.test(t);
                          }
                        );
                        if (res.worked) {
                          await sleep(700);
                          if (!/no instagram profile found/i.test((document.body && document.body.innerText) || '')) {
                            saveBridgePatch({ stepMetaPickDone: true });
                          }
                        }
                      } else {
                        setStatus('S2: Finding profile...');
                      }
                      return;
                    }

                    // Screen 1: Login form -> fill phone & password once -> wait active -> click Log in 1x
                    if (fullPhone && !st.stepLoginDone && !hasScreen2To7Overlay) {
                      const inputs = Array.from(document.querySelectorAll('input')).filter(isVisible);
                      const metaOf = function(i) {
                        return [i.placeholder || '', i.name || '', i.getAttribute('aria-label') || '', i.autocomplete || ''].join(' ');
                      };
                      const userInp =
                        inputs.find(function(i) { return i.type !== 'password' && /username|email|mobile|phone|contact/i.test(metaOf(i)); }) ||
                        inputs.find(function(i) { return i.type !== 'password'; });
                      const passInp =
                        inputs.find(function(i) { return i.type === 'password' || /password|pass/i.test(metaOf(i)); }) ||
                        inputs[1];
                      const isLoginPage = href.indexOf('/accounts/login') !== -1 ||
                        (Boolean(userInp && passInp) && /\blog\s*in\b/i.test(bodyText));

                      if (isLoginPage && userInp && passInp) {
                        if (!pageLoginFilledOnce || userInp.value !== fullPhone || passInp.value !== oldPass) {
                          if (userInp.value !== fullPhone) {
                            await smartFillOnce(userInp, fullPhone);
                          }
                          if (passInp.value !== oldPass) {
                            await smartFillOnce(passInp, oldPass);
                          }
                          pageLoginFilledOnce = true;
                        }

                        const isLoading = Boolean(document.querySelector('[role="progressbar"], svg[aria-label*="Loading" i]'));
                        if (isLoading) {
                          setStatus('S1: Logging in...');
                          return;
                        }

                        const pageErr = findInstagramVisibleError();
                        if (pageErr) {
                          setStatus('Err: ' + pageErr);
                          return;
                        }

                        if (pageLoginSubmittedOnce) {
                          setStatus('S1: Waiting login...');
                          return;
                        }

                        const found = findLoginSubmitButton(passInp, userInp);
                        if (!found.btn || !isBtnActive(found.btn)) {
                          setStatus('S1: Waiting Log in...');
                          return;
                        }

                        pageLoginSubmittedOnce = true;
                        setStatus('S1: Clicking Log in...');
                        const res = await smartClickElement(
                          found.btn,
                          'S1',
                          function() {
                            const t = (document.body && document.body.innerText) || '';
                            return !isVisible(passInp) ||
                              Boolean(findInstagramVisibleError()) ||
                              /no instagram profile found|find another account|what's your name|create a username/i.test(t);
                          },
                          function() {
                            try {
                              passInp.focus({ preventScroll: true });
                              ['keydown', 'keypress', 'keyup'].forEach(function(ev) {
                                passInp.dispatchEvent(new KeyboardEvent(ev, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
                              });
                              const form = passInp.closest('form');
                              if (form && typeof form.requestSubmit === 'function') form.requestSubmit();
                            } catch (e) {}
                          }
                        );
                        if (res.worked) {
                          const t = (document.body && document.body.innerText) || '';
                          if (!isVisible(passInp) || /no instagram profile found|what's your name/i.test(t)) {
                            saveBridgePatch({ stepLoginDone: true });
                          }
                        }
                        return;
                      } else if (pageLoginSubmittedOnce && !/log\s*in/i.test(bodyText)) {
                        saveBridgePatch({ stepLoginDone: true });
                      }
                    } else if (!fullPhone) {
                      setStatus('No phone number set');
                    }
                  } catch (err) {
                    // Safe loop guard
                  } finally {
                    igBusy = false;
                  }
                }

                window.__blastManagePassSyncEnabled = function(flag) {
                  window.__blastManagePassEnabled = Boolean(flag);
                  if (!flag) {
                    const p = document.getElementById('meta-manage-pass-panel');
                    if (p) p.remove();
                  } else {
                    panelDismissed = false;
                    showPanel();
                    void runExactFlow();
                  }
                };

                let booted = false;
                async function boot() {
                  if (booted) return;
                  if (!document.body) {
                    setTimeout(function() { void boot(); }, 40);
                    return;
                  }
                  booted = true;
                  disableBeforeUnload();
                  if (window.__blastManagePassEnabled) {
                    showPanel();
                  }
                  await runExactFlow();
                  const loopTimer = setInterval(function() {
                    if (window.__blastManagePassEnabled) {
                      showPanel();
                    }
                    void runExactFlow();
                  }, 900);
                  window.addEventListener('pagehide', function() {
                    clearInterval(loopTimer);
                  }, { once: true });
                }

                void boot();
              } catch (_) {}
            })();
        """.trimIndent()
    }
}
