package ke.dash.core.data.supabase.realtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Supabase Realtime, protocol 1.0.0: every message is a JSON text frame with
 * topic, event, payload, ref and join_ref (supabase.com/docs/guides/realtime/protocol).
 * Pure functions, so the wire format is unit-tested without a socket.
 */
internal object RealtimeProtocol {
    const val VERSION = "1.0.0"
    private const val PHOENIX = "phoenix"

    fun topic(channel: String) = "realtime:$channel"

    /** Joins a private channel: the server checks [accessToken] against the realtime.messages policies. */
    fun join(channel: String, accessToken: String, ref: String): String =
        frame(topic(channel), "phx_join", ref, joinRef = ref, buildJsonObject {
            putJsonObject("config") {
                putJsonObject("broadcast") {
                    put("ack", false)
                    put("self", false)
                }
                putJsonObject("presence") { put("enabled", false) }
                putJsonArray("postgres_changes") {}
                put("private", true)
            }
            put("access_token", accessToken)
        })

    /** At least every 25 seconds, or the server closes the connection. */
    fun heartbeat(ref: String): String = frame(PHOENIX, "heartbeat", ref, joinRef = null, JsonObject(emptyMap()))

    /** A fresh token, so a private channel isn't closed when the old one expires. */
    fun accessToken(channel: String, token: String, ref: String, joinRef: String): String =
        frame(topic(channel), "access_token", ref, joinRef, buildJsonObject { put("access_token", token) })

    fun leave(channel: String, ref: String, joinRef: String): String =
        frame(topic(channel), "phx_leave", ref, joinRef, JsonObject(emptyMap()))

    private fun frame(topic: String, event: String, ref: String?, joinRef: String?, payload: JsonObject): String =
        buildJsonObject {
            put("topic", topic)
            put("event", event)
            put("payload", payload)
            put("ref", ref?.let { JsonPrimitive(it) } ?: JsonNull)
            put("join_ref", joinRef?.let { JsonPrimitive(it) } ?: JsonNull)
        }.toString()

    sealed interface Incoming {
        /** Answer to one of our messages; [ref] says which. */
        data class Reply(val ref: String?, val ok: Boolean, val reason: String?) : Incoming
        /** A message on the channel: from the database (trip_updated) or another app (position). */
        data class Broadcast(val event: String, val payload: JsonObject) : Incoming
        /** The server closed the channel ([error]: it crashed); join again. */
        data class Closed(val error: Boolean) : Incoming
        data class System(val ok: Boolean, val message: String?) : Incoming
        /** Heartbeat replies, other channels, anything unreadable. */
        data object Other : Incoming
    }

    fun parse(text: String, channel: String): Incoming {
        val obj = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return Incoming.Other
        val topic = obj.string("topic")
        val event = obj.string("event")
        val payload = obj["payload"] as? JsonObject ?: JsonObject(emptyMap())
        if (topic != topic(channel)) return Incoming.Other
        return when (event) {
            "phx_reply" -> Incoming.Reply(
                ref = obj.string("ref"),
                ok = payload.string("status") == "ok",
                reason = (payload["response"] as? JsonObject)?.string("reason"),
            )
            "broadcast" -> {
                val name = payload.string("event") ?: return Incoming.Other
                Incoming.Broadcast(name, payload["payload"] as? JsonObject ?: JsonObject(emptyMap()))
            }
            "phx_close" -> Incoming.Closed(error = false)
            "phx_error" -> Incoming.Closed(error = true)
            "system" -> Incoming.System(payload.string("status") == "ok", payload.string("message"))
            else -> Incoming.Other
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/** A number field of a broadcast payload, whether sent as a number or a string. */
internal fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
