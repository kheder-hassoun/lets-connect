package pro.devapp.walkietalkiek.protocol

sealed interface FloorState {
    data object Idle : FloorState
    data class Requesting(val burstId: Int, val sinceMs: Long) : FloorState
    data class Talking(val burstId: Int, val sinceMs: Long) : FloorState
    data class Listening(val burstId: Int, val lastAudioMs: Long) : FloorState
}

/** Why a local talk attempt did not (or no longer) hold the floor. */
enum class FloorFailure { BUSY, COLLISION_LOST, TIMEOUT, NOT_CONNECTED, MAX_TALK_TIME }

sealed interface FloorEffect {
    data class Send(val message: ControlMessage) : FloorEffect
    /** Start capturing into the pre-grant buffer. */
    data class BeginCapture(val burstId: Int) : FloorEffect
    /** Floor granted: flush the buffer and stream live. */
    data class GoLive(val burstId: Int) : FloorEffect
    /** Stop capturing. [wasLive] = audio was being sent, so an end marker is due. */
    data class EndCapture(val burstId: Int, val wasLive: Boolean) : FloorEffect
    data class BeginPlayback(val burstId: Int) : FloorEffect
    data object EndPlayback : FloorEffect
    data class Failed(val reason: FloorFailure) : FloorEffect
}

/**
 * Two-party floor control (docs/protocol-v1.md §8). Pure and single-threaded:
 * the caller serialises all calls and executes the returned effects in order.
 */
class FloorController(
    private val localKey: ByteArray,
    private val peerKey: ByteArray,
    private val requestTimeoutMs: Long = 2_000L,
    private val listenTimeoutMs: Long = 8_000L,
    var maxTalkMs: Long = 60_000L,
    private val nextBurstId: () -> Int
) {
    var state: FloorState = FloorState.Idle
        private set

    /** True when this side wins simultaneous requests. */
    private val localWinsCollision: Boolean = Identity.compareKeys(localKey, peerKey) < 0

    fun onPress(nowMs: Long): List<FloorEffect> = when (state) {
        FloorState.Idle -> {
            val burstId = nextBurstId()
            state = FloorState.Requesting(burstId, nowMs)
            listOf(
                FloorEffect.BeginCapture(burstId),
                FloorEffect.Send(ControlMessage.FloorRequest(burstId))
            )
        }
        is FloorState.Listening -> listOf(FloorEffect.Failed(FloorFailure.BUSY))
        is FloorState.Requesting, is FloorState.Talking -> emptyList()
    }

    fun onRelease(): List<FloorEffect> = when (val s = state) {
        is FloorState.Requesting -> {
            state = FloorState.Idle
            listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = false),
                // The grant may already be in flight; tell the peer we are done.
                FloorEffect.Send(ControlMessage.FloorRelease(s.burstId))
            )
        }
        is FloorState.Talking -> {
            state = FloorState.Idle
            listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = true),
                FloorEffect.Send(ControlMessage.FloorRelease(s.burstId))
            )
        }
        else -> emptyList()
    }

    fun onMessage(message: ControlMessage, nowMs: Long): List<FloorEffect> = when (message) {
        is ControlMessage.FloorRequest -> onRemoteRequest(message.burstId, nowMs)
        is ControlMessage.FloorGrant -> onRemoteGrant(message.burstId, nowMs)
        is ControlMessage.FloorDeny -> onRemoteDeny(message.burstId, message.reason)
        is ControlMessage.FloorRelease -> onRemoteRelease(message.burstId)
        else -> emptyList()
    }

    /** Audio arrived for [burstId]; keeps a Listening floor alive. */
    fun onRemoteAudio(burstId: Int, nowMs: Long) {
        val s = state
        if (s is FloorState.Listening && s.burstId == burstId) {
            state = s.copy(lastAudioMs = nowMs)
        }
    }

    fun onTick(nowMs: Long): List<FloorEffect> = when (val s = state) {
        is FloorState.Requesting -> if (nowMs - s.sinceMs >= requestTimeoutMs) {
            state = FloorState.Idle
            listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = false),
                FloorEffect.Send(ControlMessage.FloorRelease(s.burstId)),
                FloorEffect.Failed(FloorFailure.TIMEOUT)
            )
        } else emptyList()
        is FloorState.Talking -> if (nowMs - s.sinceMs >= maxTalkMs) {
            state = FloorState.Idle
            listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = true),
                FloorEffect.Send(ControlMessage.FloorRelease(s.burstId)),
                FloorEffect.Failed(FloorFailure.MAX_TALK_TIME)
            )
        } else emptyList()
        is FloorState.Listening -> if (nowMs - s.lastAudioMs >= listenTimeoutMs) {
            state = FloorState.Idle
            listOf(FloorEffect.EndPlayback)
        } else emptyList()
        FloorState.Idle -> emptyList()
    }

    fun onDisconnected(): List<FloorEffect> {
        val effects = when (val s = state) {
            is FloorState.Requesting -> listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = false),
                FloorEffect.Failed(FloorFailure.NOT_CONNECTED)
            )
            is FloorState.Talking -> listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = false),
                FloorEffect.Failed(FloorFailure.NOT_CONNECTED)
            )
            is FloorState.Listening -> listOf(FloorEffect.EndPlayback)
            FloorState.Idle -> emptyList()
        }
        state = FloorState.Idle
        return effects
    }

    private fun onRemoteRequest(burstId: Int, nowMs: Long): List<FloorEffect> = when (val s = state) {
        FloorState.Idle -> grantTo(burstId, nowMs)
        is FloorState.Listening -> if (s.burstId == burstId) {
            listOf(FloorEffect.Send(ControlMessage.FloorGrant(burstId)))
        } else {
            // The peer started a new burst; its release for the old one was lost or reordered.
            listOf(FloorEffect.EndPlayback) + grantTo(burstId, nowMs)
        }
        is FloorState.Talking -> listOf(
            FloorEffect.Send(ControlMessage.FloorDeny(burstId, FloorDenyReason.BUSY))
        )
        is FloorState.Requesting -> if (localWinsCollision) {
            listOf(FloorEffect.Send(ControlMessage.FloorDeny(burstId, FloorDenyReason.COLLISION_LOST)))
        } else {
            listOf(
                FloorEffect.EndCapture(s.burstId, wasLive = false),
                FloorEffect.Failed(FloorFailure.COLLISION_LOST)
            ) + grantTo(burstId, nowMs)
        }
    }

    private fun grantTo(burstId: Int, nowMs: Long): List<FloorEffect> {
        state = FloorState.Listening(burstId, nowMs)
        return listOf(
            FloorEffect.Send(ControlMessage.FloorGrant(burstId)),
            FloorEffect.BeginPlayback(burstId)
        )
    }

    private fun onRemoteGrant(burstId: Int, nowMs: Long): List<FloorEffect> {
        val s = state
        if (s !is FloorState.Requesting || s.burstId != burstId) return emptyList()
        state = FloorState.Talking(burstId, nowMs)
        return listOf(FloorEffect.GoLive(burstId))
    }

    private fun onRemoteDeny(burstId: Int, reason: FloorDenyReason): List<FloorEffect> {
        val s = state
        if (s !is FloorState.Requesting || s.burstId != burstId) return emptyList()
        state = FloorState.Idle
        val failure = when (reason) {
            FloorDenyReason.COLLISION_LOST -> FloorFailure.COLLISION_LOST
            FloorDenyReason.NOT_CONNECTED -> FloorFailure.NOT_CONNECTED
            else -> FloorFailure.BUSY
        }
        return listOf(FloorEffect.EndCapture(burstId, wasLive = false), FloorEffect.Failed(failure))
    }

    private fun onRemoteRelease(burstId: Int): List<FloorEffect> {
        val s = state
        if (s !is FloorState.Listening || s.burstId != burstId) return emptyList()
        state = FloorState.Idle
        return listOf(FloorEffect.EndPlayback)
    }
}
