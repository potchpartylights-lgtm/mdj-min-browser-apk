package com.mdj.minibrowser.domain

object MediaSeekPolicy {
    const val DOUBLE_TAP_SEEK_SECONDS = 5
    const val DOUBLE_TAP_SEEK_MS = DOUBLE_TAP_SEEK_SECONDS * 1_000

    fun resolveSeekDeltaSeconds(tapX: Float, viewWidth: Float): Int {
        if (viewWidth <= 0f) return 0
        return if (tapX < viewWidth / 2f) {
            -DOUBLE_TAP_SEEK_SECONDS
        } else {
            DOUBLE_TAP_SEEK_SECONDS
        }
    }

    fun resolveSeekDeltaMs(tapX: Float, viewWidth: Float): Int {
        return resolveSeekDeltaSeconds(tapX, viewWidth) * 1_000
    }

    fun computeTargetPositionMs(
        currentPositionMs: Int,
        durationMs: Int,
        deltaMs: Int
    ): Int {
        val safeCurrent = currentPositionMs.coerceAtLeast(0)
        val raw = safeCurrent + deltaMs
        return if (durationMs > 0) {
            raw.coerceIn(0, durationMs)
        } else {
            raw.coerceAtLeast(0)
        }
    }

    fun buildSeekPlayingMediaJs(deltaSeconds: Int): String {
        return """
            (function() {
                try {
                    var delta = $deltaSeconds;
                    if (!delta) return "none";
                    var seen = [];
                    var candidates = [];
                    function collectFromRoot(root) {
                        if (!root || seen.indexOf(root) !== -1) return;
                        seen.push(root);
                        try {
                            var media = root.querySelectorAll ? root.querySelectorAll('video, audio') : [];
                            for (var i = 0; i < media.length; i++) {
                                candidates.push(media[i]);
                            }
                            var all = root.querySelectorAll ? root.querySelectorAll('*') : [];
                            for (var j = 0; j < all.length; j++) {
                                var el = all[j];
                                if (el && el.shadowRoot) {
                                    collectFromRoot(el.shadowRoot);
                                }
                            }
                            var frames = root.querySelectorAll ? root.querySelectorAll('iframe') : [];
                            for (var k = 0; k < frames.length; k++) {
                                try {
                                    if (frames[k].contentDocument) {
                                        collectFromRoot(frames[k].contentDocument);
                                    }
                                } catch (_) {}
                            }
                        } catch (_) {}
                    }
                    collectFromRoot(document);
                    function isActivelyPlaying(el) {
                        return !!(el && !el.paused && !el.ended && el.readyState >= 2);
                    }
                    var target = null;
                    var fsEl = document.fullscreenElement || document.webkitFullscreenElement;
                    if (fsEl) {
                        if ((fsEl.tagName === 'VIDEO' || fsEl.tagName === 'AUDIO') && isActivelyPlaying(fsEl)) {
                            target = fsEl;
                        } else if (fsEl.querySelectorAll) {
                            var fsMedia = fsEl.querySelectorAll('video, audio');
                            for (var f = 0; f < fsMedia.length; f++) {
                                if (isActivelyPlaying(fsMedia[f])) {
                                    target = fsMedia[f];
                                    break;
                                }
                            }
                        }
                    }
                    if (!target) {
                        var bestScore = -1;
                        for (var m = 0; m < candidates.length; m++) {
                            var item = candidates[m];
                            if (!isActivelyPlaying(item)) continue;
                            var score = item.tagName === 'VIDEO' ? 10 : 1;
                            try {
                                var rect = item.getBoundingClientRect();
                                if (rect && rect.width > 0 && rect.height > 0) {
                                    score += rect.width * rect.height;
                                }
                            } catch (_) {}
                            if (score > bestScore) {
                                bestScore = score;
                                target = item;
                            }
                        }
                    }
                    if (!target) return "none";
                    var dur = (typeof target.duration === 'number' && isFinite(target.duration) && target.duration > 0)
                        ? target.duration
                        : Infinity;
                    var cur = (typeof target.currentTime === 'number' && isFinite(target.currentTime))
                        ? target.currentTime
                        : 0;
                    target.currentTime = Math.max(0, Math.min(dur, cur + delta));
                    return "seeked";
                } catch (e) {
                    return "none";
                }
            })();
        """.trimIndent()
    }
}
