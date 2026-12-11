package ke.dash.core.data.supabase.realtime

import ke.dash.core.data.supabase.SessionProvider
import ke.dash.core.data.supabase.SupabaseConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** What a live channel delivers. */
sealed interface RealtimeEvent {
    /** Joined (or joined again after a dropped connection): anything sent meanwhile was missed, so re-read. */
    data object Joined : RealtimeEvent
    data class Message(val event: String, val payload: JsonObject) : RealtimeEvent
    /** The connection dropped; it is retried on its own. */
    data object Lost : RealtimeEvent
}

/** Live messages on private channels such as `trip:<id>`. */
interface RealtimeChannels {
    /** Runs while collected: connects, joins, reconnects after drops, leaves when collection stops. */
    fun channel(name: String): Flow<RealtimeEvent>
}

/**
 * Supabase Realtime over one OkHttp websocket per channel (the customer app watches one trip at a
 * time). Joins with the signed-in person's token, so the realtime.messages policies decide who may
 * listen; sends a heartbeat every 25 s and a fresh token every few minutes.
 */
@Singleton
class SupabaseRealtime internal constructor(
    client: OkHttpClient,
    private val config: SupabaseConfig,
    private val sessions: SessionProvider,
    private val timing: Timing,
) : RealtimeChannels {

    @Inject constructor(client: OkHttpClient, sessions: SessionProvider) : this(
        client,
        requireNotNull(SupabaseConfig.fromBuildConfig) { "Supabase is not configured" },
        sessions,
        Timing(),
    )

    internal data class Timing(
        val heartbeatMs: Long = 25_000,
        val tokenRefreshMs: Long = 4 * 60_000,
        /** Waits before reconnecting, growing with each failed attempt. */
        val retryMs: List<Long> = listOf(1_000, 2_000, 5_000, 10_000, 30_000),
    )

    /** Pings let OkHttp notice a dead mobile connection instead of waiting on it forever. */
    private val client = client.newBuilder().pingInterval(20, TimeUnit.SECONDS).build()

    override fun channel(name: String): Flow<RealtimeEvent> = channelFlow {
        var attempt = 0
        while (isActive) {
            val token = sessions.accessToken()
            val joined = token != null && connect(name, token)
            if (joined) attempt = 0
            send(RealtimeEvent.Lost)
            delay(timing.retryMs[attempt.coerceAtMost(timing.retryMs.lastIndex)])
            attempt++
        }
    }

    /** One connection, until it closes. True if the channel was joined on it. */
    private suspend fun ProducerScope<RealtimeEvent>.connect(name: String, token: String): Boolean = coroutineScope {
        val incoming = Channel<String>(Channel.UNLIMITED)
        val closed = CompletableDeferred<Unit>()
        val joined = AtomicBoolean(false)
        val refs = AtomicLong(0)
        fun nextRef() = refs.incrementAndGet().toString()

        val socket = client.newWebSocket(
            Request.Builder().url(socketUrl()).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    incoming.trySend(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    closed.complete(Unit)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    closed.complete(Unit)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    closed.complete(Unit)
                }
            },
        )
        val joinRef = nextRef()
        socket.send(RealtimeProtocol.join(name, token, joinRef))

        val heartbeat = launch {
            while (true) {
                delay(timing.heartbeatMs)
                if (!socket.send(RealtimeProtocol.heartbeat(nextRef()))) break
            }
        }
        val tokenRefresh = launch {
            while (true) {
                delay(timing.tokenRefreshMs)
                val fresh = sessions.accessToken() ?: continue
                socket.send(RealtimeProtocol.accessToken(name, fresh, nextRef(), joinRef))
            }
        }
        val reader = launch {
            for (text in incoming) {
                when (val message = RealtimeProtocol.parse(text, name)) {
                    is RealtimeProtocol.Incoming.Reply -> if (message.ref == joinRef) {
                        if (message.ok) {
                            joined.set(true)
                            send(RealtimeEvent.Joined)
                        } else {
                            // Not allowed (e.g. not this trip's customer) or a bad token: give up on this socket.
                            socket.close(1000, null)
                            closed.complete(Unit)
                        }
                    }
                    is RealtimeProtocol.Incoming.Broadcast -> send(RealtimeEvent.Message(message.event, message.payload))
                    is RealtimeProtocol.Incoming.Closed -> {
                        socket.close(1000, null)
                        closed.complete(Unit)
                    }
                    else -> Unit
                }
            }
        }
        try {
            closed.await()
        } finally {
            heartbeat.cancel()
            tokenRefresh.cancel()
            reader.cancel()
            incoming.close()
            // Polite leave when the collector stops; both calls are no-ops on a socket that's already gone.
            socket.send(RealtimeProtocol.leave(name, nextRef(), joinRef))
            socket.close(1000, null)
        }
        joined.get()
    }

    private fun socketUrl() = config.baseUrl.newBuilder()
        .addPathSegments("realtime/v1/websocket")
        .addQueryParameter("apikey", config.publishableKey)
        .addQueryParameter("vsn", RealtimeProtocol.VERSION)
        .build()
}
