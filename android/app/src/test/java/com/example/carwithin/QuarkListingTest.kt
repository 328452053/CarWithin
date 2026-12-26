package com.example.carwithin

import java.io.IOException
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuarkListingTest {
    private fun file(version: String, code: Int) = JSONObject()
        .put("file",true).put("file_name","CarWithin-Android-$version.apk").put("size",200)
        .put("pdir_fid", QuarkListing.LINK.substringAfterLast('/'))
        .put("apk_info",JSONObject().put("package_name","com.xmz28.carwithin")
            .put("version_name",version).put("version_code",code.toString()))

    @Test fun ignoresUnrelatedAndInconsistentPackages() {
        val wrong = file("2.0.0",80)
        wrong.getJSONObject("apk_info").put("package_name","other")
        listOf(wrong,file("2.0.0",80).put("ban",true),file("2.0.0",80).put("pdir_fid","other"),
            file("1.0.0",4).put("file_name","CarWithin-Android-3.0.0.apk"),
            file("2.0-rc",99),file("2.0",0),JSONObject()).forEach { assertNull(QuarkListing.candidate(it)) }
    }

    @Test fun visitorListingUsesBuildNotFileOrderAndEncodesToken() {
        var requests = 0
        val best = QuarkListing.inspect { url, body ->
            requests++
            if (body != null) JSONObject().put("data",JSONObject().put("stoken","a+b/c"))
            else {
                assertTrue(url.contains("a%2Bb%2Fc"))
                val files = JSONArray().put(file("1.0.10",6)).put(file("1.3.0",14)).put(file("1.2.1",13))
                JSONObject().put("data",JSONObject().put("list",files))
            }
        }
        assertEquals(2,requests)
        assertEquals(SharedApk("1.3.0",14),best)
    }

    @Test fun fastPrimaryDoesNotQueryMirror() = runBlocking {
        var calls = 0
        checkWithMirror({ null }, { calls++; error("unused") }) { fail() }
        assertEquals(0,calls)
    }

    @Test fun slowPrimaryContinuesAfterListing() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val shown = mutableListOf<Int>()
        var done = false
        withTimeout(3000) {
            checkWithMirror({ gate.await(); done = true; null }, { SharedApk("1.3.0",14) }, 25) {
                shown.add(it.build)
                gate.complete(Unit)
            }
        }
        assertTrue(done)
        assertEquals(listOf(14),shown)
    }

    @Test fun networkFailureCanOfferMirrorButValidationFailureCannot() {
        var offers = 0
        for (failure in listOf(IOException("network"), IllegalStateException("invalid digest"))) {
            try {
                runBlocking { checkWithMirror({ throw failure }, { SharedApk("1.3.0",14) }) { offers++ } }
                fail()
            } catch (e: Exception) {
                assertEquals(failure.javaClass, e.javaClass)
                assertEquals(failure.message, e.message)
            }
            assertEquals(1, offers)
        }
    }

    @Test fun fastValidationFailureDoesNotContactQuark() {
        var calls = 0
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                checkWithMirror({ error("bad metadata") }, { calls++; SharedApk("2.0.0", 99) }) { fail() }
            }
        }
        assertEquals(0, calls)
    }

    @Test fun slowPrimaryCanWinAndCancelMirror() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var cancelled = false
        withTimeout(3000) {
            checkWithMirror({ started.await(); null }, {
                started.complete(Unit)
                try { awaitCancellation() } finally { cancelled = true }
            }, 10) { fail() }
        }
        assertTrue(cancelled)
    }

    @Test fun failedMirrorDoesNotReplaceOriginalError() {
        val err = assertThrows(IOException::class.java) {
            runBlocking { checkWithMirror({throw IOException("primary")},{error("secondary")}) { fail() } }
        }
        assertEquals("primary",err.message)
    }
}
