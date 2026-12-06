package com.example.browser

import android.net.Uri

object MetaAuthAutoHelper {

    const val META_AUTH_URL = "https://auth.meta.com/"
    const val TWO_FACTOR_URL = "https://accountscenter.meta.com/password_and_security/two_factor"
    const val CONTACT_POINTS_URL = "https://accountscenter.meta.com/youraccount/contact_points/"

    fun isMetaUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        if (host == "meta.com" || host.endsWith(".meta.com")) return true
        val lower = url.lowercase()
        return lower.startsWith("https://meta.com") ||
            lower.startsWith("http://meta.com") ||
            lower.contains(".meta.com/")
    }

    fun buildToggleFlagScript(enabled: Boolean): String {
        return """
            (function() {
              try {
                window.__blastMetaAutoEnabled = Boolean($enabled);
                if (typeof window.__blastMetaSyncEnabled === 'function') {
                  window.__blastMetaSyncEnabled(Boolean($enabled));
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
                window.__blastMetaAutoEnabled = Boolean($enabled);

                function disableBeforeUnload() {
                  try { window.onbeforeunload = null; } catch (e) {}
                  if (!window.__metaBeforeUnloadPatched) {
                    window.__metaBeforeUnloadPatched = true;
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

                if (window.__metaTempTfScript) {
                  if (typeof window.__blastMetaSyncEnabled === 'function') {
                    window.__blastMetaSyncEnabled(Boolean($enabled));
                  }
                  return;
                }
                window.__metaTempTfScript = true;

                const META_AUTH_URL = 'https://auth.meta.com/';
                const TWO_FACTOR_URL = 'https://accountscenter.meta.com/password_and_security/two_factor';
                const CONTACT_POINTS_URL = 'https://accountscenter.meta.com/youraccount/contact_points/';
                const DEFAULT_PASSWORD = '809090';

                const sleep = function(ms) {
                  return new Promise(function(resolve) { setTimeout(resolve, ms); });
                };

                // --- Native Bridge Messaging ---
                const bridgePending = {};
                let bridgeSeq = 1;
                window.__blastMetaBridgeResolve = function(reqId, resultJson) {
                  const entry = bridgePending[reqId];
                  if (!entry) return;
                  delete bridgePending[reqId];
                  try {
                    const res = (typeof resultJson === 'string') ? JSON.parse(resultJson) : resultJson;
                    if (res && res.ok) entry.resolve(res);
                    else entry.reject(new Error((res && res.error) || 'Bridge error'));
                  } catch (e) {
                    entry.reject(e);
                  }
                };

                function callBridgeAsync(fnName, arg1, timeoutMs) {
                  return new Promise(function(resolve, reject) {
                    const bridge = window.BlastMetaBridge;
                    if (!bridge || typeof bridge[fnName] !== 'function') {
                      reject(new Error('BlastMetaBridge unavailable'));
                      return;
                    }
                    const reqId = bridgeSeq++;
                    const timer = setTimeout(function() {
                      if (bridgePending[reqId]) {
                        delete bridgePending[reqId];
                        reject(new Error('Bridge timeout'));
                      }
                    }, timeoutMs || 15000);
                    bridgePending[reqId] = {
                      resolve: function(val) { clearTimeout(timer); resolve(val); },
                      reject: function(err) { clearTimeout(timer); reject(err); }
                    };
                    try {
                      if (arg1 !== undefined && arg1 !== null) {
                        bridge[fnName](reqId, String(arg1));
                      } else {
                        bridge[fnName](reqId);
                      }
                    } catch (e) {
                      clearTimeout(timer);
                      delete bridgePending[reqId];
                      reject(e);
                    }
                  });
                }

                function readBridgeState() {
                  try {
                    const bridge = window.BlastMetaBridge;
                    if (bridge && typeof bridge.getStateJson === 'function') {
                      const raw = bridge.getStateJson();
                      if (raw) return JSON.parse(raw);
                    }
                  } catch (e) {}
                  return {
                    flowStarted: Boolean(window.__blastMetaAutoEnabled),
                    email: '',
                    lastEmail: '',
                    generatedNumber: '',
                    password: DEFAULT_PASSWORD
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

                const initSt = readBridgeState();
                let email = String(initSt.email || initSt.lastEmail || '');
                let generatedNumber = String(initSt.generatedNumber || '');
                let generatedPassword = String(initSt.password || DEFAULT_PASSWORD) || DEFAULT_PASSWORD;
                let flowStarted = Boolean(window.__blastMetaAutoEnabled) && Boolean(initSt.flowStarted);

                let mailboxRequest = null;
                let panelStatus = null;
                let panelEmailEl = null;
                let panelNumberEl = null;
                let panelPassEl = null;
                let panelStartBtn = null;
                let panelManageBtn = null;
                let panelDismissed = false;

                let redirectBusy = false;
                let submitBusy = false;
                let inboxBusy = false;
                let otpFilled = false;
                let inboxTimer = null;
                let scanning = false;
                let currentStage = '';
                let lastInboxCheck = 0;
                let otpWaitStartedAt = 0;
                let lastOtpResendClickAt = 0;
                let lastOtpOkClickAt = 0;
                let lastOopsOkClickAt = 0;
                let otpContinueClicked = false;
                let lastEmailSubmitAt = 0;
                let lastMetaButtonClickAt = 0;
                let lastCreateNewAccountClickAt = 0;
                let lastGetStartedMetaClickAt = 0;
                let lastAgreeTermsClickAt = 0;
                let lastUseAnotherAcctClickAt = 0;
                let nameFilled = false;
                let lastNameNextClickAt = 0;
                let dobFilled = false;
                let passwordFilled = false;
                let lastSaveInfoClickAt = 0;
                let lastFinalCreateClickAt = 0;
                let otpWasActive = Boolean(initSt.lastOtpActive);
                let otpContinuePending = Boolean(initSt.otpContinuePending);
                let otpContinueClickedAt = Number(initSt.otpContinueClickedAt) || 0;
                let otpExitedAt = Number(initSt.otpExitedAt) || 0;
                let otpContinueDone = Boolean(initSt.otpContinueDone);
                let postOtpAuthRedirected = Boolean(initSt.postOtpAuthRedirected);
                let imageUploaded = false;
                let picPageSeen = Boolean(initSt.picPageSeen);
                let picSubmitted = Boolean(initSt.picSubmitted);
                let picExitedAt = Number(initSt.picExitedAt) || 0;
                let picContinueClickAt = 0;
                let idlePostAuthSince = 0;
                let lastTwoFactorRedirectAt = 0;
                let pageSettledAt = 0;

                let lastHumanContinueClickAt = 0;
                let humanIntroClicked = false;
                let humanCaptchaClicked = false;
                let humanSawDisabledContinue = false;
                let humanCheckSeen = Boolean(initSt.humanCheckSeen);

                let twoFactorNavigated = Boolean(initSt.twoFactorNavigated);
                let twoFactorRedirectPending = Boolean(initSt.twoFactorRedirectPending);
                let twoFactorRedirectSentAt = Number(initSt.twoFactorRedirectSentAt) || 0;
                let last2faGetStartedClickAt = 0;
                let twoFactorMethodSelected = false;
                let twoFactorContinueClicked = false;
                let twoFactorNumberFilled = false;
                let twoFactorNumberNextClicked = false;
                let twoFactorSubmitted = Boolean(initSt.twoFactorSubmitted);
                let twoFactorSubmittedAt = Number(initSt.twoFactorSubmittedAt) || 0;
                let contactNavigatedAfter2FA = Boolean(initSt.contactNavAfter2fa);

                let addContactClicked = false;
                let addMobileOptionClicked = false;
                let mobileNumberEntered = false;
                let mobileAddedForContact = Boolean(initSt.mobileAddedForContact);
                let mobileAddedAt = Number(initSt.mobileAddedAt) || 0;
                let contactNavigatedAfterMobile = Boolean(initSt.contactNavAfterMobile);
                let lastEmailRowClickAt = 0;
                let deleteEmailOptionClicked = false;
                let confirmDeleteEmailClicked = false;
                let reenterPasswordSubmitted = false;

                const firstNames = ['Rakibul', 'Tanvir', 'Mehedi', 'Sakib', 'Imran', 'Fahim', 'Nayeem', 'Rassel', 'Arman', 'Ashik'];
                const surnames = ['Hasan', 'Ahmed', 'Khan', 'Chowdhury', 'Sarker', 'Talukdar', 'Bhuiyan', 'Mia', 'Rahman', 'Ali'];

                function getRandomName(arr) {
                  return arr[Math.floor(Math.random() * arr.length)];
                }

                function generateBD10DigitNumber() {
                  const prefixes = ['13', '14', '15', '16', '17', '18', '19'];
                  const prefix = prefixes[Math.floor(Math.random() * prefixes.length)];
                  let rest = '';
                  for (let i = 0; i < 8; i++) {
                    rest += String(Math.floor(Math.random() * 10));
                  }
                  return prefix + rest;
                }

                function ensureNumberGenerated() {
                  if (!generatedNumber || !/^1[3-9]\d{8}$/.test(generatedNumber)) {
                    generatedNumber = generateBD10DigitNumber();
                    saveBridgePatch({ generatedNumber: generatedNumber });
                    syncPanelValues();
                  }
                  return generatedNumber;
                }

                function isMetaDomain() {
                  return /(^|\.)meta\.com$/i.test(location.hostname);
                }

                function isTwoFactorPage() {
                  return location.href.indexOf('/password_and_security/two_factor') !== -1;
                }

                function isContactPointsPage() {
                  return location.href.indexOf('/youraccount/contact_points') !== -1;
                }

                function isPageFullyLoaded() {
                  if (document.readyState !== 'complete') return false;
                  try {
                    const bridge = window.BlastMetaBridge;
                    if (bridge && typeof bridge.isPageLoading === 'function' && bridge.isPageLoading()) {
                      return false;
                    }
                  } catch (e) {}
                  return true;
                }

                function isLoggedOutOrLogin() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return bodyText.indexOf('continue as') !== -1 ||
                    bodyText.indexOf('log in to another account') !== -1 ||
                    (bodyText.indexOf('log in') !== -1 && bodyText.indexOf('password') !== -1 && !otpField());
                }

                function visible(el) {
                  if (!el) return false;
                  const s = getComputedStyle(el);
                  if (s.display === 'none' || s.visibility === 'hidden') return false;
                  let rect = el.getBoundingClientRect();
                  if ((rect.width === 0 || rect.height === 0) && s.display === 'contents' && el.firstElementChild) {
                    rect = el.firstElementChild.getBoundingClientRect();
                  }
                  return rect.width > 0 && rect.height > 0;
                }

                function inputs() {
                  const nonTextTypes = new Set(['hidden', 'radio', 'checkbox', 'button', 'submit', 'reset', 'file', 'image', 'range', 'color']);
                  return Array.from(document.querySelectorAll('input')).filter(function(e) {
                    if (!visible(e) || e.disabled || e.readOnly) return false;
                    const type = (e.type || 'text').toLowerCase();
                    return !nonTextTypes.has(type);
                  });
                }

                function descriptor(el) {
                  return [
                    el.name, el.id, el.placeholder,
                    el.getAttribute('aria-label'),
                    el.getAttribute('autocomplete'),
                    el.getAttribute('data-testid')
                  ].filter(Boolean).join(' ').toLowerCase();
                }

                function status(message) {
                  if (panelStatus) panelStatus.textContent = String(message).replace(/\s+/g, ' ').trim();
                }

                function setNativeValue(element, value) {
                  const text = String(value);
                  try { element.focus(); } catch (e) {}
                  const lastValue = element.value;
                  const desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                  if (desc && desc.set) desc.set.call(element, text);
                  else element.value = text;
                  const tracker = element._valueTracker;
                  if (tracker) tracker.setValue(lastValue === text ? '' : lastValue);
                  element.dispatchEvent(new Event('focus', { bubbles: true }));
                  try {
                    element.dispatchEvent(new InputEvent('input', { bubbles: true, composed: true, data: text, inputType: 'insertText' }));
                  } catch (e) {
                    element.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                  }
                  element.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                  try {
                    element.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true, key: text.slice(-1) || 'Enter' }));
                    element.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: text.slice(-1) || 'Enter' }));
                  } catch (e) {}
                  return element.value === text;
                }

                function blurField(element) {
                  if (!element) return;
                  try {
                    element.dispatchEvent(new FocusEvent('blur', { bubbles: true, composed: true }));
                  } catch (e) {
                    try { element.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e2) {}
                  }
                  try { element.blur(); } catch (e) {}
                }

                function hasFieldCheckmark(inputEl) {
                  if (!inputEl) return false;
                  let container = inputEl.parentElement;
                  for (let depth = 0; depth < 4 && container && container !== document.body; depth++) {
                    const svgs = container.querySelectorAll('svg');
                    for (let i = 0; i < svgs.length; i++) {
                      const svg = svgs[i];
                      if (!visible(svg)) continue;
                      const aria = ((svg.getAttribute('aria-label') || '') + ' ' + (svg.getAttribute('title') || '')).toLowerCase();
                      if (/error|invalid|warning|alert|close|clear/i.test(aria)) continue;
                      if (/valid|check|success|correct/i.test(aria)) return true;
                      const nodes = [svg].concat(Array.from(svg.querySelectorAll('*')));
                      for (let j = 0; j < nodes.length; j++) {
                        const cs = getComputedStyle(nodes[j]);
                        const cols = [
                          nodes[j].getAttribute('fill'),
                          nodes[j].getAttribute('stroke'),
                          cs.color,
                          cs.fill,
                          cs.stroke
                        ];
                        for (let k = 0; k < cols.length; k++) {
                          const parsed = parseCssColorToRgba(cols[k]);
                          if (parsed && parsed.g > 110 && parsed.g > parsed.r + 25 && parsed.g >= parsed.b) {
                            return true;
                          }
                        }
                      }
                    }
                    container = container.parentElement;
                  }
                  return false;
                }

                function realClick(el) {
                  if (!el) return false;
                  const target = el.closest('button, [role="button"], [role="link"], a, [tabindex]') || el;
                  const rectEl = visible(target) ? target : el;
                  try { rectEl.scrollIntoView({ block: 'center', inline: 'nearest' }); } catch (e) {}
                  try { target.focus(); } catch (e) {}
                  const rect = rectEl.getBoundingClientRect();
                  const cx = rect.left + rect.width / 2;
                  const cy = rect.top + rect.height / 2;
                  const mouseOpts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };
                  try {
                    target.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, pointerId: 1, pointerType: 'touch', isPrimary: true }));
                  } catch (e) {}
                  try { target.dispatchEvent(new MouseEvent('mousedown', mouseOpts)); } catch (e) {}
                  try {
                    target.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, pointerId: 1, pointerType: 'touch', isPrimary: true }));
                  } catch (e) {}
                  try { target.dispatchEvent(new MouseEvent('mouseup', mouseOpts)); } catch (e) {}
                  try { target.click(); } catch (e) {
                    try { el.click(); } catch (e2) {}
                  }
                  return true;
                }

                function findClickableByTexts(texts, exactOnly, root) {
                  const scope = root || document;
                  const candidates = Array.from(scope.querySelectorAll('button, [role="button"], [role="link"], a, div[role="button"], span[role="button"], div[tabindex="0"], span[tabindex="0"], input[type="submit"], input[type="button"]')).filter(visible);
                  for (let idx = 0; idx < texts.length; idx++) {
                    const t = texts[idx].toLowerCase().trim();
                    const found = candidates.find(function(el) {
                      if (el.closest('#meta-temptf-panel')) return false;
                      if (el.disabled || el.getAttribute('aria-disabled') === 'true' || el.closest('[disabled], [aria-disabled="true"]')) return false;
                      const label = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                      return exactOnly ? label === t : (label === t || label.indexOf(t) !== -1);
                    });
                    if (found) return found;
                  }
                  if (exactOnly) {
                    const leafCandidates = Array.from(scope.querySelectorAll('span, div')).filter(function(el) {
                      return visible(el) && el.children.length === 0 && !el.closest('#meta-temptf-panel');
                    });
                    for (let idx = 0; idx < texts.length; idx++) {
                      const t = texts[idx].toLowerCase().trim();
                      const leaf = leafCandidates.find(function(el) {
                        if (el.closest('[disabled], [aria-disabled="true"]')) return false;
                        const label = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                        return label === t;
                      });
                      if (leaf) {
                        const clickable = leaf.closest('button, [role="button"], [role="link"], a, [tabindex]');
                        if (clickable) {
                          if (clickable.getAttribute('aria-disabled') !== 'true' && !clickable.disabled) return clickable;
                        } else {
                          return leaf;
                        }
                      }
                    }
                  }
                  return null;
                }

                function getEffectiveOpacity(el) {
                  let minOp = 1;
                  let cur = el;
                  for (let i = 0; i < 4 && cur && cur !== document.body; i++) {
                    const op = parseFloat(getComputedStyle(cur).opacity || '1');
                    if (!isNaN(op) && op < minOp) minOp = op;
                    cur = cur.parentElement;
                  }
                  return minOp;
                }

                function isActionableButton(el) {
                  if (!el || !visible(el)) return false;
                  if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
                  if (el.closest('[disabled], [aria-disabled="true"]')) return false;
                  const style = getComputedStyle(el);
                  if (style.pointerEvents === 'none' || style.cursor === 'not-allowed') return false;
                  if (getEffectiveOpacity(el) < 0.7) return false;
                  let rect = el.getBoundingClientRect();
                  if ((rect.width === 0 || rect.height === 0) && style.display === 'contents' && el.firstElementChild) {
                    rect = el.firstElementChild.getBoundingClientRect();
                  }
                  return rect.width > 10 && rect.height > 10;
                }

                async function navigateSameTab(url, forceReload, waitMs) {
                  if (!url || redirectBusy) return;
                  if (!forceReload && location.href === url) return;
                  redirectBusy = true;
                  pageSettledAt = 0;
                  try {
                    disableBeforeUnload();
                    const wait = typeof waitMs === 'number' ? waitMs : 2000;
                    if (wait > 0) {
                      status('Waiting ' + Math.round(wait / 1000) + 's...');
                      await sleep(wait);
                    }
                    disableBeforeUnload();
                    status('Opening ' + url.replace('https://', ''));
                    if (location.href === url && forceReload) {
                      window.location.reload();
                    } else {
                      window.location.href = url;
                    }
                  } finally {
                    setTimeout(function() { redirectBusy = false; }, 3000);
                  }
                }

                function hasPhoneErrorNotice() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return /can't add|cannot add|couldn't add|invalid phone|invalid mobile|valid phone|valid mobile|something went wrong|limit reached|too many attempts|error occurred|please try another/i.test(bodyText);
                }

                function hasRejectionNotice() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return /can't add|cannot add|couldn't add|invalid|something went wrong|not available|limit reached|too many attempts|error occurred/i.test(bodyText);
                }

                async function copyTextWithFeedback(el, text, label) {
                  if (!el || !text) return;
                  let copied = false;
                  try {
                    const bridge = window.BlastMetaBridge;
                    if (bridge && typeof bridge.copyText === 'function') {
                      copied = Boolean(bridge.copyText(label || 'Meta', String(text)));
                    }
                  } catch (e) {}
                  if (!copied) {
                    try {
                      await navigator.clipboard.writeText(text);
                      copied = true;
                    } catch (e) {
                      try {
                        const ta = document.createElement('textarea');
                        ta.value = text;
                        ta.style.position = 'fixed';
                        ta.style.opacity = '0';
                        document.body.appendChild(ta);
                        ta.select();
                        document.execCommand('copy');
                        ta.remove();
                      } catch (e2) {}
                    }
                  }
                  const prev = el.textContent;
                  el.textContent = 'Copied!';
                  setTimeout(function() {
                    if (el && el.isConnected) el.textContent = prev;
                  }, 850);
                }

                function syncPanelValues() {
                  if (panelEmailEl) {
                    panelEmailEl.textContent = email || 'Generating...';
                  }
                  if (panelNumberEl) {
                    panelNumberEl.textContent = generatedNumber ? ('+880' + generatedNumber) : 'Pending';
                  }
                  if (panelPassEl) {
                    panelPassEl.textContent = generatedPassword || DEFAULT_PASSWORD;
                  }
                  if (panelStartBtn) {
                    panelStartBtn.textContent = flowStarted ? 'Start (New Run)' : 'Start';
                    panelStartBtn.style.background = flowStarted ? '#16a34a' : '#2563eb';
                  }
                }

                function resetLocalStepVars() {
                  generatedNumber = '';
                  generatedPassword = DEFAULT_PASSWORD;
                  otpContinuePending = false;
                  otpContinueClickedAt = 0;
                  otpExitedAt = 0;
                  otpContinueDone = false;
                  postOtpAuthRedirected = false;
                  picPageSeen = false;
                  picSubmitted = false;
                  picExitedAt = 0;
                  picContinueClickAt = 0;
                  idlePostAuthSince = 0;
                  lastTwoFactorRedirectAt = 0;
                  pageSettledAt = 0;
                  humanCheckSeen = false;
                  lastHumanContinueClickAt = 0;
                  humanIntroClicked = false;
                  humanCaptchaClicked = false;
                  humanSawDisabledContinue = false;
                  twoFactorNavigated = false;
                  twoFactorRedirectPending = false;
                  twoFactorRedirectSentAt = 0;
                  last2faGetStartedClickAt = 0;
                  twoFactorSubmitted = false;
                  twoFactorSubmittedAt = 0;
                  contactNavigatedAfter2FA = false;
                  mobileAddedForContact = false;
                  mobileAddedAt = 0;
                  contactNavigatedAfterMobile = false;

                  otpWaitStartedAt = 0;
                  lastOtpResendClickAt = 0;
                  lastOtpOkClickAt = 0;
                  lastOopsOkClickAt = 0;

                  lastEmailSubmitAt = 0;
                  otpFilled = false;
                  otpContinueClicked = false;
                  lastMetaButtonClickAt = 0;
                  lastCreateNewAccountClickAt = 0;
                  lastGetStartedMetaClickAt = 0;
                  lastAgreeTermsClickAt = 0;
                  lastUseAnotherAcctClickAt = 0;
                  nameFilled = false;
                  lastNameNextClickAt = 0;
                  dobFilled = false;
                  passwordFilled = false;
                  lastSaveInfoClickAt = 0;
                  lastFinalCreateClickAt = 0;
                  otpWasActive = false;
                  imageUploaded = false;
                  twoFactorMethodSelected = false;
                  twoFactorContinueClicked = false;
                  twoFactorNumberFilled = false;
                  twoFactorNumberNextClicked = false;
                  addContactClicked = false;
                  addMobileOptionClicked = false;
                  mobileNumberEntered = false;
                  lastEmailRowClickAt = 0;
                  deleteEmailOptionClicked = false;
                  confirmDeleteEmailClicked = false;
                  reenterPasswordSubmitted = false;
                  currentStage = '';
                  syncPanelValues();
                }

                // --- Slim Vertical Compact Draggable Panel (Password BELOW Number) ---
                function showPanel() {
                  if (!flowStarted || panelDismissed || !document.body) return;

                  const existing = document.getElementById('meta-temptf-panel');
                  if (existing) {
                    panelStartBtn = document.getElementById('meta-temptf-start-btn');
                    panelEmailEl = document.getElementById('meta-temptf-email');
                    panelStatus = document.getElementById('meta-temptf-status');
                    panelNumberEl = document.getElementById('meta-temptf-number');
                    panelPassEl = document.getElementById('meta-temptf-password');
                    syncPanelValues();
                    return;
                  }

                  const panel = document.createElement('div');
                  panel.id = 'meta-temptf-panel';
                  panel.style.cssText = [
                    'position:fixed', 'top:10px', 'right:10px', 'z-index:2147483647',
                    'box-sizing:border-box', 'width:132px', 'padding:4px 5px',
                    'border-radius:8px', 'background:rgba(16,24,38,.88)',
                    'backdrop-filter:blur(10px)', '-webkit-backdrop-filter:blur(10px)',
                    'border:1px solid rgba(255,255,255,.22)',
                    'box-shadow:0 4px 14px rgba(0,0,0,.32)',
                    'color:#f5f7fb', 'font:10px/1.22 Arial,sans-serif',
                    'user-select:none', '-webkit-user-select:none'
                  ].join(';');

                  const header = document.createElement('div');
                  header.id = 'meta-temptf-drag-handle';
                  header.textContent = 'DRAG';
                  header.style.cssText = [
                    'height:11px', 'margin:0 0 3px', 'padding:0 1px',
                    'display:flex', 'align-items:center', 'justify-content:space-between',
                    'color:rgba(220,235,255,.78)', 'font-size:8px', 'font-weight:700',
                    'letter-spacing:1px', 'cursor:move', 'touch-action:none'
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
                    panel.remove();
                    panelStartBtn = null;
                    panelManageBtn = null;
                    panelEmailEl = null;
                    panelStatus = null;
                    panelNumberEl = null;
                    panelPassEl = null;
                  });
                  header.appendChild(close);

                  panelStartBtn = document.createElement('button');
                  panelStartBtn.id = 'meta-temptf-start-btn';
                  panelStartBtn.type = 'button';
                  panelStartBtn.textContent = flowStarted ? 'Start (New Run)' : 'Start';
                  panelStartBtn.style.cssText = [
                    'width:100%', 'padding:3px 4px', 'margin-bottom:3px',
                    'border:none', 'border-radius:5px',
                    'background:' + (flowStarted ? '#16a34a' : '#2563eb'),
                    'color:#fff', 'font-size:9px', 'font-weight:700',
                    'cursor:pointer', 'letter-spacing:.2px'
                  ].join(';');
                  panelStartBtn.addEventListener('pointerdown', function(e) { e.stopPropagation(); });
                  panelStartBtn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    status('Clearing cookies...');
                    try {
                      if (window.BlastMetaBridge && typeof window.BlastMetaBridge.requestFullRestart === 'function') {
                        window.BlastMetaBridge.requestFullRestart();
                        return;
                      }
                    } catch (err) {}
                  });

                  panelManageBtn = document.createElement('button');
                  panelManageBtn.id = 'meta-temptf-manage-btn';
                  panelManageBtn.type = 'button';
                  panelManageBtn.textContent = 'Manage Pass';
                  panelManageBtn.style.cssText = [
                    'width:100%', 'padding:3px 4px', 'margin-bottom:3px',
                    'border:none', 'border-radius:5px',
                    'background:#4f46e5',
                    'color:#fff', 'font-size:9px', 'font-weight:700',
                    'cursor:pointer', 'letter-spacing:.2px'
                  ].join(';');
                  panelManageBtn.addEventListener('pointerdown', function(e) { e.stopPropagation(); });
                  panelManageBtn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    status('Opening IG Login...');
                    try {
                      if (window.BlastMetaBridge && typeof window.BlastMetaBridge.requestManagePass === 'function') {
                        window.BlastMetaBridge.requestManagePass();
                        return;
                      }
                    } catch (err) {}
                  });

                  panelEmailEl = document.createElement('div');
                  panelEmailEl.id = 'meta-temptf-email';
                  panelEmailEl.style.cssText = [
                    'width:100%', 'box-sizing:border-box', 'padding:3px 4px', 'border-radius:5px', 'margin-bottom:3px',
                    'background:rgba(255,255,255,.11)', 'border:1px solid rgba(255,255,255,.14)',
                    'color:#fff', 'font-size:9px', 'font-weight:700',
                    'white-space:nowrap', 'overflow:hidden', 'text-overflow:ellipsis',
                    'cursor:pointer', 'text-align:center'
                  ].join(';');
                  panelEmailEl.addEventListener('click', function() {
                    const st = readBridgeState();
                    const val = email || st.email || st.lastEmail || '';
                    if (val && val.indexOf('Generating') !== 0) {
                      void copyTextWithFeedback(panelEmailEl, val, 'Meta Email');
                    }
                  });

                  panelNumberEl = document.createElement('div');
                  panelNumberEl.id = 'meta-temptf-number';
                  panelNumberEl.style.cssText = [
                    'width:100%', 'box-sizing:border-box', 'padding:3px 4px', 'border-radius:5px', 'margin-bottom:3px',
                    'background:rgba(56,189,248,.16)', 'border:1px solid rgba(56,189,248,.3)',
                    'color:#e0f2fe', 'font-size:9px', 'font-weight:700',
                    'white-space:nowrap', 'overflow:hidden', 'text-overflow:ellipsis',
                    'cursor:pointer', 'text-align:center'
                  ].join(';');
                  panelNumberEl.addEventListener('click', function() {
                    if (generatedNumber) void copyTextWithFeedback(panelNumberEl, '+880' + generatedNumber, 'Meta Number');
                  });

                  panelPassEl = document.createElement('div');
                  panelPassEl.id = 'meta-temptf-password';
                  panelPassEl.style.cssText = [
                    'width:100%', 'box-sizing:border-box', 'padding:3px 4px', 'border-radius:5px', 'margin-bottom:3px',
                    'background:rgba(167,243,208,.16)', 'border:1px solid rgba(167,243,208,.3)',
                    'color:#dcfce7', 'font-size:9px', 'font-weight:700',
                    'white-space:nowrap', 'overflow:hidden', 'text-overflow:ellipsis',
                    'cursor:pointer', 'text-align:center'
                  ].join(';');
                  panelPassEl.addEventListener('click', function() {
                    if (generatedPassword) void copyTextWithFeedback(panelPassEl, generatedPassword, 'Meta Password');
                  });

                  panelStatus = document.createElement('div');
                  panelStatus.id = 'meta-temptf-status';
                  panelStatus.textContent = flowStarted ? 'Running...' : 'Ready';
                  panelStatus.style.cssText = [
                    'color:#b9ddff', 'font-size:8.5px', 'line-height:1.2',
                    'white-space:nowrap', 'overflow:hidden', 'text-overflow:ellipsis'
                  ].join(';');

                  syncPanelValues();
                  panel.append(header, panelStartBtn, panelManageBtn, panelEmailEl, panelNumberEl, panelPassEl, panelStatus);
                  document.body.appendChild(panel);

                  let dragging = false;
                  let startX = 0, startY = 0;
                  const latestPos = readBridgeState();
                  let originX = Number(latestPos.panelX) || 0;
                  let originY = Number(latestPos.panelY) || 0;
                  panel.style.transform = 'translate3d(' + originX + 'px, ' + originY + 'px, 0)';

                  const beginDrag = function(e) {
                    if (e.target === close) return;
                    dragging = true;
                    startX = e.clientX - originX;
                    startY = e.clientY - originY;
                    try { panel.setPointerCapture(e.pointerId); } catch (err) {}
                    e.preventDefault();
                  };
                  const moveDrag = function(e) {
                    if (!dragging) return;
                    originX = Math.round(e.clientX - startX);
                    originY = Math.round(e.clientY - startY);
                    panel.style.transform = 'translate3d(' + originX + 'px, ' + originY + 'px, 0)';
                  };
                  const endDrag = function() {
                    if (!dragging) return;
                    dragging = false;
                    saveBridgePatch({ panelX: originX, panelY: originY });
                  };

                  header.addEventListener('pointerdown', beginDrag);
                  panel.addEventListener('pointermove', moveDrag);
                  panel.addEventListener('pointerup', endDrag);
                  panel.addEventListener('pointercancel', endDrag);
                }

                // --- Temp.tf API via Native Bridge ---
                async function createMailbox() {
                  try {
                    const res = await callBridgeAsync('createMailboxAsync', null, 12000);
                    const address = String((res && res.email) || '').trim();
                    if (!address) throw new Error('No email available from temp.tf');
                    email = address;
                    resetLocalStepVars();
                    syncPanelValues();
                    return email;
                  } catch (err) {
                    return null;
                  }
                }

                async function prepareMailbox() {
                  const st = readBridgeState();
                  if (st.email && String(st.email).trim()) {
                    email = String(st.email).trim();
                    syncPanelValues();
                    return email;
                  }
                  if (mailboxRequest) return mailboxRequest;
                  mailboxRequest = (async function() {
                    try {
                      status('Generating email...');
                      return await createMailbox();
                    } catch (err) {
                      return email || '';
                    }
                  })();
                  try { return await mailboxRequest; } finally { mailboxRequest = null; }
                }

                // --- Signup Flow Steps ---
                function handleLoggedOutOptions() {
                  if (!isLoggedOutOrLogin() || isTwoFactorPage() || isContactPointsPage()) return false;
                  if (Date.now() - lastUseAnotherAcctClickAt < 1500) return false;
                  const btn = findClickableByTexts(['use another account', 'log in to another account', 'create new account'], true) ||
                              findClickableByTexts(['use another account', 'log in to another account'], false);
                  if (btn && isActionableButton(btn)) {
                    lastUseAnotherAcctClickAt = Date.now();
                    realClick(btn);
                    status('Switching account...');
                    return true;
                  }
                  return false;
                }

                const TARGET_TEXT = 'use mobile number or email address';
                function findAndClickMetaButton() {
                  if (Date.now() - lastMetaButtonClickAt < 1500) return false;
                  const elements = document.querySelectorAll('button, [role="button"], a, div, span');
                  for (let i = 0; i < elements.length; i++) {
                    const el = elements[i];
                    if (el.closest('#meta-temptf-panel')) continue;
                    const txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (txt !== TARGET_TEXT) continue;
                    if (el.querySelector('button, [role="button"]')) continue;
                    if (!visible(el)) continue;
                    lastMetaButtonClickAt = Date.now();
                    realClick(el);
                    status('Email option clicked.');
                    return true;
                  }
                  return false;
                }

                function debugCreateNewAccount() {
                  if (Date.now() - lastCreateNewAccountClickAt < 1500) return false;
                  const btn = findClickableByTexts(['create new account'], true);
                  if (!btn || !isActionableButton(btn)) return false;
                  lastCreateNewAccountClickAt = Date.now();
                  realClick(btn);
                  status('Create new account clicked.');
                  return true;
                }

                function handleCreateMetaAccountScreen() {
                  if (Date.now() - lastGetStartedMetaClickAt < 1500) return false;
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  if (bodyText.indexOf('create a meta account') === -1) return false;
                  const getStartedBtn = findClickableByTexts(['get started'], true) || findClickableByTexts(['get started'], false);
                  if (!getStartedBtn || !isActionableButton(getStartedBtn)) return false;
                  lastGetStartedMetaClickAt = Date.now();
                  realClick(getStartedBtn);
                  status('Get started clicked.');
                  return true;
                }

                function handleTermsAndPoliciesScreen() {
                  if (Date.now() - lastAgreeTermsClickAt < 1500) return false;
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  const isTerms = bodyText.indexOf('agree to our terms and policies') !== -1 ||
                    (bodyText.indexOf('terms and policies') !== -1 && bodyText.indexOf('i agree') !== -1);
                  if (!isTerms) return false;
                  const agreeBtn = findClickableByTexts(['i agree'], true) || findClickableByTexts(['i agree'], false);
                  if (!agreeBtn || !isActionableButton(agreeBtn)) return false;
                  lastAgreeTermsClickAt = Date.now();
                  realClick(agreeBtn);
                  status('I agree clicked.');
                  return true;
                }

                function handleOopsPopup() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  if (bodyText.indexOf('oops!') === -1 && bodyText.indexOf("we're working on getting this fixed") === -1) {
                    return false;
                  }
                  const dialogs = Array.from(document.querySelectorAll('[role="dialog"]')).filter(visible);
                  const root = dialogs.length ? dialogs[dialogs.length - 1] : document;
                  const okBtn = findClickableByTexts(['ok'], true, root) || findClickableByTexts(['ok'], true);
                  if (okBtn && isActionableButton(okBtn)) {
                    if (Date.now() - lastOopsOkClickAt >= 1500) {
                      lastOopsOkClickAt = Date.now();
                      lastNameNextClickAt = 0;
                      realClick(okBtn);
                      status('Closed Oops popup.');
                    }
                    return true;
                  }
                  return false;
                }

                function isNameStep() {
                  if (['dob_done', 'password_done', 'save_info_done', 'finish_account_done', 'otp'].indexOf(currentStage) !== -1) return false;
                  const allInputs = inputs();
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  const hasNameText = bodyText.indexOf("what's your name") !== -1 || bodyText.indexOf('first name') !== -1;
                  return allInputs.length >= 2 && (hasNameText || allInputs.some(function(el) { return /first|surname|last|name|নাম/i.test(descriptor(el)); }));
                }

                async function fillNameAndClickNext() {
                  const allInputs = inputs();
                  if (allInputs.length < 2) return;
                  const firstNameField = allInputs[0];
                  const surnameField = allInputs[1];

                  if (!nameFilled) {
                    nameFilled = true;
                    currentStage = 'name_done';
                    const randFirst = getRandomName(firstNames);
                    const randSur = getRandomName(surnames);
                    saveBridgePatch({ metaFullName: randFirst + ' ' + randSur });
                    setNativeValue(firstNameField, randFirst);
                    blurField(firstNameField);
                    await sleep(45);
                    setNativeValue(surnameField, randSur);
                    blurField(surnameField);
                    status('Names set: ' + randFirst + ' ' + randSur);

                    const waitEnd = Date.now() + 360;
                    while (Date.now() < waitEnd) {
                      const bothChecked = hasFieldCheckmark(firstNameField) && hasFieldCheckmark(surnameField);
                      const btnNow = findClickableByTexts(['next', 'continue', 'sign up', 'পরবর্তী'], true);
                      if (btnNow && isActionableButton(btnNow) && (bothChecked || Date.now() >= waitEnd - 150)) {
                        lastNameNextClickAt = Date.now();
                        realClick(btnNow);
                        return;
                      }
                      await sleep(35);
                    }
                  }

                  if (Date.now() - lastNameNextClickAt < 1400) return;
                  const nextButton = findClickableByTexts(['next', 'continue', 'sign up', 'পরবর্তী'], true);
                  if (nextButton && isActionableButton(nextButton)) {
                    lastNameNextClickAt = Date.now();
                    realClick(nextButton);
                  }
                }

                function isDobStep() {
                  if (currentStage === 'dob_done' || currentStage === 'password_done' || currentStage === 'save_info_done' || currentStage === 'finish_account_done' || currentStage === 'otp') return false;
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return bodyText.indexOf("what's your date of birth") !== -1 || (bodyText.indexOf('date of birth') !== -1 && bodyText.indexOf('finish creating') === -1);
                }

                async function waitFor(fn, timeout) {
                  const end = Date.now() + (timeout || 2500);
                  while (Date.now() < end) {
                    const result = fn();
                    if (result) return result;
                    await sleep(25);
                  }
                  return null;
                }

                async function chooseDate(label, value, index, cachedSelects) {
                  const selects = cachedSelects || Array.from(document.querySelectorAll('select')).filter(visible);
                  let el = selects.find(function(s) {
                    const infoStr = [s.name, s.id, s.ariaLabel, s.className].join(' ').toLowerCase();
                    return infoStr.indexOf(label.toLowerCase()) !== -1;
                  });
                  if (!el && selects.length >= 3) el = selects[index];

                  if (el) {
                    const opts = Array.from(el.options || []);
                    const option = opts.find(function(o) {
                      return o.text.trim().toLowerCase() === String(value).toLowerCase() || String(o.value) === String(value);
                    });
                    const targetVal = option ? option.value : value;
                    const desc = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value');
                    if (el._valueTracker) el._valueTracker.setValue('');
                    if (desc && desc.set) desc.set.call(el, targetVal);
                    else el.value = targetVal;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    return 'select';
                  }

                  const trigger = Array.from(document.querySelectorAll('button,[role="combobox"],[aria-haspopup="listbox"]')).filter(visible).find(function(b) {
                    return (b.innerText || '').trim().toLowerCase().indexOf(label.toLowerCase()) !== -1;
                  });
                  if (!trigger) return false;
                  realClick(trigger);

                  const option = await waitFor(function() {
                    return Array.from(document.querySelectorAll('[role="option"],[role="menuitem"]')).filter(visible).find(function(o) {
                      return (o.innerText || o.textContent || '').trim().toLowerCase() === String(value).toLowerCase();
                    });
                  }, 1200);
                  if (!option) return false;
                  realClick(option);
                  await sleep(25);
                  return 'custom';
                }

                async function fillDobAndClickNext() {
                  if (dobFilled) return;
                  dobFilled = true;
                  currentStage = 'dob_done';

                  const randomYear = Math.floor(Math.random() * (2003 - 1981 + 1)) + 1981;
                  const months = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
                  const randomMonthName = months[Math.floor(Math.random() * months.length)];
                  const randomDay = String(Math.floor(Math.random() * 28) + 1);

                  const selects = Array.from(document.querySelectorAll('select')).filter(visible);
                  await chooseDate('day', randomDay, 0, selects);
                  if (selects.length < 3) await sleep(20);
                  await chooseDate('month', randomMonthName, 1, selects);
                  if (selects.length < 3) await sleep(20);
                  await chooseDate('year', String(randomYear), 2, selects);

                  status('DOB: ' + randomDay + ' ' + randomMonthName + ' ' + randomYear);

                  let nextButton = findClickableByTexts(['next', 'continue', 'sign up', 'পরবর্তী'], true);
                  if (!nextButton || !isActionableButton(nextButton)) {
                    for (let i = 0; i < 25; i++) {
                      await sleep(25);
                      nextButton = findClickableByTexts(['next', 'continue', 'sign up', 'পরবর্তী'], true);
                      if (nextButton && isActionableButton(nextButton)) break;
                    }
                  }
                  if (nextButton && isActionableButton(nextButton)) {
                    realClick(nextButton);
                  }
                }

                function isPasswordStep() {
                  if (['password_done', 'save_info_done', 'finish_account_done', 'otp'].indexOf(currentStage) !== -1) return false;
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  const allInputs = inputs();
                  return bodyText.indexOf('create a password') !== -1 ||
                    bodyText.indexOf('new password') !== -1 ||
                    allInputs.some(function(el) { return el.type === 'password' || /password/i.test(descriptor(el)); });
                }

                async function fillPasswordAndClickNext() {
                  if (passwordFilled) return;
                  const all = inputs();
                  const pwdField = all.find(function(e) { return e.type === 'password' || /password/i.test(descriptor(e)); }) || all[0];
                  if (!pwdField) return;
                  passwordFilled = true;
                  currentStage = 'password_done';
                  generatedPassword = DEFAULT_PASSWORD;
                  saveBridgePatch({ password: generatedPassword });
                  syncPanelValues();
                  setNativeValue(pwdField, generatedPassword);
                  await sleep(160);
                  const nextButton = findClickableByTexts(['next', 'continue', 'sign up', 'পরবর্তী'], true);
                  if (nextButton && isActionableButton(nextButton)) realClick(nextButton);
                }

                function isSaveInfoStep() {
                  if (['save_info_done', 'finish_account_done', 'otp'].indexOf(currentStage) !== -1) return false;
                  return (document.body ? document.body.innerText : '').toLowerCase().indexOf('save your login info') !== -1;
                }

                async function clickSaveInfoButton() {
                  if (Date.now() - lastSaveInfoClickAt < 1500) return;
                  const btn = findClickableByTexts(['not now', 'পরে নয়'], false);
                  if (btn && isActionableButton(btn)) {
                    lastSaveInfoClickAt = Date.now();
                    currentStage = 'save_info_done';
                    realClick(btn);
                  }
                }

                function isFinishAccountStep() {
                  if (['finish_account_done', 'otp'].indexOf(currentStage) !== -1) return false;
                  return (document.body ? document.body.innerText : '').toLowerCase().indexOf('finish creating your meta account') !== -1;
                }

                async function checkAndCreateAccount() {
                  if (Date.now() - lastFinalCreateClickAt < 1800) return;
                  const checkboxes = Array.from(document.querySelectorAll('input[type="checkbox"], [role="checkbox"]')).filter(visible);
                  for (let i = 0; i < checkboxes.length; i++) {
                    const cb = checkboxes[i];
                    if (!cb.checked && cb.getAttribute('aria-checked') !== 'true') {
                      realClick(cb);
                    }
                  }
                  await sleep(180);
                  const btn = findClickableByTexts(['create account', 'sign up'], true);
                  if (btn && isActionableButton(btn)) {
                    lastFinalCreateClickAt = Date.now();
                    currentStage = 'finish_account_done';
                    realClick(btn);
                  }
                }

                function emailField() {
                  const all = inputs();
                  return all.find(function(e) {
                    return e.type === 'email' || /email|e-mail|mail|mobile number or email/i.test(descriptor(e));
                  }) || all.find(function(e) {
                    return /email|mail|mobile number or email/i.test(e.parentElement ? e.parentElement.innerText : '');
                  }) || null;
                }

                function otpField() {
                  if (isTwoFactorPage() || isContactPointsPage()) return null;
                  const all = inputs();
                  const named = all.find(function(e) { return /confirmation|security|verification|code|otp/i.test(descriptor(e)); });
                  if (named) return named;
                  const text = (document.body ? document.body.innerText : '').toLowerCase();
                  if (!/enter the confirmation code|enter the code|confirmation code|verification code|we sent a code/i.test(text)) return null;
                  return all.find(function(e) {
                    return (e.maxLength === 6 || /code|otp/i.test(descriptor(e))) &&
                      (e.type === 'text' || e.type === 'tel' || e.type === 'number' || e.inputMode === 'numeric' || !e.type);
                  }) || all.find(function(e) { return e.maxLength === 6; }) || null;
                }

                function isEmailStep() {
                  if (currentStage === 'otp' || isTwoFactorPage() || isContactPointsPage()) return false;
                  return !otpField() && !isNameStep() && !isDobStep() && !isPasswordStep() && !isSaveInfoStep() && !isFinishAccountStep() && !!emailField();
                }

                function submitButton() {
                  return findClickableByTexts(['submit', 'next', 'continue', 'confirm', 'verify', 'sign up', 'send code'], true) ||
                    Array.from(document.querySelectorAll('button[type="submit"], input[type="submit"]')).filter(visible)[0] || null;
                }

                async function submitEmailOnce() {
                  if (submitBusy || Date.now() - lastEmailSubmitAt < 1800) return;
                  const button = submitButton();
                  if (!button || !isActionableButton(button)) return;
                  submitBusy = true;
                  try {
                    await sleep(140);
                    if (!isEmailStep()) return;
                    lastEmailSubmitAt = Date.now();
                    realClick(button);
                    status('Email submitted.');
                  } finally {
                    submitBusy = false;
                  }
                }

                async function fillEmailStep() {
                  showPanel();
                  if (!email) await prepareMailbox();
                  const e = emailField();
                  if (e && email && e.value !== email) {
                    setNativeValue(e, email);
                    blurField(e);
                    await sleep(160);
                  }
                  if (e && email && e.value === email) await submitEmailOnce();
                }

                function otpContinueButton() {
                  return findClickableByTexts(['next', 'continue', 'confirm', 'verify', 'পরবর্তী'], true) || submitButton();
                }

                async function clickOTPContinueOnce() {
                  if (otpContinueClicked || otpContinueDone) return;
                  for (let i = 0; i < 25; i++) {
                    const button = otpContinueButton();
                    if (button && isActionableButton(button)) {
                      otpContinueClicked = true;
                      otpContinuePending = true;
                      otpContinueClickedAt = Date.now();
                      otpExitedAt = 0;
                      saveBridgePatch({
                        otpContinuePending: true,
                        otpContinueClickedAt: otpContinueClickedAt,
                        otpExitedAt: 0
                      });
                      realClick(button);
                      status('OTP Continue clicked.');
                      return;
                    }
                    await sleep(100);
                  }
                }

                async function handleOtpResentPopup() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  if (bodyText.indexOf('confirmation code sent') === -1 && bodyText.indexOf('another confirmation code was sent') === -1) {
                    return false;
                  }
                  const dialogs = Array.from(document.querySelectorAll('[role="dialog"]')).filter(visible);
                  const root = dialogs.length ? dialogs[dialogs.length - 1] : document;
                  const okBtn = findClickableByTexts(['ok'], true, root) || findClickableByTexts(['ok'], true);
                  if (okBtn && isActionableButton(okBtn)) {
                    if (Date.now() - lastOtpOkClickAt >= 1200) {
                      lastOtpOkClickAt = Date.now();
                      otpWaitStartedAt = Date.now();
                      realClick(okBtn);
                      status('OK on code sent.');
                    }
                    return true;
                  }
                  return false;
                }

                async function checkInbox() {
                  if (inboxBusy || otpFilled || !otpField() || Date.now() - lastInboxCheck < 350) return;
                  if (!email) return;
                  lastInboxCheck = Date.now();
                  inboxBusy = true;
                  try {
                    const res = await callBridgeAsync('checkInboxAsync', email, 12000);
                    const data = res && res.data ? res.data : {};
                    const messages = Array.isArray(data.data) ? data.data : [];
                    if (!messages.length) {
                      if (otpWaitStartedAt) {
                        const leftSec = Math.max(0, Math.ceil((10000 - (Date.now() - otpWaitStartedAt)) / 1000));
                        status(leftSec > 0 ? ('Waiting OTP (' + leftSec + 's)...') : 'Resending OTP...');
                      } else {
                        status('Waiting for OTP...');
                      }
                      return;
                    }
                    for (let i = 0; i < messages.length; i++) {
                      const msg = messages[i] || {};
                      const subject = String(msg.subject || '');
                      const body = String(msg.body || '').replace(/<[^>]*>/g, ' ');
                      const match = (subject + ' ' + body).match(/\b\d{6}\b/);
                      if (!match) continue;
                      const code = match[0];
                      const field = otpField();
                      if (field && setNativeValue(field, code)) {
                        otpFilled = true;
                        otpWasActive = true;
                        saveBridgePatch({ lastOtpActive: true });
                        if (inboxTimer) clearInterval(inboxTimer);
                        status('OTP: ' + code);
                        await clickOTPContinueOnce();
                        return;
                      }
                    }
                  } catch (err) {
                    status('Inbox check retry...');
                  } finally {
                    inboxBusy = false;
                  }
                }

                function startInbox() {
                  showPanel();
                  if (!otpWaitStartedAt) otpWaitStartedAt = Date.now();
                  if (inboxTimer || otpFilled) return;
                  status(email ? 'Checking inbox...' : 'No email');
                  void checkInbox();
                  inboxTimer = setInterval(function() { void checkInbox(); }, 350);
                }

                function stopInbox() {
                  if (inboxTimer) clearInterval(inboxTimer);
                  inboxTimer = null;
                }

                // --- Color + Human Check Helpers ---
                let colorCanvasCtx = null;
                function parseCssColorToRgba(cssColor) {
                  if (!cssColor || cssColor === 'transparent' || cssColor === 'rgba(0, 0, 0, 0)' || cssColor === 'none') return null;
                  const m = String(cssColor).match(/rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:[,\s/]+([\d.]+%?))?\s*\)/i);
                  if (m) {
                    let a = 1;
                    if (m[4] !== undefined) a = m[4].indexOf('%') !== -1 ? parseFloat(m[4]) / 100 : parseFloat(m[4]);
                    if (a <= 0.05) return null;
                    return { r: Number(m[1]), g: Number(m[2]), b: Number(m[3]), a: a };
                  }
                  try {
                    if (!colorCanvasCtx) {
                      const c = document.createElement('canvas');
                      c.width = 1;
                      c.height = 1;
                      colorCanvasCtx = c.getContext('2d', { willReadFrequently: true });
                    }
                    colorCanvasCtx.clearRect(0, 0, 1, 1);
                    colorCanvasCtx.fillStyle = 'rgba(0,0,0,0)';
                    colorCanvasCtx.fillStyle = cssColor;
                    colorCanvasCtx.fillRect(0, 0, 1, 1);
                    const px = colorCanvasCtx.getImageData(0, 0, 1, 1).data;
                    if (px[3] <= 12) return null;
                    return { r: px[0], g: px[1], b: px[2], a: px[3] / 255 };
                  } catch (e) {
                    return null;
                  }
                }

                function getEffectiveButtonBg(btn) {
                  const target = btn.closest('button, [role="button"], [tabindex]') || btn;
                  const nodes = [target];
                  if (btn !== target) nodes.push(btn);
                  const children = target.querySelectorAll('*');
                  for (let i = 0; i < children.length; i++) {
                    if (nodes.length > 25) break;
                    if (visible(children[i])) nodes.push(children[i]);
                  }
                  if (target.parentElement) nodes.push(target.parentElement);

                  for (let i = 0; i < nodes.length; i++) {
                    const bg = getComputedStyle(nodes[i]).backgroundColor;
                    const rgba = parseCssColorToRgba(bg);
                    if (rgba) return rgba;
                  }
                  return null;
                }

                function isHumanPage() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return bodyText.indexOf("confirm that you're human") !== -1 || bodyText.indexOf("i'm not a robot") !== -1;
                }

                function hasVisibleChallengeIframe() {
                  return Array.from(document.querySelectorAll('iframe')).some(function(f) {
                    if (!visible(f)) return false;
                    const rect = f.getBoundingClientRect();
                    return rect.width > 80 && rect.height > 60;
                  });
                }

                function hasCaptchaWidgetOnPage() {
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  if (bodyText.indexOf("i'm not a robot") !== -1 || bodyText.indexOf('recaptcha') !== -1) return true;
                  if (document.querySelector('iframe[src*="recaptcha"], iframe[src*="captcha"], iframe[src*="arkose"], .g-recaptcha')) return true;
                  return hasVisibleChallengeIframe();
                }

                function isHumanCheckReadyToContinue() {
                  const checkedEls = document.querySelectorAll('#recaptcha-anchor[aria-checked="true"], .recaptcha-checkbox-checked, [role="checkbox"][aria-checked="true"]');
                  for (let i = 0; i < checkedEls.length; i++) {
                    if (visible(checkedEls[i])) return true;
                  }
                  const respFields = document.querySelectorAll('textarea[name="g-recaptcha-response"], #g-recaptcha-response, input[name="g-recaptcha-response"]');
                  for (let i = 0; i < respFields.length; i++) {
                    if (respFields[i].value && respFields[i].value.trim().length > 10) return true;
                  }
                  return false;
                }

                function isContinueButtonClickableNow() {
                  const btn = findClickableByTexts(['continue', 'next', 'পরবর্তী'], true);
                  if (!isActionableButton(btn)) return null;
                  const rgba = getEffectiveButtonBg(btn);
                  if (!rgba) return btn;
                  if (rgba.a < 0.85) return null;
                  if (rgba.r >= 110 && rgba.g >= 155) return null;
                  if (rgba.b > 155 && rgba.r < 110) return btn;
                  return null;
                }

                async function handleHumanCheck() {
                  if (!isHumanPage()) return false;

                  if (!humanCheckSeen) {
                    humanCheckSeen = true;
                    saveBridgePatch({ humanCheckSeen: true });
                  }

                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  const isIntroScreen = bodyText.indexOf("confirm that you're human to use your account") !== -1 && !hasCaptchaWidgetOnPage();
                  const activeBtn = isContinueButtonClickableNow();
                  const anyContinueBtn = findClickableByTexts(['continue', 'next', 'পরবর্তী'], true);

                  if (anyContinueBtn && !activeBtn) {
                    humanSawDisabledContinue = true;
                  }

                  if (Date.now() - lastHumanContinueClickAt < 1800) {
                    return true;
                  }

                  if (isIntroScreen) {
                    if (activeBtn && !humanIntroClicked) {
                      humanIntroClicked = true;
                      lastHumanContinueClickAt = Date.now();
                      realClick(activeBtn);
                      status('Human intro Continue!');
                      return true;
                    }
                    status('Waiting captcha...');
                    return true;
                  }

                  if (activeBtn && (humanSawDisabledContinue || isHumanCheckReadyToContinue() || hasCaptchaWidgetOnPage() || !humanCaptchaClicked)) {
                    humanCaptchaClicked = true;
                    humanSawDisabledContinue = false;
                    lastHumanContinueClickAt = Date.now();
                    realClick(activeBtn);
                    status('Human Continue!');
                  } else {
                    status('Solve captcha -> Continue');
                  }
                  return true;
                }

                // --- Image Upload Step ---
                function isImageUploadPage() {
                  if (isTwoFactorPage() || isContactPointsPage() || isHumanPage() || !!otpField()) return false;
                  const fileInput = document.querySelector('input[type="file"]');
                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                  return !!fileInput || /upload.*photo|choose a photo|select a photo|accept this photo|add a photo|add a picture|upload an image|upload your photo|upload a selfie|take a selfie|take or upload/i.test(bodyText);
                }

                async function handleImageUploadStep() {
                  if (!isImageUploadPage()) return false;

                  if (!picPageSeen || picExitedAt > 0 || twoFactorRedirectPending) {
                    picPageSeen = true;
                    picExitedAt = 0;
                    twoFactorRedirectPending = false;
                    twoFactorRedirectSentAt = 0;
                    saveBridgePatch({
                      picPageSeen: true,
                      picExitedAt: 0,
                      twoFactorRedirectPending: false,
                      twoFactorRedirectSentAt: 0
                    });
                  }
                  if (twoFactorNavigated) {
                    twoFactorNavigated = false;
                    saveBridgePatch({ twoFactorNavigated: false });
                  }

                  if (picSubmitted) {
                    if (Date.now() - picContinueClickAt > 1200) {
                      const btn = findClickableByTexts(['continue', 'accept', 'submit', 'next', 'done', 'save', 'সাবমিট', 'পরবর্তী'], true) ||
                                  findClickableByTexts(['accept this photo', 'use this photo', 'submit photo', 'continue', 'submit'], false);
                      if (btn && isActionableButton(btn)) {
                        picContinueClickAt = Date.now();
                        realClick(btn);
                        status('Pic Continue...');
                      }
                    }
                    return true;
                  }

                  if (imageUploaded) return true;

                  const fileInput = document.querySelector('input[type="file"]');
                  if (!fileInput) {
                    const uploadTrigger = findClickableByTexts(['upload photo', 'upload image', 'choose a photo', 'choose file', 'add photo'], false);
                    if (uploadTrigger && isActionableButton(uploadTrigger)) {
                      realClick(uploadTrigger);
                    }
                    return true;
                  }

                  imageUploaded = true;
                  status('Uploading photo...');

                  const faceIds = [
                    'photo-1534528741775-53994a69daeb',
                    'photo-1507003211169-0a1dd7228f2d',
                    'photo-1494790108377-be9c29b29330',
                    'photo-1500648767791-00dcc994a43e',
                    'photo-1544005313-94ddf0286df2'
                  ];
                  const shuffled = faceIds.slice().sort(function() { return Math.random() - 0.5; });
                  const urls = shuffled.map(function(id) {
                    return 'https://images.unsplash.com/' + id + '?auto=format&fit=crop&q=80&w=400&h=400';
                  });

                  try {
                    const res = await callBridgeAsync('fetchImageBase64Async', JSON.stringify(urls), 20000);
                    const b64 = String((res && res.base64) || '');
                    if (!b64) throw new Error('Empty image');

                    const byteChars = atob(b64);
                    const byteNums = new Array(byteChars.length);
                    for (let i = 0; i < byteChars.length; i++) {
                      byteNums[i] = byteChars.charCodeAt(i);
                    }
                    const byteArray = new Uint8Array(byteNums);
                    const blob = new Blob([byteArray], { type: 'image/jpeg' });
                    const file = new File([blob], 'profile-' + Date.now() + '.jpg', { type: 'image/jpeg' });
                    const dt = new DataTransfer();
                    dt.items.add(file);
                    fileInput.files = dt.files;
                    fileInput.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                    fileInput.dispatchEvent(new Event('change', { bubbles: true, composed: true }));

                    await sleep(900);
                    for (let i = 0; i < 20; i++) {
                      const submitBtn = findClickableByTexts(['continue', 'upload', 'accept', 'submit', 'next', 'save', 'সাবমিট', 'পরবর্তী'], true) ||
                                        findClickableByTexts(['accept this photo', 'use this photo', 'submit photo'], false) ||
                                        submitButton();
                      if (submitBtn && isActionableButton(submitBtn)) {
                        picSubmitted = true;
                        picContinueClickAt = Date.now();
                        saveBridgePatch({ picSubmitted: true });
                        realClick(submitBtn);
                        status('Photo submitted.');
                        return true;
                      }
                      await sleep(200);
                    }
                    picSubmitted = true;
                    picContinueClickAt = Date.now();
                    saveBridgePatch({ picSubmitted: true });
                  } catch (err) {
                    imageUploaded = false;
                    status('Photo retry...');
                  }
                  return true;
                }

                function findPhoneTextInput() {
                  const all = inputs().filter(function(el) {
                    const type = (el.type || '').toLowerCase();
                    if (type === 'password' || type === 'search' || type === 'email') return false;
                    const d = descriptor(el);
                    if (/search|country|filter|code|otp|password/i.test(d) && !/phone|mobile|number/i.test(d)) return false;
                    return true;
                  });
                  return all.find(function(el) {
                    return (el.type || '').toLowerCase() === 'tel' || /phone|mobile|number/i.test(descriptor(el));
                  }) || all[0] || null;
                }

                function findDeepestRadioOption(textMatchFn) {
                  const radios = Array.from(document.querySelectorAll('[role="radio"], input[type="radio"], label')).filter(visible);
                  const matchedRadio = radios.find(function(el) {
                    const container = el.closest('label, [role="radio"], div[role="button"]') || el;
                    const txt = (container.innerText || container.textContent || '').toLowerCase();
                    return textMatchFn(txt);
                  });
                  if (matchedRadio) return matchedRadio;

                  const candidates = Array.from(document.querySelectorAll('div, span')).filter(visible).filter(function(el) {
                    const txt = (el.innerText || el.textContent || '').toLowerCase();
                    return txt.length < 180 && textMatchFn(txt);
                  });
                  return candidates[candidates.length - 1] || null;
                }

                // Match +880 1318-881009 OR +8801318881009
                function hasActualMobileRowOnPage() {
                  const els = Array.from(document.querySelectorAll('[role="button"], [role="link"], a, span, div')).filter(function(el) {
                    if (!visible(el) || el.closest('#meta-temptf-panel')) return false;
                    if (el.children.length > 5) return false;
                    const t = (el.innerText || el.textContent || '').trim();
                    return /\+880[\s-]*1[3-9]\d{2}[\s-]?\d{6}/.test(t);
                  });
                  return els.length > 0;
                }

                function findClickableEmailRow(targetEmail) {
                  const targetLower = (targetEmail || '').toLowerCase().trim();
                  const emailRegex = /[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}/i;

                  const findMatchInClickables = function(matchFn) {
                    const list = Array.from(document.querySelectorAll('[role="button"], [role="link"], a, button, [tabindex="0"], [tabindex]')).filter(function(el) {
                      if (!visible(el) || el.closest('#meta-temptf-panel')) return false;
                      const t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                      if (!t || t.indexOf('+880') !== -1 || t.indexOf('add new contact') !== -1 || t.indexOf('delete email') !== -1 || t.length > 180) return false;
                      return matchFn(t);
                    });
                    return list.length ? list[list.length - 1] : null;
                  };

                  const findMatchInLeaves = function(matchFn) {
                    const leaves = Array.from(document.querySelectorAll('span, div, p')).filter(function(el) {
                      if (!visible(el) || el.closest('#meta-temptf-panel')) return false;
                      const t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                      if (!t || t.indexOf('+880') !== -1 || t.length > 120) return false;
                      return matchFn(t);
                    });
                    if (!leaves.length) return null;
                    const leaf = leaves[leaves.length - 1];
                    return leaf.closest('[role="button"], [role="link"], a, button, [tabindex]') || leaf;
                  };

                  if (targetLower) {
                    const exactRow = findMatchInClickables(function(t) { return t.indexOf(targetLower) !== -1; }) ||
                      findMatchInLeaves(function(t) { return t.indexOf(targetLower) !== -1; });
                    if (exactRow) return exactRow;
                  }
                  return findMatchInClickables(function(t) { return emailRegex.test(t); }) ||
                    findMatchInLeaves(function(t) { return emailRegex.test(t); });
                }

                // --- Post-Signup 2FA + Number + Email Removal Flow ---
                async function handleTwoFactorPage() {
                  if (!isTwoFactorPage()) return false;
                  currentStage = '2fa';

                  if (!twoFactorNavigated) {
                    twoFactorNavigated = true;
                    saveBridgePatch({ twoFactorNavigated: true });
                  }
                  if (picPageSeen || picSubmitted || picExitedAt > 0 || twoFactorRedirectPending || twoFactorRedirectSentAt > 0) {
                    picPageSeen = false;
                    picSubmitted = false;
                    picExitedAt = 0;
                    twoFactorRedirectPending = false;
                    twoFactorRedirectSentAt = 0;
                    saveBridgePatch({
                      picPageSeen: false,
                      picSubmitted: false,
                      picExitedAt: 0,
                      twoFactorRedirectPending: false,
                      twoFactorRedirectSentAt: 0
                    });
                  }

                  if (twoFactorSubmitted && !contactNavigatedAfter2FA) {
                    const phoneInputStillHere = findPhoneTextInput();
                    const elapsed = Date.now() - twoFactorSubmittedAt;
                    if (!hasPhoneErrorNotice() && (!phoneInputStillHere || elapsed >= 1000)) {
                      contactNavigatedAfter2FA = true;
                      saveBridgePatch({ contactNavAfter2fa: true });
                      await navigateSameTab(CONTACT_POINTS_URL, true, 0);
                      return true;
                    }
                  }

                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();

                  if (bodyText.indexOf('re-enter your password') !== -1 || bodyText.indexOf('enter your password') !== -1) {
                    const pwdInput = inputs().find(function(el) { return el.type === 'password' || /password/i.test(descriptor(el)); });
                    if (pwdInput) {
                      setNativeValue(pwdInput, generatedPassword || DEFAULT_PASSWORD);
                      await sleep(220);
                      const cont = findClickableByTexts(['continue', 'next', 'submit'], true);
                      if (cont && isActionableButton(cont)) realClick(cont);
                      status('2FA password sent.');
                      return true;
                    }
                  }

                  if (bodyText.indexOf('choose an account') !== -1 || bodyText.indexOf('select an account') !== -1) {
                    const st = readBridgeState();
                    const currentEmail = String(email || st.lastEmail || '').toLowerCase();
                    const acctRow = Array.from(document.querySelectorAll('a, button, [role="button"], div')).filter(visible).find(function(el) {
                      if (el.closest('#meta-temptf-panel') || el.children.length > 6) return false;
                      const t = (el.innerText || '').toLowerCase();
                      return (currentEmail && t.indexOf(currentEmail) !== -1) || t.indexOf('meta') !== -1;
                    });
                    if (acctRow) {
                      realClick(acctRow);
                      status('Selected 2FA account.');
                      return true;
                    }
                  }

                  const dialogs = Array.from(document.querySelectorAll('[role="dialog"]')).filter(visible);
                  const activeDialog = dialogs.length ? dialogs[dialogs.length - 1] : document;

                  const phoneInput = findPhoneTextInput();
                  if (phoneInput) {
                    if (!twoFactorNumberFilled) {
                      const num10 = ensureNumberGenerated();
                      if (setNativeValue(phoneInput, num10)) {
                        twoFactorNumberFilled = true;
                        status('2FA num: +880' + num10);
                        await sleep(220);
                      }
                    }
                    if (twoFactorNumberFilled && !twoFactorNumberNextClicked) {
                      const nextBtn = findClickableByTexts(['next', 'continue', 'submit'], true, activeDialog) ||
                        findClickableByTexts(['next', 'continue', 'submit'], true);
                      if (nextBtn && isActionableButton(nextBtn)) {
                        twoFactorNumberNextClicked = true;
                        twoFactorSubmitted = true;
                        twoFactorSubmittedAt = Date.now();
                        saveBridgePatch({
                          twoFactorSubmitted: true,
                          twoFactorSubmittedAt: twoFactorSubmittedAt
                        });
                        realClick(nextBtn);
                        status('2FA Next clicked (1s)...');
                        await sleep(1000);
                        if (!hasPhoneErrorNotice() && !contactNavigatedAfter2FA) {
                          contactNavigatedAfter2FA = true;
                          saveBridgePatch({ contactNavAfter2fa: true });
                          await navigateSameTab(CONTACT_POINTS_URL, true, 0);
                        }
                        return true;
                      }
                    }
                    return true;
                  }

                  if (!twoFactorMethodSelected) {
                    const smsRadio = findDeepestRadioOption(function(txt) {
                      return txt.indexOf('sms or whatsapp') !== -1 ||
                        (txt.indexOf('sms') !== -1 && txt.indexOf('whatsapp') !== -1) ||
                        txt.indexOf('text message (sms)') !== -1;
                    });
                    if (smsRadio) {
                      twoFactorMethodSelected = true;
                      realClick(smsRadio);
                      await sleep(220);
                      const cont = findClickableByTexts(['continue', 'next'], true, activeDialog) || findClickableByTexts(['continue', 'next'], true);
                      if (cont && isActionableButton(cont)) {
                        twoFactorContinueClicked = true;
                        realClick(cont);
                      }
                      status('SMS/WhatsApp selected.');
                      return true;
                    }
                  } else if (!twoFactorContinueClicked) {
                    const cont = findClickableByTexts(['continue', 'next'], true, activeDialog) || findClickableByTexts(['continue', 'next'], true);
                    if (cont && isActionableButton(cont)) {
                      twoFactorContinueClicked = true;
                      realClick(cont);
                      status('2FA Continue clicked.');
                      return true;
                    }
                  }

                  const gs = findClickableByTexts(['get started'], true, activeDialog) ||
                    findClickableByTexts(['get started'], true) ||
                    findClickableByTexts(['get started'], false);
                  if (gs && isActionableButton(gs) && Date.now() - last2faGetStartedClickAt >= 1200) {
                    last2faGetStartedClickAt = Date.now();
                    realClick(gs);
                    status('2FA Get started.');
                    return true;
                  }
                  return true;
                }

                async function handleContactPointsPage() {
                  if (!isContactPointsPage()) return false;
                  currentStage = 'contact_points';
                  ensureNumberGenerated();

                  if (mobileAddedForContact && !contactNavigatedAfterMobile) {
                    const inputStillOpen = findPhoneTextInput();
                    const elapsed = Date.now() - mobileAddedAt;
                    if (!hasPhoneErrorNotice() && (!inputStillOpen || elapsed >= 1000)) {
                      contactNavigatedAfterMobile = true;
                      saveBridgePatch({ contactNavAfterMobile: true });
                      await navigateSameTab(CONTACT_POINTS_URL, true, 0);
                      return true;
                    }
                  }

                  const bodyText = (document.body ? document.body.innerText : '').toLowerCase();

                  if (bodyText.indexOf('re-enter your password') !== -1 || bodyText.indexOf('for your security') !== -1) {
                    const pwdInput = inputs().find(function(el) { return el.type === 'password' || /password/i.test(descriptor(el)); }) || inputs()[0];
                    if (pwdInput && !reenterPasswordSubmitted) {
                      reenterPasswordSubmitted = true;
                      setNativeValue(pwdInput, generatedPassword || DEFAULT_PASSWORD);
                      await sleep(220);
                      const contBtn = findClickableByTexts(['continue', 'next', 'confirm', 'submit'], true);
                      if (contBtn && isActionableButton(contBtn)) realClick(contBtn);
                      status('Done!');
                      return true;
                    }
                  }

                  if (bodyText.indexOf('delete email address?') !== -1) {
                    if (!confirmDeleteEmailClicked) {
                      const delBtn = findClickableByTexts(['delete'], true);
                      if (delBtn && isActionableButton(delBtn)) {
                        confirmDeleteEmailClicked = true;
                        realClick(delBtn);
                        status('Deleting email...');
                        return true;
                      }
                    }
                    return true;
                  }

                  const delOption = findClickableByTexts(['delete email address'], false);
                  if (delOption && !deleteEmailOptionClicked) {
                    deleteEmailOptionClicked = true;
                    realClick(delOption);
                    status('Delete email clicked.');
                    return true;
                  }

                  const hasMobileRow = hasActualMobileRowOnPage();
                  const mobileInput = findPhoneTextInput();
                  const isAddMobileModalOpen = !!mobileInput ||
                    bodyText.indexOf('add a mobile number') !== -1 ||
                    bodyText.indexOf('enter a mobile number') !== -1 ||
                    bodyText.indexOf('enter mobile number') !== -1;

                  // Phone-first invariant: NEVER delete email until phone row is visible in Contact info
                  if (!hasMobileRow) {
                    if (mobileInput) {
                      const num10 = ensureNumberGenerated();
                      if (!mobileNumberEntered || mobileInput.value !== num10) {
                        if (setNativeValue(mobileInput, num10)) {
                          mobileNumberEntered = true;
                          status('Number: +880' + num10);
                          await sleep(240);
                        }
                      }
                      const nextBtn = findClickableByTexts(['next', 'continue', 'save', 'add'], true);
                      if (nextBtn && isActionableButton(nextBtn) && !mobileAddedForContact) {
                        mobileAddedForContact = true;
                        mobileAddedAt = Date.now();
                        saveBridgePatch({
                          mobileAddedForContact: true,
                          mobileAddedAt: mobileAddedAt
                        });
                        realClick(nextBtn);
                        status('Added +880' + num10);
                        await sleep(1000);
                        if (!hasPhoneErrorNotice() && !contactNavigatedAfterMobile) {
                          contactNavigatedAfterMobile = true;
                          saveBridgePatch({ contactNavAfterMobile: true });
                          await navigateSameTab(CONTACT_POINTS_URL, true, 0);
                        }
                        return true;
                      }
                      return true;
                    }

                    const addMobileBtn = findClickableByTexts(['add mobile number'], false);
                    if (addMobileBtn && !addMobileOptionClicked) {
                      addMobileOptionClicked = true;
                      realClick(addMobileBtn);
                      status('Add mobile clicked.');
                      return true;
                    }

                    if (!addContactClicked && !isAddMobileModalOpen) {
                      const addInfoBtn = findClickableByTexts(['add new contact info'], false);
                      if (addInfoBtn && isActionableButton(addInfoBtn)) {
                        addContactClicked = true;
                        realClick(addInfoBtn);
                        status('Add contact info...');
                        return true;
                      }
                    }
                    return true;
                  }

                  // Phone row IS present -> click email to delete
                  if (hasMobileRow && !isAddMobileModalOpen) {
                    const st = readBridgeState();
                    const currentEmail = email || st.lastEmail || '';
                    const emailRow = findClickableEmailRow(currentEmail);
                    if (emailRow && Date.now() - lastEmailRowClickAt >= 1500) {
                      lastEmailRowClickAt = Date.now();
                      realClick(emailRow);
                      status('Clicking email...');
                    }
                    return true;
                  }

                  return true;
                }

                // --- Main Loop ---
                async function scan() {
                  if (scanning || redirectBusy || !document.body) return;
                  scanning = true;

                  try {
                    const stNow = readBridgeState();
                    flowStarted = Boolean(window.__blastMetaAutoEnabled) && Boolean(stNow.flowStarted);
                    if (stNow.email && stNow.email !== email) {
                      email = stNow.email;
                      syncPanelValues();
                    }
                    if (stNow.generatedNumber && stNow.generatedNumber !== generatedNumber) {
                      generatedNumber = stNow.generatedNumber;
                      syncPanelValues();
                    }

                    if (!flowStarted) {
                      stopInbox();
                      const existingPanel = document.getElementById('meta-temptf-panel');
                      if (existingPanel) existingPanel.remove();
                      return;
                    }

                    showPanel();

                    if (!isMetaDomain()) {
                      return;
                    }

                    if (isPageFullyLoaded()) {
                      if (!pageSettledAt) pageSettledAt = Date.now();
                    } else {
                      pageSettledAt = 0;
                    }

                    if (await handleTwoFactorPage()) return;
                    if (await handleContactPointsPage()) return;

                    if (handleOopsPopup()) return;
                    if (await handleOtpResentPopup()) return;

                    const currentOtpEl = otpField();

                    // 1) After OTP Continue clicked: wait until OTP page leaves screen -> wait 2s -> open auth.meta.com
                    if (otpContinuePending && !postOtpAuthRedirected) {
                      if (!currentOtpEl && !hasRejectionNotice()) {
                        if (!otpExitedAt) {
                          otpExitedAt = Date.now();
                          saveBridgePatch({ otpExitedAt: otpExitedAt });
                        }
                        const waited = Date.now() - otpExitedAt;
                        if (waited >= 2000) {
                          otpContinuePending = false;
                          otpContinueDone = true;
                          postOtpAuthRedirected = true;
                          saveBridgePatch({
                            otpContinuePending: false,
                            otpContinueDone: true,
                            postOtpAuthRedirected: true
                          });
                          await navigateSameTab(META_AUTH_URL, true, 0);
                          return;
                        }
                        status('OTP done, waiting 2s...');
                        return;
                      }
                      if (currentOtpEl) {
                        if (otpExitedAt) {
                          otpExitedAt = 0;
                          saveBridgePatch({ otpExitedAt: 0 });
                        }
                        status('Verifying OTP...');
                        return;
                      }
                    }

                    // 2) Handle Human Check & Pic Upload
                    if (await handleHumanCheck()) {
                      idlePostAuthSince = 0;
                      return;
                    }

                    if (await handleImageUploadStep()) {
                      idlePostAuthSince = 0;
                      return;
                    }

                    // 3) After Pic page leaves screen -> wait until new page finishes loading -> wait 2s -> redirect ONCE to 2FA
                    if ((picSubmitted || picPageSeen) && !twoFactorRedirectPending && !isImageUploadPage() && !currentOtpEl && !isHumanPage()) {
                      if (!hasRejectionNotice()) {
                        if (!isPageFullyLoaded()) {
                          picExitedAt = 0;
                          status('Loading next page...');
                          return;
                        }
                        if (!picExitedAt) {
                          picExitedAt = Date.now();
                          saveBridgePatch({ picExitedAt: picExitedAt });
                        }
                        if (Date.now() - picExitedAt >= 2000) {
                          picPageSeen = false;
                          picSubmitted = false;
                          picExitedAt = 0;
                          twoFactorRedirectPending = true;
                          twoFactorRedirectSentAt = Date.now();
                          lastTwoFactorRedirectAt = twoFactorRedirectSentAt;
                          saveBridgePatch({
                            picPageSeen: false,
                            picSubmitted: false,
                            picExitedAt: 0,
                            twoFactorRedirectPending: true,
                            twoFactorRedirectSentAt: twoFactorRedirectSentAt
                          });
                          await navigateSameTab(TWO_FACTOR_URL, false, 0);
                          return;
                        }
                        status('Pic done -> 2FA (2s)...');
                        return;
                      }
                    }

                    // 3B) Wait for 2FA target page to fully load; retry ONLY if settled off-target
                    if (twoFactorRedirectPending && !isTwoFactorPage() && !isContactPointsPage()) {
                      if (!isPageFullyLoaded() || !pageSettledAt) {
                        status('Loading 2FA page...');
                        return;
                      }
                      const settledMs = Date.now() - pageSettledAt;
                      const sinceSentMs = Date.now() - twoFactorRedirectSentAt;
                      if (settledMs < 2500 || sinceSentMs < 5000) {
                        status('Verifying 2FA page...');
                        return;
                      }
                      if (!hasRejectionNotice()) {
                        twoFactorRedirectSentAt = Date.now();
                        lastTwoFactorRedirectAt = twoFactorRedirectSentAt;
                        pageSettledAt = 0;
                        saveBridgePatch({ twoFactorRedirectSentAt: twoFactorRedirectSentAt });
                        await navigateSameTab(TWO_FACTOR_URL, false, 0);
                        return;
                      }
                    }

                    // 4) Fallback: post-OTP / post-human-check idle/blank page on auth.meta.com -> wait until loaded -> wait 2s -> open 2FA once
                    const isSignupFormStep = isEmailStep() || isNameStep() || isDobStep() || isPasswordStep() || isSaveInfoStep() || isFinishAccountStep();
                    if ((postOtpAuthRedirected || humanCheckSeen || otpContinueDone) && !twoFactorRedirectPending && !currentOtpEl && !isSignupFormStep && !isHumanPage() && !isImageUploadPage()) {
                      const hasSignupButtons = !!(
                        findClickableByTexts(['use mobile number or email address', 'create new account', 'get started', 'i agree'], false)
                      );
                      if (!hasSignupButtons && !twoFactorNavigated && !hasRejectionNotice()) {
                        if (!isPageFullyLoaded()) {
                          idlePostAuthSince = 0;
                          status('Loading page...');
                          return;
                        }
                        if (!idlePostAuthSince) idlePostAuthSince = Date.now();
                        if (Date.now() - idlePostAuthSince >= 2000) {
                          twoFactorRedirectPending = true;
                          twoFactorRedirectSentAt = Date.now();
                          lastTwoFactorRedirectAt = twoFactorRedirectSentAt;
                          idlePostAuthSince = 0;
                          saveBridgePatch({
                            twoFactorRedirectPending: true,
                            twoFactorRedirectSentAt: twoFactorRedirectSentAt
                          });
                          await navigateSameTab(TWO_FACTOR_URL, false, 0);
                          return;
                        }
                        status('Opening 2FA...');
                        return;
                      } else {
                        idlePostAuthSince = 0;
                      }
                    } else {
                      idlePostAuthSince = 0;
                    }

                    handleLoggedOutOptions();
                    findAndClickMetaButton();
                    debugCreateNewAccount();
                    handleCreateMetaAccountScreen();
                    handleTermsAndPoliciesScreen();

                    if (currentOtpEl) {
                      otpWasActive = true;
                      saveBridgePatch({ lastOtpActive: true });
                      if (currentStage !== 'otp') {
                        currentStage = 'otp';
                        otpWaitStartedAt = Date.now();
                        stopInbox();
                      }
                      if (!otpFilled && otpWaitStartedAt && Date.now() - otpWaitStartedAt >= 10000 && Date.now() - lastOtpResendClickAt >= 11000) {
                        const resendBtn = findClickableByTexts(['send code again', 'resend code'], false);
                        if (resendBtn && isActionableButton(resendBtn)) {
                          lastOtpResendClickAt = Date.now();
                          otpWaitStartedAt = Date.now();
                          realClick(resendBtn);
                          status('10s: Send code again...');
                          return;
                        }
                      }
                      startInbox();
                    } else {
                      otpWaitStartedAt = 0;
                      if (isNameStep()) {
                        currentStage = 'name';
                        stopInbox();
                        await fillNameAndClickNext();
                      } else if (isDobStep()) {
                        currentStage = 'dob';
                        stopInbox();
                        await fillDobAndClickNext();
                      } else if (isPasswordStep()) {
                        currentStage = 'password';
                        stopInbox();
                        await fillPasswordAndClickNext();
                      } else if (isSaveInfoStep()) {
                        currentStage = 'save_info';
                        stopInbox();
                        await clickSaveInfoButton();
                      } else if (isFinishAccountStep()) {
                        currentStage = 'finish_account';
                        stopInbox();
                        await checkAndCreateAccount();
                      } else if (isEmailStep()) {
                        currentStage = 'email';
                        stopInbox();
                        await fillEmailStep();
                      } else {
                        stopInbox();
                        status('Searching step...');
                      }
                    }
                  } catch (err) {
                    // Safe loop guard
                  } finally {
                    scanning = false;
                  }
                }

                window.__blastMetaSyncEnabled = function(flag) {
                  window.__blastMetaAutoEnabled = Boolean(flag);
                  if (!flag) {
                    stopInbox();
                    flowStarted = false;
                    const p = document.getElementById('meta-temptf-panel');
                    if (p) p.remove();
                  } else {
                    const st = readBridgeState();
                    flowStarted = Boolean(st.flowStarted);
                    void scan();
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

                  if (flowStarted) {
                    if (!email) {
                      await prepareMailbox();
                    }
                  }

                  await scan();
                  const mainLoop = setInterval(function() { void scan(); }, 280);

                  window.addEventListener('pagehide', function() {
                    clearInterval(mainLoop);
                    stopInbox();
                  }, { once: true });
                }

                void boot();
              } catch (_) {}
            })();
        """.trimIndent()
    }
}
