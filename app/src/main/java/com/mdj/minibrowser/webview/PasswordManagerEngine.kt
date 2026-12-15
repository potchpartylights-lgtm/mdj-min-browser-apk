package com.mdj.minibrowser.webview

import com.mdj.minibrowser.domain.BrowserUrlUtils
import org.json.JSONObject
import java.net.URI
import java.util.Locale

data class DomainMatchKey(
    val canonicalHost: String,
    val registrableDomain: String,
    val originUrl: String,
    val isHttps: Boolean
)

object PasswordManagerEngine {

    private val multiLabelPublicSuffixes = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "net.uk",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.br", "net.br", "org.br", "gov.br",
        "co.in", "net.in", "org.in", "firm.in", "gen.in", "ind.in",
        "co.nz", "org.nz", "net.nz", "govt.nz",
        "co.za", "org.za", "net.za", "gov.za",
        "com.mx", "org.mx", "gob.mx",
        "com.sg", "org.sg", "edu.sg",
        "com.hk", "org.hk", "edu.hk",
        "co.kr", "or.kr", "ne.kr",
        "com.tw", "org.tw", "net.tw",
        "com.tr", "org.tr", "net.tr",
        "com.ar", "com.co", "com.pe", "com.ve", "com.my", "com.ph", "com.vn",
        "co.id", "web.id", "or.id",
        "github.io", "gitlab.io", "pages.dev", "vercel.app", "netlify.app",
        "herokuapp.com", "appspot.com", "firebaseapp.com", "web.app",
        "blogspot.com", "wordpress.com"
    )

    private val ipv4Regex = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")

    fun parseDomainKey(rawUrlOrHost: String?): DomainMatchKey? {
        if (rawUrlOrHost.isNullOrBlank()) return null
        val trimmed = rawUrlOrHost.trim()
        if (trimmed == BrowserUrlUtils.HOME_URL || trimmed.equals("about:blank", ignoreCase = true)) {
            return null
        }

        val normalizedUrl = when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }

        return try {
            val uri = URI(normalizedUrl)
            val rawHost = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
            if (rawHost.isBlank()) return null

            val scheme = uri.scheme?.lowercase(Locale.US) ?: "https"
            if (scheme != "https" && scheme != "http") return null

            val canonicalHost = rawHost.removePrefix("www.")
            val registrableDomain = extractRegistrableDomain(canonicalHost)
            val portPart = if (uri.port != -1 &&
                !((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80))
            ) {
                ":${uri.port}"
            } else {
                ""
            }
            DomainMatchKey(
                canonicalHost = canonicalHost,
                registrableDomain = registrableDomain,
                originUrl = "$scheme://$rawHost$portPart",
                isHttps = scheme == "https"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun extractRegistrableDomain(rawHost: String): String {
        val clean = rawHost.trim().lowercase(Locale.US).trimEnd('.').removePrefix("www.")
        if (clean.isEmpty()) return ""
        if (clean == "localhost" || ipv4Regex.matches(clean) || clean.contains(':')) {
            return clean
        }
        val labels = clean.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return clean

        val lastTwo = "${labels[labels.lastIndex - 1]}.${labels.last()}"
        return if (multiLabelPublicSuffixes.contains(lastTwo) && labels.size >= 3) {
            "${labels[labels.lastIndex - 2]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    fun isLocalHost(host: String): Boolean {
        val lower = host.trim().lowercase(Locale.US)
        return lower == "localhost" || lower == "127.0.0.1" || lower == "::1"
    }

    fun isProtocolSafeToFill(savedIsHttps: Boolean, targetPageKey: DomainMatchKey): Boolean {
        if (!savedIsHttps) return true
        return targetPageKey.isHttps || isLocalHost(targetPageKey.canonicalHost)
    }

    fun doesCredentialMatchPage(
        savedHost: String,
        savedRegistrableDomain: String,
        savedIsHttps: Boolean,
        targetPageUrl: String?
    ): Boolean {
        val pageKey = parseDomainKey(targetPageUrl) ?: return false
        if (!isProtocolSafeToFill(savedIsHttps, pageKey)) return false

        val cleanSavedHost = savedHost.trim().lowercase(Locale.US).removePrefix("www.")
        if (cleanSavedHost == pageKey.canonicalHost) return true

        val cleanSavedDomain = savedRegistrableDomain.trim().lowercase(Locale.US)
        if (cleanSavedDomain.isBlank() || isLocalHost(cleanSavedHost) || isLocalHost(pageKey.canonicalHost)) {
            return false
        }
        if (ipv4Regex.matches(cleanSavedHost) || ipv4Regex.matches(pageKey.canonicalHost)) {
            return cleanSavedHost == pageKey.canonicalHost
        }
        return cleanSavedDomain == pageKey.registrableDomain
    }

    /**
     * Universal JS login detector & credential submission observer.
     * - Zero website-specific rules or hardcoded domains.
     * - Inspects document + open shadow roots.
     * - Captures dynamic SPAs via MutationObserver + fetch/XHR completion hooks.
     * - Supports multi-step username-then-password flows within same origin.
     * - NEVER blocks form submission, NEVER presses Sign In / Login buttons.
     */
    val PASSWORD_MANAGER_DETECTOR_JS: String = """
        (function() {
            var STEP_KEY = '__mdj_pw_step_user_v1';
            var MAX_STEP_AGE_MS = 300000;

            function getHost() {
                try {
                    return (location.hostname || '').toLowerCase().replace(/^www\./, '');
                } catch (e) {
                    return '';
                }
            }

            function collectInputs(root, out) {
                if (!root || !root.querySelectorAll) return;
                var nodes = root.querySelectorAll('input');
                for (var i = 0; i < nodes.length; i++) {
                    out.push(nodes[i]);
                }
                var all = root.querySelectorAll('*');
                for (var j = 0; j < all.length; j++) {
                    if (all[j].shadowRoot) {
                        collectInputs(all[j].shadowRoot, out);
                    }
                }
            }

            function isElementVisible(el) {
                if (!el || el.disabled) return false;
                var type = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                if (type === 'hidden') return false;
                try {
                    var style = window.getComputedStyle(el);
                    if (!style) return false;
                    if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
                        return false;
                    }
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 4 || rect.height < 4) return false;
                    return true;
                } catch (e) {
                    return (el.offsetWidth > 0 && el.offsetHeight > 0);
                }
            }

            function isPasswordInput(el) {
                if (!el || el.tagName !== 'INPUT') return false;
                var t = (el.getAttribute('type') || el.type || '').toLowerCase();
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (t === 'password') return true;
                if (ac === 'current-password' || ac === 'new-password') return true;
                return false;
            }

            function isUsernameCandidate(el) {
                if (!el || el.tagName !== 'INPUT' || isPasswordInput(el)) return false;
                var t = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                if (t === 'hidden' || t === 'checkbox' || t === 'radio' ||
                    t === 'submit' || t === 'button' || t === 'reset' ||
                    t === 'file' || t === 'image' || t === 'range' ||
                    t === 'color' || t === 'search') {
                    return false;
                }
                if (t !== 'email' && t !== 'text' && t !== 'tel' && t !== 'url' && t !== '') {
                    return false;
                }
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (ac === 'one-time-code') return false;
                var meta = (
                    (el.name || '') + ' ' +
                    (el.id || '') + ' ' +
                    (el.placeholder || '') + ' ' +
                    (el.getAttribute('aria-label') || '') + ' ' +
                    ac
                ).toLowerCase();
                if (/(captcha|otp|totp|verification.?code|pin.?code|search|query)/.test(meta) &&
                    !/(user|email|mail|login|account)/.test(meta)) {
                    return false;
                }
                return true;
            }

            function scoreUsernameCandidate(el, pwIndex, candidateIndex) {
                var score = 0;
                var t = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                var meta = (
                    (el.name || '') + ' ' +
                    (el.id || '') + ' ' +
                    (el.placeholder || '') + ' ' +
                    (el.getAttribute('aria-label') || '') + ' ' +
                    (el.getAttribute('inputmode') || '')
                ).toLowerCase();

                if (ac === 'username' || ac === 'email') score += 20;
                if (t === 'email') score += 15;
                if (/(email|e-mail|user|username|login|account|handle|identifier|userid|signin)/.test(meta)) score += 12;
                if (/(phone|mobile|tel|nick|name)/.test(meta)) score += 5;
                if (candidateIndex >= 0 && pwIndex >= 0) {
                    if (candidateIndex < pwIndex) score += 8;
                    if (pwIndex - candidateIndex <= 3) score += 4;
                }
                if ((el.value || '').trim().length > 0) score += 3;
                return score;
            }

            function findEnclosingContainer(el) {
                if (!el) return document;
                if (el.form) return el.form;
                var cur = el.parentElement;
                for (var depth = 0; depth < 6 && cur; depth++) {
                    var inputs = cur.querySelectorAll('input');
                    if (inputs.length >= 2 || cur.getAttribute('role') === 'dialog') {
                        return cur;
                    }
                    cur = cur.parentElement;
                }
                return document;
            }

            function findLoginFields() {
                var allInputs = [];
                collectInputs(document, allInputs);

                var visiblePasswords = [];
                for (var i = 0; i < allInputs.length; i++) {
                    var inp = allInputs[i];
                    if (isPasswordInput(inp) && isElementVisible(inp)) {
                        visiblePasswords.push({ el: inp, index: i });
                    }
                }

                if (visiblePasswords.length === 0) {
                    var soloUsers = [];
                    for (var s = 0; s < allInputs.length; s++) {
                        if (isUsernameCandidate(allInputs[s]) && isElementVisible(allInputs[s])) {
                            soloUsers.push(allInputs[s]);
                        }
                    }
                    var bestSolo = null;
                    var bestSoloScore = -1;
                    for (var b = 0; b < soloUsers.length; b++) {
                        var sc = scoreUsernameCandidate(soloUsers[b], -1, b);
                        if (sc >= 12 && sc > bestSoloScore) {
                            bestSoloScore = sc;
                            bestSolo = soloUsers[b];
                        }
                    }
                    return {
                        pwInput: null,
                        pwInputs: [],
                        userInput: bestSolo,
                        hasForm: false,
                        isStepOneUserOnly: !!bestSolo
                    };
                }

                var primaryPw = visiblePasswords[0];
                var container = findEnclosingContainer(primaryPw.el);
                var containerInputs = [];
                collectInputs(container, containerInputs);

                var candidates = [];
                var pwLocalIdx = containerInputs.indexOf(primaryPw.el);
                for (var c = 0; c < containerInputs.length; c++) {
                    var cand = containerInputs[c];
                    if (isUsernameCandidate(cand) && isElementVisible(cand)) {
                        candidates.push({
                            el: cand,
                            score: scoreUsernameCandidate(cand, pwLocalIdx, c)
                        });
                    }
                }

                if (candidates.length === 0 && container !== document) {
                    for (var g = 0; g < allInputs.length; g++) {
                        var gCand = allInputs[g];
                        if (isUsernameCandidate(gCand) && isElementVisible(gCand)) {
                            candidates.push({
                                el: gCand,
                                score: scoreUsernameCandidate(gCand, primaryPw.index, g)
                            });
                        }
                    }
                }

                candidates.sort(function(a, b) { return b.score - a.score; });
                return {
                    pwInput: primaryPw.el,
                    pwInputs: visiblePasswords.map(function(p) { return p.el; }),
                    userInput: candidates.length > 0 ? candidates[0].el : null,
                    hasForm: true,
                    isStepOneUserOnly: false
                };
            }

            function readStepUsername() {
                try {
                    if (window.__mdjStepUser &&
                        window.__mdjStepUser.host === getHost() &&
                        (Date.now() - window.__mdjStepUser.ts) < MAX_STEP_AGE_MS) {
                        return window.__mdjStepUser.username || '';
                    }
                    if (window.sessionStorage) {
                        var raw = window.sessionStorage.getItem(STEP_KEY);
                        if (raw) {
                            var parsed = JSON.parse(raw);
                            if (parsed && parsed.host === getHost() &&
                                (Date.now() - parsed.ts) < MAX_STEP_AGE_MS) {
                                return parsed.username || '';
                            }
                        }
                    }
                } catch (e) {}
                return '';
            }

            function saveStepUsername(username) {
                var clean = (username || '').trim();
                if (!clean || clean.length > 256) return;
                var record = { host: getHost(), username: clean, ts: Date.now() };
                window.__mdjStepUser = record;
                try {
                    if (window.sessionStorage) {
                        window.sessionStorage.setItem(STEP_KEY, JSON.stringify(record));
                    }
                } catch (e) {}
            }

            function clearStepUsername() {
                window.__mdjStepUser = null;
                try {
                    if (window.sessionStorage) {
                        window.sessionStorage.removeItem(STEP_KEY);
                    }
                } catch (e) {}
            }

            function snapshotCurrentValues() {
                if (window.__mdjAutofilling) return;
                var found = findLoginFields();
                if (found.userInput && (found.userInput.value || '').trim().length > 0) {
                    var uVal = found.userInput.value.trim();
                    saveStepUsername(uVal);
                    window.__mdjDraftUsername = uVal;
                }
                if (found.pwInput && (found.pwInput.value || '').length > 0) {
                    window.__mdjDraftPassword = found.pwInput.value;
                    window.__mdjLastPwEl = found.pwInput;
                    if (!found.userInput) {
                        var stepU = readStepUsername();
                        if (stepU) window.__mdjDraftUsername = stepU;
                    }
                }
            }

            function emitLoginDetected() {
                try {
                    if (typeof MdjPasswordBridge === 'undefined') return;
                    var found = findLoginFields();
                    var sig = location.href + '|' + (!!found.userInput) + '|' + (!!found.pwInput);
                    if (window.__mdjLastDetectSig === sig) return;
                    window.__mdjLastDetectSig = sig;
                    MdjPasswordBridge.onLoginFormDetected(
                        location.href || '',
                        !!(found.userInput || readStepUsername()),
                        !!found.pwInput
                    );
                } catch (e) {}
            }

            function emitSubmittedCredentials() {
                if (window.__mdjAutofilling) return;
                snapshotCurrentValues();
                var found = findLoginFields();
                var pw = '';
                if (found.pwInput && found.pwInput.value) {
                    pw = found.pwInput.value;
                } else if (window.__mdjDraftPassword) {
                    pw = window.__mdjDraftPassword;
                }
                if (!pw || pw.length === 0) return;

                var user = '';
                if (found.userInput && found.userInput.value) {
                    user = found.userInput.value.trim();
                } else if (window.__mdjDraftUsername) {
                    user = window.__mdjDraftUsername.trim();
                } else {
                    user = readStepUsername().trim();
                }

                var dedupKey = getHost() + '|' + user + '|' + pw;
                var now = Date.now();
                if (window.__mdjLastEmitKey === dedupKey &&
                    window.__mdjLastEmitTs && (now - window.__mdjLastEmitTs) < 4000) {
                    return;
                }
                window.__mdjLastEmitKey = dedupKey;
                window.__mdjLastEmitTs = now;
                window.__mdjDraftPassword = '';
                clearStepUsername();

                try {
                    if (typeof MdjPasswordBridge !== 'undefined') {
                        MdjPasswordBridge.onCredentialsSubmitted(
                            location.href || '',
                            user,
                            pw
                        );
                    }
                } catch (e) {}
            }

            if (!window.__mdjPwHooked) {
                window.__mdjPwHooked = true;

                document.addEventListener('input', function(ev) {
                    var target = ev && ev.target;
                    if (!target || target.tagName !== 'INPUT') return;
                    if (window.__mdjAutofilling) return;
                    if (isPasswordInput(target) && target.value) {
                        window.__mdjDraftPassword = target.value;
                        window.__mdjLastPwEl = target;
                    } else if (isUsernameCandidate(target) && target.value && target.value.trim()) {
                        window.__mdjDraftUsername = target.value.trim();
                        saveStepUsername(target.value.trim());
                    }
                    emitLoginDetected();
                }, true);

                document.addEventListener('change', function() {
                    if (!window.__mdjAutofilling) snapshotCurrentValues();
                }, true);

                document.addEventListener('submit', function() {
                    emitSubmittedCredentials();
                }, true);

                document.addEventListener('keydown', function(ev) {
                    if (ev && (ev.key === 'Enter' || ev.keyCode === 13)) {
                        var t = ev.target;
                        if (t && t.tagName === 'INPUT') {
                            snapshotCurrentValues();
                            if (window.__mdjDraftPassword) {
                                setTimeout(emitSubmittedCredentials, 40);
                            }
                        }
                    }
                }, true);

                document.addEventListener('click', function(ev) {
                    var t = ev && ev.target;
                    if (!t || !t.closest) return;
                    var btn = t.closest('button, input[type="submit"], input[type="button"], [role="button"], a[role="button"]');
                    if (!btn) return;
                    snapshotCurrentValues();
                    if (window.__mdjDraftPassword) {
                        var btnType = (btn.getAttribute('type') || '').toLowerCase();
                        var btnMeta = (
                            (btn.innerText || btn.value || '') + ' ' +
                            (btn.getAttribute('aria-label') || '') + ' ' +
                            (btn.name || '') + ' ' + (btn.id || '')
                        ).toLowerCase();
                        if (btnType === 'submit' ||
                            btn.closest('form') ||
                            /(log\s*in|sign\s*in|submit|continue|next|verify|enter|unlock|proceed)/.test(btnMeta)) {
                            setTimeout(emitSubmittedCredentials, 60);
                        }
                    }
                }, true);

                if (typeof window.fetch === 'function' && !window.fetch.__mdjWrapped) {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        var method = (init && init.method ? init.method : 'GET').toUpperCase();
                        if (method !== 'GET' && window.__mdjDraftPassword) {
                            snapshotCurrentValues();
                            emitSubmittedCredentials();
                        }
                        return origFetch.apply(this, arguments);
                    };
                    window.fetch.__mdjWrapped = true;
                }

                if (typeof XMLHttpRequest !== 'undefined' && !XMLHttpRequest.prototype.__mdjWrapped) {
                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method) {
                        this.__mdjMethod = (method || 'GET').toUpperCase();
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        if (this.__mdjMethod && this.__mdjMethod !== 'GET' && window.__mdjDraftPassword) {
                            snapshotCurrentValues();
                            emitSubmittedCredentials();
                        }
                        return origSend.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.__mdjWrapped = true;
                }

                window.addEventListener('pagehide', function() {
                    if (window.__mdjDraftPassword) {
                        emitSubmittedCredentials();
                    }
                }, true);

                var scanTimer = null;
                var observer = new MutationObserver(function() {
                    if (window.__mdjDraftPassword && window.__mdjLastPwEl &&
                        (!document.contains(window.__mdjLastPwEl) || !isElementVisible(window.__mdjLastPwEl))) {
                        emitSubmittedCredentials();
                    }
                    if (scanTimer) clearTimeout(scanTimer);
                    scanTimer = setTimeout(emitLoginDetected, 220);
                });
                if (document.documentElement) {
                    observer.observe(document.documentElement, {
                        childList: true,
                        subtree: true,
                        attributes: true,
                        attributeFilter: ['style', 'class', 'hidden', 'type']
                    });
                }
            }

            window.__mdjLastDetectSig = '';
            emitLoginDetected();
        })();
    """.trimIndent()

    /**
     * Generates an autofill script for the user-selected username & password.
     * - Dispatches React/Vue/Angular compatible input/change/blur events.
     * - NEVER calls form.submit(), requestSubmit(), or clicks Login/Sign In buttons.
     */
    fun buildAutofillScript(username: String, password: String): String {
        val quotedUser = JSONObject.quote(username)
        val quotedPass = JSONObject.quote(password)
        return """
            (function() {
                window.__mdjAutofilling = true;
                try {
                    function collectInputs(root, out) {
                        if (!root || !root.querySelectorAll) return;
                        var nodes = root.querySelectorAll('input');
                        for (var i = 0; i < nodes.length; i++) out.push(nodes[i]);
                        var all = root.querySelectorAll('*');
                        for (var j = 0; j < all.length; j++) {
                            if (all[j].shadowRoot) collectInputs(all[j].shadowRoot, out);
                        }
                    }
                    function isVisible(el) {
                        if (!el || el.disabled) return false;
                        var t = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                        if (t === 'hidden') return false;
                        try {
                            var s = window.getComputedStyle(el);
                            if (s && (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0')) return false;
                            var r = el.getBoundingClientRect();
                            return r.width >= 4 && r.height >= 4;
                        } catch (e) {
                            return el.offsetWidth > 0 && el.offsetHeight > 0;
                        }
                    }
                    function isPw(el) {
                        if (!el || el.tagName !== 'INPUT') return false;
                        var t = (el.getAttribute('type') || el.type || '').toLowerCase();
                        var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                        return t === 'password' || ac === 'current-password' || ac === 'new-password';
                    }
                    function isUserField(el) {
                        if (!el || el.tagName !== 'INPUT' || isPw(el)) return false;
                        var t = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                        if (t !== 'email' && t !== 'text' && t !== 'tel' && t !== 'url' && t !== '') return false;
                        var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                        if (ac === 'one-time-code') return false;
                        var meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + ac).toLowerCase();
                        if (/(captcha|otp|totp|verification.?code|pin.?code|search|query)/.test(meta) &&
                            !/(user|email|mail|login|account)/.test(meta)) return false;
                        return true;
                    }
                    function scoreUser(el, pwIdx, idx) {
                        var sc = 0;
                        var t = (el.getAttribute('type') || el.type || 'text').toLowerCase();
                        var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                        var meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                        if (ac === 'username' || ac === 'email') sc += 20;
                        if (t === 'email') sc += 15;
                        if (/(email|e-mail|user|username|login|account|handle|identifier|userid|signin)/.test(meta)) sc += 12;
                        if (/(phone|mobile|tel|nick|name)/.test(meta)) sc += 5;
                        if (pwIdx >= 0 && idx < pwIdx) sc += 8;
                        return sc;
                    }
                    function setNativeValue(el, val) {
                        if (!el) return false;
                        var descriptor = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                        var setter = descriptor && descriptor.set;
                        try { el.focus(); } catch (e) {}
                        if (setter) {
                            setter.call(el, val);
                        } else {
                            el.value = val;
                        }
                        if (el._valueTracker) {
                            try { el._valueTracker.setValue(''); } catch (e) {}
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        el.dispatchEvent(new Event('blur', { bubbles: true }));
                        return true;
                    }

                    var all = [];
                    collectInputs(document, all);
                    var pwIdx = -1;
                    var pwEl = null;
                    for (var i = 0; i < all.length; i++) {
                        if (isPw(all[i]) && isVisible(all[i])) {
                            pwEl = all[i];
                            pwIdx = i;
                            break;
                        }
                    }

                    var userCandidates = [];
                    var scope = pwEl && pwEl.form ? pwEl.form : document;
                    var scoped = [];
                    collectInputs(scope, scoped);
                    var pwScopedIdx = pwEl ? scoped.indexOf(pwEl) : -1;
                    for (var j = 0; j < scoped.length; j++) {
                        if (isUserField(scoped[j]) && isVisible(scoped[j])) {
                            userCandidates.push({ el: scoped[j], sc: scoreUser(scoped[j], pwScopedIdx, j) });
                        }
                    }
                    if (userCandidates.length === 0 && scope !== document) {
                        for (var k = 0; k < all.length; k++) {
                            if (isUserField(all[k]) && isVisible(all[k])) {
                                userCandidates.push({ el: all[k], sc: scoreUser(all[k], pwIdx, k) });
                            }
                        }
                    }
                    userCandidates.sort(function(a, b) { return b.sc - a.sc; });
                    var userEl = null;
                    if (pwEl) {
                        userEl = userCandidates.length > 0 ? userCandidates[0].el : null;
                    } else if (userCandidates.length > 0 && userCandidates[0].sc >= 12) {
                        userEl = userCandidates[0].el;
                    }

                    var uVal = $quotedUser;
                    var pVal = $quotedPass;
                    var filledUser = false;
                    var filledPw = false;

                    if (userEl && uVal) {
                        filledUser = setNativeValue(userEl, uVal);
                    }
                    if (pwEl && pVal) {
                        filledPw = setNativeValue(pwEl, pVal);
                    }

                    window.__mdjDraftUsername = '';
                    window.__mdjDraftPassword = '';

                    if (filledUser && filledPw) return 'filled_both';
                    if (filledPw) return 'filled_password';
                    if (filledUser) return 'filled_username';
                    return 'no_form';
                } finally {
                    setTimeout(function() { window.__mdjAutofilling = false; }, 350);
                }
            })();
        """.trimIndent()
    }
}
