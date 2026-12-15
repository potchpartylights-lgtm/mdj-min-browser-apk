package com.mdj.minibrowser.domain

/**
 * Generates JavaScript helpers that keep the focused editable field in a WebView scrolled
 * upward above the active soft keyboard (including during typing and viewport resizes) until
 * the keyboard becomes inactive.
 */
object ImeScrollPolicy {

    const val DEFAULT_BOTTOM_MARGIN_DP: Int = 20

    private const val CORE_FUNCTIONS_JS = """
        var isEditable = function(el) {
            if (!el || el.nodeType !== 1) return false;
            var tag = (el.tagName || '').toUpperCase();
            if (tag === 'TEXTAREA' || tag === 'SELECT') {
                return !el.disabled && !el.readOnly;
            }
            if (tag === 'INPUT') {
                var type = (el.getAttribute('type') || 'text').toLowerCase();
                if (type === 'button' || type === 'submit' || type === 'reset' ||
                    type === 'checkbox' || type === 'radio' || type === 'file' ||
                    type === 'image' || type === 'range' || type === 'color' ||
                    type === 'hidden') {
                    return false;
                }
                return !el.disabled && !el.readOnly;
            }
            if (el.isContentEditable) return true;
            if (el.ownerDocument && el.ownerDocument.designMode === 'on') return true;
            return false;
        };

        var resolveDeepActiveContext = function() {
            var doc = document;
            var win = window;
            var offsetY = 0;
            var depth = 0;
            while (doc && depth < 8) {
                depth++;
                var active = doc.activeElement;
                while (active && active.shadowRoot && active.shadowRoot.activeElement) {
                    active = active.shadowRoot.activeElement;
                }
                if (active && (active.tagName || '').toUpperCase() === 'IFRAME') {
                    try {
                        var childDoc = active.contentDocument;
                        var childWin = active.contentWindow;
                        if (childDoc && childWin && childDoc.activeElement) {
                            var frameRect = active.getBoundingClientRect();
                            offsetY += frameRect.top;
                            doc = childDoc;
                            win = childWin;
                            installDocListeners(childDoc, childWin);
                            continue;
                        }
                    } catch (_) {}
                }
                return { el: active, doc: doc, win: win, offsetY: offsetY };
            }
            return { el: null, doc: doc, win: win, offsetY: offsetY };
        };

        var getTargetRect = function(el, doc, win, offsetY) {
            var rect = el.getBoundingClientRect();
            var top = rect.top + offsetY;
            var bottom = rect.bottom + offsetY;
            if (el.isContentEditable) {
                try {
                    var sel = win.getSelection ? win.getSelection() : null;
                    if (sel && sel.rangeCount > 0) {
                        var cr = sel.getRangeAt(0).getBoundingClientRect();
                        if (cr && (cr.height > 0 || cr.width > 0 || cr.top > 0 || cr.bottom > 0)) {
                            var cTop = cr.top + offsetY;
                            var cBottom = cr.bottom + offsetY;
                            if (cBottom >= top && cTop <= bottom) {
                                top = cTop;
                                bottom = cBottom;
                            }
                        }
                    }
                } catch (_) {}
            }
            return { top: top, bottom: bottom };
        };

        var scrollContainerDelta = function(container, deltaY) {
            if (!container || deltaY === 0) return 0;
            var before = container.scrollTop;
            container.scrollTop = before + deltaY;
            return container.scrollTop - before;
        };

        var installDocListeners = function(doc, win) {
            if (!doc || doc.__mdjImeListenersAttached) return;
            doc.__mdjImeListenersAttached = true;
            var schedule = function() {
                if (!window.__mdjImeActive) return;
                window.__mdjEnsureFocusedVisible();
                if (typeof window.requestAnimationFrame === 'function') {
                    window.requestAnimationFrame(function() {
                        if (window.__mdjImeActive) {
                            window.__mdjEnsureFocusedVisible();
                        }
                    });
                }
            };
            doc.addEventListener('focusin', schedule, true);
            doc.addEventListener('input', schedule, true);
            doc.addEventListener('compositionend', schedule, true);
            doc.addEventListener('keyup', schedule, true);
            if (win && !win.__mdjImeResizeAttached) {
                win.__mdjImeResizeAttached = true;
                win.addEventListener('resize', schedule, true);
            }
        };

        window.__mdjEnsureFocusedVisible = function() {
            if (!window.__mdjImeActive) return 'inactive';
            var ctx = resolveDeepActiveContext();
            var el = ctx.el;
            if (!isEditable(el)) return 'no_editable';
            var vh = window.innerHeight || document.documentElement.clientHeight || 0;
            if (vh <= 0) return 'no_viewport';
            var margin = Math.max(16, Number(window.__mdjImeBottomMarginDp) || 20);
            var bottomLimit = Math.max(48, vh - margin);
            var topLimit = 12;
            var movedAny = false;

            var rect = getTargetRect(el, ctx.doc, ctx.win, ctx.offsetY);
            if (rect.bottom > bottomLimit) {
                var parent = el.parentElement;
                while (parent) {
                    if (parent === ctx.doc.documentElement) break;
                    try {
                        var style = ctx.win.getComputedStyle(parent);
                        var ov = style ? (style.overflowY || style.overflow || '') : '';
                        if ((ov === 'auto' || ov === 'scroll' || ov === 'overlay') &&
                            parent.scrollHeight > parent.clientHeight + 1) {
                            var pRect = parent.getBoundingClientRect();
                            var effectiveBottom = Math.min(pRect.bottom + ctx.offsetY - 8, bottomLimit);
                            rect = getTargetRect(el, ctx.doc, ctx.win, ctx.offsetY);
                            if (rect.bottom > effectiveBottom) {
                                var ancestorNeeded = Math.ceil(rect.bottom - effectiveBottom);
                                if (scrollContainerDelta(parent, ancestorNeeded) > 0) {
                                    movedAny = true;
                                }
                            }
                        }
                    } catch (_) {}
                    parent = parent.parentElement;
                }

                if (ctx.doc !== document) {
                    rect = getTargetRect(el, ctx.doc, ctx.win, ctx.offsetY);
                    if (rect.bottom > bottomLimit) {
                        var frameScroller = ctx.doc.scrollingElement || ctx.doc.documentElement || ctx.doc.body;
                        var frameNeeded = Math.ceil(rect.bottom - bottomLimit);
                        if (scrollContainerDelta(frameScroller, frameNeeded) > 0) {
                            movedAny = true;
                        }
                    }
                }

                rect = getTargetRect(el, ctx.doc, ctx.win, ctx.offsetY);
                if (rect.bottom > bottomLimit) {
                    var needed = Math.ceil(rect.bottom - bottomLimit);
                    var scroller = document.scrollingElement || document.documentElement || document.body;
                    if (scrollContainerDelta(scroller, needed) > 0) {
                        movedAny = true;
                    } else if (document.body && scroller !== document.body &&
                        scrollContainerDelta(document.body, needed) > 0) {
                        movedAny = true;
                    } else {
                        try {
                            var beforeWinY = window.scrollY || window.pageYOffset || 0;
                            window.scrollBy(0, needed);
                            var afterWinY = window.scrollY || window.pageYOffset || 0;
                            if (afterWinY !== beforeWinY) {
                                movedAny = true;
                            }
                        } catch (_) {}
                    }
                }

                rect = getTargetRect(el, ctx.doc, ctx.win, ctx.offsetY);
                if (!movedAny && rect.bottom > bottomLimit) {
                    try {
                        el.scrollIntoView({ block: 'center', inline: 'nearest' });
                        movedAny = true;
                    } catch (_) {
                        try {
                            el.scrollIntoView(false);
                            movedAny = true;
                        } catch (__) {}
                    }
                }
            } else if (rect.top < topLimit && rect.bottom < bottomLimit) {
                var upDelta = Math.max(rect.top - topLimit, rect.bottom - bottomLimit);
                if (upDelta < 0) {
                    var root = document.scrollingElement || document.documentElement || document.body;
                    if (scrollContainerDelta(root, Math.floor(upDelta)) < 0) {
                        movedAny = true;
                    }
                }
            }
            return movedAny ? 'scrolled' : 'visible';
        };
    """

    fun buildSetImeActiveJs(
        active: Boolean,
        extraBottomMarginDp: Int = DEFAULT_BOTTOM_MARGIN_DP
    ): String {
        val marginDp = extraBottomMarginDp.coerceAtLeast(16)
        return """
            (function() {
                try {
                    window.__mdjImeActive = ${if (active) "true" else "false"};
                    window.__mdjImeBottomMarginDp = $marginDp;
                    $CORE_FUNCTIONS_JS
                    installDocListeners(document, window);
                    if (window.__mdjImeActive) {
                        var res = window.__mdjEnsureFocusedVisible();
                        if (typeof window.requestAnimationFrame === 'function') {
                            window.requestAnimationFrame(function() {
                                if (window.__mdjImeActive) {
                                    window.__mdjEnsureFocusedVisible();
                                }
                            });
                        }
                        return res;
                    }
                    return 'inactive';
                } catch (e) {
                    return 'error';
                }
            })();
        """.trimIndent()
    }

    fun buildEnsureFocusedVisibleJs(
        extraBottomMarginDp: Int = DEFAULT_BOTTOM_MARGIN_DP
    ): String {
        val marginDp = extraBottomMarginDp.coerceAtLeast(16)
        return """
            (function() {
                try {
                    window.__mdjImeBottomMarginDp = $marginDp;
                    if (typeof window.__mdjEnsureFocusedVisible !== 'function') {
                        $CORE_FUNCTIONS_JS
                        installDocListeners(document, window);
                    }
                    if (!window.__mdjImeActive) return 'inactive';
                    var res = window.__mdjEnsureFocusedVisible();
                    if (typeof window.requestAnimationFrame === 'function') {
                        window.requestAnimationFrame(function() {
                            if (window.__mdjImeActive) {
                                window.__mdjEnsureFocusedVisible();
                            }
                        });
                    }
                    return res;
                } catch (e) {
                    return 'error';
                }
            })();
        """.trimIndent()
    }
}
