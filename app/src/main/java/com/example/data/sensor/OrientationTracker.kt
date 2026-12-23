package com.example.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import com.example.core.logging.SinfigLogger
import com.example.core.logging.TraceCategory
import com.example.core.math.SignalMath
import com.example.core.model.OrientationReading
import com.example.core.model.SensorAccuracy
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs

class OrientationTracker(private val context: Context) {
  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private val displayManager = context.getSystemService(DisplayManager::class.java)

  @Volatile
  private var smoothingAlpha: Float = 0.18f

  fun setSmoothingAlpha(alpha: Float) {
    smoothingAlpha = alpha.coerceIn(0.05f, 0.45f)
  }

  fun observeOrientation(): Flow<OrientationReading> = callbackFlow {
    val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val geoRotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    val sourceName: String
    val useAccelMagFallback: Boolean

    when {
      rotationVector != null -> {
        sourceName = "Rotation Vector"
        useAccelMagFallback = false
      }
      geoRotationVector != null -> {
        sourceName = "Geomagnetic Vector"
        useAccelMagFallback = false
      }
      accelerometer != null && magnetometer != null -> {
        sourceName = "Accel + Mag"
        useAccelMagFallback = true
      }
      else -> {
        SinfigLogger.error(TraceCategory.SENSOR, "No compass/rotation sensor available")
        trySend(
          OrientationReading(
            accuracy = SensorAccuracy.UNRELIABLE,
            sensorSource = "No Compass Sensor",
            hasValidReading = false,
          ),
        )
        awaitClose { }
        return@callbackFlow
      }
    }

    SinfigLogger.info(
      TraceCategory.SENSOR,
      "Sensor fusion active",
      "source=$sourceName, mag=${magnetometer != null}, accel=${accelerometer != null}",
    )

    val rotationMatrix = FloatArray(9)
    val remappedMatrix = FloatArray(9)
    val orientationAngles = FloatArray(3)
    val lastAccel = FloatArray(3)
    val lastMag = FloatArray(3)
    var hasAccel = false
    var hasMag = false

    var initialized = false
    var smoothAzimuth = 0f
    var smoothPitch = 0f
    var smoothRoll = 0f
    var currentAccuracy = SensorAccuracy.MEDIUM
    var lastEmitMs = 0L
    var lastLoggedUpright: Boolean? = null
    var lastLoggedAccuracy: SensorAccuracy? = null

    fun mapAccuracy(raw: Int): SensorAccuracy = when (raw) {
      SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> SensorAccuracy.HIGH
      SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> SensorAccuracy.MEDIUM
      SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorAccuracy.LOW
      else -> SensorAccuracy.UNRELIABLE
    }

    fun emitFromMatrix(matrix: FloatArray) {
      val nowMs = System.currentTimeMillis()
      if (initialized && nowMs - lastEmitMs < 32L) return

      val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
      val rotationDeg = when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
      }
      val (axisX, axisY) = when (rotation) {
        Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
        Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
        Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
        else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
      }

      val ok = SensorManager.remapCoordinateSystem(matrix, axisX, axisY, remappedMatrix)
      val sourceMatrix = if (ok) remappedMatrix else matrix
      SensorManager.getOrientation(sourceMatrix, orientationAngles)

      val rawAzimuth = SignalMath.normalizeAzimuth(Math.toDegrees(orientationAngles[0].toDouble()).toFloat())
      // Pitch (Z-axis elevation): 0° flat face-up, +90° vertical upright pointing ahead, -90° face-down
      val rawPitch = (-Math.toDegrees(orientationAngles[1].toDouble()).toFloat()).coerceIn(-90f, 90f)
      val rawRoll = Math.toDegrees(orientationAngles[2].toDouble()).toFloat().coerceIn(-180f, 180f)

      // Hysteresis around 52°/58° prevents jittery gimbal switching when holding near that angle
      val useUpright = when (lastLoggedUpright) {
        true -> abs(rawPitch) > 50f
        else -> abs(rawPitch) > 56f
      }
      val finalAzimuth = if (useUpright) {
        val uprightMatrix = FloatArray(9)
        if (SensorManager.remapCoordinateSystem(
            sourceMatrix,
            SensorManager.AXIS_X,
            SensorManager.AXIS_Z,
            uprightMatrix,
          )
        ) {
          val uprightAngles = FloatArray(3)
          SensorManager.getOrientation(uprightMatrix, uprightAngles)
          SignalMath.normalizeAzimuth(Math.toDegrees(uprightAngles[0].toDouble()).toFloat())
        } else {
          rawAzimuth
        }
      } else {
        rawAzimuth
      }

      if (lastLoggedUpright != useUpright) {
        lastLoggedUpright = useUpright
        SinfigLogger.info(
          TraceCategory.SENSOR,
          if (useUpright) "Z-axis upright remap ON" else "Z-axis planar remap ON",
          "pitch=${rawPitch.toInt()}°, rot=${rotationDeg}°",
        )
      }

      val alpha = smoothingAlpha
      if (!initialized) {
        smoothAzimuth = finalAzimuth
        smoothPitch = rawPitch
        smoothRoll = rawRoll
        initialized = true
      } else {
        smoothAzimuth = SignalMath.smoothAngleDeg(smoothAzimuth, finalAzimuth, alpha)
        smoothPitch = SignalMath.smoothLinear(smoothPitch, rawPitch, alpha)
        smoothRoll = SignalMath.smoothAngleDeg(smoothRoll + 180f, rawRoll + 180f, alpha) - 180f
      }

      lastEmitMs = nowMs
      trySend(
        OrientationReading(
          azimuthDeg = smoothAzimuth,
          pitchDeg = smoothPitch,
          rollDeg = smoothRoll,
          usedUprightRemap = useUpright,
          displayRotationDeg = rotationDeg,
          accuracy = currentAccuracy,
          sensorSource = sourceName,
          timestampMs = nowMs,
          hasValidReading = true,
        ),
      )
    }

    val listener = object : SensorEventListener {
      override fun onSensorChanged(event: SensorEvent) {
        if (event.accuracy != SensorManager.SENSOR_STATUS_NO_CONTACT) {
          if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD ||
            event.sensor.type == Sensor.TYPE_ROTATION_VECTOR ||
            event.sensor.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR
          ) {
            val mapped = mapAccuracy(event.accuracy)
            if (mapped != lastLoggedAccuracy) {
              lastLoggedAccuracy = mapped
              currentAccuracy = mapped
              if (mapped == SensorAccuracy.LOW || mapped == SensorAccuracy.UNRELIABLE) {
                SinfigLogger.warn(TraceCategory.SENSOR, "Compass accuracy dropped", "level=${mapped.label}")
              } else {
                SinfigLogger.info(TraceCategory.SENSOR, "Compass accuracy updated", "level=${mapped.label}")
              }
            }
          }
        }

        when (event.sensor.type) {
          Sensor.TYPE_ROTATION_VECTOR,
          Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
          -> {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
            emitFromMatrix(rotationMatrix)
          }
          Sensor.TYPE_ACCELEROMETER -> {
            System.arraycopy(event.values, 0, lastAccel, 0, 3)
            hasAccel = true
            if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMag)) {
              emitFromMatrix(rotationMatrix)
            }
          }
          Sensor.TYPE_MAGNETIC_FIELD -> {
            System.arraycopy(event.values, 0, lastMag, 0, 3)
            hasMag = true
            if (hasAccel && SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMag)) {
              emitFromMatrix(rotationMatrix)
            }
          }
        }
      }

      override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD ||
          sensor?.type == Sensor.TYPE_ROTATION_VECTOR ||
          sensor?.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR
        ) {
          currentAccuracy = mapAccuracy(accuracy)
        }
      }
    }

    if (!useAccelMagFallback) {
      val primary = rotationVector ?: geoRotationVector
      sensorManager.registerListener(listener, primary, SensorManager.SENSOR_DELAY_GAME)
      magnetometer?.let {
        sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL)
      }
    } else {
      sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
      sensorManager.registerListener(listener, magnetometer, SensorManager.SENSOR_DELAY_GAME)
    }

    awaitClose {
      sensorManager.unregisterListener(listener)
    }
  }
}
