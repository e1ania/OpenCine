package com.opencapture.opencine.vocabulary

/**
 * Why a camera will not start recording, in the words every app shows. A protocol decodes its own
 * reasons into these entries (Nikon: Swift `NikonRecordProhibition`); they are listed most
 * actionable first, so the first of several is the one a notice names.
 *
 * Swift twin: `RecordBlock` (OpenCineCameraVocabulary). Both read `Fixtures/record-notices.tsv`.
 */
public enum class RecordBlock(
    /** The sentence after "Not recording: ". */
    public val detail: String,
) {
    NO_CARD("相机内没有存储卡。"),
    CARD_ERROR("存储卡错误，请检查。"),
    CARD_UNFORMATTED("请在相机内格式化存储卡。"),
    CARD_WRITE_PROTECTED("存储卡处于写保护。"),
    CARD_FULL("存储卡已满。"),

    /** The chosen codec needs a faster card or a different card format. */
    CODEC_NEEDS_FASTER_CARD("该编码需要 CFexpress 或 exFAT 存储卡。"),
    PHOTO_MODE("请把相机切到视频模式。"),
    LIVE_VIEW_ZOOMED("请退出相机上的变焦。"),

    /** The camera is not taking remote control of recording now. */
    REMOTE_NOT_ALLOWED("相机当前不允许远程录制。"),

    /** External-recorder sync waits with no card in the camera. */
    WAITING_FOR_RECORDER("正在等待外录机，且没有存储卡。"),

    /** Log output over HDMI blocks card recording from a remote host. */
    LOG_OUTPUT_ON("请关闭相机上的 N-Log HDMI 输出。"),

    /** 10-bit HDMI output at a heavy frame size blocks card recording. */
    HDMI_OVERLOAD("该画幅下的 10-bit HDMI 输出会阻止机内录制。"),
    SEQUENCE_ERROR("相机报告了序列错误。"),
    LENS_ERROR("镜头错误，请检查镜头。"),

    /** Clips or images from the last take are still being written. */
    STILL_WRITING("仍在写入存储卡。"),
    ALREADY_RECORDING("相机已在录制中。"),
    CAMERA_BUSY("相机忙，请稍后再试。"),
    LIVE_VIEW_OFF("实时取景已关闭。"),
    NOT_ALLOWED_NOW("Not allowed in the camera's current mode."),

    /** The camera refused and gave no reason. */
    REFUSED("相机拒绝了该操作。"),
    ;

    /** The red notice for a start this reason blocked. */
    public val notice: String get() = NOTICE_PREFIX + detail

    /**
     * False for a short-lived state (the last take still writing, a busy camera, a take already
     * running): it dims the record control but is not announced when it appears.
     */
    public val isAnnounced: Boolean
        get() = this != STILL_WRITING && this != ALREADY_RECORDING && this != CAMERA_BUSY

    public companion object {
        public const val NOTICE_PREFIX: String = "Not recording: "

        /** The reason a notice names among several: the most actionable one. */
        public fun primary(blocks: Collection<RecordBlock>): RecordBlock? = entries.firstOrNull { it in blocks }
    }
}

/** Why a running take stopped without the operator asking. Swift twin: `RecordInterruption`. */
public enum class RecordInterruption(public val detail: String) {
    /** The card could not keep up with the recording's data rate. */
    CARD_TOO_SLOW("存储卡速度不足。"),
    CAMERA_ERROR("相机报告了错误。"),
    ;

    /** The red notice for the interrupted take. */
    public val notice: String get() = NOTICE_PREFIX + detail

    public companion object {
        public const val NOTICE_PREFIX: String = "Recording stopped: "
    }
}

/**
 * How loud a monitor notice is, so the operator can tell "ISO refused" from "not rolling" without
 * reading it. Derived from the shared sentences, so a notice built from them carries its colour
 * through any note channel. Swift twin: `NoticeSeverity`.
 */
public enum class NoticeSeverity {
    /** A confirmation or hint. */
    NEUTRAL,

    /** A refused or unavailable setting (yellow). */
    WARNING,

    /** A record start that failed or a take that stopped (red). */
    FAILURE,
    ;

    public companion object {
        private val WARNING_DETAILS: List<String> =
            ControlRefusal.entries.map { it.detail } + ControlUnavailability.entries.map { it.detail }

        public fun of(notice: String): NoticeSeverity =
            when {
                notice.startsWith(RecordBlock.NOTICE_PREFIX) ||
                    notice.startsWith(RecordInterruption.NOTICE_PREFIX) -> FAILURE
                WARNING_DETAILS.any { notice.endsWith(": $it") } -> WARNING
                else -> NEUTRAL
            }
    }
}
