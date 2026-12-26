package com.example

import com.example.engine.HtmlAnalyzer
import com.example.engine.VirtualClockInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlEngineUnitTest {

    @Test
    fun analyzer_detectsDurationAnd2DCanvas() {
        val sample = """
            <!DOCTYPE html>
            <html>
            <head><title>দুনিয়া টাকার গোলাম</title></head>
            <body>
              <canvas id="c" width="1280" height="720"></canvas>
              <script>
                const DURATION = 60.0;
                function loop(now) { requestAnimationFrame(loop); }
              </script>
            </body>
            </html>
        """.trimIndent()

        val result = HtmlAnalyzer.analyze(sample)
        assertEquals("দুনিয়া টাকার গোলাম", result.title)
        assertEquals(60.0, result.detectedDurationSec ?: 0.0, 0.01)
        assertFalse(result.isWebGL)
        assertFalse(result.hasEmbeddedAudio)
        assertEquals(1280, result.canvasWidth)
        assertEquals(720, result.canvasHeight)
    }

    @Test
    fun analyzer_detectsThreeJsWebGL() {
        val sample = """
            <html><head><script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script></head>
            <body><script>const DURATION = 45.5; const scene = new THREE.Scene();</script></body></html>
        """.trimIndent()

        val result = HtmlAnalyzer.analyze(sample)
        assertTrue(result.isWebGL)
        assertEquals(45.5, result.detectedDurationSec ?: 0.0, 0.01)
    }

    @Test
    fun virtualClockInjector_injectsShimIntoHead() {
        val raw = "<!DOCTYPE html><html><head><title>Test</title></head><body><canvas id='c'></canvas></body></html>"
        val injected = VirtualClockInjector.inject(raw, 1280, 720, 60.0)

        assertTrue(injected.contains("window.__h2mStart"))
        assertTrue(injected.contains("window.__h2mStep"))
        assertTrue(injected.contains("preserveDrawingBuffer: true"))
        assertTrue(injected.contains("HTMLMediaElement.prototype"))
        assertNotNull(injected)
    }
}
