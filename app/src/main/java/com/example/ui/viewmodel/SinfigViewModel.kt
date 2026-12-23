package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.math.SignalMath
import com.example.core.model.AppDestination
import com.example.core.model.AppPreferences
import com.example.core.model.LockTarget
import com.example.core.model.OrientationReading
import com.example.core.model.SavedSpot
import com.example.core.model.SectorBin
import com.example.core.model.SignalHistoryPoint
import com.example.core.model.SignalReading
import com.example.core.model.SimSubscriptionInfo
import com.example.core.model.SpeedProbeResult
import com.example.core.model.ThemePreference
import com.example.data.feedback.LockFeedbackManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.SinfigDatabase
import com.example.data.local.SpotRepository
import com.example.data.network.ThroughputProbe
import com.example.data.sensor.OrientationTracker
import com.example.data.telephony.CellularSignalMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

data class SinfigUiState(
  val currentDestination: AppDestination = AppDestination.FIND,
  val hasLocationPermission: Boolean = false,
  val hasPhoneStatePermission: Boolean = false,
  val subscriptions: List<SimSubscriptionInfo> = emptyList(),
  val activeSubId: Int? = null,
  val orientation: OrientationReading = OrientationReading(),
  val signal: SignalReading = SignalReading(),
  val sectors: List<SectorBin> = SignalMath.emptySectors(),
  val history: List<SignalHistoryPoint> = emptyList(),
  val autoPeakTarget: LockTarget? = null,
  val lockedTarget: LockTarget? = null,
  val isAlignedLocked: Boolean = false,
  val alignmentScore: Float = 0f,
  val totalSamples: Int = 0,
  val sampledSectorCount: Int = 0,
  val lastModemAgeMs: Long = 0L,
  val probeResult: SpeedProbeResult = SpeedProbeResult(),
  val savedSpots: List<SavedSpot> = emptyList(),
  val preferences: AppPreferences = AppPreferences(),
  val showCalibrateSheet: Boolean = false,
  val showSaveSpotDialog: Boolean = false,
  val snackbarMessage: String? = null,
) {
  /** Active guidance target: manual lock takes priority, otherwise auto-detected peak. */
  val activeTarget: LockTarget? get() = lockedTarget ?: autoPeakTarget

  val scanCoverageFraction: Float
    get() = sampledSectorCount.toFloat() / SignalMath.SECTOR_COUNT.toFloat()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SinfigViewModel(application: Application) : AndroidViewModel(application) {
  private val orientationTracker = OrientationTracker(application)
  private val signalMonitor = CellularSignalMonitor(application)
  private val feedbackManager = LockFeedbackManager(application)
  private val throughputProbe = ThroughputProbe()
  private val prefsRepo = PreferencesRepository(application)
  private val spotRepo = SpotRepository(SinfigDatabase.getInstance(application).savedSpotDao())

  private val _uiState = MutableStateFlow(SinfigUiState())
  val uiState: StateFlow<SinfigUiState> = _uiState.asStateFlow()

  private val _subTrigger = MutableStateFlow<Pair<Int?, Int>>(null to 0)
  private var sensorJob: Job? = null
  private var signalJob: Job? = null
  private var lastSectorIdx = -1
  private var wasAlignedLocked = false

  val preferencesFlow: StateFlow<AppPreferences> = prefsRepo.preferences.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = AppPreferences(),
  )

  init {
    refreshPermissionsAndSims()

    viewModelScope.launch {
      prefsRepo.preferences.collect { prefs ->
        orientationTracker.setSmoothingAlpha(prefs.smoothingAlpha)
        _uiState.update { state ->
          val nextSub = prefs.preferredSubId ?: state.activeSubId
          state.copy(preferences = prefs, activeSubId = nextSub)
        }
      }
    }

    viewModelScope.launch {
      spotRepo.spots.collect { spots ->
        _uiState.update { it.copy(savedSpots = spots) }
      }
    }

    viewModelScope.launch {
      _subTrigger
        .map { it }
        .distinctUntilChanged()
        .collect { (subId, _) ->
          restartSignalStream(subId)
        }
    }

    startOrientationStream()
    restartSignalStream(null)
  }

  fun refreshPermissionsAndSims() {
    val hasLoc = signalMonitor.hasLocationPermission()
    val hasPhone = signalMonitor.hasPhoneStatePermission()
    val sims = if (hasPhone) signalMonitor.getActiveSubscriptions() else emptyList()
    val defaultSub = _uiState.value.preferences.preferredSubId
      ?: signalMonitor.resolveDefaultDataSubscriptionId()
      ?: sims.firstOrNull()?.subscriptionId

    _uiState.update { state ->
      state.copy(
        hasLocationPermission = hasLoc,
        hasPhoneStatePermission = hasPhone,
        subscriptions = sims,
        activeSubId = defaultSub,
      )
    }
    _subTrigger.update { (defaultSub to it.second + 1) }
  }

  private fun startOrientationStream() {
    sensorJob?.cancel()
    sensorJob = viewModelScope.launch {
      orientationTracker.observeOrientation().collect { orientation ->
        val state = _uiState.value
        val currentIdx = SignalMath.sectorIndex(orientation.azimuthDeg)
        val crossedSector = lastSectorIdx != -1 && currentIdx != lastSectorIdx
        lastSectorIdx = currentIdx

        val target = state.activeTarget
        val tolerance = state.preferences.toleranceDeg
        val alignment = if (target != null && orientation.hasValidReading) {
          SignalMath.alignmentFactor(
            currentAzimuth = orientation.azimuthDeg,
            currentPitch = orientation.pitchDeg,
            currentRoll = orientation.rollDeg,
            target = target,
            toleranceDeg = tolerance,
          )
        } else 0f

        val isAlignedNow = if (target != null && orientation.hasValidReading) {
          val azDiff = abs(SignalMath.shortestAngleDelta(orientation.azimuthDeg, target.azimuthDeg))
          val pitchDiff = abs(orientation.pitchDeg - target.pitchDeg)
          azDiff <= tolerance && pitchDiff <= (tolerance + 10f)
        } else false

        if (isAlignedNow && !wasAlignedLocked && state.lockedTarget != null) {
          feedbackManager.pulseLockAcquired(
            haptics = state.preferences.hapticsEnabled,
            audio = state.preferences.audioPingEnabled,
          )
        } else if (crossedSector && state.lockedTarget == null && state.signal.hasLiveMetrics) {
          feedbackManager.pulseSectorTick(state.preferences.hapticsEnabled)
        }
        wasAlignedLocked = isAlignedNow

        val modemAge = if (state.signal.timestampMs > 0L) {
          (System.currentTimeMillis() - state.signal.timestampMs).coerceAtLeast(0L)
        } else 0L

        _uiState.update {
          it.copy(
            orientation = orientation,
            alignmentScore = alignment,
            isAlignedLocked = isAlignedNow,
            lastModemAgeMs = modemAge,
          )
        }
      }
    }
  }

  private fun restartSignalStream(subscriptionId: Int?) {
    signalJob?.cancel()
    signalJob = viewModelScope.launch {
      signalMonitor.observeSignal(subscriptionId).collect { reading ->
        _uiState.update { state ->
          val orientation = state.orientation
          val updatedSectors = if (orientation.hasValidReading && reading.hasLiveMetrics) {
            SignalMath.recordIntoSector(
              sectors = state.sectors,
              azimuthDeg = orientation.azimuthDeg,
              pitchDeg = orientation.pitchDeg,
              rollDeg = orientation.rollDeg,
              reading = reading,
            )
          } else {
            state.sectors
          }

          val newHistory = if (reading.hasLiveMetrics) {
            val rsrpVal = reading.rsrpDbm ?: reading.dbmFallback ?: -120
            val point = SignalHistoryPoint(
              timestampMs = reading.timestampMs,
              rsrpDbm = rsrpVal,
              sinrDb = reading.sinrDb,
              score = reading.qualityScore,
              azimuthDeg = orientation.azimuthDeg,
            )
            (state.history + point).takeLast(60)
          } else {
            state.history
          }

          val peak = SignalMath.findBestPeakTarget(updatedSectors)
          val sampledCount = updatedSectors.count { it.isSampled }
          val totalSamples = if (reading.hasLiveMetrics) state.totalSamples + 1 else state.totalSamples

          state.copy(
            signal = reading,
            sectors = updatedSectors,
            history = newHistory,
            autoPeakTarget = peak,
            sampledSectorCount = sampledCount,
            totalSamples = totalSamples,
            lastModemAgeMs = 0L,
          )
        }
      }
    }
  }

  fun selectDestination(destination: AppDestination) {
    _uiState.update { it.copy(currentDestination = destination) }
  }

  fun selectSim(subscriptionId: Int) {
    viewModelScope.launch {
      prefsRepo.setPreferredSubId(subscriptionId)
    }
    _uiState.update {
      it.copy(
        activeSubId = subscriptionId,
        sectors = SignalMath.emptySectors(),
        history = emptyList(),
        autoPeakTarget = null,
        lockedTarget = null,
        sampledSectorCount = 0,
        totalSamples = 0,
        snackbarMessage = "Switched active SIM & cleared scan",
      )
    }
    _subTrigger.update { (subscriptionId to it.second + 1) }
  }

  fun lockBestTarget() {
    val state = _uiState.value
    val target = state.autoPeakTarget ?: if (state.signal.hasLiveMetrics) {
      val az = state.orientation.azimuthDeg
      LockTarget(
        label = "Spot · ${az.toInt()}° ${SignalMath.cardinalLabel(az)}",
        azimuthDeg = az,
        pitchDeg = state.orientation.pitchDeg,
        rollDeg = state.orientation.rollDeg,
        referenceRsrpDbm = state.signal.rsrpDbm ?: state.signal.dbmFallback,
        referenceSinrDb = state.signal.sinrDb,
        referenceScore = state.signal.qualityScore,
        bandLabel = state.signal.bandLabel,
      )
    } else null

    if (target == null) {
      _uiState.update {
        it.copy(snackbarMessage = "Sweep slowly to detect a signal peak first")
      }
      return
    }

    feedbackManager.pulseLockAcquired(
      haptics = state.preferences.hapticsEnabled,
      audio = state.preferences.audioPingEnabled,
    )
    _uiState.update {
      it.copy(
        lockedTarget = target,
        snackbarMessage = "Locked on ${target.azimuthDeg.toInt()}° ${SignalMath.cardinalLabel(target.azimuthDeg)} · Tilt ${target.pitchDeg.toInt()}°",
      )
    }
  }

  fun lockCurrentPose() {
    val state = _uiState.value
    val az = state.orientation.azimuthDeg
    val target = LockTarget(
      label = "Current · ${az.toInt()}° ${SignalMath.cardinalLabel(az)}",
      azimuthDeg = az,
      pitchDeg = state.orientation.pitchDeg,
      rollDeg = state.orientation.rollDeg,
      referenceRsrpDbm = state.signal.rsrpDbm ?: state.signal.dbmFallback,
      referenceSinrDb = state.signal.sinrDb,
      referenceScore = state.signal.qualityScore,
      bandLabel = state.signal.bandLabel,
    )
    feedbackManager.pulseLockAcquired(
      haptics = state.preferences.hapticsEnabled,
      audio = state.preferences.audioPingEnabled,
    )
    _uiState.update {
      it.copy(
        lockedTarget = target,
        snackbarMessage = "Locked current direction & angle",
      )
    }
  }

  fun unlockTarget() {
    wasAlignedLocked = false
    _uiState.update { it.copy(lockedTarget = null, isAlignedLocked = false) }
  }

  fun guideToSpot(spot: SavedSpot) {
    val target = LockTarget(
      label = spot.name,
      azimuthDeg = spot.azimuthDeg,
      pitchDeg = spot.pitchDeg,
      rollDeg = spot.rollDeg,
      referenceRsrpDbm = spot.rsrpDbm,
      referenceSinrDb = spot.sinrDb,
      referenceScore = spot.qualityScore,
      bandLabel = spot.bandLabel,
      fromSavedSpotId = spot.id,
    )
    _uiState.update {
      it.copy(
        lockedTarget = target,
        currentDestination = AppDestination.FIND,
        snackbarMessage = "Guiding to ${spot.name}",
      )
    }
  }

  fun resetScan() {
    wasAlignedLocked = false
    _uiState.update {
      it.copy(
        sectors = SignalMath.emptySectors(),
        history = emptyList(),
        autoPeakTarget = null,
        lockedTarget = null,
        isAlignedLocked = false,
        alignmentScore = 0f,
        sampledSectorCount = 0,
        totalSamples = 0,
        snackbarMessage = "360° scan cleared",
      )
    }
  }

  fun openSaveSpotDialog(open: Boolean) {
    _uiState.update { it.copy(showSaveSpotDialog = open) }
  }

  fun saveSpot(name: String, note: String) {
    val state = _uiState.value
    val target = state.activeTarget
    val az = target?.azimuthDeg ?: state.orientation.azimuthDeg
    val pitch = target?.pitchDeg ?: state.orientation.pitchDeg
    val roll = target?.rollDeg ?: state.orientation.rollDeg
    val spot = SavedSpot(
      name = name.trim().ifBlank { "Spot ${SignalMath.cardinalLabel(az)}" },
      azimuthDeg = az,
      pitchDeg = pitch,
      rollDeg = roll,
      rsrpDbm = target?.referenceRsrpDbm ?: state.signal.rsrpDbm ?: state.signal.dbmFallback,
      sinrDb = target?.referenceSinrDb ?: state.signal.sinrDb,
      rsrqDb = state.signal.rsrqDb,
      qualityScore = target?.referenceScore ?: state.signal.qualityScore,
      bandLabel = target?.bandLabel?.ifBlank { state.signal.bandLabel } ?: state.signal.bandLabel,
      networkKindLabel = state.signal.networkKind.label,
      operatorName = state.signal.operatorName,
      pci = state.signal.pci,
      note = note.trim(),
    )
    viewModelScope.launch {
      spotRepo.saveSpot(spot)
      _uiState.update {
        it.copy(
          showSaveSpotDialog = false,
          snackbarMessage = "Saved \"${spot.name}\" locally",
        )
      }
    }
  }

  fun deleteSpot(id: Long) {
    viewModelScope.launch {
      spotRepo.deleteSpot(id)
      _uiState.update { state ->
        val clearLock = state.lockedTarget?.fromSavedSpotId == id
        state.copy(
          lockedTarget = if (clearLock) null else state.lockedTarget,
          snackbarMessage = "Spot removed",
        )
      }
    }
  }

  fun runSpeedProbe() {
    val state = _uiState.value
    if (state.probeResult.isRunning) return
    _uiState.update {
      it.copy(probeResult = SpeedProbeResult(isRunning = true))
    }
    viewModelScope.launch {
      val result = throughputProbe.runProbe(
        azimuthDeg = state.orientation.azimuthDeg,
        pitchDeg = state.orientation.pitchDeg,
        rsrpDbm = state.signal.rsrpDbm ?: state.signal.dbmFallback,
        sinrDb = state.signal.sinrDb,
      )
      _uiState.update { it.copy(probeResult = result) }
    }
  }

  fun setShowCalibrateSheet(show: Boolean) {
    _uiState.update { it.copy(showCalibrateSheet = show) }
  }

  fun clearSnackbar() {
    _uiState.update { it.copy(snackbarMessage = null) }
  }

  fun setHaptics(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setHaptics(enabled) }
  }

  fun setAudioPing(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAudioPing(enabled) }
  }

  fun setSmoothingAlpha(alpha: Float) {
    viewModelScope.launch { prefsRepo.setSmoothingAlpha(alpha) }
  }

  fun setToleranceDeg(deg: Float) {
    viewModelScope.launch { prefsRepo.setToleranceDeg(deg) }
  }

  fun setTheme(theme: ThemePreference) {
    viewModelScope.launch { prefsRepo.setTheme(theme) }
  }

  override fun onCleared() {
    sensorJob?.cancel()
    signalJob?.cancel()
    super.onCleared()
  }
}
