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
 * The phone's own IMU as a head-tracking source, standing in for CMHeadphoneMotionManager.
 *
 * `TYPE_GAME_ROTATION_VECTOR` is preferred over `TYPE_ROTATION_VECTOR`: both are fused by the
 * platform, but game rotation leaves the magnetometer out, so a light stand or a tripod next to
 * the operator cannot swing the pan. A SET-relative lock never needs an absolute heading.
 *
 * Everything here runs on one sensor thread. The only outbound calls are the sink's, which the
 * datalink driver already paces on its serial TX executor.
 */
public class PhoneHeadTracker(
    context: Context,
    private val sink: Sink,
    private val bounds: MotionBounds = pocketGimbal.bounds,
    private val mounting: HeadTrack.Mounting = HeadTrack.Mounting.SCREEN_FORWARD,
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

    public val isAvailable: Boolean get() = poseSensor != null && sensors != null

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
        track.reset()
    }

    public fun release() {
        stop()
        thread.quitSafely()
    }

    /** Capture shared forward. Needs a live, in-reach gimbal pose and a still head. */
    public fun calibrate() {
        if (!isAvailable) {
            sink.note("This phone has no rotation vector sensor")
            return
        }
        calibrating = true
        armed = false
        calibrateLocked()
    }

    /** Operator stop: drop the lock and the native target, keep the sensor stream running. */
    public fun disarm() {
        armed = false
        calibrating = false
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
                if (calibrating) calibrateLocked() else if (armed) apply()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun calibrateLocked() {
        if (!HeadTrack.isFresh(measuredAt, now())) {
            noteOnce("Waiting for head motion")
            return
        }
        when (val result = track.center(sink.liveGimbalPose(), gyro[0], gyro[1], gyro[2])) {
            HeadTrackCenter.WAITING_FOR_GIMBAL -> noteOnce("Head tracking waiting for gimbal")
            HeadTrackCenter.WAITING_FOR_STILL -> noteOnce("Hold still to set forward")
            HeadTrackCenter.CENTERED -> {
                origin = quat
                calibrating = false
                armed = true
                sink.note("Head lock set. Gimbal follows")
            }
        }
    }

    private fun apply() {
        val host = sink
        if (!host.headTrackCanDrive()) {
            disarm()
            return
        }
        if (!HeadTrack.isFresh(measuredAt, now())) {
            disarm()
            sink.note("Head motion lost. Waiting for the phone IMU")
            return
        }
        HeadTrackModes.stop(host.gimbalMode())?.let { stop ->
            disarm()
            host.note(stop.note)
            return
        }
        host.liveGimbalPose() ?: run {
            disarm()
            return
        }
        val look = HeadTrack.look(quat, origin, mounting)
        val target = track.target(look.first, look.second) ?: run {
            disarm()
            return
        }
        val current = token ?: host.beginNativeHeadTrack()?.also { token = it } ?: return
        if (!host.updateNativeHeadTrack(target, current)) {
            disarm()
            host.note(HeadTrackModes.pastReach.note)
        }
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
