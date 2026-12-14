package com.opencapture.opencine.dji

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import com.opencapture.opencine.motion.GimbalWaypoint
import com.opencapture.opencine.motion.MotionBounds
import com.opencapture.opencine.vocabulary.CameraCommands
import com.opencapture.opencine.vocabulary.GimbalMode

/**
 * How long a calibration waits for a still head before it centres on the pose it already has.
 * A hand-held phone never quite settles, and a lock is more useful than an endless "hold still".
 */
private const val CALIBRATE_PATIENCE_S: Double = 2.5

/** Consecutive refused targets before the operator is told (about one second at 50 Hz). */
private const val REFUSE_NOTE_AT: Int = 50

/** Consecutive refused targets before a fresh run token is taken (about five seconds). */
private const val RECLAIM_TOKEN_AT: Int = 250

/**
 * Consecutive refused targets before the camera is assumed to be steering the gimbal itself
 * (ActiveTrack, AF-C subject lock) and head tracking steps aside instead of fighting it.
 */
private const val REFUSE_YIELD_AT: Int = 150

/**
 * The phone's own IMU as a head-tracking source, standing in for CMHeadphoneMotionManager.
 *
 * `TYPE_GAME_ROTATION_VECTOR` is preferred over `TYPE_ROTATION_VECTOR`: both are fused by the
 * platform, but game rotation leaves the magnetometer out, so a light stand or a tripod next to
 * the operator cannot swing the pan. A SET-relative lock never needs an absolute heading.
 *
 * Everything here runs on one sensor thread. The only outbound calls are the sink's, which the
 * datalink driver already paces on its serial TX executor.
 *
 * The lock is sticky on purpose. Every transient condition — a stick touch, a programmed move, a
 * datalink rebuild that clears the camera's attitude report for a second, a single target the
 * driver refused — used to end the run and throw the captured forward away, so head tracking
 * worked for a few seconds and then went quiet with nothing on screen to say why. Only a mode
 * the firmware cannot drive, the operator's switch, or a lost link end it now.
 */
public class PhoneHeadTracker(
    context: Context,
    private val sink: Sink,
    private val bounds: MotionBounds = pocketGimbal.bounds,
    private val mounting: HeadTrack.Mounting = HeadTrack.Mounting.SCREEN_FORWARD,
    initialAxes: HeadTrackAxes = HeadTrackAxes.DEFAULT,
) : SensorEventListener {

    /** What the tracker reads from and drives on the live camera session. */
    public interface Sink {
        /** Live, controllable, gimbal idle: head motion may move the gimbal. */
        public fun headTrackCanDrive(): Boolean
        /** Newest gimbal pose, or `null` while it is unknown or stale. */
        public fun liveGimbalPose(): GimbalWaypoint?
        public fun gimbalMode(): GimbalMode
        /** Double-issued stop flags stale targets: an older token must not end a newer run. */
        public fun beginNativeHeadTrack(): Long?
        public fun updateNativeHeadTrack(target: GimbalWaypoint, token: Long): Boolean
        public fun endNativeHeadTrack(token: Long)
        public fun note(text: String)
    }

    private val sensors: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val poseSensor: Sensor? =
        sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val thread: HandlerThread = HandlerThread("opc-head-track").apply { start() }
    private val handler: Handler = Handler(thread.looper)

    private val track = HeadTrackNative(bounds)
    private var quat: HeadTrack.Quat = HeadTrack.Quat.IDENTITY
    private var origin: HeadTrack.Quat = HeadTrack.Quat.IDENTITY
    private var gyro: DoubleArray = doubleArrayOf(0.0, 0.0, 0.0)
    private var measuredAt: Double = Double.NaN

    private var armed: Boolean = false
    private var calibrating: Boolean = false
    private var token: Long? = null
    private var noteBudgetAt: Double = 0.0

    /** How long a calibration waits for a still head before it centres on what it has. */
    private var calibrateStartedAt: Double = Double.NaN

    /** Consecutive targets the driver refused; a refusal is a pause, never an end. */
    private var refused: Int = 0

    /** One note per pause, not one per sensor sample. */
    private var pauseNoted: Boolean = false

    /** Driving was interrupted and the operator has been told; cleared by the next good target. */
    private var degraded: Boolean = false

    /** Someone else moved the gimbal while driving was paused; re-take the reference on resume. */
    private var needsReanchor: Boolean = false

    /** How the head's look maps onto the gimbal axes: the mount fixes the rest. */
    private var axes: HeadTrackAxes = initialAxes

    public val isAvailable: Boolean get() = poseSensor != null && sensors != null

    /** True while a captured forward is driving the gimbal, so a reconnect can keep it. */
    public val hasLock: Boolean get() = armed

    /**
     * Change the axis mapping while the switch is on. The captured forward still holds, but the
     * reference pose has to be re-taken: swapping the axes changes which way the look points, and
     * a target computed from the old reference would jump the gimbal.
     */
    public fun setAxes(value: HeadTrackAxes) {
        if (value == axes) return
        axes = value
        needsReanchor = true
    }

    public fun start(): Boolean {
        val manager = sensors ?: return false
        val sensor = poseSensor ?: return false
        // 50 Hz: gaming rate. The driver suppresses identical payloads and paces at 40 ms, so a
        // faster stream would only add jitter.
        val rate = SensorManager.SENSOR_DELAY_GAME
        val registered = manager.registerListener(this, sensor, rate, handler)
        if (!registered) return false
        gyroSensor?.let { manager.registerListener(this, gyroSensor, rate, handler) }
        return true
    }

    public fun stop() {
        sensors?.unregisterListener(this)
        disarm()
        armed = false
        calibrating = false
        calibrateStartedAt = Double.NaN
        track.reset()
    }

    public fun release() {
        stop()
        thread.quitSafely()
    }

    /** Capture shared forward. Needs a live, in-reach gimbal pose and a still head. */
    public fun calibrate() {
        if (!isAvailable) {
            sink.note("这台手机没有旋转矢量传感器")
            return
        }
        calibrating = true
        calibrateStartedAt = now()
        refused = 0
        // An existing lock keeps driving while the new forward is measured. A calibration that
        // cannot complete (head moving, gimbal parked at a stop) must not take the gimbal away
        // in the middle of a take; it only decides where "forward" is once it succeeds.
        if (!track.isCentered) armed = false
        calibrateLocked()
    }

    /** Operator stop: drop the lock and the native target, keep the sensor stream running. */
    public fun disarm() {
        armed = false
        calibrating = false
        calibrateStartedAt = Double.NaN
        refused = 0
        pauseNoted = false
        degraded = false
        needsReanchor = false
        token?.let { sink.endNativeHeadTrack(it) }
        token = null
        track.reset()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                gyro[0] = event.values[0].toDouble()
                gyro[1] = event.values[1].toDouble()
                gyro[2] = event.values[2].toDouble()
            }

            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                quat = HeadTrack.Quat.fromRotationVector(event.values)
                // SensorEvent timestamps share the boot clock with SystemClock.elapsedRealtimeNanos,
                // the same clock the datalink driver stamps arrivals with.
                measuredAt = event.timestamp / 1_000_000_000.0
                if (calibrating) calibrateLocked()
                if (armed) apply()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun calibrateLocked() {
        if (!HeadTrack.isFresh(measuredAt, now())) {
            noteOnce("正在等待头部动作")
            return
        }
        when (val result = track.center(sink.liveGimbalPose(), gyro[0], gyro[1], gyro[2])) {
            HeadTrackCenter.WAITING_FOR_GIMBAL -> noteOnce("头部追踪正在等待云台")
            HeadTrackCenter.WAITING_FOR_STILL -> {
                val waited = now() - calibrateStartedAt
                if (waited >= CALIBRATE_PATIENCE_S && track.centerForced(sink.liveGimbalPose())) {
                    lock(noted = "头部锁定已设定（未等到完全静止）")
                } else {
                    noteOnce("请保持不动以设定正前方")
                }
            }
            HeadTrackCenter.CENTERED -> lock(noted = "头部锁定已设定，云台开始跟随")
        }
    }

    private fun lock(noted: String) {
        origin = quat
        calibrating = false
        calibrateStartedAt = Double.NaN
        refused = 0
        pauseNoted = false
        degraded = false
        needsReanchor = false
        armed = true
        sink.note(noted)
    }

    private fun apply() {
        val host = sink
        if (!host.headTrackCanDrive()) {
            // A pause, not an end. A stick touch, a programmed move, the camera steering the
            // gimbal itself or a phase change while the feed rejoins must not throw away the
            // captured forward: the next sample resumes.
            needsReanchor = true
            degraded = true
            if (!pauseNoted) {
                pauseNoted = true
                sink.note("头部追踪已暂停")
            }
            return
        }
        pauseNoted = false
        if (!HeadTrack.isFresh(measuredAt, now())) {
            degraded = true
            noteOnce("头部动作丢失，正在等待手机 IMU")
            return
        }
        HeadTrackModes.stop(host.gimbalMode())?.let { stop ->
            disarm()
            host.note(stop.note)
            return
        }
        val live = host.liveGimbalPose()
        if (live == null) {
            // The camera's own attitude report is missing (a datalink rebuild clears it). The
            // lock survives: a rebuild is a gap of a second or two, not the end of the run.
            degraded = true
            needsReanchor = true
            noteOnce("云台反馈中断，正在等待")
            return
        }
        if (needsReanchor && reanchor(live)) needsReanchor = false
        val look = HeadTrack.look(quat, origin, mounting)
        val mapped = axes.mapping(look.first, look.second)
        val target = track.target(mapped.first, mapped.second) ?: return
        val current = token ?: host.beginNativeHeadTrack()?.also { token = it } ?: return
        if (host.updateNativeHeadTrack(target, current)) {
            refused = 0
            if (degraded) {
                degraded = false
                host.note("头部追踪已恢复")
            }
            return
        }
        degraded = true
        refused += 1
        if (refused == REFUSE_NOTE_AT) {
            // Something else moved the gimbal (ActiveTrack following a face, a subject lock, a
            // stick nudge): re-take the reference from where it actually is instead of asking
            // for a point the firmware now calls unreachable.
            host.note("云台没有响应头部追踪，正在重新对齐")
            if (reanchor(live)) return
        }
        if (refused == REFUSE_YIELD_AT) host.note("相机正在自行控制云台，头部追踪暂让位")
        if (refused >= RECLAIM_TOKEN_AT) {
            // The run this token belonged to is gone (the session ended it, or the driver retired
            // the socket). Take a fresh token instead of pushing at a dead one forever.
            refused = 0
            token = host.beginNativeHeadTrack()?.also { token = it }
        }
    }

    /**
     * Re-take the gimbal reference from [live]: the current head pose becomes forward and the
     * target becomes the pose the gimbal already holds, so nothing jumps — the head simply keeps
     * steering from wherever the camera left the gimbal.
     */
    private fun reanchor(live: GimbalWaypoint): Boolean {
        // Clamped: firmware can report a pose a fraction outside the declared reach (a gimbal
        // parked against a stop), and that must not make the reference impossible to take.
        if (!track.centerForced(live.clamped())) return false
        origin = quat
        refused = 0
        return true
    }

    private fun now(): Double = android.os.SystemClock.elapsedRealtimeNanos() / 1_000_000_000.0

    private fun noteOnce(text: String) {
        val at = now()
        if (at - noteBudgetAt < 1.0) return
        noteBudgetAt = at
        sink.note(text)
    }

    /** The wire payload for one target, at the 100 ms horizon the firmware expects. */
    public fun payloadFor(target: GimbalWaypoint): ByteArray? =
        CameraCommands.gimbalTimedTarget(
            yawDeg = target.yawDeg,
            nativePitchDeg = target.nativePitchDeg ?: return null,
            duration = 0.1,
            wire = NativePitchWire.CONTINUOUS,
        )
}
