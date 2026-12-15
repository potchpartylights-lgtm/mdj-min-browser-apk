package com.mdj.minibrowser.webview

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.MdjBlobDiag
import com.mdj.minibrowser.ui.DownloadRequest
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

object BlobBridgeScript {

    const val CHUNK_SIZE_BYTES: Int = 256 * 1024
    const val DEFAULT_RELAY_KEY: String = "mdj-default-relay"

    val HOOK_JS: String = buildHookJs(DEFAULT_RELAY_KEY)

    fun buildHookJs(relayKey: String = DEFAULT_RELAY_KEY): String {
        val escapedRelayKey = JSONObject.quote(relayKey)
        return """
        (function(RELAY_KEY) {
            if (typeof window === 'undefined') return;
            var proto = (window.location && window.location.protocol) ? String(window.location.protocol).toLowerCase() : '';
            if (proto !== 'http:' && proto !== 'https:' && proto !== 'about:' && proto !== 'blob:') return;
            if (window.__mdjBlobHookInstalled) return;
            window.__mdjBlobHookInstalled = true;

            var MAX_RETAINED_BLOBS = 32;
            var MAX_RETAINED_TOTAL_BYTES = 256 * 1024 * 1024;
            var MAX_PENDING_REVOKES = 64;
            var BLOB_TTL_MS = 60000;
            var REVOKE_DEFER_MS = 15000;

            var retainedBlobs = new Map();
            var pendingBlobMeta = new Map();
            var pendingRevokes = new Map();
            var activeTransfers = new Set();
            var totalRetainedBytes = 0;

            var origCreateObjectURL = (window.URL && URL.createObjectURL) ? URL.createObjectURL.bind(URL) : null;
            var origRevokeObjectURL = (window.URL && URL.revokeObjectURL) ? URL.revokeObjectURL.bind(URL) : null;

            function flushDeferredRevoke(url, callNative) {
                var timerId = pendingRevokes.get(url);
                if (timerId) {
                    clearTimeout(timerId);
                    pendingRevokes.delete(url);
                }
                if (callNative && origRevokeObjectURL) {
                    try { origRevokeObjectURL(url); } catch (_) {}
                }
            }

            function releaseEntry(url, callNativeRevoke) {
                var entry = retainedBlobs.get(url);
                if (entry) {
                    if (entry.timer) clearTimeout(entry.timer);
                    if (entry.revokeTimer) clearTimeout(entry.revokeTimer);
                    retainedBlobs.delete(url);
                    totalRetainedBytes = Math.max(0, totalRetainedBytes - (entry.size || 0));
                }
                if (callNativeRevoke) {
                    flushDeferredRevoke(url, true);
                }
            }

            function evictIfNeeded(incomingSize) {
                while (retainedBlobs.size >= MAX_RETAINED_BLOBS ||
                       (incomingSize > 0 && totalRetainedBytes + incomingSize > MAX_RETAINED_TOTAL_BYTES && retainedBlobs.size > 0)) {
                    var oldestKey = retainedBlobs.keys().next().value;
                    if (!oldestKey) break;
                    if (activeTransfers.has(oldestKey)) {
                        var activeEntry = retainedBlobs.get(oldestKey);
                        retainedBlobs.delete(oldestKey);
                        retainedBlobs.set(oldestKey, activeEntry);
                        if (retainedBlobs.size <= activeTransfers.size) break;
                    } else {
                        var hadDeferredRevoke = pendingRevokes.has(oldestKey) ||
                            !!(retainedBlobs.get(oldestKey) && retainedBlobs.get(oldestKey).revokeTimer);
                        releaseEntry(oldestKey, hadDeferredRevoke);
                    }
                }
            }

            function scheduleRevokeDeferral(url) {
                if (!origRevokeObjectURL || typeof url !== 'string' || url.indexOf('blob:') !== 0) return;
                if (pendingRevokes.has(url)) return;
                while (pendingRevokes.size >= MAX_PENDING_REVOKES) {
                    var oldestRevokeUrl = pendingRevokes.keys().next().value;
                    if (!oldestRevokeUrl || activeTransfers.has(oldestRevokeUrl)) break;
                    flushDeferredRevoke(oldestRevokeUrl, true);
                }
                var t = setTimeout(function() {
                    pendingRevokes.delete(url);
                    if (activeTransfers.has(url)) return;
                    if (origRevokeObjectURL) {
                        try { origRevokeObjectURL(url); } catch (_) {}
                    }
                    releaseEntry(url, false);
                }, REVOKE_DEFER_MS);
                pendingRevokes.set(url, t);
            }

            if (origCreateObjectURL && typeof URL !== 'undefined') {
                var wrappedCreate = function(obj) {
                    var url = origCreateObjectURL(obj);
                    try {
                        if (url && typeof url === 'string' && url.indexOf('blob:') === 0 &&
                            typeof Blob !== 'undefined' && obj instanceof Blob) {
                            var size = typeof obj.size === 'number' ? obj.size : 0;
                            if (size <= MAX_RETAINED_TOTAL_BYTES) {
                                evictIfNeeded(size);
                                var fileName = (typeof File !== 'undefined' && obj instanceof File && obj.name) ? obj.name : '';
                                var timer = setTimeout(function() {
                                    if (!activeTransfers.has(url)) {
                                        var shouldRevoke = pendingRevokes.has(url);
                                        releaseEntry(url, shouldRevoke);
                                    }
                                }, BLOB_TTL_MS);
                                retainedBlobs.set(url, {
                                    blob: obj,
                                    size: size,
                                    mime: obj.type || '',
                                    fileName: fileName,
                                    createdAt: Date.now(),
                                    timer: timer,
                                    revokeTimer: null
                                });
                                totalRetainedBytes += size;
                            }
                        }
                    } catch (_) {}
                    return url;
                };
                URL.createObjectURL = wrappedCreate;
                if (window.webkitURL && window.webkitURL !== URL && !window.webkitURL.createObjectURL) {
                    try { window.webkitURL.createObjectURL = wrappedCreate; } catch (_) {}
                }
            }

            if (origRevokeObjectURL && typeof URL !== 'undefined') {
                var wrappedRevoke = function(url) {
                    try {
                        if (typeof url === 'string' && url.indexOf('blob:') === 0) {
                            var entry = retainedBlobs.get(url);
                            if (entry) {
                                if (!entry.revokeTimer) {
                                    entry.revokeTimer = setTimeout(function() {
                                        entry.revokeTimer = null;
                                        if (!activeTransfers.has(url)) {
                                            flushDeferredRevoke(url, true);
                                            releaseEntry(url, false);
                                        }
                                    }, REVOKE_DEFER_MS);
                                }
                            }
                            // Defer revocation for ALL blob: URLs (including Web Workers & pre-hook blobs)
                            scheduleRevokeDeferral(url);
                            return;
                        }
                    } catch (_) {}
                    return origRevokeObjectURL(url);
                };
                URL.revokeObjectURL = wrappedRevoke;
                if (window.webkitURL && window.webkitURL !== URL && !window.webkitURL.revokeObjectURL) {
                    try { window.webkitURL.revokeObjectURL = wrappedRevoke; } catch (_) {}
                }
            }

            function captureAnchorMeta(anchor) {
                try {
                    if (!anchor || typeof anchor.getAttribute !== 'function') return;
                    var href = anchor.href || anchor.getAttribute('href') || '';
                    if (!href) return;
                    if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
                        var dlName = anchor.getAttribute('download');
                        if (dlName === null || dlName === undefined) {
                            dlName = anchor.download || '';
                        }
                        pendingBlobMeta.set(href, {
                            fileName: String(dlName || '').trim(),
                            mimeType: String(anchor.type || '').trim(),
                            ts: Date.now()
                        });
                        setTimeout(function() {
                            var cur = pendingBlobMeta.get(href);
                            if (cur && (Date.now() - cur.ts >= BLOB_TTL_MS) && !activeTransfers.has(href)) {
                                pendingBlobMeta.delete(href);
                            }
                        }, BLOB_TTL_MS + 1000);
                    }
                } catch (_) {}
            }

            if (typeof HTMLAnchorElement !== 'undefined' && HTMLAnchorElement.prototype) {
                if (HTMLAnchorElement.prototype.click) {
                    var origAnchorClick = HTMLAnchorElement.prototype.click;
                    HTMLAnchorElement.prototype.click = function() {
                        captureAnchorMeta(this);
                        return origAnchorClick.apply(this, arguments);
                    };
                }
                if (HTMLAnchorElement.prototype.dispatchEvent) {
                    var origAnchorDispatch = HTMLAnchorElement.prototype.dispatchEvent;
                    HTMLAnchorElement.prototype.dispatchEvent = function(ev) {
                        try {
                            if (ev && ev.type === 'click') {
                                captureAnchorMeta(this);
                            }
                        } catch (_) {}
                        return origAnchorDispatch.apply(this, arguments);
                    };
                }
            }

            function onGlobalClickCapture(ev) {
                try {
                    var el = ev && ev.target;
                    if (el && el.nodeType === 3) el = el.parentElement;
                    var anchor = (el && typeof el.closest === 'function') ? el.closest('a[href]') : null;
                    if (!anchor) {
                        while (el && (!el.tagName || String(el.tagName).toUpperCase() !== 'A')) {
                            el = el.parentElement;
                        }
                        anchor = el;
                    }
                    if (anchor) captureAnchorMeta(anchor);
                } catch (_) {}
            }
            window.addEventListener('click', onGlobalClickCapture, true);
            if (typeof document !== 'undefined' && document && typeof document.addEventListener === 'function') {
                document.addEventListener('click', onGlobalClickCapture, true);
            }

            function lookupLocalBlobMeta(url) {
                var meta = pendingBlobMeta.get(url);
                if (meta && meta.fileName) return meta;
                try {
                    if (typeof document !== 'undefined' && document && typeof document.querySelectorAll === 'function') {
                        var anchors = document.querySelectorAll('a[href]');
                        for (var i = 0; i < anchors.length; i++) {
                            if (anchors[i].href === url || anchors[i].getAttribute('href') === url) {
                                captureAnchorMeta(anchors[i]);
                                break;
                            }
                        }
                    }
                } catch (_) {}
                meta = pendingBlobMeta.get(url);
                if (meta && meta.fileName) return meta;
                var cached = retainedBlobs.get(url);
                if (cached && cached.fileName) {
                    return { fileName: cached.fileName, mimeType: cached.mime || '', ts: Date.now() };
                }
                return meta || null;
            }

            function collectDescendantFrames(rootWin) {
                var result = [];
                var queue = [];
                var visited = new Set();
                try { visited.add(rootWin); } catch (_) {}
                try {
                    if (rootWin.frames && rootWin.frames.length) {
                        for (var i = 0; i < rootWin.frames.length; i++) {
                            queue.push(rootWin.frames[i]);
                        }
                    }
                } catch (_) {}
                while (queue.length > 0 && result.length < 32) {
                    var f = queue.shift();
                    if (!f || visited.has(f)) continue;
                    visited.add(f);
                    result.push(f);
                    try {
                        if (f.frames && f.frames.length) {
                            for (var j = 0; j < f.frames.length; j++) {
                                queue.push(f.frames[j]);
                            }
                        }
                    } catch (_) {}
                }
                return result;
            }

            window.__mdjLookupBlobMeta = function(url) {
                var local = lookupLocalBlobMeta(url);
                if (local && local.fileName) return local;
                var frames = collectDescendantFrames(window);
                for (var i = 0; i < frames.length; i++) {
                    try {
                        if (typeof frames[i].__mdjLookupLocalBlobMeta === 'function') {
                            var sub = frames[i].__mdjLookupLocalBlobMeta(url);
                            if (sub && sub.fileName) return sub;
                        }
                        var frameDoc = frames[i].document;
                        if (!frameDoc) continue;
                        var frameAnchors = frameDoc.querySelectorAll('a[href]');
                        for (var j = 0; j < frameAnchors.length; j++) {
                            var a = frameAnchors[j];
                            if (a.href === url || a.getAttribute('href') === url) {
                                var dl = a.getAttribute('download') || a.download || '';
                                if (dl) {
                                    return { fileName: String(dl).trim(), mimeType: String(a.type || '').trim(), ts: Date.now() };
                                }
                            }
                        }
                    } catch (_) {}
                }
                return local || null;
            };
            window.__mdjLookupLocalBlobMeta = lookupLocalBlobMeta;

            window.__mdjBlobDiagMeta = function() {
                var frames = collectDescendantFrames(window);
                return {
                    hookInstalled: !!window.__mdjBlobHookInstalled,
                    retainedCount: retainedBlobs.size,
                    pendingMetaCount: pendingBlobMeta.size,
                    pendingRevokeCount: pendingRevokes.size,
                    frameCount: frames.length,
                    hasBridge: (typeof MdjBlobBridge !== 'undefined'),
                    hasBegin: (typeof MdjBlobBridge !== 'undefined' && typeof MdjBlobBridge.beginBlobTransfer === 'function')
                };
            };

            function fetchLocalViaFetchOrXhr(url) {
                function fetchViaXhr(fetchErrReason) {
                    return new Promise(function(resolve, reject) {
                        try {
                            var xhr = new XMLHttpRequest();
                            xhr.open('GET', url, true);
                            xhr.responseType = 'blob';
                            xhr.onload = function() {
                                if ((xhr.status === 200 || xhr.status === 0) && xhr.response) {
                                    resolve({
                                        blob: xhr.response,
                                        fileName: '',
                                        fromCache: false,
                                        acquirePath: 'xhr',
                                        fetchErrReason: fetchErrReason || ''
                                    });
                                } else {
                                    reject(new Error('Unable to fetch blob download from page (HTTP ' + xhr.status + '; fetchErr=' + (fetchErrReason || 'none') + ')'));
                                }
                            };
                            xhr.onerror = function() {
                                reject(new Error('Unable to fetch blob download from page (xhr_onerror; status=' + xhr.status + '; fetchErr=' + (fetchErrReason || 'none') + ')'));
                            };
                            xhr.send();
                        } catch (e) {
                            reject(new Error('Unable to fetch blob download from page (xhr_throw=' + (e && e.message ? e.message : 'err') + '; fetchErr=' + (fetchErrReason || 'none') + ')'));
                        }
                    });
                }

                if (typeof fetch === 'function') {
                    return fetch(url)
                        .then(function(resp) {
                            if (!resp || !resp.ok) {
                                throw new Error('HTTP ' + (resp ? resp.status : 'error'));
                            }
                            return resp.blob();
                        })
                        .then(function(b) {
                            return { blob: b, fileName: '', fromCache: false, acquirePath: 'fetch' };
                        })
                        .catch(function(fetchErr) {
                            var reason = (fetchErr && (fetchErr.name || fetchErr.message))
                                ? ((fetchErr.name || '') + ':' + (fetchErr.message || ''))
                                : 'fetch_rejected';
                            return fetchViaXhr(reason);
                        });
                }
                return fetchViaXhr('fetch_unavailable');
            }

            function acquireFromSameOriginFrames(url) {
                var frames = collectDescendantFrames(window);
                for (var i = 0; i < frames.length; i++) {
                    try {
                        var fn = frames[i].__mdjAcquireLocalCached;
                        if (typeof fn === 'function') {
                            var hit = fn(url);
                            if (hit && hit.blob) {
                                hit.acquirePath = 'same_origin_iframe_cache';
                                return hit;
                            }
                        }
                    } catch (_) {}
                }
                return null;
            }

            function queryChildFramesViaMessageChannel(url) {
                var frames = collectDescendantFrames(window);
                if (!frames.length || typeof MessageChannel === 'undefined') {
                    return Promise.reject(new Error('No child frames available'));
                }
                return new Promise(function(resolve, reject) {
                    var settled = false;
                    var pending = frames.length;
                    var timeoutId = setTimeout(function() {
                        if (!settled) {
                            settled = true;
                            reject(new Error('Timed out waiting for iframe blob response'));
                        }
                    }, 1500);

                    function markOneDone() {
                        pending -= 1;
                        if (pending <= 0 && !settled) {
                            settled = true;
                            clearTimeout(timeoutId);
                            reject(new Error('Blob not found in any child frame'));
                        }
                    }

                    for (var i = 0; i < frames.length; i++) {
                        (function(frameWin) {
                            try {
                                var ch = new MessageChannel();
                                var parts = [];
                                var streamMeta = null;
                                var responded = false;
                                ch.port1.onmessage = function(ev) {
                                    var d = ev && ev.data;
                                    if (!d) return;
                                    if (!responded && d.ok === false) {
                                        responded = true;
                                        try { ch.port1.close(); } catch (_) {}
                                        markOneDone();
                                        return;
                                    }
                                    if (d.ok === true && !d.streamed && d.blob) {
                                        if (!settled) {
                                            settled = true;
                                            clearTimeout(timeoutId);
                                            try { ch.port1.close(); } catch (_) {}
                                            resolve({
                                                blob: d.blob,
                                                fileName: d.fileName || '',
                                                mimeType: d.mimeType || '',
                                                fromCache: true,
                                                acquirePath: d.acquirePath || 'iframe_channel_blob'
                                            });
                                        }
                                        return;
                                    }
                                    if (d.ok === true && d.streamed) {
                                        streamMeta = d;
                                        return;
                                    }
                                    if (typeof d.chunkSeq === 'number' && d.buffer) {
                                        parts[d.chunkSeq] = d.buffer;
                                        return;
                                    }
                                    if (d.done && streamMeta) {
                                        if (!settled) {
                                            settled = true;
                                            clearTimeout(timeoutId);
                                            try { ch.port1.close(); } catch (_) {}
                                            var reassembled = new Blob(parts, { type: streamMeta.mimeType || '' });
                                            resolve({
                                                blob: reassembled,
                                                fileName: streamMeta.fileName || '',
                                                mimeType: streamMeta.mimeType || '',
                                                fromCache: true,
                                                acquirePath: 'iframe_channel_stream'
                                            });
                                        }
                                    }
                                };
                                frameWin.postMessage({
                                    mdjType: 'MDJ_BLOB_QUERY',
                                    relayKey: RELAY_KEY,
                                    blobUrl: url
                                }, '*', [ch.port2]);
                            } catch (_) {
                                markOneDone();
                            }
                        })(frames[i]);
                    }
                });
            }

            window.__mdjAcquireLocalCached = function(url) {
                var cached = retainedBlobs.get(url);
                if (!cached || !cached.blob) return null;
                activeTransfers.add(url);
                var meta = lookupLocalBlobMeta(url);
                return {
                    blob: cached.blob,
                    fileName: (meta && meta.fileName) ? meta.fileName : (cached.fileName || ''),
                    mimeType: (meta && meta.mimeType) ? meta.mimeType : (cached.mime || cached.blob.type || ''),
                    fromCache: true,
                    acquirePath: 'cache'
                };
            };

            function readBlobSliceBuffer(slice) {
                if (typeof slice.arrayBuffer === 'function') return slice.arrayBuffer();
                return new Promise(function(resolve, reject) {
                    var r = new FileReader();
                    r.onload = function() { resolve(r.result); };
                    r.onerror = function() { reject(new Error('FileReader slice failed')); };
                    r.readAsArrayBuffer(slice);
                });
            }

            window.addEventListener('message', function(ev) {
                try {
                    if (!ev || !ev.data || ev.data.relayKey !== RELAY_KEY) return;
                    var origin = String(ev.origin || '');
                    if (origin.indexOf('https://') !== 0 && origin.indexOf('http://') !== 0) return;
                    var data = ev.data;
                    if (data.mdjType === 'MDJ_BLOB_CLEANUP') {
                        if (typeof data.blobUrl === 'string') {
                            activeTransfers.delete(data.blobUrl);
                            pendingBlobMeta.delete(data.blobUrl);
                            releaseEntry(data.blobUrl, true);
                        }
                        return;
                    }
                    if (data.mdjType !== 'MDJ_BLOB_QUERY' || typeof data.blobUrl !== 'string' || !ev.ports || !ev.ports[0]) {
                        return;
                    }
                    var url = data.blobUrl;
                    if (url.indexOf('blob:') !== 0) return;
                    var replyPort = ev.ports[0];

                    var hit = window.__mdjAcquireLocalCached(url);
                    var myOrigin = (window.location && window.location.origin) ? String(window.location.origin) : '';
                    var matchesFrameOrigin = myOrigin && myOrigin !== 'null' && url.indexOf('blob:' + myOrigin + '/') === 0;

                    var localPromise;
                    if (hit && hit.blob) {
                        localPromise = Promise.resolve(hit);
                    } else if (matchesFrameOrigin) {
                        activeTransfers.add(url);
                        var meta = lookupLocalBlobMeta(url);
                        localPromise = fetchLocalViaFetchOrXhr(url).then(function(res) {
                            res.fileName = (meta && meta.fileName) ? meta.fileName : (res.fileName || '');
                            res.mimeType = (meta && meta.mimeType) ? meta.mimeType : (res.blob ? (res.blob.type || '') : '');
                            res.acquirePath = 'iframe_' + (res.acquirePath || 'fetch');
                            return res;
                        });
                    } else {
                        replyPort.postMessage({ ok: false });
                        return;
                    }

                    localPromise.then(function(res) {
                        var b = res.blob;
                        if (!b) {
                            replyPort.postMessage({ ok: false });
                            return;
                        }
                        try {
                            replyPort.postMessage({
                                ok: true,
                                streamed: false,
                                blob: b,
                                fileName: res.fileName || '',
                                mimeType: res.mimeType || b.type || '',
                                acquirePath: res.acquirePath || 'iframe_cache'
                            });
                        } catch (_) {
                            // Fallback if Blob structured clone fails across frame boundaries
                            var total = typeof b.size === 'number' ? b.size : 0;
                            replyPort.postMessage({
                                ok: true,
                                streamed: true,
                                totalBytes: total,
                                fileName: res.fileName || '',
                                mimeType: res.mimeType || b.type || '',
                                acquirePath: 'iframe_channel_stream'
                            });
                            var STEP = 256 * 1024;
                            var offset = 0;
                            var seq = 0;
                            function pumpPort() {
                                if (offset >= total) {
                                    replyPort.postMessage({ done: true });
                                    return Promise.resolve();
                                }
                                var end = Math.min(offset + STEP, total);
                                return readBlobSliceBuffer(b.slice(offset, end)).then(function(buf) {
                                    replyPort.postMessage({ chunkSeq: seq, buffer: buf }, [buf]);
                                    offset = end;
                                    seq += 1;
                                    return pumpPort();
                                });
                            }
                            return pumpPort();
                        }
                    }).catch(function() {
                        try { replyPort.postMessage({ ok: false }); } catch (_) {}
                    });
                } catch (_) {}
            });

            window.__mdjAcquireBlob = function(url) {
                var cached = retainedBlobs.get(url);
                if (cached && cached.blob) {
                    return Promise.resolve({
                        blob: cached.blob,
                        fileName: cached.fileName || '',
                        mimeType: cached.mime || cached.blob.type || '',
                        fromCache: true,
                        acquirePath: 'cache'
                    });
                }

                var sameOriginHit = acquireFromSameOriginFrames(url);
                if (sameOriginHit && sameOriginHit.blob) {
                    return Promise.resolve(sameOriginHit);
                }

                var frames = collectDescendantFrames(window);
                var topOrigin = (window.location && window.location.origin) ? String(window.location.origin) : '';
                var matchesTopOrigin = topOrigin && topOrigin !== 'null' && url.indexOf('blob:' + topOrigin + '/') === 0;

                if (frames.length > 0 && !matchesTopOrigin) {
                    return queryChildFramesViaMessageChannel(url).catch(function() {
                        return fetchLocalViaFetchOrXhr(url);
                    });
                }

                return fetchLocalViaFetchOrXhr(url).catch(function(topErr) {
                    if (frames.length > 0) {
                        return queryChildFramesViaMessageChannel(url).catch(function() {
                            throw topErr;
                        });
                    }
                    throw topErr;
                });
            };

            window.__mdjMarkBlobActive = function(url) {
                activeTransfers.add(url);
            };

            window.__mdjFinishBlobCleanup = function(url) {
                activeTransfers.delete(url);
                pendingBlobMeta.delete(url);
                releaseEntry(url, true);
                var frames = collectDescendantFrames(window);
                for (var i = 0; i < frames.length; i++) {
                    try {
                        frames[i].postMessage({
                            mdjType: 'MDJ_BLOB_CLEANUP',
                            relayKey: RELAY_KEY,
                            blobUrl: url
                        }, '*');
                    } catch (_) {}
                }
            };
        })($escapedRelayKey);
        """.trimIndent()
    }

    fun buildChunkedTransferScript(
        token: String,
        blobUrl: String,
        dispositionName: String,
        mimeType: String,
        diagTraceId: String = "",
        relayKey: String = DEFAULT_RELAY_KEY
    ): String {
        val hookScript = buildHookJs(relayKey)
        val escapedToken = JSONObject.quote(token)
        val escapedUrl = JSONObject.quote(blobUrl)
        val escapedDispName = JSONObject.quote(dispositionName)
        val escapedMime = JSONObject.quote(mimeType)
        val escapedTrace = JSONObject.quote(diagTraceId)
        return """
            $hookScript
            (function(token, blobUrl, dispositionName, hintMime, diagTraceId) {
                var CHUNK_SIZE = $CHUNK_SIZE_BYTES;
                var transferId = '';
                var resolvedName = dispositionName || '';
                var resolvedMime = hintMime || '';

                function diag(stageNum, stageName, detail) {
                    try {
                        if (typeof MdjBlobBridge !== 'undefined' && typeof MdjBlobBridge.logBlobStage === 'function') {
                            MdjBlobBridge.logBlobStage(token, diagTraceId, stageNum, stageName, String(detail || ''));
                        }
                    } catch (_) {}
                }

                function cleanup() {
                    try {
                        if (typeof window.__mdjFinishBlobCleanup === 'function') {
                            window.__mdjFinishBlobCleanup(blobUrl);
                        }
                    } catch (_) {}
                }

                function reportFailure(err) {
                    var msg = (err && err.message) ? String(err.message) : 'Unable to fetch blob download from page';
                    diag(3, 'JS_TRANSFER_FAIL', 'transferId=' + (transferId || '-') + ' name=' + resolvedName + ' mime=' + resolvedMime + ' msg=' + msg);
                    try {
                        if (transferId) {
                            MdjBlobBridge.failBlobTransfer(token, transferId, msg);
                        } else {
                            MdjBlobBridge.onBlobError(token, blobUrl, resolvedName, resolvedMime, msg);
                        }
                    } catch (bridgeErr) {
                        diag(4, 'JS_BRIDGE_ERR_CALLBACK_FAIL', (bridgeErr && bridgeErr.message) ? bridgeErr.message : 'err');
                    }
                    cleanup();
                }

                function readSliceAsArrayBuffer(blobSlice) {
                    if (typeof blobSlice.arrayBuffer === 'function') {
                        return blobSlice.arrayBuffer();
                    }
                    return new Promise(function(resolve, reject) {
                        try {
                            var reader = new FileReader();
                            reader.onload = function() { resolve(reader.result); };
                            reader.onerror = function() { reject(new Error('Failed reading blob download chunk')); };
                            reader.readAsArrayBuffer(blobSlice);
                        } catch (e) {
                            reject(e);
                        }
                    });
                }

                function arrayBufferToBase64(buffer) {
                    var bytes = new Uint8Array(buffer);
                    var len = bytes.byteLength;
                    if (len === 0) return '';
                    var parts = [];
                    var STEP = 8192;
                    for (var i = 0; i < len; i += STEP) {
                        var sub = bytes.subarray(i, Math.min(i + STEP, len));
                        parts.push(String.fromCharCode.apply(null, sub));
                    }
                    return btoa(parts.join(''));
                }

                try {
                    var diagMeta = (typeof window.__mdjBlobDiagMeta === 'function') ? window.__mdjBlobDiagMeta() : {};
                    diag(4, 'JS_BRIDGE_CHECK', 'hasBridge=' + !!diagMeta.hasBridge + ' hasBegin=' + !!diagMeta.hasBegin + ' retained=' + (diagMeta.retainedCount || 0) + ' pendingMeta=' + (diagMeta.pendingMetaCount || 0) + ' pendingRevokes=' + (diagMeta.pendingRevokeCount || 0) + ' frames=' + (diagMeta.frameCount || 0));

                    if (typeof window.__mdjMarkBlobActive === 'function') {
                        window.__mdjMarkBlobActive(blobUrl);
                    }
                    var meta = (typeof window.__mdjLookupBlobMeta === 'function')
                        ? window.__mdjLookupBlobMeta(blobUrl)
                        : null;
                    if (!resolvedName && meta && meta.fileName) {
                        resolvedName = meta.fileName;
                    }
                    if (!resolvedMime && meta && meta.mimeType) {
                        resolvedMime = meta.mimeType;
                    }
                    diag(3, 'JS_META_LOOKUP', 'dispName=' + (dispositionName || '') + ' metaName=' + (meta && meta.fileName ? meta.fileName : '') + ' resolvedName=' + resolvedName + ' resolvedMime=' + resolvedMime);

                    window.__mdjAcquireBlob(blobUrl).then(function(acquired) {
                        var blob = acquired && acquired.blob;
                        if (!blob) {
                            throw new Error('Empty blob download');
                        }
                        if (!resolvedName && acquired.fileName) {
                            resolvedName = acquired.fileName;
                        }
                        if (!resolvedName && typeof File !== 'undefined' && blob instanceof File && blob.name) {
                            resolvedName = blob.name;
                        }
                        if (!resolvedMime && acquired.mimeType) {
                            resolvedMime = acquired.mimeType;
                        }
                        if (blob.type) {
                            resolvedMime = blob.type;
                        }
                        var totalSize = typeof blob.size === 'number' ? blob.size : -1;
                        diag(3, 'JS_ACQUIRED_BLOB', 'path=' + (acquired.acquirePath || '?') + ' fromCache=' + !!acquired.fromCache + ' size=' + totalSize + ' mime=' + resolvedMime + ' name=' + resolvedName + ' fetchErr=' + (acquired.fetchErrReason || 'none'));
                        transferId = MdjBlobBridge.beginBlobTransfer(
                            token,
                            blobUrl,
                            resolvedName,
                            resolvedMime,
                            totalSize,
                            diagTraceId
                        );
                        diag(5, 'JS_BEGIN_RESULT', 'transferId=' + (transferId || '<empty>'));
                        if (!transferId) {
                            throw new Error('Unable to start blob download transfer');
                        }

                        var offset = 0;
                        var seq = 0;

                        function pumpNextChunk() {
                            if (offset >= totalSize) {
                                var ok = MdjBlobBridge.finishBlobTransfer(token, transferId, totalSize);
                                diag(6, 'JS_FINISH_RESULT', 'transferId=' + transferId + ' chunks=' + seq + ' ok=' + ok);
                                if (!ok) {
                                    throw new Error('Blob download could not be finalized');
                                }
                                cleanup();
                                return Promise.resolve();
                            }
                            var end = Math.min(offset + CHUNK_SIZE, totalSize);
                            var slice = blob.slice(offset, end);
                            return readSliceAsArrayBuffer(slice).then(function(buffer) {
                                var b64 = arrayBufferToBase64(buffer);
                                var accepted = MdjBlobBridge.appendBlobChunk(token, transferId, seq, b64);
                                if (!accepted) {
                                    diag(6, 'JS_CHUNK_REJECTED', 'transferId=' + transferId + ' seq=' + seq + ' offset=' + offset);
                                    cleanup();
                                    return;
                                }
                                offset = end;
                                seq += 1;
                                return pumpNextChunk();
                            });
                        }

                        return pumpNextChunk();
                    }).catch(reportFailure);
                } catch (outerErr) {
                    reportFailure(outerErr);
                }
            })($escapedToken, $escapedUrl, $escapedDispName, $escapedMime, $escapedTrace);
        """.trimIndent()
    }
}

class SecureBlobBridgeInterface(
    private val appContext: Context,
    private val tabId: String,
    private val bridgeToken: String,
    private val currentPageUrlProvider: () -> String?,
    private val onDownloadReady: (DownloadRequest) -> Unit,
    private val onBlobErrorCallback: (fileName: String, mimeType: String, message: String, blobUrl: String) -> Unit,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {
    private val stagingStore = BlobDownloadStagingStore.getInstance(appContext)

    private fun isTokenValid(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            bridgeToken.toByteArray(StandardCharsets.UTF_8),
            token.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun isAuthorizedContext(token: String?, blobUrl: String? = null, caller: String = ""): Boolean {
        val tokenValid = isTokenValid(token)
        val pageUrl = currentPageUrlProvider()
        val pageAllowed = BrowserUrlUtils.isAllowedWebUrl(pageUrl)
        val urlSchemeOk = if (blobUrl != null) {
            val trimmed = blobUrl.trim()
            val lower = trimmed.lowercase()
            trimmed.length <= MAX_BLOB_URL_LEN &&
                (lower.startsWith("blob:") || lower.startsWith("data:"))
        } else {
            true
        }
        val ok = tokenValid && pageAllowed && urlSchemeOk
        if (!ok) {
            MdjBlobDiag.warn(
                5,
                "BRIDGE_AUTH_REJECT",
                null,
                null,
                tabId,
                "caller=$caller tokenValid=$tokenValid pageAllowed=$pageAllowed page=${MdjBlobDiag.describeUrl(pageUrl)} urlSchemeOk=$urlSchemeOk blob=${MdjBlobDiag.describeUrl(blobUrl)}"
            )
        }
        return ok
    }

    @JavascriptInterface
    fun logBlobStage(
        token: String?,
        diagTraceId: String?,
        stageNum: Int,
        stageName: String?,
        detail: String?
    ) {
        if (!isAuthorizedContext(token, null, "logBlobStage")) return
        val safeStage = stageName?.replace(Regex("[^A-Za-z0-9_.-]"), "_")?.take(48).orEmpty().ifBlank { "JS_STAGE" }
        MdjBlobDiag.stage(
            stageNum = stageNum.coerceIn(1, 9),
            stageName = safeStage,
            traceId = diagTraceId,
            transferId = null,
            tabId = tabId,
            detail = detail.orEmpty()
        )
    }

    @JavascriptInterface
    fun beginBlobTransfer(
        token: String?,
        blobUrl: String?,
        fileName: String?,
        mimeType: String?,
        totalBytes: Double
    ): String {
        return beginBlobTransfer(token, blobUrl, fileName, mimeType, totalBytes, "")
    }

    @JavascriptInterface
    fun beginBlobTransfer(
        token: String?,
        blobUrl: String?,
        fileName: String?,
        mimeType: String?,
        totalBytes: Double,
        diagTraceId: String?
    ): String {
        val cleanUrl = blobUrl?.trim().orEmpty()
        val trace = diagTraceId?.trim().orEmpty().ifBlank { MdjBlobDiag.newTraceId() }
        if (!isAuthorizedContext(token, cleanUrl, "beginBlobTransfer")) return ""

        val resolvedName = BrowserDownloadHelper.resolveDownloadFileName(
            url = cleanUrl,
            contentDisposition = null,
            mimeType = mimeType,
            explicitFileName = fileName
        )
        val resolvedMime = BrowserDownloadHelper.resolveEffectiveMimeType(resolvedName, mimeType)
        val normalizedTotal = if (totalBytes.isNaN() || totalBytes < 0.0) -1L else totalBytes.toLong()

        val transferId = stagingStore.beginTransfer(
            tabId = tabId,
            blobUrl = cleanUrl,
            fileName = resolvedName,
            mimeType = resolvedMime,
            totalBytes = normalizedTotal,
            traceId = trace
        )
        if (transferId == null) {
            MdjBlobDiag.error(
                5,
                "BRIDGE_BEGIN_FAILED",
                trace,
                null,
                tabId,
                "name=$resolvedName mime=$resolvedMime total=$normalizedTotal url=${MdjBlobDiag.describeUrl(cleanUrl)}"
            )
            return ""
        }

        val pageReferer = currentPageUrlProvider().orEmpty()
        MdjBlobDiag.stage(
            5,
            "BRIDGE_BEGIN_OK",
            trace,
            transferId,
            tabId,
            "name=$resolvedName mime=$resolvedMime total=$normalizedTotal referer=${MdjBlobDiag.describeUrl(pageReferer)}"
        )
        mainHandler.post {
            onDownloadReady(
                DownloadRequest(
                    url = cleanUrl,
                    userAgent = "",
                    contentDisposition = "",
                    mimeType = resolvedMime,
                    fileName = resolvedName,
                    refererUrl = pageReferer,
                    blobTransferId = transferId,
                    diagTraceId = trace
                )
            )
        }
        return transferId
    }

    @JavascriptInterface
    fun appendBlobChunk(
        token: String?,
        transferId: String?,
        seq: Int,
        base64Chunk: String?
    ): Boolean {
        if (!isAuthorizedContext(token, null, "appendBlobChunk")) return false
        val cleanId = transferId?.trim().takeIf { !it.isNullOrBlank() } ?: return false
        val payload = base64Chunk ?: return false
        val ok = stagingStore.appendChunk(
            transferId = cleanId,
            tabId = tabId,
            seq = seq,
            base64Chunk = payload
        )
        if (!ok || seq == 0 || seq % 4 == 0) {
            MdjBlobDiag.stage(
                6,
                if (ok) "BRIDGE_CHUNK_OK" else "BRIDGE_CHUNK_FAIL",
                null,
                cleanId,
                tabId,
                "seq=$seq b64Len=${payload.length} accepted=$ok"
            )
        }
        return ok
    }

    @JavascriptInterface
    fun finishBlobTransfer(
        token: String?,
        transferId: String?,
        expectedBytes: Double
    ): Boolean {
        if (!isAuthorizedContext(token, null, "finishBlobTransfer")) return false
        val cleanId = transferId?.trim().takeIf { !it.isNullOrBlank() } ?: return false
        val normalizedExpected = if (expectedBytes.isNaN() || expectedBytes < 0.0) -1L else expectedBytes.toLong()
        val ok = stagingStore.finishTransfer(
            transferId = cleanId,
            tabId = tabId,
            expectedBytes = normalizedExpected
        )
        MdjBlobDiag.stage(
            6,
            if (ok) "BRIDGE_FINISH_OK" else "BRIDGE_FINISH_FAIL",
            null,
            cleanId,
            tabId,
            "expectedBytes=$normalizedExpected ok=$ok"
        )
        return ok
    }

    @JavascriptInterface
    fun failBlobTransfer(
        token: String?,
        transferId: String?,
        message: String?
    ) {
        if (!isAuthorizedContext(token, null, "failBlobTransfer")) return
        val cleanId = transferId?.trim().takeIf { !it.isNullOrBlank() } ?: return
        val cleanMsg = sanitizeErrorMessage(message)
        MdjBlobDiag.error(6, "BRIDGE_FAIL_TRANSFER", null, cleanId, tabId, "msg=$cleanMsg")
        stagingStore.failTransfer(
            transferId = cleanId,
            tabId = tabId,
            errorMessage = cleanMsg
        )
    }

    @JavascriptInterface
    fun onBlobError(
        token: String?,
        blobUrl: String?,
        fileName: String?,
        mimeType: String?,
        message: String?
    ) {
        if (!isAuthorizedContext(token, null, "onBlobError")) return
        val cleanUrl = blobUrl?.trim().orEmpty()
        val resolvedName = BrowserDownloadHelper.resolveDownloadFileName(
            url = cleanUrl.ifBlank { "blob:download" },
            contentDisposition = null,
            mimeType = mimeType,
            explicitFileName = fileName
        )
        val resolvedMime = BrowserDownloadHelper.resolveEffectiveMimeType(resolvedName, mimeType)
        val cleanMsg = sanitizeErrorMessage(message)
        MdjBlobDiag.error(
            5,
            "BRIDGE_ON_BLOB_ERROR",
            null,
            null,
            tabId,
            "name=$resolvedName mime=$resolvedMime msg=$cleanMsg url=${MdjBlobDiag.describeUrl(cleanUrl)}"
        )
        mainHandler.post {
            onBlobErrorCallback(resolvedName, resolvedMime, cleanMsg, cleanUrl)
        }
    }

    private fun sanitizeErrorMessage(raw: String?): String {
        val cleaned = raw
            ?.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ")
            ?.trim()
            .orEmpty()
            .take(240)
        return cleaned.ifBlank { "Unable to fetch blob download from page" }
    }

    companion object {
        private const val MAX_BLOB_URL_LEN = 4096
        private val secureRandom = SecureRandom()

        fun generateBridgeToken(): String {
            val bytes = ByteArray(24)
            secureRandom.nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}
