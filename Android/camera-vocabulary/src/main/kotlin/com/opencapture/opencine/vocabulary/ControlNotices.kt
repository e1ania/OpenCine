package com.opencapture.opencine.vocabulary

/**
 * Why the camera refused a control change, or did not keep it, in the words the operator reads.
 * One set of notices for every app and platform: Swift `ControlRefusal` reads the same rows of
 * `Fixtures/control-notices.tsv`. An integration maps its protocol answers onto these cases, so
 * "the camera was busy" never reads as "the setting is locked".
 */
public enum class ControlRefusal(
    /** The sentence after the setting name, also the message of a platform error. */
    public val detail: String,
) {
    /** The camera was busy (autofocus, a capture or a card write). Trying again can work. */
    CAMERA_BUSY("相机忙，请稍后再试。"),

    /** The camera's current mode or state does not allow the change. */
    NOT_ALLOWED_NOW("相机当前模式下不允许此操作。"),

    /** The body's own control lock holds this setting, as its readback says. */
    CONTROL_LOCKED("相机上已锁定（控制锁定）。"),

    /** The camera does not accept the requested value. */
    VALUE_NOT_ACCEPTED("相机不接受该数值。"),

    /** The camera does not support this setting. */
    NOT_SUPPORTED("这台相机不支持。"),

    /** The camera answered, but its readback kept the old value. */
    NOT_APPLIED("相机没有应用该改动。"),

    /** A dial on the body owns this value until the camera hands control to the app. */
    SET_ON_CAMERA_DIAL("需在相机拨盘上设置。"),

    /** A refusal the camera gave no reason for. */
    REFUSED("相机拒绝了该改动。"),
    ;

    /** The one-line notice for a change to [setting], for example "ISO: 相机忙，请稍后再试。" */
    public fun notice(setting: String): String = "$setting: $detail"

    /**
     * True when the same request can succeed unchanged once the camera is free; every other
     * refusal needs the operator or the camera to change something first.
     */
    public val isTransient: Boolean get() = this == CAMERA_BUSY
}

/**
 * Why a control tile is greyed. The tile shows it as a visible one-line notice when tapped, not
 * only as spoken accessibility text (Swift `ControlUnavailability`, same fixture rows).
 */
public enum class ControlUnavailability(public val detail: String) {
    /** The camera has not reported this setting. */
    NOT_REPORTED("相机未上报该项。"),

    /** The camera sets this value itself in its current mode (an automatic program or Auto ISO). */
    CAMERA_CONTROLLED("该模式下由相机控制。"),

    /** The setting can be read but not changed in the camera's current mode. */
    READ_ONLY_IN_MODE("相机当前模式下只读。"),

    /** A dial on the body owns this value. */
    SET_ON_CAMERA_DIAL("需在相机拨盘上设置。"),

    /** The camera does not allow this change while it records. */
    LOCKED_WHILE_RECORDING("录制中已锁定。"),

    /**
     * The camera takes the change but it does nothing in the current mode (exposure compensation
     * in M with manual ISO).
     */
    NO_EFFECT_IN_MODE("相机当前模式下无效。"),
    ;

    /** The one-line notice for [setting], for example "Mode: 需在相机拨盘上设置。" */
    public fun notice(setting: String): String = "$setting: $detail"
}
