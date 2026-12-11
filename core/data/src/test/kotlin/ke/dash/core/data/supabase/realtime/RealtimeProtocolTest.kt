package ke.dash.core.data.supabase.realtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeProtocolTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun joinsAPrivateChannelWithTheToken() {
        val frame = obj(RealtimeProtocol.join("trip:abc", "token-1", "1"))
        assertEquals("realtime:trip:abc", frame["topic"]!!.jsonPrimitive.content)
        assertEquals("phx_join", frame["event"]!!.jsonPrimitive.content)
        assertEquals("1", frame["ref"]!!.jsonPrimitive.content)
        assertEquals("1", frame["join_ref"]!!.jsonPrimitive.content)
        val payload = frame["payload"]!!.jsonObject
        assertEquals("token-1", payload["access_token"]!!.jsonPrimitive.content)
        assertTrue(payload["config"]!!.jsonObject["private"]!!.jsonPrimitive.boolean)
    }

    @Test fun heartbeatGoesToThePhoenixTopic() {
        val frame = obj(RealtimeProtocol.heartbeat("7"))
        assertEquals("phoenix", frame["topic"]!!.jsonPrimitive.content)
        assertEquals("heartbeat", frame["event"]!!.jsonPrimitive.content)
    }

    @Test fun readsJoinReplies() {
        val ok = RealtimeProtocol.parse(
            """{"topic":"realtime:trip:abc","event":"phx_reply","payload":{"status":"ok","response":{}},"ref":"1"}""", "trip:abc",
        )
        assertEquals(RealtimeProtocol.Incoming.Reply("1", ok = true, reason = null), ok)
        val refused = RealtimeProtocol.parse(
            """{"topic":"realtime:trip:abc","event":"phx_reply","payload":{"status":"error","response":{"reason":"Unauthorized"}},"ref":"1"}""",
            "trip:abc",
        ) as RealtimeProtocol.Incoming.Reply
        assertFalse(refused.ok)
        assertEquals("Unauthorized", refused.reason)
    }

    @Test fun readsBroadcastsFromTheDatabase() {
        val message = RealtimeProtocol.parse(
            """{"topic":"realtime:trip:abc","event":"broadcast","ref":null,
               "payload":{"type":"broadcast","event":"trip_updated","meta":{"id":"x"},"payload":{"id":"abc","status":"on_trip"}}}""",
            "trip:abc",
        ) as RealtimeProtocol.Incoming.Broadcast
        assertEquals("trip_updated", message.event)
        assertEquals("on_trip", message.payload.text("status"))
    }

    @Test fun ignoresOtherTopicsAndJunk() {
        assertEquals(
            RealtimeProtocol.Incoming.Other,
            RealtimeProtocol.parse("""{"topic":"realtime:trip:other","event":"broadcast","payload":{"event":"x","payload":{}}}""", "trip:abc"),
        )
        assertEquals(RealtimeProtocol.Incoming.Other, RealtimeProtocol.parse("not json", "trip:abc"))
        assertEquals(RealtimeProtocol.Incoming.Closed(error = true),
            RealtimeProtocol.parse("""{"topic":"realtime:trip:abc","event":"phx_error","payload":{}}""", "trip:abc"))
    }

    @Test fun numbersMayComeAsText() {
        val payload = Json.parseToJsonElement("""{"lat":-0.7196,"lng":"37.1526"}""") as JsonObject
        assertEquals(-0.7196, payload.double("lat")!!, 1e-9)
        assertEquals(37.1526, payload.double("lng")!!, 1e-9)
    }
}
