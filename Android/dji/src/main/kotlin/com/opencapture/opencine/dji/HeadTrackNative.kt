package com.opencapture.opencine.dji

import com.opencapture.opencine.motion.GimbalWaypoint
import com.opencapture.opencine.motion.MotionBounds
import com.opencapture.opencine.vocabulary.GimbalMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Head-look math for the phone IMU path: the Kotlin twin of OpenCineMotion's `HeadTrack`.
 *
 * Look is the SET-relative nose direction. It is computed from quaternions, never from Euler
 * yaw: a nod while the head is yawed makes Euler yaw wobble, and the gimbal drifts diagonally.
 *
 * Android's sensor frame is +X right, +Y up (screen top), +Z out of the screen. A phone strapped
 * with its screen facing forward therefore points its nose along +Z; [Mounting] rewrites that for
 * other mounts. Whatever the mount, the operator calibrates once and the frame cancels out.
 */
public object HeadTrack {
    /** Still enough to capture shared forward, in rad/s (about 4.6 deg/s). */
    public const val STILL_RAD_PER_SEC: Double = 0.08

    /** A Core Motion or SensorEvent measurement older than this is not a head pose. */
    public const val MAX_SAMPLE_AGE: Double = 0.2

    public data class Vec3(val x: Double, val y: Double, val z: Double)

    public data class Quat(val w: Double, val x: Double, val y: Double, val z: Double) {
        public val conjugate: Quat get() = Quat(w, -x, -y, -z)

        public fun times(r: Quat): Quat = Quat(
            w * r.w - x * r.x - y * r.y - z * r.z,
            w * r.x + x * r.w + y * r.z - z * r.y,
            w * r.y - x * r.z + y * r.w + z * r.x,
            w * r.z + x * r.y - y * r.x + z * r.w,
        )

        public fun rotate(v: Vec3): Vec3 {
            val p = Quat(0.0, v.x, v.y, v.z)
            val r = times(p).times(conjugate)
            return Vec3(r.x, r.y, r.z)
        }

        public companion object {
            public val IDENTITY: Quat = Quat(1.0, 0.0, 0.0, 0.0)

            /** Android's `TYPE_ROTATION_VECTOR` layout: x, y, z, w. */
            public fun fromRotationVector(values: FloatArray): Quat =
                Quat(values[3].toDouble(), values[0].toDouble(), values[1].toDouble(), values[2].toDouble())
        }
    }

    /** Which device axis points out of the operator's face for a given mount. */
    public enum class Mounting(public val nose: Vec3) {
        /** Screen faces the subject; the nose is +Z. */
        SCREEN_FORWARD(Vec3(0.0, 0.0, 1.0)),

        /** Screen faces the operator, clipped inside a cap; the nose is -Z. */
        SCREEN_BACKWARD(Vec3(0.0, 0.0, -1.0)),
    }

    public fun gyroMagnitude(lookRight: Double, lookUp: Double, yaw: Double = 0.0): Double =
        sqrt(lookRight * lookRight + lookUp * lookUp + yaw * yaw)

    public fun wrapDeg(deg: Double): Double {
        var d = deg % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }

    /** Keep panning past +-180 as one continuous look instead of snapping to the far stop. */
    public fun unwrap(wrapped: Double, previous: Double): Double = previous + wrapDeg(wrapped - previous)

    /** SET-relative look in degrees: +right and +up from the calibrated forward. */
    public fun look(
        current: Quat,
        origin: Quat,
        mounting: Mounting = Mounting.SCREEN_FORWARD,
    ): Pair<Double, Double> {
        val v = origin.conjugate.times(current).rotate(mounting.nose)
        val right = atan2(v.x, v.z) * 180.0 / PI
        val up = atan2(v.y, hypot(v.x, v.z)) * 180.0 / PI
        return right to up
    }

    /** Measurement timestamps, not arrival times, decide freshness. */
    public fun isFresh(measuredAt: Double?, now: Double): Boolean {
        if (measuredAt == null || !measuredAt.isFinite() || !now.isFinite()) return false
        val age = now - measuredAt
        return age >= 0.0 && age <= MAX_SAMPLE_AGE
    }
}

/** Why head tracking cannot drive the gimbal at all; the caller stops and shows [note] once. */
public data class HeadTrackStop(val reason: String, val note: String)

/**
 * How the head's look direction maps onto the gimbal axes.
 *
 * A mount decides what "right" and "up" mean, and a clamp-, hat- or tripod-mounted phone rarely
 * points the way the default assumes. [swap] crosses the two axes first (a nod pans, a turn
 * tilts), then the two inverts flip a sign each, so the operator can correct a mirrored or a
 * rotated mount without a different build. Nothing here changes the lock: shared forward is
 * still captured once, and these only reshape the target computed from it.
 */
public data class HeadTrackAxes(
    /** Up becomes down: a nod up tilts the gimbal down. */
    public val invertPitch: Boolean = false,
    /** Left becomes right: turning the head left pans the gimbal right. */
    public val invertYaw: Boolean = false,
    /** Pitch and left/right trade places: a nod pans, a turn tilts. */
    public val swapAxes: Boolean = false,
) {
    /** [rightDeg] and [upDeg] as the gimbal should see them. Swap first, then the sign flips. */
    public fun mapping(rightDeg: Double, upDeg: Double): Pair<Double, Double> {
        val right = if (swapAxes) upDeg else rightDeg
        val up = if (swapAxes) rightDeg else upDeg
        return (if (invertYaw) -right else right) to (if (invertPitch) -up else up)
    }

    public companion object {
        public val DEFAULT: HeadTrackAxes = HeadTrackAxes()
    }
}

public enum class HeadTrackCenter {
    CENTERED,
    WAITING_FOR_GIMBAL,
    WAITING_FOR_STILL,
}

/**
 * Shared-forward head lock mapped to camera-native angular targets.
 *
 * The reach is the gimbal's own declared pan/tilt range, and native pitch is not display pitch:
 * it falls one degree per degree of look-up tilt, continuously around the calibration pose, so a
 * target is never wrapped across +-180 to the far side.
 */
public class HeadTrackNative(private val bounds: MotionBounds) {
    public var origin: GimbalWaypoint? = null
        private set
    public var lastTarget: GimbalWaypoint? = null
        private set

    private var lookRight = 0.0
    private var lookUp = 0.0

    public val isCentered: Boolean get() = origin != null

    public fun reset() {
        origin = null
        lastTarget = null
        lookRight = 0.0
        lookUp = 0.0
    }

    /** Capture shared forward: a fresh, in-reach gimbal pose plus a still head. */
    public fun center(
        pose: GimbalWaypoint?,
        gyroRight: Double,
        gyroUp: Double,
        gyroYaw: Double,
    ): HeadTrackCenter {
        if (!isCentrable(pose)) return HeadTrackCenter.WAITING_FOR_GIMBAL
        if (HeadTrack.gyroMagnitude(gyroRight, gyroUp, gyroYaw) >= HeadTrack.STILL_RAD_PER_SEC) {
            return HeadTrackCenter.WAITING_FOR_STILL
        }
        adopt(pose!!)
        return HeadTrackCenter.CENTERED
    }

    /**
     * Capture shared forward without waiting for a still head. A hand-held phone never quite
     * settles, and an operator who keeps moving must still end up with a lock instead of a
     * calibration that waits forever.
     */
    public fun centerForced(pose: GimbalWaypoint?): Boolean {
        if (!isCentrable(pose)) return false
        adopt(pose!!)
        return true
    }

    private fun isCentrable(pose: GimbalWaypoint?): Boolean {
        if (pose == null || pose.nativePitchDeg == null) return false
        if (!pose.yawDeg.isFinite() || !pose.pitchDeg.isFinite()) return false
        return pose in bounds
    }

    private fun adopt(pose: GimbalWaypoint) {
        origin = pose
        lastTarget = pose
        lookRight = 0.0
        lookUp = 0.0
    }

    public fun target(lookRightDeg: Double, lookUpDeg: Double): GimbalWaypoint? {
        val origin = origin ?: return null
        val native = origin.nativePitchDeg ?: return null
        if (!lookRightDeg.isFinite() || !lookUpDeg.isFinite()) return null

        lookRight = HeadTrack.unwrap(lookRightDeg, lookRight)
        lookUp = HeadTrack.unwrap(lookUpDeg, lookUp)

        val yaw = (origin.yawDeg + lookRight).coerceIn(bounds.pan.start, bounds.pan.endInclusive)
        val pitch = (origin.pitchDeg + lookUp).coerceIn(bounds.tilt.start, bounds.tilt.endInclusive)
        // Wrap the native pitch the way the program runner rebases one (`planFromLive`): the
        // firmware reports it in ±180°, and a raw `native - delta` walks straight out of that
        // window on the up side, which made the target unreachable and stopped every tilt up
        // while tilt down kept working.
        val point = GimbalWaypoint(yaw, pitch, origin.zoom, HeadTrack.wrapDeg(native - (pitch - origin.pitchDeg)))
        lastTarget = point
        return point
    }
}

/** Modes this firmware drives with absolute targets. FPV and Direction Lock are refused. */
public object HeadTrackModes {
    public val driven: Set<GimbalMode> = setOf(GimbalMode.FOLLOW, GimbalMode.TILT_LOCKED)

    public fun stop(mode: GimbalMode): HeadTrackStop? =
        if (mode in driven) null
        else HeadTrackStop(
            reason = "mode=${mode.name}",
            note = "在${mode.label}模式下不做头部追踪。请切换到「跟随」或「俯仰锁定」，然后重新标定",
        )

    public val pastReach: HeadTrackStop = HeadTrackStop(
        reason = "pastReach",
        note = "云台已超出头部追踪范围。请先回中，再重新标定",
    )
}
