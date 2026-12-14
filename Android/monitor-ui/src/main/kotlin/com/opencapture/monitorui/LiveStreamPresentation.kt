package com.opencapture.monitorui

import java.util.Locale

/**
 * The shared live stream surface's values and copy: the Compose twin of
 * `Sources/MonitorPresentation/LiveStreamPresentation.swift`, written to `docs/streaming/ui-contract.md`.
 * Values and actions only: nothing here imports the engine, a camera integration or an app.
 */

/** One service in the picker, built by composition from the engine's presets then the custom server. */
data class LiveStreamServiceOption(
    val id: String,
    val name: String,
    val keyHint: String,
    val needsServer: Boolean,
    val acceptsPlainServer: Boolean,
    val vertical: Boolean,
)

/** Whether a key is saved for the selected service. Unavailable is never treated as absent. */
enum class LiveStreamKeyState { ABSENT, SAVED, UNAVAILABLE }

/** Whether the connection route can reach the internet besides the camera link. */
enum class LiveStreamEligibility { ALLOWED, CAMERA_WIFI, NO_CAMERA }

/** Where the stream's picture size comes from. */
enum class LiveStreamQualityKind {
    /** The camera picture at its own size. */
    SOURCE,

    /** The camera picture scaled up: always named as upscaled. */
    UPSCALED,

    /** The camera's own encoded picture, relayed: standard color, no LUT. */
    CAMERA,
}

/** While the stream carries the camera's own picture: one line under the Go live control. */
enum class LiveStreamCameraStatus {
    STARTING, LIVE, RECOVERING, LOST, NOT_RESPONDING;

    /** The operator may ask the camera to start again (the outgoing stream stays up meanwhile). */
    val offersRetry: Boolean get() = this == LOST || this == NOT_RESPONDING
}

/** A shared network the camera can join for its own stream, offered when there are several. */
data class LiveStreamNetworkChoice(val id: String, val name: String)

data class LiveStreamQuality(
    val width: Int,
    val height: Int,
    val framesPerSecond: Double,
    val videoBitrateBps: Int,
    val kind: LiveStreamQualityKind = LiveStreamQualityKind.SOURCE,
)

/**
 * One Quality choice on the settings card. An unavailable choice is listed but cannot be chosen;
 * its reason shows under the row.
 */
data class LiveStreamQualityOption(
    val id: String,
    val title: String,
    /** One line under the row while this choice is selected. */
    val detail: String? = null,
    val unavailableReason: String? = null,
) {
    val enabled: Boolean get() = unavailableReason == null
}

sealed interface LiveStreamEnd {
    data object Stopped : LiveStreamEnd

    data class Refused(val reason: String) : LiveStreamEnd

    data object GaveUp : LiveStreamEnd

    data object Unreachable : LiveStreamEnd

    data object Background : LiveStreamEnd

    data object MicrophoneDenied : LiveStreamEnd

    /** The camera did not start publishing its own stream, after one retry. */
    data object CameraDidNotStart : LiveStreamEnd

    /** The camera stopped answering while it was asked to start or end its own stream. */
    data object CameraNotResponding : LiveStreamEnd
}

sealed interface LiveStreamPhase {
    data object Idle : LiveStreamPhase

    data object Connecting : LiveStreamPhase

    data object Live : LiveStreamPhase

    data class Reconnecting(val attempt: Int) : LiveStreamPhase

    data class Ended(val end: LiveStreamEnd) : LiveStreamPhase
}

/** Connecting, live or reconnecting: a stream runs and settings are locked. */
val LiveStreamPhase.isRunning: Boolean
    get() = this == LiveStreamPhase.Connecting || this == LiveStreamPhase.Live || this is LiveStreamPhase.Reconnecting

enum class LiveStreamHealth { GOOD, CONGESTED, OFFLINE }

data class LiveStreamStatusState(
    val phase: LiveStreamPhase,
    val elapsedSeconds: Int,
    val sentBitrateBps: Int,
    val droppedGroups: Int,
    val health: LiveStreamHealth,
) {
    /**
     * The one caption under the live Go live control: quality, bitrate, drops when there are any,
     * and link health, as `1080p · 6 Mbps · good`. The quality's number is its short side.
     */
    fun compactLine(quality: LiveStreamQuality?): String = listOfNotNull(
        quality?.let { "${minOf(it.width, it.height)}p" },
        LiveStreamCopy.bitrate(sentBitrateBps),
        "$droppedGroups dropped".takeIf { droppedGroups > 0 },
        LiveStreamCopy.health(health).lowercase(),
    ).joinToString(" · ")
}

enum class LiveStreamWarning { HOT, LOW_BATTERY }

/** Every string the live stream surface shows or speaks (contract copy, word for word). */
object LiveStreamCopy {
    const val CARD_TITLE = "直播推流"
    const val SERVICE = "平台"
    const val SERVER = "服务器"
    const val SERVER_PLACEHOLDER = "rtmps://"
    const val SERVER_PLACEHOLDER_PLAIN = "rtmps:// or rtmp://"
    const val STREAM_KEY = "推流密钥"
    const val KEY_PLACEHOLDER = "粘贴推流密钥"
    const val PASTE = "粘贴"
    const val SAVE = "保存"
    const val SAVED = "已保存"
    const val REMOVE = "移除"
    const val QUALITY = "画质"
    const val SHOW_ON_MONITOR = "在监看界面显示「开始直播」按钮"
    /** The start confirmation's second paragraph for a plain rtmp:// server. */
    const val PLAIN_WARNING = "未加密：画面与密钥都以明文传输。"

    /** The card's note under a plain rtmp:// server. */
    const val PLAIN_SERVER_WARNING = "未加密。rtmp:// 会把画面和推流密钥明文发出，" +
        "网络路径上的任何人都能读到密钥。服务商支持时请改用 rtmps://。"
    const val KEY_UNAVAILABLE = "解锁手机后才能读取已保存的密钥。"
    const val LOCKED_WHILE_LIVE = "直播进行中，设置已锁定。"

    const val REMOVE_TITLE = "移除推流密钥？"
    fun removeMessage(service: String) =
        "已从本机删除 $service 的密钥，之后可以重新粘贴。"
    const val CANCEL = "取消"

    const val GO_LIVE = "开始直播"
    const val CONNECTING = "连接中"
    const val RECONNECTING = "正在重连"
    const val GO_LIVE_UNAVAILABLE = "开始直播（不可用）"
    fun goLiveHint(service: String) = "开始向 $service 推流"
    const val ENDS_THE_STREAM = "结束直播"
    fun connectingLabel(service: String) = "正在连接 $service"
    fun liveTitle(elapsedSeconds: Int) = "直播中 ${elapsed(elapsedSeconds)}"
    fun liveLabel(elapsedSeconds: Int) = "已直播 ${spokenElapsed(elapsedSeconds)}"
    fun reconnectingLabel(attempt: Int) = "正在重连，第 $attempt 次"

    /** The root Live pill's accessibility label. */
    fun pillLabel(pill: LiveStreamPillState): String = when (val phase = pill.phase) {
        LiveStreamPhase.Live -> "Live on ${pill.serviceName} for ${spokenElapsed(pill.elapsedSeconds)}"
        is LiveStreamPhase.Reconnecting -> "Reconnecting to ${pill.serviceName}, attempt ${phase.attempt}"
        else -> connectingLabel(pill.serviceName)
    }

    /** The root Live pill's title. */
    fun pillTitle(pill: LiveStreamPillState): String = when (pill.phase) {
        LiveStreamPhase.Live -> liveTitle(pill.elapsedSeconds)
        is LiveStreamPhase.Reconnecting -> RECONNECTING
        else -> CONNECTING
    }

    /** The root Live pill's Stop button label. */
    fun pillStopLabel(service: String) = "停止向 $service 的推流"

    fun startTitle(service: String) = "在 $service 上开始直播？"
    /** The start confirmation for [quality]: the camera's own picture is described as it goes out. */
    fun startMessage(quality: LiveStreamQuality?, plain: Boolean): String {
        if (quality?.kind != LiveStreamQualityKind.CAMERA) return startMessage(quality(quality), plain)
        val first = "${quality(quality)}. The camera's own picture goes out in standard color, without the monitor " +
            "LUT, with the camera's sound. Camera recording is separate."
        return if (plain) "$first\n\n$PLAIN_WARNING" else first
    }

    fun startMessage(quality: String, plain: Boolean): String {
        val first = "$quality. The camera picture goes out with the monitor LUT; assists and controls do not. " +
            "Camera recording is separate."
        return if (plain) "$first\n\n$PLAIN_WARNING" else first
    }
    const val STOP_TITLE = "结束直播？"
    const val STOP_MESSAGE = "观众会看到直播结束。相机录制不受影响。"
    const val END_STREAM = "结束直播"
    const val KEEP_STREAMING = "继续直播"

    /** The root pill's stop button, shown wherever the stream outlives the monitor screen. */
    const val STOP = "停止"

    const val DISMISS = "关闭"
    const val RESTART = "重新开始直播"

    /** The notice after a stream ends, or null when it needs none (the operator stopped it). */
    fun notice(end: LiveStreamEnd): String? = when (end) {
        LiveStreamEnd.Stopped -> null
        is LiveStreamEnd.Refused -> "The service refused the stream: ${end.reason}. Check the stream key and server."
        LiveStreamEnd.GaveUp -> "The stream ended: the network did not come back within 2 minutes."
        LiveStreamEnd.Unreachable ->
            "Could not reach the streaming server. Check this phone's internet connection, then go live again."
        LiveStreamEnd.Background -> "The stream ended when the app left the screen."
        LiveStreamEnd.MicrophoneDenied -> "Allow microphone access in Settings to go live."
        LiveStreamEnd.CameraDidNotStart ->
            "The camera did not start its stream. Try again, or choose Camera feed in the live stream settings."
        LiveStreamEnd.CameraNotResponding ->
            "The camera stopped responding. Hold its power button about 10 seconds to restart it, then go live again."
    }

    fun cameraStatus(status: LiveStreamCameraStatus): String = when (status) {
        LiveStreamCameraStatus.STARTING -> "Starting the camera's stream."
        LiveStreamCameraStatus.LIVE -> "1080p from camera. Assists, scopes and camera controls are off in this mode."
        LiveStreamCameraStatus.RECOVERING -> "The camera's stream stopped. Trying again."
        LiveStreamCameraStatus.LOST -> "The camera's stream did not come back."
        LiveStreamCameraStatus.NOT_RESPONDING ->
            "The camera is not responding. Hold its power button about 10 seconds to restart it."
    }

    const val CAMERA_RETRY = "重试"

    fun startOnNetwork(name: String) = "通过 $name 开始直播"

    fun warning(warning: LiveStreamWarning): String = when (warning) {
        LiveStreamWarning.HOT -> "The phone is hot. The stream continues; give it air or shade."
        LiveStreamWarning.LOW_BATTERY -> "Battery is low. The stream continues until the phone stops it."
    }

    fun eligibilityShort(eligibility: LiveStreamEligibility): String? = when (eligibility) {
        LiveStreamEligibility.ALLOWED -> null
        LiveStreamEligibility.CAMERA_WIFI -> "Camera Wi-Fi has no internet"
        LiveStreamEligibility.NO_CAMERA -> "No camera"
    }

    fun eligibilityLong(eligibility: LiveStreamEligibility): String? = when (eligibility) {
        LiveStreamEligibility.ALLOWED -> null
        LiveStreamEligibility.CAMERA_WIFI ->
            "This phone is on the camera's own Wi-Fi, which has no internet. To go live, connect the camera " +
                "over a shared Wi-Fi network, this phone's hotspot or a cable."
        LiveStreamEligibility.NO_CAMERA -> "Connect a camera to go live."
    }

    const val QUALITY_UNKNOWN = "开始直播时由相机决定。"
    const val QUALITY_CAMERA_FEED = "相机原始画面"
    const val QUALITY_UPSCALED = "1080p 放大"
    const val QUALITY_UPSCALED_DETAIL = "相机画面放大到 1080p，并套用你的 LUT。"
    const val QUALITY_CAMERA = "相机原生 1080p"
    const val QUALITY_CAMERA_DETAIL = "更清晰，由相机编码，标准色彩，不套 LUT。"
    const val QUALITY_CAMERA_NEEDS_NETWORK = "需先在相机的 Wi-Fi 设置里保存共享网络才能使用。"

    fun quality(quality: LiveStreamQuality?): String {
        quality ?: return QUALITY_UNKNOWN
        val vertical = quality.height > quality.width
        val short = minOf(quality.width, quality.height)
        val upscaled = when (quality.kind) {
            LiveStreamQualityKind.SOURCE -> ""
            LiveStreamQualityKind.UPSCALED -> " upscaled"
            LiveStreamQualityKind.CAMERA -> " from camera"
        }
        val shape = (if (vertical) "${short}p vertical" else "${short}p") + upscaled
        return "$shape, ${framesPerSecond(quality.framesPerSecond)} fps, ${bitrate(quality.videoBitrateBps)}"
    }

    /** `<w>` is the source height times 9 / 16, rounded down. */
    fun verticalNote(sourceHeight: Int): String =
        "该平台使用竖屏画面：推流内容是从相机画面中央裁出的 9:16，" +
            "在 ${sourceHeight}p 源上约 ${sourceHeight * 9 / 16} 像素宽，然后才缩放。"

    /** Server and key problems, by engine error name; [custom] for the Custom server's wording. */
    fun problem(engineError: String, custom: Boolean): String = when (engineError) {
        "notRTMPS" -> if (custom) "Use an rtmps:// or rtmp:// address." else "Use the rtmps:// address the service gave you."
        "emptyKey" -> "Paste the stream key."
        "keyLooksLikeURL" -> "That looks like an address, not a key. Put the address in Server and the key here."
        else -> "The address needs a host and a path, like rtmps://live.example.com/app."
    }

    fun health(health: LiveStreamHealth): String = when (health) {
        LiveStreamHealth.GOOD -> "Good"
        LiveStreamHealth.CONGESTED -> "Slow network"
        LiveStreamHealth.OFFLINE -> "Offline"
    }

    fun dropped(count: Int) = "已丢帧 $count"

    fun statusLabel(status: LiveStreamStatusState): String {
        val connection = when (status.health) {
            LiveStreamHealth.GOOD -> "good"
            LiveStreamHealth.CONGESTED -> "slow"
            LiveStreamHealth.OFFLINE -> "offline"
        }
        return "Streaming for ${spokenElapsed(status.elapsedSeconds)}. Sending ${spokenBitrate(status.sentBitrateBps)}. " +
            "${status.droppedGroups} dropped. Connection $connection."
    }

    /** `m:ss` under an hour, `h:mm:ss` from an hour. */
    fun elapsed(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val hours = s / 3600
        val minutes = s % 3600 / 60
        val rest = s % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, rest)
        }
    }

    fun spokenElapsed(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        fun unit(value: Int, name: String) = "$value $name" + if (value == 1) "" else "s"
        val parts = mutableListOf<String>()
        if (s >= 3600) parts += unit(s / 3600, "hour")
        if (s >= 60) parts += unit(s % 3600 / 60, "minute")
        parts += unit(s % 60, "second")
        return parts.joinToString(" ")
    }

    /** One decimal in Mbps from 1 Mbps, whole kbps below; `3 Mbps` when the decimal is zero. */
    fun bitrate(bps: Int): String = if (bps >= 1_000_000) "${megabits(bps)} Mbps" else "${bps / 1000} kbps"

    fun spokenBitrate(bps: Int): String =
        if (bps >= 1_000_000) "${megabits(bps)} megabits per second" else "${bps / 1000} kilobits per second"

    private fun megabits(bps: Int): String {
        val tenths = (bps + 50_000) / 100_000
        return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    }

    private fun framesPerSecond(fps: Double): String {
        val rounded = Math.round(fps)
        if (kotlin.math.abs(fps - rounded) < 0.005) return rounded.toString()
        return String.format(Locale.ROOT, "%.2f", fps).trimEnd('0').trimEnd('.')
    }
}

/** Everything the live stream card, the Go live control, the status readout and notices show. */
/**
 * The root Live pill (contract "Live pill"): a running stream's phase, service and elapsed time.
 * [phase] is connecting, live or reconnecting.
 */
data class LiveStreamPillState(val phase: LiveStreamPhase, val serviceName: String, val elapsedSeconds: Int)

/** The pill for [state], or null while no stream runs (idle or ended: the pill never shows). */
fun liveStreamPillState(state: LiveStreamState): LiveStreamPillState? =
    if (!state.phase.isRunning) null
    else LiveStreamPillState(state.phase, state.selected?.name.orEmpty(), state.status?.elapsedSeconds ?: 0)

data class LiveStreamState(
    val services: List<LiveStreamServiceOption> = emptyList(),
    val selectedServiceId: String? = null,
    /** The server field's text: entered, or the saved one. Only for services that need a server. */
    val server: String = "",
    /** After a failed Save, the problem copy. */
    val problem: String? = null,
    val keyState: LiveStreamKeyState = LiveStreamKeyState.ABSENT,
    /** The output the stream would have now, or null before a camera states its picture. */
    val quality: LiveStreamQuality? = null,
    /** The selected camera's picture height, for the vertical note. */
    val sourceHeight: Int? = null,
    val showOnMonitor: Boolean = true,
    val eligibility: LiveStreamEligibility = LiveStreamEligibility.NO_CAMERA,
    val phase: LiveStreamPhase = LiveStreamPhase.Idle,
    val status: LiveStreamStatusState? = null,
    val warnings: Set<LiveStreamWarning> = emptySet(),
    /** The Quality choices for the connected source; a picker shows with two or more. */
    val qualityOptions: List<LiveStreamQualityOption> = emptyList(),
    val selectedQualityId: String = "cameraFeed",
    /** While the stream carries the camera's own picture. */
    val cameraStatus: LiveStreamCameraStatus? = null,
    /** With two or more, the start confirmation offers one button per network, hotspot first. */
    val networkChoices: List<LiveStreamNetworkChoice> = emptyList(),
) {
    val showsQualityPicker: Boolean get() = qualityOptions.size > 1
    val selectedQuality: LiveStreamQualityOption? get() = qualityOptions.firstOrNull { it.id == selectedQualityId }

    /** Under the Quality row: why the selected choice is unavailable, or its one-line detail. */
    val qualityDetail: String? get() = selectedQuality?.let { it.unavailableReason ?: it.detail }

    val selected: LiveStreamServiceOption? get() = services.firstOrNull { it.id == selectedServiceId } ?: services.firstOrNull()

    /** The server is plain `rtmp://` on a service that accepts it: the stream travels unencrypted. */
    val plainServer: Boolean
        get() = selected?.acceptsPlainServer == true && selected?.needsServer == true &&
            server.trim().lowercase().startsWith("rtmp://")

    /** The Go live control is shown over the monitor. */
    val showsControl: Boolean
        get() = phase.isRunning || (showOnMonitor && keyState == LiveStreamKeyState.SAVED)

    /** The notice after a stream ended, if it needs one. */
    val notice: String? get() = (phase as? LiveStreamPhase.Ended)?.end?.let(LiveStreamCopy::notice)
}

/** What the live stream surface can ask for. Starting or stopping never sends a camera command. */
interface LiveStreamActions {
    fun selectService(id: String)

    fun setServer(text: String)

    /** Saves [key] (and the entered server) for the selected service; a problem shows on the card. */
    fun saveKey(key: String)

    fun removeKey()

    fun setShowOnMonitor(show: Boolean)

    /** Chooses a Quality option by id; ignored while a stream runs or for an unknown id. */
    fun selectQuality(id: String) {}

    /** Starts over the network [id] after the operator confirmed (one of [LiveStreamState.networkChoices]). */
    fun goLive(network: String) = goLive()

    /** Asks the camera to start its own stream again while the outgoing stream stays up. */
    fun retryCamera() {}

    /** Starts after the operator confirmed. */
    fun goLive()

    /** Stops after the operator confirmed. */
    fun stop()

    /** Starts again with the same settings, without a confirmation (after a background end). */
    fun restart()

    fun dismissNotice()
}
