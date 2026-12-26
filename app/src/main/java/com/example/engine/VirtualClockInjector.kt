package com.example.engine

/**
 * Injects a deterministic virtual-clock shim into any HTML5 Canvas / Three.js / WebGL animation
 * so frames step faster than real-time without waiting for display VSync or audio playback.
 */
object VirtualClockInjector {

    private val headOpenRegex = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
    private val htmlOpenRegex = Regex("<html[^>]*>", RegexOption.IGNORE_CASE)

    fun inject(rawHtml: String, targetWidth: Int, targetHeight: Int, durationSec: Double): String {
        val shim = buildShimBlock(targetWidth, targetHeight, durationSec)

        headOpenRegex.find(rawHtml)?.let { match ->
            val insertPos = match.range.last + 1
            return rawHtml.substring(0, insertPos) + "\n" + shim + "\n" + rawHtml.substring(insertPos)
        }
        htmlOpenRegex.find(rawHtml)?.let { match ->
            val insertPos = match.range.last + 1
            return rawHtml.substring(0, insertPos) + "\n<head>\n" + shim + "\n</head>\n" + rawHtml.substring(insertPos)
        }
        return "<!DOCTYPE html><html><head>$shim</head><body>$rawHtml</body></html>"
    }

    private fun buildShimBlock(width: Int, height: Int, durationSec: Double): String {
        return """
<style id="h2m-render-style">
  html, body {
    margin: 0 !important;
    padding: 0 !important;
    width: ${width}px !important;
    height: ${height}px !important;
    overflow: hidden !important;
    background: #000000 !important;
  }
  #bar, #playBtn, #play, #overlay, #ui, .controls, #full, #startBtn {
    opacity: 0 !important;
    pointer-events: none !important;
    visibility: hidden !important;
  }
  canvas {
    max-width: ${width}px !important;
    max-height: ${height}px !important;
  }
</style>
<script id="h2m-virtual-clock">
(function() {
  'use strict';
  var vNow = 0;
  var rafIdCounter = 1;
  var rafQueue = new Map();
  var virtualPlaying = false;
  var virtualDuration = ${durationSec};
  var mediaElements = [];

  window.__h2mCanvas = null;
  window.__h2mIsWebGL = false;
  window.__h2mReady = false;

  // 1. Deterministic clocks
  var origPerf = window.performance;
  try {
    Object.defineProperty(window.performance, 'now', {
      configurable: true,
      value: function() { return vNow; }
    });
  } catch (e) {
    try { origPerf.now = function() { return vNow; }; } catch (_) {}
  }

  var baseEpoch = 1700000000000;
  Date.now = function() { return baseEpoch + Math.floor(vNow); };

  // 2. Virtual requestAnimationFrame queue
  window.requestAnimationFrame = function(cb) {
    var id = rafIdCounter++;
    rafQueue.set(id, cb);
    return id;
  };
  window.cancelAnimationFrame = function(id) {
    rafQueue.delete(id);
  };

  // 3. Intercept Canvas creation & force preserveDrawingBuffer for WebGL
  var origGetContext = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function(type, attrs) {
    var lower = (type || '').toLowerCase();
    var isGL = lower.indexOf('webgl') !== -1 || lower.indexOf('experimental-webgl') !== -1;
    if (isGL) {
      var patched = Object.assign({}, attrs || {}, {
        preserveDrawingBuffer: true,
        antialias: true
      });
      var ctx = origGetContext.call(this, type, patched);
      if (ctx) {
        window.__h2mCanvas = this;
        window.__h2mIsWebGL = true;
      }
      return ctx;
    }
    var ctx2d = origGetContext.call(this, type, attrs);
    if (ctx2d && !window.__h2mCanvas) {
      window.__h2mCanvas = this;
    }
    return ctx2d;
  };

  // 4. Virtual HTMLMediaElement (<audio>/<video>) so audio-clock animations step deterministically
  try {
    var mediaProto = HTMLMediaElement.prototype;
    Object.defineProperty(mediaProto, 'currentTime', {
      configurable: true,
      get: function() { return Math.min(vNow / 1000.0, virtualDuration); },
      set: function(val) {
        if (typeof val === 'number' && !isNaN(val)) {
          vNow = Math.max(0, val * 1000.0);
        }
      }
    });
    Object.defineProperty(mediaProto, 'paused', {
      configurable: true,
      get: function() { return !virtualPlaying; }
    });
    Object.defineProperty(mediaProto, 'ended', {
      configurable: true,
      get: function() { return (vNow / 1000.0) >= virtualDuration; }
    });
    Object.defineProperty(mediaProto, 'duration', {
      configurable: true,
      get: function() { return virtualDuration; }
    });
    Object.defineProperty(mediaProto, 'readyState', {
      configurable: true,
      get: function() { return 4; }
    });
    mediaProto.play = function() {
      virtualPlaying = true;
      if (mediaElements.indexOf(this) === -1) mediaElements.push(this);
      try { this.dispatchEvent(new Event('play')); } catch (_) {}
      try { this.dispatchEvent(new Event('playing')); } catch (_) {}
      return Promise.resolve();
    };
    mediaProto.pause = function() {
      virtualPlaying = false;
      try { this.dispatchEvent(new Event('pause')); } catch (_) {}
    };
  } catch (e) {}

  // 5. Auto-start & fit stage to exact render dimensions
  window.__h2mStart = function(durSec) {
    if (durSec && durSec > 0) virtualDuration = durSec;
    vNow = 0;
    virtualPlaying = true;
    try {
      if (document.body) {
        document.body.classList.add('rec');
      }
      var stageWrap = document.getElementById('stage-wrap');
      if (stageWrap) {
        stageWrap.style.width = '${width}px';
        stageWrap.style.height = '${height}px';
        stageWrap.style.maxWidth = '${width}px';
        stageWrap.style.maxHeight = '${height}px';
      }
      var c = window.__h2mCanvas || document.querySelector('canvas');
      if (c) {
        window.__h2mCanvas = c;
        if (!window.__h2mIsWebGL) {
          c.style.width = '${width}px';
          c.style.height = '${height}px';
        }
      }
      window.dispatchEvent(new Event('resize'));
    } catch (e) {}

    // Trigger start buttons used by common animation templates
    var selectors = ['#playBtn', '#play', '#overlay', '#startBtn', '[data-autoplay]'];
    for (var i = 0; i < selectors.length; i++) {
      var el = document.querySelector(selectors[i]);
      if (el) {
        try { el.click(); } catch (e) {}
      }
    }
    // Reset virtual clock right after start click so frame 0 starts cleanly at t=0
    vNow = 0;
    virtualPlaying = true;
    window.__h2mReady = true;
    return JSON.stringify({
      isWebGL: !!window.__h2mIsWebGL,
      hasCanvas: !!(window.__h2mCanvas || document.querySelector('canvas')),
      rafPending: rafQueue.size
    });
  };

  // 6. Step one frame deterministically
  window.__h2mStep = function(timeMs) {
    vNow = timeMs;
    var snapshot = Array.from(rafQueue.entries());
    rafQueue.clear();
    for (var i = 0; i < snapshot.length; i++) {
      var cb = snapshot[i][1];
      try {
        cb(vNow);
      } catch (err) {}
    }
    for (var j = 0; j < mediaElements.length; j++) {
      try { mediaElements[j].dispatchEvent(new Event('timeupdate')); } catch (_) {}
    }
    return rafQueue.size;
  };

  // 7. Direct Canvas JPEG snapshot fallback for WebGL/Three.js
  window.__h2mCaptureCanvas = function() {
    var c = window.__h2mCanvas || document.querySelector('canvas');
    if (!c) return '';
    try {
      return c.toDataURL('image/jpeg', 0.90);
    } catch (e) {
      return '';
    }
  };
})();
</script>
        """.trimIndent()
    }
}
