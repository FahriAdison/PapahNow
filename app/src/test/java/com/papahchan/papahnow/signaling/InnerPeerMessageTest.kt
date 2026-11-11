package com.papahchan.papahnow.signaling

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerPeerMessageTest {
    @Test
    fun parsesIceWithEmptyMid() {
        val el = buildJsonObject {
            put("candidate", "candidate:1")
            put("sdpMid", "")
            put("sdpMLineIndex", 0)
        }
        val msg = InnerPeerMessage.fromJsonElement(el)
        assertTrue(msg is InnerPeerMessage.IceCandidate)
        assertEquals("", (msg as InnerPeerMessage.IceCandidate).sdpMid)
    }
}
