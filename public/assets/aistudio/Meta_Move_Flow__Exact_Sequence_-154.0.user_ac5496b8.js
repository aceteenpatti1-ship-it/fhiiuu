// ==UserScript==
// @name         Meta Move Flow (Exact Sequence)
// @namespace    local.tg.instagram.metamove.exact
// @version      154.0
// @description  Exact 3-Col Queue (Login+Pass+2FA) + Fixed Telegram Button/Chat Detection + Single-Tab Leader Lease + Atomic 2FA/Cookie/Queue Locks + window.location.href Same-Tab Navigation + Multi-Account View Cookies + Reset Confirm + PageWorld Smart Click on Screens 1-14
// @match        https://web.telegram.org/*
// @match        https://www.instagram.com/*
// @match        https://accountscenter.instagram.com/*
// @run-at       document-start
// @grant        GM_setValue
// @grant        GM_getValue
// @grant        GM_setClipboard
// @grant        GM_addElement
// @grant        GM.cookie
// @grant        unsafeWindow
// ==/UserScript==

(function () {
  'use strict';

  const FIXED_2FA_KEY = 'ZCWW LZSI NJNN AUQ3';
  const LOGIN_URL = 'https://www.instagram.com/accounts/login/?next=%2F&source=mobile_nav';
  const MANAGE_URL = 'https://accountscenter.instagram.com/manage/';
  const TASKL1_URL = 'https://web.telegram.org/k/#@Taskl1_bot';
  const TAB_ID = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;

  const sleep = ms => new Promise(r => setTimeout(r, ms));

  let lastNavigatedUrl = '';
  let lastNavigatedAt = 0;

  function releaseTelegramTabLease() {
    try {
      const raw = GM_getValue('tg_leader_lease_json', '');
      const lease = raw ? JSON.parse(raw) : null;
      if (lease && lease.id === TAB_ID) {
        GM_setValue('tg_leader_lease_json', '');
      }
    } catch (_) {}
  }

  function acquireTelegramTabLease() {
    const now = Date.now();
    let lease = null;
    try {
      const raw = GM_getValue('tg_leader_lease_json', '');
      lease = raw ? JSON.parse(raw) : null;
    } catch (_) {
      lease = null;
    }

    const leaseAlive = lease && lease.id && now - (lease.ts || 0) < 5500;
    if (!document.hidden || !leaseAlive) {
      // Foreground tab or uncontested lease takes/keeps leadership
      GM_setValue('tg_leader_lease_json', JSON.stringify({ id: TAB_ID, ts: now }));
      return true;
    }

    if (lease.id === TAB_ID) {
      GM_setValue('tg_leader_lease_json', JSON.stringify({ id: TAB_ID, ts: now }));
      return true;
    }

    return false;
  }

  function navigateSameTab(url) {
    const now = Date.now();
    if (url === lastNavigatedUrl && now - lastNavigatedAt < 1800) return;
    lastNavigatedUrl = url;
    lastNavigatedAt = now;
    releaseTelegramTabLease();

    try {
      appendDebugLog(`SameTab -> ${String(url).slice(0, 56)}`, 'INFO');
    } catch (_) {}

    // Clear beforeunload hooks so same-tab navigation happens cleanly on both Telegram & Instagram
    try {
      window.onbeforeunload = null;
      if (typeof unsafeWindow !== 'undefined' && unsafeWindow) {
        unsafeWindow.onbeforeunload = null;
        if (unsafeWindow.top) unsafeWindow.top.onbeforeunload = null;
      }
    } catch (_) {}

    // Identical Isolated-World same-tab navigation used for both IG->Telegram and Telegram->IG
    try {
      if (window.top && window.top !== window) {
        window.top.location.href = url;
        return;
      }
    } catch (_) {}
    try {
      window.location.href = url;
      return;
    } catch (_) {}
    try {
      const pWin = (typeof unsafeWindow !== 'undefined' && unsafeWindow) ? unsafeWindow : window;
      (pWin.top || pWin).location.href = url;
    } catch (_) {}
  }

  function installSameTabGuard() {
    if (window.top !== window || window.__exactSameTabGuard) return;
    window.__exactSameTabGuard = true;

    window.addEventListener(
      'beforeunload',
      e => {
        if (isRunning()) {
          try { e.stopImmediatePropagation(); } catch (_) {}
        }
      },
      true
    );

    try {
      const pageWin = (typeof unsafeWindow !== 'undefined' && unsafeWindow) ? unsafeWindow : window;
      if (typeof pageWin.open === 'function' && !pageWin.__exactOpenWrapped) {
        pageWin.__exactOpenWrapped = true;
        const origOpen = pageWin.open;
        pageWin.open = function (url) {
          const u = String(url || '');
          if (isRunning() && /(?:instagram\.com|accountscenter\.instagram\.com|web\.telegram\.org)/i.test(u)) {
            navigateSameTab(u);
            return pageWin;
          }
          return origOpen.apply(this, arguments);
        };
      }
    } catch (_) {}

    document.addEventListener(
      'click',
      e => {
        if (!isRunning()) return;
        const a = e.target && e.target.closest ? e.target.closest('a[target="_blank"]') : null;
        if (a) {
          a.removeAttribute('target');
        }
      },
      true
    );
  }

  // =========================================================================
  // STATE HELPERS (STRICTLY PRESERVED)
  // =========================================================================
  function isRunning() {
    return !!GM_getValue('flow_running', false);
  }

  function setRunning(val) {
    GM_setValue('flow_running', !!val);
  }

  function isDeleteCookiesEnabled() {
    return GM_getValue('delete_cookies_enabled', true) !== false;
  }

  function setDeleteCookiesEnabled(val) {
    GM_setValue('delete_cookies_enabled', !!val);
  }

  function getQueue() {
    try {
      const raw = GM_getValue('login_queue_json', '[]');
      const arr = JSON.parse(raw);
      return Array.isArray(arr) ? arr : [];
    } catch (_) {
      return [];
    }
  }

  function setQueue(arr) {
    GM_setValue('login_queue_json', JSON.stringify(Array.isArray(arr) ? arr : []));
  }

  function getActiveCred() {
    try {
      const raw = GM_getValue('active_cred_json', 'null');
      return raw ? JSON.parse(raw) : null;
    } catch (_) {
      return null;
    }
  }

  function getSavedAccountHistory() {
    try {
      const raw = GM_getValue('saved_accounts_history_json', '[]');
      const arr = JSON.parse(raw);
      return Array.isArray(arr) ? arr : [];
    } catch (_) {
      return [];
    }
  }

  function setSavedAccountHistory(arr) {
    GM_setValue('saved_accounts_history_json', JSON.stringify(Array.isArray(arr) ? arr : []));
  }

  function upsertSavedAccountRecord(patch = {}) {
    const list = getSavedAccountHistory();
    let recId = GM_getValue('current_record_id', '');
    if (!recId) {
      recId = `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
      GM_setValue('current_record_id', recId);
    }

    let rec = list.find(item => item && item.id === recId);
    if (!rec) {
      rec = {
        id: recId,
        login: '',
        newPassword: '',
        cookies: '',
        twoFa: '',
        updatedAt: Date.now()
      };
      list.push(rec);
    }

    if (patch.login) rec.login = String(patch.login);
    if (patch.newPassword) rec.newPassword = String(patch.newPassword);
    if (patch.cookies) rec.cookies = String(patch.cookies);
    if (patch.twoFa) rec.twoFa = String(patch.twoFa);
    rec.updatedAt = Date.now();

    setSavedAccountHistory(list);
  }

  function setActiveCred(cred, forceNewRecord = true) {
    GM_setValue('active_cred_json', cred ? JSON.stringify(cred) : 'null');
    if (cred && cred.login) {
      GM_setValue('current_two_fa', cred.twoFa || FIXED_2FA_KEY);
      if (forceNewRecord) {
        const recId = `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
        GM_setValue('current_record_id', recId);
        upsertSavedAccountRecord({
          login: cred.login,
          twoFa: cred.twoFa || FIXED_2FA_KEY
        });
      }
      if (!GM_getValue('last_saved_login', '')) {
        GM_setValue('last_saved_login', cred.login);
      }
    }
  }

  function parseLoginLines(text) {
    const lines = String(text || '')
      .split(/\r?\n/)
      .map(l => l.trim())
      .filter(Boolean);

    const parsed = [];
    for (const line of lines) {
      let userOrMail = '';
      let pass = '';
      let twoFa = '';

      if (line.includes('\t')) {
        const parts = line.split('\t').map(p => p.trim()).filter(Boolean);
        userOrMail = parts[0] || '';
        pass = parts[1] || '';
        twoFa = parts.slice(2).join(' ').trim();
      } else if (line.includes('|')) {
        const parts = line.split('|').map(p => p.trim());
        userOrMail = parts[0] || '';
        pass = parts[1] || '';
        twoFa = parts.slice(2).join(' ').trim();
      } else if (line.includes(':')) {
        const parts = line.split(':').map(p => p.trim());
        if (parts.length >= 3 && /^[A-Z0-9\s]{10,}$/i.test(parts[parts.length - 1])) {
          userOrMail = parts[0] || '';
          twoFa = parts[parts.length - 1] || '';
          pass = parts.slice(1, -1).join(':').trim();
        } else {
          userOrMail = parts[0] || '';
          pass = parts.slice(1).join(':').trim();
        }
      } else {
        const tokens = line.split(/\s+/).filter(Boolean);
        userOrMail = tokens[0] || '';
        pass = tokens[1] || '';
        twoFa = tokens.slice(2).join(' ').trim();
      }

      if (userOrMail && pass) {
        parsed.push({ login: userOrMail, password: pass, twoFa });
      }
    }
    return parsed;
  }

  function resetCycleFlagsForNextAccount() {
    GM_setValue('captured_name', '');
    GM_setValue('captured_username', '');
    GM_setValue('tg_cancel_once_done', false);
    GM_setValue('step_login_done', false);
    GM_setValue('step_login_filled_once', false);
    GM_setValue('step_login_attempts', 0);
    GM_setValue('step_login_last_try', 0);
    GM_setValue('step_login_last_err', '');
    GM_setValue('step_meta_pick_done', false);
    GM_setValue('step_name_done', false);
    GM_setValue('step_name_filled_once', false);
    GM_setValue('step_user_done', false);
    GM_setValue('step_user_filled_once', false);
    GM_setValue('step_s5_done', false);
    GM_setValue('step_s6_done', false);
    GM_setValue('step_redirect_manage_done', false);
    GM_setValue('step_manage_click_done', false);
    GM_setValue('step_move_out_done', false);
    GM_setValue('step_yes_continue_done', false);
    GM_setValue('step_lose_access_done', false);
    GM_setValue('step_new_pass_done', false);
    GM_setValue('step_new_pass_filled_once', false);
    GM_setValue('step_finish_moving_done', false);
    GM_setValue('step_ok_14_done', false);
    GM_setValue('cookie_captured_this_run', false);
    GM_setValue('standalone_ig_cookies', '');
    GM_setValue('standalone_key_sent', false);
    GM_setValue('standalone_cookie_sent', false);
    GM_setValue('standalone_registered_clicked', false);
    GM_setValue('standalone_key_lock_at', 0);
    GM_setValue('standalone_cookie_lock_at', 0);
    GM_setValue('standalone_reg_lock_at', 0);
    GM_setValue('current_new_password', '');
    window.__TG_COOKIE_LOCK__ = false;
  }

  async function deleteAllInstagramCookies() {
    try {
      const urls = ['https://www.instagram.com/', 'https://accountscenter.instagram.com/'];
      const seen = new Set();

      for (const baseUrl of urls) {
        const cookies = await GM.cookie.list({ url: baseUrl });
        if (!cookies || !cookies.length) continue;

        for (const c of cookies) {
          const key = `${c.name}|${c.domain || ''}|${c.path || '/'}`;
          if (seen.has(key)) continue;
          seen.add(key);

          let domain = c.domain || 'www.instagram.com';
          if (domain.startsWith('.')) domain = domain.substring(1);
          const cookieUrl = `https://${domain}${c.path || '/'}`;

          try {
            await GM.cookie.delete({
              url: cookieUrl,
              name: c.name,
              domain: c.domain
            });
          } catch (_) {
            try {
              await GM.cookie.delete({
                url: `https://www.instagram.com${c.path || '/'}`,
                name: c.name
              });
            } catch (__) {}
          }
        }
      }
    } catch (e) {
      console.error('[Cookie Delete Error]', e);
    }
  }

  async function captureInstagramCookies(saveToFlow = true) {
    try {
      const mergedMap = new Map();
      const queries = [
        { url: 'https://www.instagram.com/' },
        { url: 'https://accountscenter.instagram.com/' },
        { domain: 'instagram.com' }
      ];

      for (const q of queries) {
        try {
          const list = await GM.cookie.list(q);
          if (Array.isArray(list)) {
            for (const c of list) {
              if (c && c.name && !mergedMap.has(c.name)) {
                mergedMap.set(c.name, c.value || '');
              }
            }
          }
        } catch (_) {}
      }

      if (!mergedMap.size) return '';

      const sessionVal = mergedMap.get('sessionid') || '';
      if (!sessionVal) return '';

      const cookieHeader = [...mergedMap.entries()].map(([k, v]) => `${k}=${v}`).join('; ');
      GM_setValue('last_captured_cookies', cookieHeader);

      const act = getActiveCred();
      if (act && act.login) {
        GM_setValue('last_saved_login', act.login);
      }

      upsertSavedAccountRecord({
        login: (act && act.login) || GM_getValue('last_saved_login', ''),
        cookies: cookieHeader
      });

      if (saveToFlow) {
        GM_setValue('standalone_ig_cookies', cookieHeader);
        GM_setValue('standalone_key_sent', false);
        GM_setValue('standalone_cookie_sent', false);
        GM_setValue('standalone_registered_clicked', false);
      }

      return cookieHeader;
    } catch (e) {
      console.error('[Cookie Capture Error]', e);
      return '';
    }
  }

  function copyCookiesToClipboard(text) {
    const val = text || GM_getValue('last_captured_cookies', '') || GM_getValue('standalone_ig_cookies', '') || '';
    if (!val) return false;
    try {
      if (typeof GM_setClipboard === 'function') {
        GM_setClipboard(val, 'text');
      }
    } catch (_) {}
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(val).catch(() => {});
    }
    return true;
  }

  function startNextLoginFromQueue() {
    const curRecId = GM_getValue('current_record_id', '') || 'initial';
    const lastAdvId = GM_getValue('last_advanced_record_id', '');
    if (curRecId && lastAdvId === curRecId) {
      return getActiveCred();
    }
    GM_setValue('last_advanced_record_id', curRecId);

    const queue = getQueue();
    if (!queue.length) {
      setActiveCred(null, false);
      setRunning(false);
      updateHudStatus('Queue finished. Stopped.');
      return null;
    }
    const next = queue.shift();
    setQueue(queue);
    resetCycleFlagsForNextAccount();
    setActiveCred(next, true);
    return next;
  }

  // =========================================================================
  // DEBUG BOX + SQUARE MOVABLE HUD & LOGIN MODAL (TELEGRAM + INSTAGRAM)
  // =========================================================================
  const SCRIPT_VERSION = '154.0';
  let netRequestCount = 0;
  let pageLoginSubmittedOnce = false;
  let pageLoginFilledOnce = false;
  let pageWorldActive = false;
  const screenClickState = Object.create(null);

  function isDebugBoxVisible() {
    return GM_getValue('debug_box_visible', true) !== false;
  }

  function setDebugBoxVisible(val) {
    GM_setValue('debug_box_visible', !!val);
  }

  function appendDebugLog(msg, level = 'INFO') {
    const now = new Date();
    const pad = n => String(n).padStart(2, '0');
    const timeStr = `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
    const lineObj = {
      t: timeStr,
      l: level,
      m: String(msg)
    };
    try {
      const raw = GM_getValue('exact_debug_logs_json', '[]');
      const arr = JSON.parse(raw);
      const list = Array.isArray(arr) ? arr : [];
      list.push(lineObj);
      while (list.length > 80) list.shift();
      GM_setValue('exact_debug_logs_json', JSON.stringify(list));
    } catch (_) {}
    renderDebugLogs();
  }

  function renderDebugLogs() {
    const content = document.getElementById('exact-debug-content');
    if (!content) return;
    let list = [];
    try {
      list = JSON.parse(GM_getValue('exact_debug_logs_json', '[]')) || [];
    } catch (_) {
      list = [];
    }
    const colors = {
      INFO: '#38bdf8',
      OK: '#4ade80',
      NET: '#c084fc',
      WARN: '#fbbf24',
      ERR: '#f87171'
    };
    content.replaceChildren();
    for (const item of list) {
      const row = document.createElement('div');
      row.style.cssText = 'padding:3px 0;border-bottom:1px solid #1e293b;white-space:pre-wrap;overflow-wrap:anywhere;';
      const ts = document.createElement('span');
      ts.style.color = '#64748b';
      ts.textContent = `${item.t} `;
      const lv = document.createElement('span');
      lv.style.cssText = `color:${colors[item.l] || '#e2e8f0'};font-weight:bold;`;
      lv.textContent = `[${item.l}] `;
      const tx = document.createElement('span');
      tx.style.color = item.l === 'ERR' ? '#fecaca' : item.l === 'OK' ? '#bbf7d0' : '#e2e8f0';
      tx.textContent = item.m;
      row.append(ts, lv, tx);
      content.appendChild(row);
    }
    content.scrollTop = content.scrollHeight;
  }

  function installPageNetworkSpy() {
    if (window.top !== window || window.__exactNetSpyInstalled) return;
    if (!location.href.includes('instagram.com')) return;
    window.__exactNetSpyInstalled = true;

    const pageWin = (typeof unsafeWindow !== 'undefined' && unsafeWindow) ? unsafeWindow : window;
    const isNoiseUrl = u => /\/ajax\/bz|logging_client_events|falco|qpl|telemetry|web_logs|sonar|ls_telemetry/i.test(String(u || ''));
    const isInterestingUrl = u => {
      const s = String(u || '');
      if (!s || isNoiseUrl(s)) return false;
      return true;
    };
    const shortUrl = u => {
      try {
        const parsed = new URL(String(u), location.origin);
        return parsed.pathname.slice(0, 44);
      } catch (_) {
        return String(u || '').slice(0, 44);
      }
    };

    try {
      if (typeof pageWin.fetch === 'function' && !pageWin.__exactFetchWrapped) {
        pageWin.__exactFetchWrapped = true;
        const origFetch = pageWin.fetch;
        pageWin.fetch = function (input, init) {
          const url = typeof input === 'string' ? input : (input && input.url) || '';
          const method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
          const watch = isInterestingUrl(url) && method === 'POST';
          if (watch) {
            netRequestCount++;
            appendDebugLog(`-> POST ${shortUrl(url)}`, 'NET');
          }
          const p = origFetch.apply(this, arguments);
          if (watch && p && typeof p.then === 'function') {
            p.then(
              res => {
                appendDebugLog(`<- ${res.status} ${shortUrl(url)}`, res.ok ? 'NET' : 'ERR');
              },
              err => {
                appendDebugLog(`<- FAIL ${shortUrl(url)}: ${err?.message || err}`, 'ERR');
              }
            );
          }
          return p;
        };
      }
    } catch (_) {}

    try {
      const XHR = pageWin.XMLHttpRequest;
      if (XHR && XHR.prototype && !XHR.prototype.__exactXhrWrapped) {
        XHR.prototype.__exactXhrWrapped = true;
        const origOpen = XHR.prototype.open;
        const origSend = XHR.prototype.send;
        XHR.prototype.open = function (method, url) {
          this.__exactMethod = String(method || 'GET').toUpperCase();
          this.__exactUrl = String(url || '');
          return origOpen.apply(this, arguments);
        };
        XHR.prototype.send = function () {
          if (this.__exactMethod === 'POST' && isInterestingUrl(this.__exactUrl)) {
            netRequestCount++;
            const path = shortUrl(this.__exactUrl);
            appendDebugLog(`-> XHR POST ${path}`, 'NET');
            this.addEventListener('loadend', () => {
              appendDebugLog(`<- XHR ${this.status} ${path}`, this.status >= 200 && this.status < 400 ? 'NET' : 'ERR');
            });
          }
          return origSend.apply(this, arguments);
        };
      }
    } catch (_) {}
  }

  function sendPwCommand(payload) {
    try {
      document.dispatchEvent(new CustomEvent('__exact_pw_cmd', { detail: JSON.stringify(payload) }));
    } catch (_) {}
  }

  function installPageWorldBridge() {
    if (window.top !== window || window.__exactPwInstalled) return;
    if (!location.href.includes('instagram.com')) return;
    window.__exactPwInstalled = true;

    document.addEventListener('__exact_pw_res', e => {
      try {
        const data = JSON.parse(e.detail || '{}');
        if (data.type === 'ready') {
          pageWorldActive = true;
          appendDebugLog('PageWorld Bridge: ACTIVE', 'OK');
        } else if (data.type === 'log') {
          appendDebugLog(data.msg, data.level || 'INFO');
        }
      } catch (_) {}
    });

    const bridgeCode = `(() => {
      if (window.__exactPwBridgeReady) return;
      window.__exactPwBridgeReady = true;
      const emit = (type, payload = {}) => {
        try {
          document.dispatchEvent(new CustomEvent('__exact_pw_res', {
            detail: JSON.stringify({ type, ...payload })
          }));
        } catch (_) {}
      };
      const getReactInfo = (node) => {
        if (!node) return { propsKey: null, fiberKey: null, props: null, fiberProps: null };
        const keys = Object.keys(node);
        const propsKey = keys.find(k => k.startsWith('__reactProps$')) || null;
        const fiberKey = keys.find(k => k.startsWith('__reactFiber$') || k.startsWith('__reactInternalInstance$')) || null;
        const props = propsKey ? node[propsKey] : null;
        const fiberProps = fiberKey && node[fiberKey] ? node[fiberKey].memoizedProps : null;
        return { propsKey, fiberKey, props, fiberProps };
      };
      const interestingKeys = (obj) => {
        if (!obj || typeof obj !== 'object') return [];
        return Object.keys(obj).filter(k =>
          /^(onClick|onPress|onPressIn|onPressOut|onPointerDown|onPointerUp|onMouseDown|onMouseUp|onTouchStart|onTouchEnd|disabled|aria-disabled|role|tabIndex|href|type)$/i.test(k)
        );
      };
      const describeNode = (node, label) => {
        if (!node) return label + '=null';
        const info = getReactInfo(node);
        const pKeys = interestingKeys(info.props);
        const fKeys = interestingKeys(info.fiberProps);
        const merged = [...new Set([...pKeys, ...fKeys])];
        const bloks = node.getAttribute ? (node.getAttribute('data-bloks-name') || '') : '';
        const role = node.getAttribute ? (node.getAttribute('role') || '') : '';
        return label + '<' + node.tagName.toLowerCase() +
          (role ? ' role=' + role : '') +
          (bloks ? ' bloks=' + bloks.split('.').pop() : '') +
          '>[' + (merged.join(',') || 'no-react-handlers') + ']';
      };
      const findBestClickable = (rootEl) => {
        const chain = [];
        let cur = rootEl;
        for (let i = 0; i < 7 && cur && cur.tagName; i++) {
          chain.push({ node: cur, label: i === 0 ? 'btn' : 'up' + i });
          cur = cur.parentElement;
        }
        if (rootEl) {
          const kids = [...rootEl.querySelectorAll('*')].slice(0, 12);
          kids.forEach((k, idx) => chain.push({ node: k, label: 'kid' + idx }));
        }
        const report = [];
        let handlerMatch = null;
        for (const item of chain) {
          const info = getReactInfo(item.node);
          const src = info.props || info.fiberProps;
          if (src) {
            if (!handlerMatch && typeof src.onClick === 'function') handlerMatch = { node: item.node, fnName: 'onClick', fn: src.onClick, label: item.label };
            else if (!handlerMatch && typeof src.onPress === 'function') handlerMatch = { node: item.node, fnName: 'onPress', fn: src.onPress, label: item.label };
            else if (!handlerMatch && typeof src.onPointerUp === 'function') handlerMatch = { node: item.node, fnName: 'onPointerUp', fn: src.onPointerUp, label: item.label };
            else if (!handlerMatch && typeof src.onMouseUp === 'function') handlerMatch = { node: item.node, fnName: 'onMouseUp', fn: src.onMouseUp, label: item.label };
            else if (!handlerMatch && typeof src.onTouchEnd === 'function') handlerMatch = { node: item.node, fnName: 'onTouchEnd', fn: src.onTouchEnd, label: item.label };
          }
          if (item.label === 'btn' || item.label === 'up1' || item.label === 'kid0' || (src && interestingKeys(src).length)) {
            report.push(describeNode(item.node, item.label));
          }
        }
        return { report, handlerMatch };
      };
      document.addEventListener('__exact_pw_cmd', (e) => {
        try {
          const cmd = JSON.parse(e.detail || '{}');
          if (cmd.action === 'sync_input') {
            const inp = document.querySelector('[data-exact-inp="1"]');
            if (inp) {
              const val = String(cmd.value || '');
              if (inp._valueTracker && typeof inp._valueTracker.setValue === 'function') {
                inp._valueTracker.setValue(val === '' ? ' ' : '');
              }
              const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set;
              if (setter) setter.call(inp, val);
              else inp.value = val;
              inp.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: val }));
              inp.dispatchEvent(new Event('change', { bubbles: true }));
            }
            return;
          }
          const el = document.querySelector('[data-exact-btn="1"]');
          if (!el) {
            emit('log', { level: 'WARN', msg: 'PW: target button missing' });
            return;
          }
          const { report, handlerMatch } = findBestClickable(el);
          if (cmd.action === 'inspect') {
            emit('log', {
              level: 'INFO',
              msg: 'Inspect: ' + report.join(' | ') + ' => Use: ' + (handlerMatch ? handlerMatch.label + '.' + handlerMatch.fnName + '()' : 'DOM/Pointer/Touch')
            });
            return;
          }
          if (cmd.action === 'click_react') {
            if (handlerMatch && typeof handlerMatch.fn === 'function') {
              const t = handlerMatch.node;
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
                isDefaultPrevented: () => false,
                isPropagationStopped: () => false,
                preventDefault: () => {},
                stopPropagation: () => {},
                persist: () => {},
                clientX: cx,
                clientY: cy,
                button: 0
              };
              handlerMatch.fn(syn);
              emit('log', { level: 'INFO', msg: 'PW Called ' + handlerMatch.label + '.' + handlerMatch.fnName + '()' });
            } else {
              emit('log', { level: 'WARN', msg: 'PW: No React handler on btn' });
            }
            return;
          }
          if (cmd.action === 'click_dom_native') {
            const target = (handlerMatch && handlerMatch.node && handlerMatch.node.getBoundingClientRect().height <= 200) ? handlerMatch.node : el;
            target.click();
            emit('log', { level: 'INFO', msg: 'PW el.click() on <' + target.tagName.toLowerCase() + '>' });
            return;
          }
          if (cmd.action === 'click_pointer') {
            const base = (handlerMatch && handlerMatch.node && handlerMatch.node.getBoundingClientRect().height <= 200) ? handlerMatch.node : el;
            const r = base.getBoundingClientRect();
            const cx = r.left + r.width / 2;
            const cy = r.top + r.height / 2;
            const hit = document.elementFromPoint(cx, cy);
            const t = (hit && (base === hit || base.contains(hit))) ? hit : base;
            const opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0, buttons: 1 };
            try { t.dispatchEvent(new PointerEvent('pointerdown', { ...opts, pointerId: 1, pointerType: 'mouse', isPrimary: true })); } catch (_) {}
            t.dispatchEvent(new MouseEvent('mousedown', opts));
            try { t.dispatchEvent(new PointerEvent('pointerup', { ...opts, pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: 0 })); } catch (_) {}
            t.dispatchEvent(new MouseEvent('mouseup', { ...opts, buttons: 0 }));
            t.click();
            emit('log', { level: 'INFO', msg: 'PW Pointer+Mouse+Click on <' + t.tagName.toLowerCase() + '>' });
            return;
          }
          if (cmd.action === 'click_touch') {
            const base = (handlerMatch && handlerMatch.node && handlerMatch.node.getBoundingClientRect().height <= 200) ? handlerMatch.node : el;
            const r = base.getBoundingClientRect();
            const cx = r.left + r.width / 2;
            const cy = r.top + r.height / 2;
            const hit = document.elementFromPoint(cx, cy);
            const t = (hit && (base === hit || base.contains(hit))) ? hit : base;
            try {
              const touch = new Touch({ identifier: Date.now() % 10000, target: t, clientX: cx, clientY: cy, pageX: cx, pageY: cy });
              t.dispatchEvent(new TouchEvent('touchstart', { bubbles: true, cancelable: true, touches: [touch], targetTouches: [touch], changedTouches: [touch] }));
              t.dispatchEvent(new TouchEvent('touchend', { bubbles: true, cancelable: true, touches: [], targetTouches: [], changedTouches: [touch] }));
            } catch (_) {}
            t.click();
            emit('log', { level: 'INFO', msg: 'PW Touch+Click on <' + t.tagName.toLowerCase() + '>' });
            return;
          }
        } catch (err) {
          emit('log', { level: 'ERR', msg: 'PW err: ' + (err && err.message ? err.message : err) });
        }
      });
      document.documentElement.setAttribute('data-exact-pw-ready', '1');
      emit('ready');
    })();`;

    const inject = () => {
      const parent = document.head || document.documentElement;
      if (!parent) {
        setTimeout(inject, 50);
        return;
      }
      try {
        if (typeof GM_addElement === 'function') {
          const s = GM_addElement(parent, 'script', { textContent: bridgeCode });
          if (s && s.remove) s.remove();
        }
      } catch (_) {}
      setTimeout(() => {
        if (document.documentElement.getAttribute('data-exact-pw-ready') !== '1') {
          try {
            const s2 = document.createElement('script');
            s2.textContent = bridgeCode;
            (document.head || document.documentElement).appendChild(s2);
            s2.remove();
          } catch (_) {}
        }
        setTimeout(() => {
          if (document.documentElement.getAttribute('data-exact-pw-ready') !== '1') {
            appendDebugLog('PageWorld Bridge: CSP blocked (Isolated World mode)', 'WARN');
          }
        }, 150);
      }, 100);
    };
    inject();
  }

  function makeElementMovable(boxEl, handleEl, storageKey) {
    let dragging = false;
    let pointerId = null;
    let sx = 0, sy = 0, ix = 0, iy = 0;

    handleEl.style.touchAction = 'none';
    handleEl.style.userSelect = 'none';
    handleEl.style.cursor = 'move';

    handleEl.addEventListener('pointerdown', e => {
      if (e.target && e.target.closest && e.target.closest('button')) return;
      if (e.pointerType === 'mouse' && e.button !== 0) return;

      dragging = true;
      pointerId = e.pointerId;
      const rect = boxEl.getBoundingClientRect();
      sx = e.clientX;
      sy = e.clientY;
      ix = rect.left;
      iy = rect.top;

      boxEl.style.left = ix + 'px';
      boxEl.style.top = iy + 'px';
      boxEl.style.right = 'auto';
      boxEl.style.bottom = 'auto';

      try { handleEl.setPointerCapture(e.pointerId); } catch (_) {}
      e.preventDefault();
    });

    handleEl.addEventListener('pointermove', e => {
      if (!dragging || e.pointerId !== pointerId) return;
      const maxX = Math.max(0, window.innerWidth - boxEl.offsetWidth);
      const maxY = Math.max(0, window.innerHeight - boxEl.offsetHeight);
      const nx = Math.max(0, Math.min(maxX, ix + (e.clientX - sx)));
      const ny = Math.max(0, Math.min(maxY, iy + (e.clientY - sy)));
      boxEl.style.left = nx + 'px';
      boxEl.style.top = ny + 'px';
    });

    const stopDrag = e => {
      if (!dragging || e.pointerId !== pointerId) return;
      dragging = false;
      pointerId = null;
      if (storageKey) {
        const rect = boxEl.getBoundingClientRect();
        GM_setValue(storageKey, JSON.stringify({ left: Math.round(rect.left), top: Math.round(rect.top) }));
      }
    };

    handleEl.addEventListener('pointerup', stopDrag);
    handleEl.addEventListener('pointercancel', stopDrag);
  }

  function applySavedPosition(boxEl, storageKey) {
    try {
      const raw = GM_getValue(storageKey, '');
      if (!raw) return false;
      const pos = JSON.parse(raw);
      if (typeof pos?.left === 'number' && typeof pos?.top === 'number') {
        const left = Math.max(0, Math.min(Math.max(0, window.innerWidth - 120), pos.left));
        const top = Math.max(0, Math.min(Math.max(0, window.innerHeight - 80), pos.top));
        boxEl.style.left = left + 'px';
        boxEl.style.top = top + 'px';
        boxEl.style.right = 'auto';
        boxEl.style.bottom = 'auto';
        return true;
      }
    } catch (_) {}
    return false;
  }

  function ensureDebugBox() {
    if (window.top !== window) return;
    const existing = document.getElementById('exact-debug-box');
    if (!isDebugBoxVisible()) {
      if (existing) existing.style.display = 'none';
      return;
    }
    if (existing) {
      existing.style.display = 'flex';
      return;
    }

    const target = document.body || document.documentElement;
    if (!target) return;

    const dbg = document.createElement('div');
    dbg.id = 'exact-debug-box';
    dbg.style.cssText =
      'position:fixed !important;top:64px !important;left:10px !important;width:270px !important;max-width:90vw !important;height:185px !important;z-index:2147483645 !important;display:flex !important;flex-direction:column !important;background:rgba(2,6,23,0.95) !important;color:#e2e8f0 !important;border:1.5px solid #38bdf8 !important;border-radius:8px !important;box-shadow:0 6px 18px rgba(0,0,0,0.65) !important;font:10.5px/1.4 monospace !important;overflow:hidden !important;box-sizing:border-box !important;';

    applySavedPosition(dbg, 'exact_dbg_pos');

    const header = document.createElement('div');
    header.style.cssText =
      'display:flex !important;align-items:center !important;justify-content:space-between !important;gap:4px !important;padding:4px 6px !important;background:#0f172a !important;border-bottom:1px solid #1e293b !important;flex-shrink:0 !important;';

    const title = document.createElement('span');
    title.textContent = `⠿ DEBUG v${SCRIPT_VERSION}`;
    title.style.cssText = 'color:#fbbf24;font-weight:bold;font-size:10px;';

    const btnWrap = document.createElement('div');
    btnWrap.style.cssText = 'display:flex;gap:4px;';

    const mkMini = (txt, fn) => {
      const b = document.createElement('button');
      b.textContent = txt;
      b.style.cssText =
        'padding:2px 5px;background:#1e293b;color:#fff;border:1px solid #475569;border-radius:4px;font:bold 9px sans-serif;cursor:pointer;';
      b.onclick = fn;
      return b;
    };

    let minimized = false;
    btnWrap.append(
      mkMini('Copy', () => {
        try {
          const list = JSON.parse(GM_getValue('exact_debug_logs_json', '[]')) || [];
          const txt = list.map(i => `${i.t} [${i.l}] ${i.m}`).join('\n');
          if (typeof GM_setClipboard === 'function') GM_setClipboard(txt, 'text');
          navigator.clipboard?.writeText(txt).catch(() => {});
          appendDebugLog('Debug logs copied.', 'OK');
        } catch (_) {}
      }),
      mkMini('Clear', () => {
        GM_setValue('exact_debug_logs_json', '[]');
        renderDebugLogs();
      }),
      mkMini('Min', e => {
        minimized = !minimized;
        content.style.display = minimized ? 'none' : 'block';
        dbg.style.height = minimized ? '28px' : '185px';
        e.target.textContent = minimized ? 'Exp' : 'Min';
      }),
      mkMini('X', () => {
        setDebugBoxVisible(false);
        dbg.style.display = 'none';
        updateHudStatus(document.getElementById('exact-flow-hud-status')?.textContent || 'Ready.');
      })
    );

    header.append(title, btnWrap);

    const content = document.createElement('div');
    content.id = 'exact-debug-content';
    content.style.cssText =
      'flex:1 !important;min-height:0 !important;overflow-y:auto !important;overflow-x:hidden !important;padding:5px 6px !important;color:#bae6fd !important;';

    dbg.append(header, content);
    target.appendChild(dbg);

    makeElementMovable(dbg, header, 'exact_dbg_pos');
    renderDebugLogs();
  }

  function updateHudStatus(msg) {
    const el = document.getElementById('exact-flow-hud-status');
    if (el) el.textContent = msg;
    const qEl = document.getElementById('exact-flow-hud-queue');
    if (qEl) {
      const q = getQueue();
      const act = getActiveCred();
      qEl.textContent = `${act ? act.login : 'None'} | Q:${q.length}`;
    }
    const delBtn = document.getElementById('exact-flow-btn-delcookie');
    if (delBtn) {
      const on = isDeleteCookiesEnabled();
      delBtn.textContent = `Cookies: ${on ? 'ON' : 'OFF'}`;
      delBtn.style.background = on ? '#14532d' : '#3f3f46';
    }
    const dbgBtn = document.getElementById('exact-flow-btn-debug');
    if (dbgBtn) {
      const on = isDebugBoxVisible();
      dbgBtn.textContent = on ? 'Dbg:ON' : 'Dbg:OFF';
      dbgBtn.style.background = on ? '#0369a1' : '#334155';
    }
    const runBtn = document.getElementById('exact-flow-btn-start');
    if (runBtn) {
      runBtn.textContent = isRunning() ? 'Running' : 'Start';
      runBtn.style.background = isRunning() ? '#0284c7' : '#16a34a';
    }
  }

  function openLoginQueueModal() {
    if (document.getElementById('exact-login-modal')) return;

    const modal = document.createElement('div');
    modal.id = 'exact-login-modal';
    modal.style.cssText =
      'position:fixed !important;inset:0 !important;background:rgba(0,0,0,0.85) !important;z-index:2147483647 !important;display:flex !important;align-items:center !important;justify-content:center !important;padding:14px !important;font-family:sans-serif !important;';

    const box = document.createElement('div');
    box.style.cssText =
      'width:100% !important;max-width:420px !important;background:#18181b !important;color:#fff !important;border:2px solid #38bdf8 !important;border-radius:12px !important;padding:16px !important;box-sizing:border-box !important;';

    box.innerHTML = `
      <div style="font-size:15px;font-weight:bold;color:#38bdf8;margin-bottom:6px;">Login Info Queue (Number + Password + 2FA)</div>
      <div style="font-size:11px;color:#cbd5e1;margin-bottom:10px;line-height:1.4;">
        1 line-e 1 ta account din (Tab ba Space diye):<br/>
        <b>+8801832817061&nbsp;&nbsp;Pass@2024&nbsp;&nbsp;HWLOSJNDR2QM5UZZ</b>
      </div>
      <textarea id="exact-login-textarea" rows="6" placeholder="+8801832817061&#9;Pass@2024&#9;HWLOSJNDR2QM5UZZ&#10;+8801877236694&#9;Pass@2024&#9;AOCPF5L34MGGK7LB" style="width:100% !important;background:#09090b !important;color:#4ade80 !important;border:1px solid #3f3f46 !important;border-radius:8px !important;padding:10px !important;font:12px monospace !important;box-sizing:border-box !important;margin-bottom:8px !important;"></textarea>
      <div id="exact-login-err" style="display:none;font-size:11px;color:#f87171;margin-bottom:10px;"></div>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button id="exact-login-cancel-btn" style="padding:8px 14px;background:#3f3f46;color:#fff;border:none;border-radius:6px;font-weight:bold;cursor:pointer;">Cancel</button>
        <button id="exact-login-ok-btn" style="padding:8px 16px;background:#16a34a;color:#fff;border:none;border-radius:6px;font-weight:bold;cursor:pointer;">OK</button>
      </div>
    `;

    modal.appendChild(box);
    (document.body || document.documentElement).appendChild(modal);

    document.getElementById('exact-login-cancel-btn').onclick = () => modal.remove();

    document.getElementById('exact-login-ok-btn').onclick = async () => {
      const raw = document.getElementById('exact-login-textarea').value || '';
      const list = parseLoginLines(raw);
      if (!list.length) {
        const errEl = document.getElementById('exact-login-err');
        if (errEl) {
          errEl.textContent = 'Valid login info (Number + Password + 2FA) din.';
          errEl.style.display = 'block';
        }
        return;
      }

      const first = list.shift();
      setQueue(list);
      GM_setValue('last_advanced_record_id', '');
      GM_setValue('tg_leader_lease_json', '');
      resetCycleFlagsForNextAccount();
      setActiveCred(first, true);
      pageLoginSubmittedOnce = false;
      pageLoginFilledOnce = false;
      GM_setValue('exact_debug_logs_json', '[]');
      setRunning(true);
      modal.remove();
      appendDebugLog(`v${SCRIPT_VERSION} Queue OK: active=${first.login}, 2FA=${first.twoFa ? 'YES' : 'DEFAULT'}, rem=${list.length}`, 'OK');
      updateHudStatus('Started! Going to Taskl1...');

      if (!location.href.includes('web.telegram.org')) {
        navigateSameTab(TASKL1_URL);
      } else if (!isTaskl1ChatOpen()) {
        ensureTaskl1ChatOpened();
      } else {
        await runTelegramTaskL1Capture();
      }
    };
  }

  function performFullReset() {
    setRunning(false);
    setQueue([]);
    setActiveCred(null, false);
    resetCycleFlagsForNextAccount();
    setSavedAccountHistory([]);
    GM_setValue('current_record_id', '');
    GM_setValue('last_advanced_record_id', '');
    GM_setValue('tg_leader_lease_json', '');
    GM_setValue('current_two_fa', '');
    GM_setValue('last_captured_cookies', '');
    GM_setValue('last_saved_login', '');
    GM_setValue('last_saved_new_password', '');
    GM_setValue('exact_debug_logs_json', '[]');
    pageLoginSubmittedOnce = false;
    pageLoginFilledOnce = false;
    Object.keys(screenClickState).forEach(k => delete screenClickState[k]);

    const cModal = document.getElementById('exact-cookie-viewer-modal');
    if (cModal) cModal.remove();
    const lModal = document.getElementById('exact-login-modal');
    if (lModal) lModal.remove();

    renderDebugLogs();
    appendDebugLog('All data & states reset by user.', 'WARN');
    updateHudStatus('All reset!');
  }

  function openResetConfirmModal() {
    const existing = document.getElementById('exact-reset-confirm-modal');
    if (existing) existing.remove();

    const modal = document.createElement('div');
    modal.id = 'exact-reset-confirm-modal';
    modal.style.cssText =
      'position:fixed !important;inset:0 !important;background:rgba(0,0,0,0.85) !important;z-index:2147483647 !important;display:flex !important;align-items:center !important;justify-content:center !important;padding:14px !important;font-family:sans-serif !important;';

    const box = document.createElement('div');
    box.style.cssText =
      'width:100% !important;max-width:360px !important;background:#18181b !important;color:#fff !important;border:2px solid #ef4444 !important;border-radius:12px !important;padding:16px !important;box-sizing:border-box !important;';

    box.innerHTML = `
      <div style="font-size:15px;font-weight:bold;color:#f87171;margin-bottom:8px;">Reset Confirmation</div>
      <div style="font-size:12px;color:#e2e8f0;line-height:1.5;margin-bottom:14px;">
        Sob kichu reset korte chan? Queue, running flow, sob saved accounts (cookies, number, new password) ebong progress clear hoye jabe.
      </div>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button id="exact-reset-cancel-btn" style="padding:8px 14px;background:#3f3f46;color:#fff;border:none;border-radius:6px;font-weight:bold;cursor:pointer;">Cancel</button>
        <button id="exact-reset-confirm-btn" style="padding:8px 16px;background:#dc2626;color:#fff;border:none;border-radius:6px;font-weight:bold;cursor:pointer;">Yes, Reset All</button>
      </div>
    `;

    modal.appendChild(box);
    (document.body || document.documentElement).appendChild(modal);

    document.getElementById('exact-reset-cancel-btn').onclick = () => modal.remove();
    document.getElementById('exact-reset-confirm-btn').onclick = () => {
      modal.remove();
      performFullReset();
    };
  }

  function openCookieViewerModal() {
    const existing = document.getElementById('exact-cookie-viewer-modal');
    if (existing) existing.remove();

    let records = getSavedAccountHistory();
    if (!records.length) {
      const fallbackLogin = GM_getValue('last_saved_login', '') || getActiveCred()?.login || '';
      const fallbackPass = GM_getValue('current_new_password', '') || GM_getValue('last_saved_new_password', '') || '';
      const fallbackCookies = GM_getValue('last_captured_cookies', '') || GM_getValue('standalone_ig_cookies', '') || '';
      if (fallbackLogin || fallbackPass || fallbackCookies) {
        records = [{
          id: 'fallback',
          login: fallbackLogin,
          newPassword: fallbackPass,
          cookies: fallbackCookies
        }];
      }
    }

    const modal = document.createElement('div');
    modal.id = 'exact-cookie-viewer-modal';
    modal.style.cssText =
      'position:fixed !important;inset:0 !important;background:rgba(0,0,0,0.88) !important;z-index:2147483647 !important;display:flex !important;align-items:center !important;justify-content:center !important;padding:12px !important;font-family:sans-serif !important;';

    const box = document.createElement('div');
    box.style.cssText =
      'width:100% !important;max-width:460px !important;max-height:85vh !important;display:flex !important;flex-direction:column !important;background:#18181b !important;color:#fff !important;border:2px solid #f59e0b !important;border-radius:12px !important;padding:14px !important;box-sizing:border-box !important;';

    const header = document.createElement('div');
    header.style.cssText = 'display:flex;align-items:center;justify-content:space-between;margin-bottom:10px;flex-shrink:0;';

    const title = document.createElement('div');
    title.style.cssText = 'font-size:14px;font-weight:bold;color:#fbbf24;';
    title.textContent = `Saved Accounts (${records.length})`;

    const closeBtn = document.createElement('button');
    closeBtn.textContent = 'Close';
    closeBtn.style.cssText = 'padding:6px 12px;background:#3f3f46;color:#fff;border:none;border-radius:6px;font-size:11px;font-weight:bold;cursor:pointer;';
    closeBtn.onclick = () => modal.remove();

    header.append(title, closeBtn);

    const listWrap = document.createElement('div');
    listWrap.style.cssText = 'flex:1;min-height:0;overflow-y:auto;display:flex;flex-direction:column;gap:10px;padding-right:2px;';

    const bindCopy = (btn, val, defaultText, targetField) => {
      btn.onclick = () => {
        if (!val) {
          btn.textContent = 'Empty';
          setTimeout(() => { btn.textContent = defaultText; }, 1200);
          return;
        }
        copyCookiesToClipboard(val);
        if (targetField && typeof targetField.select === 'function') targetField.select();
        btn.textContent = 'Copied!';
        setTimeout(() => { btn.textContent = defaultText; }, 1400);
      };
    };

    if (!records.length) {
      const emptyEl = document.createElement('div');
      emptyEl.style.cssText = 'padding:20px;text-align:center;color:#94a3b8;font-size:12px;border:1px dashed #3f3f46;border-radius:8px;';
      emptyEl.textContent = 'Ekhono kono account save hoy nai.';
      listWrap.appendChild(emptyEl);
    } else {
      records.forEach((rec, idx) => {
        const card = document.createElement('div');
        card.style.cssText = 'background:#0f172a;border:1px solid #334155;border-radius:10px;padding:10px;display:flex;flex-direction:column;gap:8px;';

        const cardHead = document.createElement('div');
        cardHead.style.cssText = 'font-size:12px;font-weight:bold;color:#38bdf8;border-bottom:1px solid #1e293b;padding-bottom:4px;';
        cardHead.textContent = `#${idx + 1}  ${rec.login || 'Account'}`;
        card.appendChild(cardHead);

        const mkRow = (labelText, valueText, colorHex, isArea = false) => {
          const wrap = document.createElement('div');
          const lbl = document.createElement('div');
          lbl.style.cssText = 'font-size:10px;color:#94a3b8;margin-bottom:3px;';
          lbl.textContent = labelText;
          wrap.appendChild(lbl);

          if (!isArea) {
            const row = document.createElement('div');
            row.style.cssText = 'display:flex;gap:6px;';
            const inp = document.createElement('input');
            inp.type = 'text';
            inp.readOnly = true;
            inp.value = valueText || 'Not set yet.';
            inp.style.cssText = `flex:1;min-width:0;background:#09090b;color:${colorHex};border:1px solid #3f3f46;border-radius:6px;padding:6px 8px;font:11.5px monospace;box-sizing:border-box;`;
            const cBtn = document.createElement('button');
            cBtn.textContent = 'Copy';
            cBtn.style.cssText = 'padding:6px 10px;background:#0284c7;color:#fff;border:none;border-radius:6px;font-size:10.5px;font-weight:bold;cursor:pointer;white-space:nowrap;';
            bindCopy(cBtn, valueText, 'Copy', inp);
            row.append(inp, cBtn);
            wrap.appendChild(row);
          } else {
            const ta = document.createElement('textarea');
            ta.rows = 3;
            ta.readOnly = true;
            ta.value = valueText || 'No cookies captured yet.';
            ta.style.cssText = `width:100%;background:#09090b;color:${colorHex};border:1px solid #3f3f46;border-radius:6px;padding:7px;font:10.5px monospace;box-sizing:border-box;margin-bottom:5px;`;
            const cBtn = document.createElement('button');
            cBtn.textContent = 'Copy Cookies';
            cBtn.style.cssText = 'padding:6px 12px;background:#0284c7;color:#fff;border:none;border-radius:6px;font-size:11px;font-weight:bold;cursor:pointer;';
            bindCopy(cBtn, valueText, 'Copy Cookies', ta);
            wrap.append(ta, cBtn);
          }
          return wrap;
        };

        card.appendChild(mkRow('Number / Mail', rec.login, '#4ade80', false));
        card.appendChild(mkRow('New Set Password', rec.newPassword, '#38bdf8', false));
        card.appendChild(mkRow('Instagram Cookies', rec.cookies, '#fde68a', true));
        listWrap.appendChild(card);
      });
    }

    box.append(header, listWrap);
    modal.appendChild(box);
    (document.body || document.documentElement).appendChild(modal);
  }

  function ensureAlwaysVisibleHud() {
    if (window.top !== window) return;
    ensureDebugBox();

    if (document.getElementById('exact-flow-hud')) {
      updateHudStatus(document.getElementById('exact-flow-hud-status')?.textContent || 'Ready.');
      return;
    }

    const target = document.body || document.documentElement;
    if (!target) return;

    const hud = document.createElement('div');
    hud.id = 'exact-flow-hud';
    hud.style.cssText =
      'position:fixed !important;bottom:16px !important;right:10px !important;width:200px !important;min-height:190px !important;z-index:2147483646 !important;background:rgba(15,23,42,0.95) !important;color:#f8fafc !important;border:1.5px solid #38bdf8 !important;border-radius:10px !important;padding:7px !important;box-sizing:border-box !important;font-family:sans-serif !important;box-shadow:0 6px 18px rgba(0,0,0,0.65) !important;display:flex !important;flex-direction:column !important;justify-content:space-between !important;gap:5px !important;';

    applySavedPosition(hud, 'exact_hud_pos');

    const header = document.createElement('div');
    header.style.cssText =
      'display:flex !important;align-items:center !important;justify-content:space-between !important;gap:4px !important;padding:2px 4px !important;background:#1e293b !important;border-radius:6px !important;';

    const dragTitle = document.createElement('span');
    dragTitle.textContent = '⠿ MOVE BOX';
    dragTitle.style.cssText = 'font:bold 10px sans-serif;color:#fbbf24;';

    const dbgBtn = document.createElement('button');
    dbgBtn.id = 'exact-flow-btn-debug';
    dbgBtn.textContent = isDebugBoxVisible() ? 'Dbg:ON' : 'Dbg:OFF';
    dbgBtn.style.cssText = `padding:2px 6px;background:${isDebugBoxVisible() ? '#0369a1' : '#334155'};color:#fff;border:1px solid rgba(255,255,255,0.2);border-radius:4px;font:bold 9px sans-serif;cursor:pointer;`;
    dbgBtn.onclick = () => {
      const next = !isDebugBoxVisible();
      setDebugBoxVisible(next);
      ensureDebugBox();
      updateHudStatus(document.getElementById('exact-flow-hud-status')?.textContent || 'Ready.');
    };

    header.append(dragTitle, dbgBtn);

    const grid = document.createElement('div');
    grid.style.cssText = 'display:grid !important;grid-template-columns:1fr 1fr !important;gap:5px !important;';

    const makeBtn = (id, label, bg, onClick, spanTwo = false) => {
      const b = document.createElement('button');
      b.id = id;
      b.textContent = label;
      b.style.cssText = `padding:7px 4px;background:${bg};color:#fff;border:1px solid rgba(255,255,255,0.2);border-radius:6px;font:bold 10px sans-serif;cursor:pointer;text-align:center;${spanTwo ? 'grid-column:span 2;' : ''}`;
      b.onclick = onClick;
      return b;
    };

    grid.appendChild(
      makeBtn('exact-flow-btn-start', isRunning() ? 'Running' : 'Start', isRunning() ? '#0284c7' : '#16a34a', () => {
        openLoginQueueModal();
      })
    );

    grid.appendChild(
      makeBtn('exact-flow-btn-stop', 'Stop', '#dc2626', () => {
        setRunning(false);
        appendDebugLog('Stopped by user.', 'WARN');
        updateHudStatus('Stopped.');
      })
    );

    grid.appendChild(
      makeBtn(
        'exact-flow-btn-delcookie',
        `Cookies: ${isDeleteCookiesEnabled() ? 'ON' : 'OFF'}`,
        isDeleteCookiesEnabled() ? '#14532d' : '#3f3f46',
        () => {
          setDeleteCookiesEnabled(!isDeleteCookiesEnabled());
          updateHudStatus(`Cookies: ${isDeleteCookiesEnabled() ? 'ON' : 'OFF'}`);
        }
      )
    );

    grid.appendChild(
      makeBtn('exact-flow-btn-showcookie', 'View Cookies', '#d97706', async () => {
        await captureInstagramCookies(false);
        openCookieViewerModal();
      })
    );

    grid.appendChild(
      makeBtn('exact-flow-btn-reset', 'Reset', '#7f1d1d', () => {
        openResetConfirmModal();
      }, true)
    );

    const infoBox = document.createElement('div');
    infoBox.style.cssText = 'border-top:1px solid #334155;padding-top:4px;';

    const statusLine = document.createElement('div');
    statusLine.id = 'exact-flow-hud-status';
    statusLine.style.cssText = 'font:10px monospace;color:#38bdf8;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;';
    statusLine.textContent = 'Ready.';

    const queueLine = document.createElement('div');
    queueLine.id = 'exact-flow-hud-queue';
    queueLine.style.cssText = 'font:9px monospace;color:#cbd5e1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-top:1px;';

    infoBox.append(statusLine, queueLine);
    hud.append(header, grid, infoBox);
    target.appendChild(hud);

    makeElementMovable(hud, header, 'exact_hud_pos');
    updateHudStatus('Ready.');
  }

  // =========================================================================
  // SHARED VISIBILITY & CLEAN CLICK HELPERS
  // =========================================================================
  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    if (el.closest('#exact-flow-hud, #exact-debug-box, #exact-login-modal, #exact-cookie-viewer-modal, #exact-reset-confirm-modal')) return false;
    if (!el.getClientRects().length) return false;
    const s = getComputedStyle(el);
    if (s.display === 'none' || s.visibility === 'hidden' || Number(s.opacity) === 0) return false;
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }

  function isEnabled(el) {
    return (
      !!el &&
      !el.disabled &&
      !el.hasAttribute('disabled') &&
      el.getAttribute('aria-disabled') !== 'true'
    );
  }

  function cleanClick(el, debugTag = '', attemptMode = 1) {
    if (!el || !isEnabled(el)) return false;

    const anchor = el.tagName === 'A' ? el : el.closest('a');
    if (anchor && anchor.getAttribute('target') === '_blank') {
      anchor.removeAttribute('target');
    }

    const rect = el.getBoundingClientRect();
    const cs = getComputedStyle(el);
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2;
    const hit = document.elementFromPoint(cx, cy);
    const sameOrChild = !!(hit && (hit === el || el.contains(hit) || hit.contains(el)));

    if (debugTag) {
      appendDebugLog(
        `${debugTag} #${attemptMode}: <${el.tagName.toLowerCase()} role="${el.getAttribute('role') || ''}"> ${Math.round(rect.width)}x${Math.round(rect.height)} op=${cs.opacity} pe=${cs.pointerEvents} hit=${hit ? '<' + hit.tagName.toLowerCase() + '>' : 'null'} cov=${!sameOrChild}`,
        sameOrChild ? 'INFO' : 'WARN'
      );
    }

    try {
      if (attemptMode === 2 && hit && sameOrChild) {
        hit.click();
        return true;
      }

      if (attemptMode === 3) {
        el.focus({ preventScroll: true });
        ['keydown', 'keypress', 'keyup'].forEach(ev => {
          el.dispatchEvent(new KeyboardEvent(ev, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
        });
        el.click();
        return true;
      }

      if (attemptMode === 4) {
        const target = (hit && sameOrChild) ? hit : el;
        const pageWin = (typeof unsafeWindow !== 'undefined' && unsafeWindow) ? unsafeWindow : window;
        const evOpts = { bubbles: true, cancelable: true, view: pageWin, clientX: cx, clientY: cy, button: 0, buttons: 1 };
        try {
          target.dispatchEvent(new PointerEvent('pointerdown', { ...evOpts, pointerId: 1, pointerType: 'mouse', isPrimary: true }));
        } catch (_) {}
        target.dispatchEvent(new MouseEvent('mousedown', evOpts));
        try {
          target.dispatchEvent(new PointerEvent('pointerup', { ...evOpts, pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: 0 }));
        } catch (_) {}
        target.dispatchEvent(new MouseEvent('mouseup', { ...evOpts, buttons: 0 }));
        target.click();
        return true;
      }

      if (attemptMode === 5) {
        const target = (hit && sameOrChild) ? hit : el;
        try {
          const touch = new Touch({ identifier: Date.now() % 10000, target, clientX: cx, clientY: cy, pageX: cx, pageY: cy });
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
      if (debugTag) appendDebugLog(`${debugTag} click err: ${err?.message || err}`, 'ERR');
      try {
        el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
        return true;
      } catch (__) {
        return false;
      }
    }
  }

  // =========================================================================
  // TELEGRAM SECTION (NO HORIZONTAL SHIFT + 4s START RETRY + SAME-TAB)
  // =========================================================================
  function keepTelegramAligned() {
    try {
      if (window.scrollX !== 0) {
        window.scrollTo(0, window.scrollY);
      }
      if (document.documentElement.scrollLeft !== 0) {
        document.documentElement.scrollLeft = 0;
      }
      if (document.body && document.body.scrollLeft !== 0) {
        document.body.scrollLeft = 0;
      }
    } catch (_) {}
  }

  let lastChatOpenTryAt = 0;

  function isTaskl1ChatOpen() {
    if (location.hash.toLowerCase().includes('taskl1_bot')) return true;
    const titleSelectors = [
      '#column-center .topbar .peer-title',
      '#column-center .topbar .user-title',
      '#column-center .chat-info .peer-title',
      '.chat .topbar .peer-title',
      '.chat-info .peer-title'
    ];
    for (const sel of titleSelectors) {
      for (const el of document.querySelectorAll(sel)) {
        if (isVisible(el)) {
          const txt = (el.innerText || el.textContent || '').trim();
          if (/taskl1|taksly/i.test(txt)) return true;
        }
      }
    }
    return false;
  }

  function ensureTaskl1ChatOpened() {
    const now = Date.now();
    if (now - lastChatOpenTryAt < 3500) return;
    lastChatOpenTryAt = now;

    updateHudStatus('Opening Taksly Bot...');
    appendDebugLog('Opening Taskl1_bot chat...', 'INFO');

    const chatRows = [...document.querySelectorAll('#column-left .chatlist-chat, #column-left li, .chatlist a, .chatlist .row')].filter(isVisible);
    const targetRow = chatRows.find(r => /taksly\s*bot|taskl1_bot/i.test(r.innerText || r.textContent || ''));
    if (targetRow) {
      clickTgButtonOnce(targetRow);
      return;
    }

    navigateSameTab(TASKL1_URL);
  }

  function isRealTgButton(el) {
    if (!isVisible(el) || el.closest('.is-out')) return false;
    if (el.closest('#column-left, .sidebar-left, .chatlist, .chat-info, .topbar, .chat-input-control, .btn-send, .attach-file, .emoji-dropdown, .notification, .popup, .toast')) {
      return false;
    }

    const bubble = el.closest('.bubble');
    if (bubble) {
      return !!(
        el.classList.contains('reply-markup-button') ||
        el.closest('.reply-markup') ||
        el.tagName.toLowerCase() === 'button'
      );
    }

    return !!(
      el.classList.contains('reply-markup-button') ||
      el.closest('.reply-markup') ||
      el.closest('.reply-keyboard') ||
      el.closest('.chat-input') ||
      el.tagName.toLowerCase() === 'button'
    );
  }

  function findTgButtonByPattern(regex) {
    const els = [...document.querySelectorAll('button, div[role="button"], .reply-markup-button')].filter(isRealTgButton);
    const matches = els.filter(el => regex.test((el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim()));
    if (!matches.length) return null;
    matches.sort((a, b) => {
      const aKb = a.closest('.reply-keyboard, .chat-input') ? 1 : 0;
      const bKb = b.closest('.reply-keyboard, .chat-input') ? 1 : 0;
      if (aKb !== bKb) return bKb - aKb;
      return b.getBoundingClientRect().top - a.getBoundingClientRect().top;
    });
    return matches[0].closest('button, .reply-markup-button, div[role="button"]') || matches[0];
  }

  function findTgStartButton() {
    const els = [...document.querySelectorAll('button, div[role="button"], .reply-markup-button')].filter(isRealTgButton);
    const reExactStart = /^start$/i;
    const reIconStart = /^\S*\s*start$/i;
    const matches = els.filter(el => {
      const text = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
      return reExactStart.test(text) || reIconStart.test(text) || /(?:^|\s)start$/i.test(text);
    });
    if (!matches.length) return null;
    matches.sort((a, b) => {
      const aKb = a.closest('.reply-keyboard, .chat-input') ? 1 : 0;
      const bKb = b.closest('.reply-keyboard, .chat-input') ? 1 : 0;
      if (aKb !== bKb) return bKb - aKb;
      return b.getBoundingClientRect().top - a.getBoundingClientRect().top;
    });
    return matches[0].closest('button, .reply-markup-button, div[role="button"]') || matches[0];
  }

  function getTgIncomingBubbles() {
    const bubbles = [...document.querySelectorAll('.bubble:not(.is-out)')].filter(isVisible);
    if (bubbles.length) return bubbles;
    return [...document.querySelectorAll('.message:not(.is-out)')].filter(isVisible);
  }

  function getTgIncomingSnapshot() {
    const bubbles = getTgIncomingBubbles();
    const count = bubbles.length;
    const lastText = count ? (bubbles[count - 1].innerText || bubbles[count - 1].textContent || '').trim() : '';
    return { count, lastText };
  }

  function getNewTgTextSince(snapshot) {
    const bubbles = getTgIncomingBubbles();
    if (!bubbles.length) return '';
    if (bubbles.length > snapshot.count) {
      return bubbles
        .slice(snapshot.count)
        .map(b => b.innerText || b.textContent || '')
        .join('\n')
        .trim();
    }
    const curLastText = (bubbles[bubbles.length - 1].innerText || bubbles[bubbles.length - 1].textContent || '').trim();
    if (curLastText && curLastText !== snapshot.lastText) {
      return curLastText;
    }
    return '';
  }

  function extractNameAndUsernameFromText(txt) {
    const lines = String(txt || '').split(/\r?\n/).map(l => l.trim()).filter(Boolean);
    let username = '';
    let name = '';
    let firstName = '';
    let lastName = '';

    for (let i = lines.length - 1; i >= 0; i--) {
      const line = lines[i];
      const uMatch = line.match(/(?:username|user|login)\s*[:\-]\s*@?([a-zA-Z0-9._]+)/i);
      if (!username && uMatch) {
        username = uMatch[1].trim();
      }
      const fnMatch = line.match(/^first\s*name\s*[:\-]\s*([^\n]+)/i);
      if (!firstName && fnMatch) {
        firstName = fnMatch[1].trim();
      }
      const lnMatch = line.match(/^last\s*name\s*[:\-]\s*([^\n]+)/i);
      if (!lastName && lnMatch) {
        lastName = lnMatch[1].trim();
      }
      const nMatch = line.match(/(?:full\s*name|name)\s*[:\-]\s*([^\n]+)/i);
      if (!name && nMatch && !/^last\s*name/i.test(line)) {
        name = nMatch[1].trim();
      }
      if (!username) {
        const atMatch = line.match(/@([a-zA-Z0-9._]{3,})/);
        if (atMatch && !atMatch[1].toLowerCase().endsWith('bot')) {
          username = atMatch[1].trim();
        }
      }
    }

    if (!name && (firstName || lastName)) {
      name = `${firstName} ${lastName}`.trim();
    }
    if (!name && username) {
      name = username.replace(/[._-]+/g, ' ').replace(/\d+/g, '').trim() || username;
    }
    return { name, username };
  }

  function findTgInput() {
    const els = [...document.querySelectorAll('div.input-message-input[contenteditable="true"]')];
    return els.find(el => isVisible(el)) || null;
  }

  function findTgSendBtn() {
    const sels = ['button.btn-send', '.btn-send', 'button.send', '.button-send', 'button[class*="send"]'];
    for (const s of sels) {
      for (const el of document.querySelectorAll(s)) {
        if (isVisible(el) && !el.disabled) return el;
      }
    }
    return null;
  }

  async function sendTgText(text) {
    let input = null;
    for (let i = 0; i < 150; i++) {
      input = findTgInput();
      if (input) break;
      await sleep(100);
    }
    if (!input) return false;

    input.focus({ preventScroll: true });
    const sel = window.getSelection();
    const range = document.createRange();
    range.selectNodeContents(input);
    sel.removeAllRanges();
    sel.addRange(range);

    document.execCommand('insertText', false, text);
    input.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
    await sleep(150);

    const btn = findTgSendBtn();
    if (btn) btn.click();

    ['keydown', 'keypress', 'keyup'].forEach(ev => {
      input.dispatchEvent(new KeyboardEvent(ev, {
        key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true, composed: true
      }));
    });
    keepTelegramAligned();
    return true;
  }

  function clickTgButtonOnce(btn) {
    if (!btn) return false;
    try {
      const r = btn.getBoundingClientRect();
      const cx = r.left + r.width / 2;
      const cy = r.top + r.height / 2;
      const opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0, buttons: 1 };
      btn.dispatchEvent(new MouseEvent('mousedown', opts));
      btn.dispatchEvent(new MouseEvent('mouseup', { ...opts, buttons: 0 }));
      btn.click();
      return true;
    } catch (_) {
      try {
        btn.click();
        return true;
      } catch (__) {
        return false;
      }
    }
  }

  function countSuccessMessages(text) {
    const matches = String(text || '').match(/account successfully created|your report has been received/gi);
    return matches ? matches.length : 0;
  }

  let tgBusy = false;

  async function waitForTelegramChatReady(requireButtons = false) {
    for (let i = 0; i < 36; i++) {
      if (!isRunning()) return false;
      const hasBtn = !!findTgButtonByPattern(/start|tasks|create|cancel|menu|account\s*registered/i);
      if (hasBtn) return true;
      if ((!requireButtons || i >= 12) && (getTgIncomingBubbles().length > 0 || findTgInput())) {
        return true;
      }
      await sleep(250);
    }
    return true;
  }

  async function runTelegramTaskL1Capture() {
    if (!isRunning() || tgBusy) return;
    if (!isTaskl1ChatOpen()) {
      ensureTaskl1ChatOpened();
      return;
    }
    if (!acquireTelegramTabLease()) return;

    const cookiesPending = GM_getValue('standalone_ig_cookies', '');
    if (cookiesPending) {
      await runTelegramCookieSender();
      return;
    }

    const alreadyUser = GM_getValue('captured_username', '');
    if (alreadyUser) {
      updateHudStatus(`User ready (${alreadyUser}). Opening IG...`);
      appendDebugLog(`Captured user (${alreadyUser}) pending -> Going to IG.`, 'INFO');
      navigateSameTab(LOGIN_URL);
      return;
    }

    tgBusy = true;
    try {
      keepTelegramAligned();
      updateHudStatus('Taskl1: Waiting chat load...');
      appendDebugLog('Taskl1: Waiting chat load...', 'INFO');
      await waitForTelegramChatReady(true);
      if (!isRunning() || !acquireTelegramTabLease()) return;

      updateHudStatus('Taskl1: Navigating to Start button...');

      if (!GM_getValue('tg_cancel_once_done', false)) {
        GM_setValue('tg_cancel_once_done', true);
        if (!findTgStartButton()) {
          const cancelBtn = findTgButtonByPattern(/cancel/i);
          if (cancelBtn) {
            clickTgButtonOnce(cancelBtn);
            appendDebugLog('Taskl1: Clicked Cancel', 'INFO');
            await sleep(1200);
          }
        }
      }

      for (let navStep = 0; navStep < 15; navStep++) {
        if (!isRunning() || !acquireTelegramTabLease()) return;
        if (findTgStartButton()) break;

        const createBtn = findTgButtonByPattern(/create\s*inst/i);
        if (createBtn && !/2fa/i.test(createBtn.innerText || '')) {
          clickTgButtonOnce(createBtn);
          appendDebugLog('Taskl1: Clicked Create Inst', 'INFO');
          await sleep(1200);
          continue;
        }

        const amtBtn = findTgButtonByPattern(/\(\s*\$\s*0\.0\d+\s*\)/i);
        if (amtBtn) {
          clickTgButtonOnce(amtBtn);
          appendDebugLog('Taskl1: Clicked amount option', 'INFO');
          await sleep(1200);
          continue;
        }

        const taskBtn = findTgButtonByPattern(/tasks/i);
        if (taskBtn) {
          clickTgButtonOnce(taskBtn);
          appendDebugLog('Taskl1: Clicked Tasks', 'INFO');
          await sleep(1300);
          continue;
        }

        const menuBtn = findTgButtonByPattern(/return to main menu|main menu|menu/i);
        if (menuBtn) {
          clickTgButtonOnce(menuBtn);
          appendDebugLog('Taskl1: Clicked Menu', 'INFO');
          await sleep(1200);
          continue;
        }

        await sleep(700);
      }

      let attempt = 0;
      while (isRunning()) {
        if (!acquireTelegramTabLease()) return;
        if (GM_getValue('captured_username', '')) return;
        keepTelegramAligned();

        const startBtn = findTgStartButton();
        if (!startBtn) {
          const createBtn = findTgButtonByPattern(/create\s*inst/i);
          if (createBtn && !/2fa/i.test(createBtn.innerText || '')) {
            clickTgButtonOnce(createBtn);
            appendDebugLog('Taskl1: Clicked Create Inst', 'INFO');
            await sleep(1200);
            continue;
          }
          const taskBtn = findTgButtonByPattern(/tasks/i);
          if (taskBtn) {
            clickTgButtonOnce(taskBtn);
            appendDebugLog('Taskl1: Clicked Tasks', 'INFO');
            await sleep(1300);
            continue;
          }
          updateHudStatus('Taskl1: Waiting for Start button...');
          await sleep(1000);
          continue;
        }

        attempt++;
        const snapshot = getTgIncomingSnapshot();
        clickTgButtonOnce(startBtn);
        appendDebugLog(`Taskl1: Clicked Start (#${attempt})`, 'INFO');
        updateHudStatus(`Taskl1: Start clicked (#${attempt}). Waiting 4s for username...`);

        for (let t = 0; t < 17; t++) {
          await sleep(250);
          if (!isRunning() || !acquireTelegramTabLease()) return;

          const newText = getNewTgTextSince(snapshot);
          if (!newText) continue;

          const extracted = extractNameAndUsernameFromText(newText);
          if (extracted.username) {
            GM_setValue('captured_username', extracted.username);
            GM_setValue('captured_name', extracted.name || extracted.username);
            appendDebugLog(`Captured User: ${extracted.username}`, 'OK');
            updateHudStatus(`Captured User: ${extracted.username}. Opening IG (same tab)...`);
            await sleep(300);
            navigateSameTab(LOGIN_URL);
            return;
          }
        }
      }
    } finally {
      tgBusy = false;
    }
  }

  function getCurrent2faCycleChatText() {
    const all = [...document.querySelectorAll('.bubble, .message')].filter(isVisible);
    if (!all.length) return '';
    let startIdx = Math.max(0, all.length - 4);
    for (let i = all.length - 1; i >= 0; i--) {
      const txt = (all[i].innerText || all[i].textContent || '').toLowerCase();
      if (txt.includes('please enter your 2fa key')) {
        startIdx = i;
        break;
      }
    }
    return all
      .slice(startIdx)
      .map(b => b.innerText || b.textContent || '')
      .join('\n');
  }

  async function runTelegramCookieSender() {
    if (!isRunning() || tgBusy) return;
    if (!isTaskl1ChatOpen()) {
      ensureTaskl1ChatOpened();
      return;
    }
    if (!acquireTelegramTabLease()) {
      updateHudStatus('Bg Telegram tab paused...');
      return;
    }

    const cookies = GM_getValue('standalone_ig_cookies', '');
    if (!cookies) return;

    const cred = getActiveCred();
    const twoFaToSend = (cred && cred.twoFa) ? cred.twoFa : (GM_getValue('current_two_fa', '') || FIXED_2FA_KEY);
    const cycleRecId = GM_getValue('current_record_id', '') || 'initial';

    tgBusy = true;
    try {
      keepTelegramAligned();
      await waitForTelegramChatReady(false);
      if (!isRunning() || !acquireTelegramTabLease()) return;

      // Step 1: Send 2FA key strictly ONCE (atomic lock + current-cycle DOM check)
      if (!GM_getValue('standalone_key_sent', false)) {
        const cycleText = getCurrent2faCycleChatText();
        const cycleLower = cycleText.toLowerCase();
        const keyLockAt = GM_getValue('standalone_key_lock_at', 0);

        if (
          cycleLower.includes('please send the account') ||
          cycleLower.includes('your one-time code') ||
          cycleText.includes(twoFaToSend)
        ) {
          GM_setValue('standalone_key_sent', true);
        } else if (Date.now() - keyLockAt > 15000) {
          GM_setValue('standalone_key_lock_at', Date.now());
          GM_setValue('standalone_key_sent', true);
          updateHudStatus('Taskl1: Sending 2FA key (1x)...');
          await sleep(600);
          if (!isRunning()) return;
          const sentKey = await sendTgText(twoFaToSend);
          if (sentKey) {
            appendDebugLog(`Sent 2FA (1x): ${twoFaToSend}`, 'OK');
          } else {
            GM_setValue('standalone_key_sent', false);
            GM_setValue('standalone_key_lock_at', 0);
          }
          await sleep(1200);
        }
      }

      // Step 2: Wait for "Please send the account:" and send IG cookies strictly ONCE
      if (!GM_getValue('standalone_cookie_sent', false)) {
        updateHudStatus('Taskl1: Waiting for "Please send the account:"...');
        for (let i = 0; i < 200; i++) {
          if (!isRunning() || !acquireTelegramTabLease()) return;
          const cycleLower = getCurrent2faCycleChatText().toLowerCase();
          if (
            cycleLower.includes('press the button to confirm registration') ||
            findTgButtonByPattern(/account\s*registered/i)
          ) {
            GM_setValue('standalone_cookie_sent', true);
            break;
          }
          const cookieLockAt = GM_getValue('standalone_cookie_lock_at', 0);
          if (cycleLower.includes('please send the account') && Date.now() - cookieLockAt > 15000) {
            GM_setValue('standalone_cookie_lock_at', Date.now());
            GM_setValue('standalone_cookie_sent', true);
            await sleep(400);
            const sentCookies = await sendTgText(cookies);
            if (sentCookies) {
              appendDebugLog('Sent IG cookies (1x) to bot.', 'OK');
              updateHudStatus('Taskl1: Cookies sent. Waiting Account registered...');
            } else {
              GM_setValue('standalone_cookie_sent', false);
              GM_setValue('standalone_cookie_lock_at', 0);
            }
            break;
          }
          await sleep(250);
        }
      }

      // Step 3: Click "Account registered" strictly ONCE -> wait confirmation -> advance queue -> reload
      for (let i = 0; i < 240; i++) {
        if (!isRunning() || !acquireTelegramTabLease()) return;
        const regBtn = findTgButtonByPattern(/account\s*registered/i);
        if (regBtn) {
          const initialSuccessCount = countSuccessMessages(document.body?.innerText || '');
          const snapBeforeReg = getTgIncomingSnapshot();
          const regLockAt = GM_getValue('standalone_reg_lock_at', 0);

          if (!GM_getValue('standalone_registered_clicked', false) && Date.now() - regLockAt > 20000) {
            GM_setValue('standalone_reg_lock_at', Date.now());
            GM_setValue('standalone_registered_clicked', true);
            clickTgButtonOnce(regBtn);
            appendDebugLog('Clicked Account registered (1x). Waiting confirmation...', 'INFO');
            updateHudStatus('Taskl1: Account registered clicked (1x). Waiting confirmation...');
          } else {
            updateHudStatus('Taskl1: Waiting confirmation...');
          }

          let confirmed = false;
          for (let w = 0; w < 180; w++) {
            await sleep(500);
            if (!isRunning() || !acquireTelegramTabLease()) return;
            const currentSuccessCount = countSuccessMessages(document.body?.innerText || '');
            const newReply = getNewTgTextSince(snapBeforeReg);
            if (
              currentSuccessCount > initialSuccessCount ||
              (newReply && /account successfully created|your report has been received|registered|approved|balance|completed|confirmed|\$\s*0\./i.test(newReply))
            ) {
              confirmed = true;
              break;
            }
          }

          if (!confirmed) {
            appendDebugLog('Confirmation wait timed out; continuing check...', 'WARN');
            return;
          }

          if (GM_getValue('last_advanced_record_id', '') === cycleRecId) {
            return;
          }

          appendDebugLog('Confirmation received! Advancing queue...', 'OK');
          const nextCred = startNextLoginFromQueue();
          if (nextCred) {
            updateHudStatus(`Confirmed! Reloading for ${nextCred.login}...`);
            releaseTelegramTabLease();
            await sleep(500);
            location.reload();
          } else {
            updateHudStatus('All login queue items completed.');
          }
          return;
        }
        await sleep(300);
      }
    } finally {
      tgBusy = false;
    }
  }

  // =========================================================================
  // INSTAGRAM SECTION (SCREEN 1 -> 14 EXACT SEQUENCE)
  // =========================================================================
  const nativeInputSetter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set;

  function setInputVal(el, val) {
    if (!el || el.disabled) return false;
    const strVal = String(val);
    if (el.value === strVal) return true;

    el.focus({ preventScroll: true });

    // Sync React _valueTracker if reachable so React recognizes the new value in 1 pass
    try {
      const pageEl = el.wrappedJSObject || el;
      if (pageEl && pageEl._valueTracker && typeof pageEl._valueTracker.setValue === 'function') {
        pageEl._valueTracker.setValue(strVal === '' ? ' ' : '');
      }
    } catch (_) {}

    if (nativeInputSetter) {
      nativeInputSetter.call(el, strVal);
    } else {
      el.value = strVal;
    }

    try {
      el.dispatchEvent(
        new InputEvent('input', {
          bubbles: true,
          cancelable: true,
          composed: true,
          inputType: strVal === '' ? 'deleteContentBackward' : 'insertText',
          data: strVal
        })
      );
    } catch (_) {
      el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
    }

    el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));

    // Fallback to execCommand ONLY if native setter value didn't stick
    if (el.value !== strVal) {
      try {
        if (typeof el.select === 'function') el.select();
        if (strVal === '') document.execCommand('delete', false);
        else document.execCommand('insertText', false, strVal);
        el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
        el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
      } catch (_) {}
    }

    return el.value === strVal;
  }

  function getElLabel(el) {
    if (!el) return '';
    if (el.tagName === 'INPUT') {
      return (el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
    }
    return (
      (el.innerText || el.textContent || '') +
      ' ' +
      (el.getAttribute('aria-label') || '')
    )
      .replace(/\s+/g, ' ')
      .trim();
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

  function greenCheck(field) {
    if (!field?.isConnected || !field.value.trim()) return false;
    const rect = field.getBoundingClientRect();
    const containers = [
      field.parentElement,
      field.parentElement?.parentElement,
      field.parentElement?.parentElement?.parentElement
    ].filter(Boolean);

    const reBad = /unavailable|not available|invalid|error|cross/i;
    const reGood = /available|success|checkmark|check-icon|valid/i;

    for (const container of containers) {
      const icons = [...container.querySelectorAll('svg,[role="img"],[aria-label],[data-testid],[title]')];
      for (const icon of icons) {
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

        const svg = icon.tagName.toLowerCase() === 'svg' ? icon : icon.querySelector?.('svg');
        if (svg) {
          const styleText = [
            getComputedStyle(svg).color,
            getComputedStyle(svg).fill,
            getComputedStyle(svg).stroke,
            ...[...svg.querySelectorAll('*')].flatMap(el => {
              const s = getComputedStyle(el);
              return [s.color, s.fill, s.stroke];
            })
          ].join(' ').toLowerCase();

          const green =
            /rgb\(\s*(?:0|[0-9]{1,2})\s*,\s*(?:1[0-9]{1,2}|2[0-5][0-9])\s*,\s*(?:0|[0-9]{1,2})\s*\)/.test(styleText) ||
            /#(?:008000|00a000|00a650|16a34a|22c55e)\b/i.test(styleText);

          if (green) return true;
        }
      }
    }
    return false;
  }

  function isBtnActive(el) {
    if (!el || !isVisible(el) || !isEnabled(el)) return false;
    const cs = getComputedStyle(el);
    return Number(cs.opacity) >= 0.85 && cs.pointerEvents !== 'none';
  }

  async function smartFillOnce(inp, val, logTag) {
    if (!inp) return false;
    const strVal = String(val);
    if (inp.value === strVal) return true;

    setInputVal(inp, strVal);
    if (pageWorldActive) {
      document.querySelectorAll('[data-exact-inp="1"]').forEach(n => n.removeAttribute('data-exact-inp'));
      inp.setAttribute('data-exact-inp', '1');
      sendPwCommand({ action: 'sync_input', value: strVal });
      await sleep(80);
      inp.removeAttribute('data-exact-inp');
    }
    try {
      inp.dispatchEvent(new Event('blur', { bubbles: true }));
      inp.blur();
    } catch (_) {}
    appendDebugLog(`${logTag}: len=${inp.value.length} (${inp.value === strVal ? 'OK' : 'SYNC'})`, inp.value === strVal ? 'OK' : 'WARN');
    await sleep(180);
    return inp.value === strVal;
  }

  function findElementByText(regex, minW = 0, minH = 0, maxH = 200) {
    const primaryBtns = [
      ...document.querySelectorAll(
        'button, div[role="button"], [role="button"], div[tabindex="0"], a[role="button"], input[type="submit"], input[type="button"], a'
      )
    ].filter(el => isVisible(el) && isEnabled(el));

    const exactMatches = primaryBtns.filter(el => {
      const txt = getElTextOnly(el);
      const aria = (el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
      if (!regex.test(txt) && !(aria && regex.test(aria))) return false;
      const rect = el.getBoundingClientRect();
      return rect.width >= minW && rect.height >= minH && rect.height <= maxH;
    });

    if (exactMatches.length > 0) {
      exactMatches.sort((a, b) => {
        const pDiff = getLoginButtonPriority(b) - getLoginButtonPriority(a);
        if (pDiff !== 0) return pDiff;
        return b.getBoundingClientRect().width - a.getBoundingClientRect().width;
      });
      return exactMatches[0];
    }

    const leafEls = [...document.querySelectorAll('span, div, p, b, strong')].filter(el => isVisible(el) && el.children.length <= 2);
    const leafMatches = leafEls.filter(el => regex.test(getElTextOnly(el)));
    if (leafMatches.length > 0) {
      leafMatches.sort((a, b) => b.getBoundingClientRect().top - a.getBoundingClientRect().top);
      for (const leaf of leafMatches) {
        let target = leaf.closest('button, div[role="button"], [role="button"], div[tabindex="0"], a, label');
        if (!target) {
          let cur = leaf;
          for (let i = 0; i < 4 && cur && cur.parentElement; i++) {
            const p = cur.parentElement;
            const pr = p.getBoundingClientRect();
            if (pr.width >= minW && pr.height >= minH && pr.height <= maxH && pr.width < window.innerWidth * 0.98) {
              target = p;
            }
            cur = p;
          }
          if (!target) target = leaf;
        }
        if (isVisible(target) && isEnabled(target)) {
          const r = target.getBoundingClientRect();
          if (r.width >= minW && r.height >= minH && r.height <= maxH) {
            return target;
          }
        }
      }
    }

    return null;
  }

  function clickByText(regex, minW = 0, minH = 0) {
    const el = findElementByText(regex, minW, minH);
    return el ? cleanClick(el) : false;
  }

  function getLoginButtonPriority(el) {
    const tag = el.tagName.toLowerCase();
    if (tag === 'button' || tag === 'input') return 3;
    if (el.getAttribute('role') === 'button') return 2;
    return 1;
  }

  function findLoginSubmitButton(passInp, userInp) {
    const candidates = [
      ...document.querySelectorAll(
        'button, input[type="submit"], input[type="button"], div[role="button"], [role="button"], div[tabindex="0"]'
      )
    ].filter(el => isVisible(el));

    const reLogin = /^log\s*in$/i;
    const allNamed = candidates.filter(el => {
      const txt = getElTextOnly(el);
      const aria = (el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
      const lbl = getElLabel(el);
      if (!reLogin.test(txt) && !(aria && reLogin.test(aria)) && !reLogin.test(lbl)) return false;
      const r = el.getBoundingClientRect();
      return r.width >= 60 && r.height >= 24 && r.height <= 120;
    });

    const enabledMatches = allNamed.filter(isEnabled);

    if (enabledMatches.length > 0) {
      enabledMatches.sort((a, b) => {
        const pDiff = getLoginButtonPriority(b) - getLoginButtonPriority(a);
        if (pDiff !== 0) return pDiff;
        return b.getBoundingClientRect().width - a.getBoundingClientRect().width;
      });
      return { btn: enabledMatches[0], totalNamed: allNamed.length, enabledCount: enabledMatches.length };
    }

    const form = passInp?.closest('form') || userInp?.closest('form');
    if (form) {
      const formBtn = [...form.querySelectorAll('button[type="submit"], input[type="submit"], button, [role="button"]')]
        .find(el => isVisible(el) && isEnabled(el));
      if (formBtn) return { btn: formBtn, totalNamed: allNamed.length, enabledCount: 1 };
    }

    return { btn: null, totalNamed: allNamed.length, enabledCount: 0, disabledSample: allNamed[0] || null };
  }

  function findMarkedMetaOptionElement() {
    const cred = getActiveCred();
    const loginVal = (cred?.login || '').toLowerCase();
    const candidates = [...document.querySelectorAll('[role="button"], button, a, div[tabindex="0"], div')].filter(el => {
      if (!isVisible(el)) return false;
      const r = el.getBoundingClientRect();
      if (r.width < 160 || r.height < 42 || r.height > 170) return false;
      const txt = (el.innerText || '').trim().toLowerCase();
      if (!txt || txt.length > 180) return false;
      if (txt.includes('find another account') || txt.includes('no instagram profile found')) return false;
      if (loginVal && txt.includes(loginVal)) return true;
      if (/\+\d{6,}/.test(txt) || /[a-z0-9._]+_[0-9]+/.test(txt)) return true;
      return false;
    });

    if (!candidates.length) return null;
    candidates.sort(
      (a, b) =>
        b.getBoundingClientRect().width * b.getBoundingClientRect().height -
        a.getBoundingClientRect().width * a.getBoundingClientRect().height
    );
    const chosen = candidates.find(el => el.getBoundingClientRect().height <= 150) || candidates[candidates.length - 1];
    return chosen.closest('[role="button"], button, a, div[tabindex="0"]') || chosen;
  }

  async function smartClickElement(el, tag, didTransitionFn, extraFallbackFn = null) {
    if (!el || !isVisible(el) || !isEnabled(el)) return { attempted: false, worked: false };

    const now = Date.now();
    const state = screenClickState[tag] || (screenClickState[tag] = { lastAttemptAt: 0, tries: 0, inspected: false });
    if (now - state.lastAttemptAt < 4200) {
      return { attempted: false, worked: false, throttled: true };
    }
    state.lastAttemptAt = now;
    state.tries++;

    const anchor = el.tagName === 'A' ? el : el.closest('a');
    if (anchor && anchor.getAttribute('target') === '_blank') {
      anchor.removeAttribute('target');
    }

    document.querySelectorAll('[data-exact-btn="1"]').forEach(n => n.removeAttribute('data-exact-btn'));
    el.setAttribute('data-exact-btn', '1');

    const r = el.getBoundingClientRect();
    const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    appendDebugLog(
      `${tag} Click#${state.tries}: <${el.tagName.toLowerCase()} role="${el.getAttribute('role') || ''}" bloks="${(el.getAttribute('data-bloks-name') || '').split('.').pop()}"> ${Math.round(r.width)}x${Math.round(r.height)} hit=<${hit ? hit.tagName.toLowerCase() : 'null'}>`,
      'INFO'
    );

    if (pageWorldActive && !state.inspected) {
      state.inspected = true;
      sendPwCommand({ action: 'inspect' });
      await sleep(110);
    }

    const didWork = (netBefore) => {
      if (netRequestCount > netBefore) return true;
      if (didTransitionFn && didTransitionFn()) return true;
      if (document.querySelector('[role="progressbar"], svg[aria-label*="Loading" i]')) return true;
      return false;
    };

    const steps = [];
    if (pageWorldActive) {
      steps.push(
        { name: 'PW React handler', fn: () => sendPwCommand({ action: 'click_react' }) },
        { name: 'PW el.click()', fn: () => sendPwCommand({ action: 'click_dom_native' }) },
        { name: 'PW Pointer+Mouse', fn: () => sendPwCommand({ action: 'click_pointer' }) },
        { name: 'PW Touch+Click', fn: () => sendPwCommand({ action: 'click_touch' }) }
      );
    } else {
      steps.push(
        { name: 'DOM el.click()', fn: () => cleanClick(el, '', 1) },
        { name: 'Inner hit.click()', fn: () => cleanClick(el, '', 2) },
        { name: 'Pointer+Mouse+Click', fn: () => cleanClick(el, '', 4) },
        { name: 'Touch+Click', fn: () => cleanClick(el, '', 5) }
      );
    }
    steps.push({
      name: 'Enter + Parent',
      fn: () => {
        cleanClick(el, '', 3);
        cleanClick(el, '', 6);
        if (typeof extraFallbackFn === 'function') extraFallbackFn();
      }
    });

    const netInitial = netRequestCount;
    let workedMethod = '';
    for (const st of steps) {
      const netBefore = netRequestCount;
      st.fn();
      for (let w = 0; w < 5; w++) {
        await sleep(140);
        if (didWork(netBefore)) {
          workedMethod = st.name;
          break;
        }
      }
      if (workedMethod) {
        appendDebugLog(`${tag} WORKED via: ${workedMethod}`, 'OK');
        break;
      }
    }

    el.removeAttribute('data-exact-btn');

    if (!workedMethod) {
      await sleep(300);
      if (didWork(netInitial)) {
        workedMethod = 'Delayed Response';
        appendDebugLog(`${tag} WORKED (delayed).`, 'OK');
      } else {
        appendDebugLog(`${tag} NO POST/transition after click.`, 'WARN');
      }
    }

    return { attempted: true, worked: !!workedMethod, method: workedMethod };
  }

  function generateRandomPassword() {
    const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#';
    let out = 'Meta@';
    for (let i = 0; i < 8; i++) {
      out += chars[Math.floor(Math.random() * chars.length)];
    }
    return out;
  }

  function findInstagramVisibleError() {
    const alertEls = [
      ...document.querySelectorAll('[role="alert"], #slfErrorAlert, [data-testid="login-error-message"], p, span, div')
    ].filter(el => isVisible(el) && el.children.length <= 2);

    const reErr = /sorry, your password|incorrect password|wrong password|problem logging you into|couldn't find an account|please wait a few minutes|try again later|something went wrong|invalid username|suspended|disabled/i;
    for (const el of alertEls) {
      const txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
      if (txt && txt.length <= 220 && reErr.test(txt)) {
        return txt;
      }
    }
    return '';
  }

  let igBusy = false;

  async function runInstagramExactFlow() {
    if (!isRunning() || igBusy) return;
    igBusy = true;

    try {
      const bodyText = document.body?.innerText || '';

      // Human verification check -> delete cookies -> next login info
      if (/confirm you're human|confirm your identity|captcha/i.test(bodyText)) {
        appendDebugLog("Human verification detected -> Clearing & switching queue.", 'WARN');
        updateHudStatus("Confirm you're human -> Next...");
        if (isDeleteCookiesEnabled()) {
          await deleteAllInstagramCookies();
        }
        const nextCred = startNextLoginFromQueue();
        await sleep(600);
        if (nextCred) {
          navigateSameTab(TASKL1_URL);
        } else {
          navigateSameTab(LOGIN_URL);
        }
        return;
      }

      const cred = getActiveCred();
      const capUser = GM_getValue('captured_username', '');
      const capName = GM_getValue('captured_name', '') || capUser;
      const href = location.href;

      // =====================================================================
      // PART A: ACCOUNTS CENTER (accountscenter.instagram.com/manage/)
      // Checked top-most overlay down (14 -> 13 -> 12 -> 11 -> 10 -> 9 -> 8)
      // =====================================================================
      if (href.includes('/manage/') || href.includes('accountscenter.instagram.com')) {
        // Screen 14: You're all set -> OK -> Capture cookies -> Delete cookies (if ON) -> Go Taskl1
        if (/you['’]re all set/i.test(bodyText) && !GM_getValue('step_ok_14_done', false)) {
          const okBtn = findElementByText(/^ok$/i, 60, 26, 120);
          if (okBtn && isBtnActive(okBtn)) {
            updateHudStatus('Screen 14: Clicking OK...');
            const res = await smartClickElement(
              okBtn,
              'S14',
              () => !/you['’]re all set/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              GM_setValue('step_ok_14_done', true);
              await sleep(1500);
              const captured = await captureInstagramCookies(true);
              updateHudStatus(captured ? 'Cookies captured!' : 'OK clicked. Checking cookies...');
              if (isDeleteCookiesEnabled()) {
                await deleteAllInstagramCookies();
                updateHudStatus('IG cookies deleted. Going to Taskl1...');
              }
              await sleep(500);
              navigateSameTab(TASKL1_URL);
            }
          }
          return;
        }

        // Screen 13: Finish moving ...? -> Yes, finish moving
        if (/finish moving/i.test(bodyText) && !/you['’]re all set/i.test(bodyText) && !GM_getValue('step_finish_moving_done', false)) {
          const finBtn = findElementByText(/^yes,?\s*finish moving$/i, 60, 26, 120);
          if (finBtn && isBtnActive(finBtn)) {
            updateHudStatus('Screen 13: Clicking Yes, finish moving...');
            const res = await smartClickElement(
              finBtn,
              'S13',
              () => /you['’]re all set/i.test(document.body?.innerText || '') || !/finish moving/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (/you['’]re all set/i.test(document.body?.innerText || '') || !/finish moving/i.test(document.body?.innerText || '')) {
                GM_setValue('step_finish_moving_done', true);
              }
            }
          }
          return;
        }

        // Screen 12: Move ... into a new Meta Account -> set random password (1x) + Continue
        const s12PassInp = [...document.querySelectorAll('input')].filter(isVisible).find(i => i.type === 'password' || /password/i.test(`${i.placeholder || ''} ${i.getAttribute('aria-label') || ''}`));
        if (
          s12PassInp &&
          (/create a password to set up|move\s+\S+\s+into a new meta account/i.test(bodyText)) &&
          !GM_getValue('step_new_pass_done', false)
        ) {
          if (!GM_getValue('step_new_pass_filled_once', false) && !s12PassInp.value) {
            const newPass = generateRandomPassword();
            await smartFillOnce(s12PassInp, newPass, 'S12 Password');
            GM_setValue('current_new_password', newPass);
            GM_setValue('last_saved_new_password', newPass);
            if (cred && cred.login) GM_setValue('last_saved_login', cred.login);
            upsertSavedAccountRecord({
              login: (cred && cred.login) || GM_getValue('last_saved_login', ''),
              newPassword: newPass
            });
            GM_setValue('step_new_pass_filled_once', true);
          } else if (s12PassInp.value && !GM_getValue('current_new_password', '')) {
            GM_setValue('current_new_password', s12PassInp.value);
            GM_setValue('last_saved_new_password', s12PassInp.value);
            upsertSavedAccountRecord({
              login: (cred && cred.login) || GM_getValue('last_saved_login', ''),
              newPassword: s12PassInp.value
            });
          }
          const contBtn = findElementByText(/^continue$/i, 60, 26, 120);
          if (contBtn && isBtnActive(contBtn)) {
            updateHudStatus('Screen 12: Clicking Continue...');
            const res = await smartClickElement(
              contBtn,
              'S12',
              () => /finish moving/i.test(document.body?.innerText || '') || !document.body.contains(s12PassInp)
            );
            if (res.worked) {
              await sleep(700);
              if (/finish moving/i.test(document.body?.innerText || '') || !isVisible(s12PassInp)) {
                GM_setValue('step_new_pass_done', true);
              }
            }
          } else {
            updateHudStatus('Screen 12: Waiting Continue active...');
          }
          return;
        }

        // Screen 11: You will lose access to Meta Account features -> Continue
        if (/you will lose access to meta account features/i.test(bodyText) && !GM_getValue('step_lose_access_done', false)) {
          const contBtn = findElementByText(/^continue$/i, 60, 26, 120);
          if (contBtn && isBtnActive(contBtn)) {
            updateHudStatus('Screen 11: Clicking Continue...');
            const res = await smartClickElement(
              contBtn,
              'S11',
              () => !/you will lose access to meta account features/i.test(document.body?.innerText || '') || /create a password to set up/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (!/you will lose access to meta account features/i.test(document.body?.innerText || '')) {
                GM_setValue('step_lose_access_done', true);
              }
            }
          }
          return;
        }

        // Screen 10: Are you sure you want to move ...? -> Yes, continue
        if (
          /are you sure you want to move/i.test(bodyText) &&
          !/you will lose access to meta account features|create a password to set up|finish moving|you['’]re all set/i.test(bodyText) &&
          !GM_getValue('step_yes_continue_done', false)
        ) {
          const yesBtn = findElementByText(/yes,?\s*continue/i, 80, 30, 180);
          if (yesBtn && isBtnActive(yesBtn)) {
            updateHudStatus('Screen 10: Clicking Yes, continue...');
            const res = await smartClickElement(
              yesBtn,
              'S10',
              () => /you will lose access to meta account features/i.test(document.body?.innerText || '') || !/are you sure you want to move/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (!/are you sure you want to move/i.test(document.body?.innerText || '')) {
                GM_setValue('step_yes_continue_done', true);
              }
            }
          }
          return;
        }

        // Screen 9: Move into a new Meta Account / Move out of this Meta Account
        const reScreen9 = /move (?:into a new|out of this) meta account|move your instagram profile (?:out of this|into a new) meta account/i;
        if (
          reScreen9.test(bodyText) &&
          !/are you sure you want to move|you will lose access to meta account features|create a password to set up|finish moving|you['’]re all set/i.test(bodyText) &&
          !GM_getValue('step_move_out_done', false)
        ) {
          const moveBtn =
            findElementByText(/move (?:into a new|out of this) meta account/i, 100, 34, 220) ||
            findElementByText(/move your instagram profile (?:out of this|into a new) meta account/i, 100, 34, 220);
          if (moveBtn && isBtnActive(moveBtn)) {
            updateHudStatus('Screen 9: Clicking Move into new Meta Account...');
            const res = await smartClickElement(
              moveBtn,
              'S9',
              () => /are you sure you want to move/i.test(document.body?.innerText || '') || !reScreen9.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (/are you sure you want to move/i.test(document.body?.innerText || '') || !reScreen9.test(document.body?.innerText || '')) {
                GM_setValue('step_move_out_done', true);
              }
            }
          }
          return;
        }

        // Screen 8: Manage account -> Manage button beside Instagram (exclude AI, devices and more)
        if (/manage account/i.test(bodyText) && !GM_getValue('step_manage_click_done', false)) {
          const igContainers = [...document.querySelectorAll('div, section')].filter(el => {
            if (!isVisible(el)) return false;
            const txt = el.innerText || '';
            if (!/\binstagram\b/i.test(txt) || !/\bmanage\b/i.test(txt)) return false;
            if (/ai,\s*devices/i.test(txt) || /manage account/i.test(txt)) return false;
            const r = el.getBoundingClientRect();
            return r.height > 30 && r.height < 240;
          });

          igContainers.sort(
            (a, b) =>
              a.getBoundingClientRect().width * a.getBoundingClientRect().height -
              b.getBoundingClientRect().width * b.getBoundingClientRect().height
          );

          for (const igRow of igContainers) {
            const mgBtn = [...igRow.querySelectorAll('button, div[role="button"], [role="button"], div[tabindex="0"], a')]
              .filter(el => isVisible(el) && isEnabled(el))
              .find(b => /^manage$/i.test((b.innerText || '').trim()));
            if (mgBtn && isBtnActive(mgBtn)) {
              updateHudStatus('Screen 8: Clicking Manage beside Instagram...');
              const res = await smartClickElement(
                mgBtn,
                'S8',
                () => reScreen9.test(document.body?.innerText || '') || !/manage account/i.test(document.body?.innerText || '')
              );
              if (res.worked) {
                await sleep(700);
                if (reScreen9.test(document.body?.innerText || '') || !/manage account/i.test(document.body?.innerText || '')) {
                  GM_setValue('step_manage_click_done', true);
                }
              }
              return;
            }
          }
        }
        return;
      }

      // =====================================================================
      // PART B: INSTAGRAM ONBOARDING & LOGIN (www.instagram.com)
      // Checked top-most overlay down (7 -> 6 -> 5 -> 4 -> 3 -> 2 -> 1)
      // so modal overlays on top of Screen 1 are NEVER blocked by background DOM.
      // =====================================================================
      const hasScreen2To7Overlay =
        /no instagram profile found|find another account|what's your name|create a username|finish creating your instagram profile|agree to instagram's terms|connect to facebook/i.test(bodyText);

      if (hasScreen2To7Overlay && !GM_getValue('step_login_done', false)) {
        GM_setValue('step_login_done', true);
        appendDebugLog('S1 Login exited -> Onboarding active.', 'OK');
      }

      // Screen 7: Connect to Facebook -> Account created successfully -> redirect to /manage/ in SAME TAB
      if (
        !GM_getValue('step_redirect_manage_done', false) &&
        (/connect to facebook/i.test(bodyText) ||
          (GM_getValue('step_s6_done', false) && !!document.querySelector('nav, svg[aria-label="Home"]')))
      ) {
        updateHudStatus('Screen 7 -> Account ready! Redirecting same tab...');
        GM_setValue('step_redirect_manage_done', true);
        await sleep(400);
        navigateSameTab(MANAGE_URL);
        return;
      }

      // Screen 6: I agree
      if (/agree to instagram's terms/i.test(bodyText) && !GM_getValue('step_s6_done', false)) {
        const agreeBtn = findElementByText(/^i agree$/i, 60, 26, 120);
        if (agreeBtn && isBtnActive(agreeBtn)) {
          updateHudStatus('Screen 6: Clicking I agree...');
          const res = await smartClickElement(
            agreeBtn,
            'S6',
            () => !/agree to instagram's terms/i.test(document.body?.innerText || '') || /connect to facebook/i.test(document.body?.innerText || '')
          );
          if (res.worked) {
            await sleep(700);
            if (!/agree to instagram's terms/i.test(document.body?.innerText || '')) {
              GM_setValue('step_s6_done', true);
            }
          }
        }
        return;
      }

      // Screen 5: Allow and create
      if (/finish creating your instagram profile/i.test(bodyText) && !GM_getValue('step_s5_done', false)) {
        const allowBtn = findElementByText(/allow and create/i, 60, 26, 120);
        if (allowBtn && isBtnActive(allowBtn)) {
          updateHudStatus('Screen 5: Clicking Allow and create...');
          const res = await smartClickElement(
            allowBtn,
            'S5',
            () => !/finish creating your instagram profile/i.test(document.body?.innerText || '') || /agree to instagram's terms/i.test(document.body?.innerText || '')
          );
          if (res.worked) {
            await sleep(700);
            if (!/finish creating your instagram profile/i.test(document.body?.innerText || '')) {
              GM_setValue('step_s5_done', true);
            }
          }
        }
        return;
      }

      // Screen 4: Create a username -> clear random username, set captured username (1x) + Next
      if (/create a username/i.test(bodyText) && capUser && !GM_getValue('step_user_done', false)) {
        const userInp = [...document.querySelectorAll('input')].filter(isVisible).find(i => i.type !== 'password');
        if (userInp) {
          if (!GM_getValue('step_user_filled_once', false) || userInp.value !== capUser) {
            updateHudStatus(`Screen 4: Setting username "${capUser}"...`);
            await smartFillOnce(userInp, '', 'S4 Clear');
            await sleep(120);
            await smartFillOnce(userInp, capUser, 'S4 Username');
            GM_setValue('step_user_filled_once', true);
            for (let g = 0; g < 12; g++) {
              await sleep(200);
              if (greenCheck(userInp)) {
                appendDebugLog('S4 Username green check OK.', 'OK');
                break;
              }
            }
          }
          const nextBtn = findElementByText(/^next$/i, 60, 26, 120);
          if (nextBtn && isBtnActive(nextBtn)) {
            updateHudStatus('Screen 4: Clicking Next...');
            const res = await smartClickElement(
              nextBtn,
              'S4',
              () => !/create a username/i.test(document.body?.innerText || '') || /finish creating your instagram profile/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (!/create a username/i.test(document.body?.innerText || '')) {
                GM_setValue('step_user_done', true);
              }
            }
          } else {
            updateHudStatus('Screen 4: Waiting Next active...');
          }
        }
        return;
      }

      // Screen 3: What's your name? -> Full name (1x) + Next
      if (/what's your name/i.test(bodyText) && capName && !GM_getValue('step_name_done', false)) {
        const nameInp = [...document.querySelectorAll('input')].filter(isVisible).find(i => i.type !== 'password');
        if (nameInp) {
          if (!GM_getValue('step_name_filled_once', false) || nameInp.value !== capName) {
            updateHudStatus(`Screen 3: Setting name "${capName}"...`);
            await smartFillOnce(nameInp, capName, 'S3 Name');
            GM_setValue('step_name_filled_once', true);
          }
          const nextBtn = findElementByText(/^next$/i, 60, 26, 120);
          if (nextBtn && isBtnActive(nextBtn)) {
            updateHudStatus('Screen 3: Clicking Next...');
            const res = await smartClickElement(
              nextBtn,
              'S3',
              () => !/what's your name/i.test(document.body?.innerText || '') || /create a username/i.test(document.body?.innerText || '')
            );
            if (res.worked) {
              await sleep(700);
              if (!/what's your name/i.test(document.body?.innerText || '')) {
                GM_setValue('step_name_done', true);
              }
            }
          } else {
            updateHudStatus('Screen 3: Waiting Next active...');
          }
        }
        return;
      }

      // Screen 2: Marked option on "No Instagram profile found"
      if (/no instagram profile found|find another account/i.test(bodyText) && !GM_getValue('step_meta_pick_done', false)) {
        const metaOpt = findMarkedMetaOptionElement();
        if (metaOpt) {
          updateHudStatus('Screen 2: Clicking Meta profile option...');
          const res = await smartClickElement(
            metaOpt,
            'S2',
            () => !/no instagram profile found/i.test(document.body?.innerText || '') || /what's your name|create a username/i.test(document.body?.innerText || '')
          );
          if (res.worked) {
            await sleep(700);
            if (!/no instagram profile found/i.test(document.body?.innerText || '')) {
              GM_setValue('step_meta_pick_done', true);
            }
          }
        } else {
          updateHudStatus('Screen 2: Meta profile option not found yet...');
        }
        return;
      }

      // Screen 1: Login page (fill ONCE, wait until active, inspect & click ONCE)
      if (cred && !GM_getValue('step_login_done', false) && !hasScreen2To7Overlay) {
        const inputs = [...document.querySelectorAll('input')].filter(isVisible);
        const metaOf = i => `${i.placeholder || ''} ${i.name || ''} ${i.getAttribute('aria-label') || ''} ${i.autocomplete || ''}`;
        const userInp =
          inputs.find(i => i.type !== 'password' && /username|email|mobile|phone|contact/i.test(metaOf(i))) ||
          inputs.find(i => i.type !== 'password');
        const passInp =
          inputs.find(i => i.type === 'password' || /password|pass/i.test(metaOf(i))) ||
          inputs[1];
        const isLoginPage = href.includes('/accounts/login') || (userInp && passInp && /\blog\s*in\b/i.test(bodyText));

        if (isLoginPage && userInp && passInp) {
          if (!pageLoginFilledOnce || userInp.value !== cred.login || passInp.value !== cred.password) {
            if (userInp.value !== cred.login) {
              await smartFillOnce(userInp, cred.login, 'S1 User');
            }
            if (passInp.value !== cred.password) {
              await smartFillOnce(passInp, cred.password, 'S1 Pass');
            }
            pageLoginFilledOnce = true;
            GM_setValue('step_login_filled_once', true);
          }

          const isLoading = !!document.querySelector('[role="progressbar"], svg[aria-label*="Loading" i]');
          if (isLoading) {
            updateHudStatus('Log in loading...');
            return;
          }

          const pageErr = findInstagramVisibleError();
          if (pageErr && pageErr !== GM_getValue('step_login_last_err', '')) {
            GM_setValue('step_login_last_err', pageErr);
            appendDebugLog(`IG Page Error: ${pageErr}`, 'ERR');
          }

          if (pageLoginSubmittedOnce) {
            updateHudStatus('Log in clicked (1x). Waiting response...');
            return;
          }

          const found = findLoginSubmitButton(passInp, userInp);
          if (!found.btn || !isBtnActive(found.btn)) {
            updateHudStatus('Waiting Log in button to activate...');
            return;
          }

          pageLoginSubmittedOnce = true;
          updateHudStatus('Log in active! Clicking 1x...');

          const res = await smartClickElement(
            found.btn,
            'S1',
            () =>
              !isVisible(passInp) ||
              !!findInstagramVisibleError() ||
              /no instagram profile found|find another account|what's your name|create a username/i.test(document.body?.innerText || ''),
            () => {
              try {
                passInp.focus({ preventScroll: true });
                ['keydown', 'keypress', 'keyup'].forEach(ev => {
                  passInp.dispatchEvent(new KeyboardEvent(ev, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
                });
                const form = passInp.closest('form');
                if (form && typeof form.requestSubmit === 'function') form.requestSubmit();
              } catch (_) {}
            }
          );

          if (res.worked) {
            if (!isVisible(passInp) || /no instagram profile found|what's your name/i.test(document.body?.innerText || '')) {
              GM_setValue('step_login_done', true);
              appendDebugLog('S1 Login exited -> Next step.', 'OK');
            }
          }
          return;
        } else if (pageLoginSubmittedOnce && !/log\s*in/i.test(bodyText)) {
          GM_setValue('step_login_done', true);
          appendDebugLog('S1 Login screen exited!', 'OK');
        }
      }
    } finally {
      igBusy = false;
    }
  }

  // =========================================================================
  // MAIN LOOP
  // =========================================================================
  function boot() {
    if (GM_getValue('last_script_version', '') !== SCRIPT_VERSION) {
      GM_setValue('last_script_version', SCRIPT_VERSION);
      GM_setValue('step_login_attempts', 0);
      GM_setValue('step_login_last_try', 0);
      GM_setValue('step_login_last_err', '');
      GM_setValue('step_login_filled_once', false);
      GM_setValue('exact_debug_logs_json', '[]');
    }
    pageLoginSubmittedOnce = false;
    pageLoginFilledOnce = false;
    installSameTabGuard();
    installPageNetworkSpy();
    installPageWorldBridge();
    ensureAlwaysVisibleHud();
    if (window.top === window) {
      try {
        const pWin = (typeof unsafeWindow !== 'undefined' && unsafeWindow) ? unsafeWindow : window;
        if (pWin.__exactFlowLoadedVersion && pWin.__exactFlowLoadedVersion !== SCRIPT_VERSION) {
          appendDebugLog(`DUPLICATE SCRIPT v${pWin.__exactFlowLoadedVersion} ACTIVE! Off old script in Tampermonkey!`, 'ERR');
        }
        pWin.__exactFlowLoadedVersion = SCRIPT_VERSION;
      } catch (_) {}
      appendDebugLog(`Loaded v${SCRIPT_VERSION} @ ${location.hostname}${location.pathname}`, 'INFO');
    }
    if (location.href.includes('web.telegram.org')) {
      keepTelegramAligned();
    }

    setInterval(async () => {
      ensureAlwaysVisibleHud();
      if (location.href.includes('web.telegram.org')) {
        keepTelegramAligned();
      }
      if (!isRunning()) return;

      if (location.href.includes('web.telegram.org')) {
        if (!acquireTelegramTabLease()) {
          updateHudStatus('Bg Telegram tab paused...');
          return;
        }
        if (!isTaskl1ChatOpen()) {
          ensureTaskl1ChatOpened();
          return;
        }
        if (GM_getValue('standalone_ig_cookies', '')) {
          await runTelegramCookieSender();
        } else {
          await runTelegramTaskL1Capture();
        }
      } else if (location.href.includes('instagram.com')) {
        await runInstagramExactFlow();
      }
    }, 900);
  }

  if (document.readyState === 'loading') {
    window.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();