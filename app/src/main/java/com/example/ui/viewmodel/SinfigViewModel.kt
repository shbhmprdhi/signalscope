package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.logging.SinfigLogger
import com.example.core.logging.TraceCategory
import com.example.core.logging.TraceEntry
import com.example.core.math.SignalMath
import com.example.core.model.AppDestination
import com.example.core.model.AppPreferences
import com.example.core.model.LockTarget
import com.example.core.model.OrientationReading
import com.example.core.model.SavedSpot
import com.example.core.model.ScanSessionMeta
import com.example.core.model.SectorBin
import com.example.core.model.SignalHistoryPoint
import com.example.core.model.SignalReading
import com.example.core.model.SimSubscriptionInfo
import com.example.core.model.SpeedProbeResult
import com.example.core.model.ThemePreference
import com.example.core.model.TickSoundMode
import com.example.core.model.VoxelBin
import com.example.data.feedback.LockFeedbackManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.ScanCacheRepository
import com.example.data.local.SinfigDatabase
import com.example.data.local.SpotRepository
import com.example.data.network.ThroughputProbe
import com.example.data.sensor.OrientationTracker
import com.example.data.telephony.CellularSignalMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class SinfigUiState(
  val currentDestination: AppDestination = AppDestination.FIND,
  val hasLocationPermission: Boolean = false,
  val hasPhoneStatePermission: Boolean = false,
  val subscriptions: List<SimSubscriptionInfo> = emptyList(),
  val activeSubId: Int? = null,
  val orientation: OrientationReading = OrientationReading(),
  val signal: SignalReading = SignalReading(),
  val voxels: Map<Int, VoxelBin> = emptyMap(),
  val sectors: List<SectorBin> = SignalMath.emptySectors(),
  val history: List<SignalHistoryPoint> = emptyList(),
  val autoBestTarget: LockTarget? = null,
  val spotGuideTarget: LockTarget? = null,
  val isGuidanceModeOpen: Boolean = false,
  val isAlignedLocked: Boolean = false,
  val alignmentScore: Float = 0f,
  val totalSamples: Int = 0,
  val sampledSectorCount: Int = 0,
  val sampledVoxelCount: Int = 0,
  val lastModemAgeMs: Long = 0L,
  val restoredFromDisk: Boolean = false,
  val towerChangedAlert: String? = null,
  val lastMeta: ScanSessionMeta = ScanSessionMeta(),
  val probeResult: SpeedProbeResult = SpeedProbeResult(),
  val savedSpots: List<SavedSpot> = emptyList(),
  val preferences: AppPreferences = AppPreferences(),
  val showCalibrateSheet: Boolean = false,
  val showSaveSpotDialog: Boolean = false,
  val isAppForeground: Boolean = true,
  val snackbarMessage: String? = null,
) {
  /** Active target: Saved spot when explicitly guiding to one, otherwise always-on auto-locked 3D best. */
  val activeTarget: LockTarget? get() = spotGuideTarget ?: autoBestTarget

  val scanCoverageFraction: Float
    get() = sampledSectorCount.toFloat() / SignalMath.SECTOR_COUNT.toFloat()

  val sphere3dCoverageFraction: Float
    get() = sampledVoxelCount.toFloat() / SignalMath.TOTAL_VOXELS.toFloat()
}

class SinfigViewModel(application: Application) : AndroidViewModel(application) {
  private val db = SinfigDatabase.getInstance(application)
  private val orientationTracker = OrientationTracker(application)
  private val signalMonitor = CellularSignalMonitor(application)
  private val feedbackManager = LockFeedbackManager(application)
  private val throughputProbe = ThroughputProbe()
  private val prefsRepo = PreferencesRepository(application)
  private val spotRepo = SpotRepository(db.savedSpotDao())
  private val scanCacheRepo = ScanCacheRepository(db.scanCacheDao())

  private val _uiState = MutableStateFlow(SinfigUiState())
  val uiState: StateFlow<SinfigUiState> = _uiState.asStateFlow()

  val traceLogs: StateFlow<List<TraceEntry>> = SinfigLogger.entries

  private val _subTrigger = MutableStateFlow<Pair<Int?, Int>>(null to 0)
  private var sensorJob: Job? = null
  private var signalJob: Job? = null
  private var saveJob: Job? = null
  private var tickLoopJob: Job? = null
  private var lastSectorIdx = -1
  private var dirtySave = false

  val preferencesFlow: StateFlow<AppPreferences> = prefsRepo.preferences.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = AppPreferences(),
  )

  init {
    SinfigLogger.info(TraceCategory.SYSTEM, "Sinfig session started")
    restorePreviousScan()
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
    startSatelliteTickLoop()
    restartSignalStream(null)
  }

  private fun restorePreviousScan() {
    viewModelScope.launch {
      val cachedVoxels = scanCacheRepo.loadVoxels()
      val cachedMeta = scanCacheRepo.loadMeta() ?: ScanSessionMeta()
      if (cachedVoxels.isNotEmpty()) {
        val sectors = SignalMath.projectVoxelsToSectors(cachedVoxels)
        val peak = SignalMath.findBestPeakFromVoxels(cachedVoxels)
        val totalSamples = cachedVoxels.values.sumOf { it.sampleCount }
        _uiState.update { state ->
          state.copy(
            voxels = cachedVoxels,
            sectors = sectors,
            autoBestTarget = peak,
            sampledSectorCount = sectors.count { it.isSampled },
            sampledVoxelCount = cachedVoxels.size,
            totalSamples = totalSamples,
            lastMeta = cachedMeta,
            restoredFromDisk = true,
          )
        }
        SinfigLogger.info(
          TraceCategory.STORAGE,
          "Restored previous 3D scan",
          "voxels=${cachedVoxels.size}, samples=$totalSamples, peak=${peak?.azimuthDeg?.roundToInt() ?: "—"}°/${peak?.pitchDeg?.roundToInt() ?: "—"}°",
        )
      } else {
        SinfigLogger.info(TraceCategory.STORAGE, "No cached scan found — starting fresh")
      }
    }
  }

  private fun scheduleAutoSave() {
    dirtySave = true
    if (saveJob?.isActive == true) return
    saveJob = viewModelScope.launch {
      delay(1200L)
      if (!dirtySave) return@launch
      dirtySave = false
      val snapshot = _uiState.value
      try {
        scanCacheRepo.saveSnapshot(snapshot.voxels.values, snapshot.lastMeta)
        SinfigLogger.info(
          TraceCategory.STORAGE,
          "Auto-saved 3D scan",
          "voxels=${snapshot.voxels.size}, samples=${snapshot.totalSamples}",
        )
      } catch (e: Exception) {
        SinfigLogger.error(TraceCategory.STORAGE, "Auto-save failed", e.message.orEmpty())
      }
    }
  }

  fun setAppForeground(foreground: Boolean) {
    _uiState.update { it.copy(isAppForeground = foreground) }
    if (!foreground && dirtySave) {
      val snapshot = _uiState.value
      viewModelScope.launch {
        runCatching { scanCacheRepo.saveSnapshot(snapshot.voxels.values, snapshot.lastMeta) }
      }
      dirtySave = false
    }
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

        if (crossedSector && !state.isGuidanceModeOpen && !state.preferences.audioTickEnabled) {
          // Subtle compass tick feedback when silent mode is active
          feedbackManager.pulseSectorTick(state.preferences.hapticsEnabled)
        }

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

  /**
   * Dedicated Satellite-Finder Tick-Tick Audio & Haptic pulse loop.
   * Dynamically speeds up cadence & raises tone pitch as proximity to peak rises!
   */
  private fun startSatelliteTickLoop() {
    tickLoopJob?.cancel()
    tickLoopJob = viewModelScope.launch {
      while (isActive) {
        val state = _uiState.value
        val wantAudio = state.preferences.audioTickEnabled
        val wantHaptics = state.preferences.hapticsEnabled
        val active = state.isAppForeground && state.signal.hasLiveMetrics && (wantAudio || wantHaptics)

        if (!active) {
          delay(250L)
          continue
        }

        val mode = if (state.isGuidanceModeOpen) TickSoundMode.TARGET_ALIGNMENT
        else state.preferences.tickSoundMode

        val proximity = when (mode) {
          TickSoundMode.TARGET_ALIGNMENT -> {
            if (state.activeTarget != null && state.orientation.hasValidReading) {
              state.alignmentScore
            } else {
              (state.signal.qualityScore / 100f).coerceIn(0f, 1f)
            }
          }
          TickSoundMode.LIVE_SIGNAL -> (state.signal.qualityScore / 100f).coerceIn(0f, 1f)
        }

        val isLocked = mode == TickSoundMode.TARGET_ALIGNMENT && state.isAlignedLocked
        // When NOT in guidance mode and user only wants soft ticks, don't annoy with silence if totally dead
        if (state.isGuidanceModeOpen || wantAudio || (wantHaptics && proximity >= 0.4f)) {
          feedbackManager.playFinderTick(
            proximity = proximity,
            isPeakLock = isLocked,
            playAudio = wantAudio,
            playHaptics = wantHaptics,
          )
        }
        delay(feedbackManager.intervalForProximity(proximity, isLocked))
      }
    }
  }

  private fun restartSignalStream(subscriptionId: Int?) {
    signalJob?.cancel()
    signalJob = viewModelScope.launch {
      signalMonitor.observeSignal(subscriptionId).collect { reading ->
        var upgradedPeak: LockTarget? = null
        var previousPeak: LockTarget? = null
        var towerChangedDetected = false
        var towerAlertText: String? = null

        _uiState.update { state ->
          val orientation = state.orientation

          // Detect cell tower / location change by TAC or primary Cell ID (when both are known)
          val prevMeta = state.lastMeta
          val newTac = reading.tac
          val newCell = reading.cellId
          if (reading.hasLiveMetrics && prevMeta.lastUpdatedMs > 0L) {
            val tacChanged = newTac != null && prevMeta.lastTac != null && newTac != prevMeta.lastTac
            val cellChanged = newCell != null && prevMeta.lastCellId != null && newCell != prevMeta.lastCellId
            if (tacChanged || cellChanged) {
              towerChangedDetected = true
              towerAlertText = if (tacChanged) {
                "Location TAC changed (${prevMeta.lastTac} → $newTac)"
              } else {
                "Serving cell changed (${prevMeta.lastCellId} → $newCell)"
              }
            }
          }

          val shouldAutoReset = towerChangedDetected && state.preferences.autoResetOnTowerChange
          val baseVoxels = if (shouldAutoReset) emptyMap() else state.voxels
          val baseSectors = if (shouldAutoReset) SignalMath.emptySectors() else state.sectors
          val baseHistory = if (shouldAutoReset) emptyList() else state.history
          val baseSamples = if (shouldAutoReset) 0 else state.totalSamples

          val updatedVoxels = if (orientation.hasValidReading && reading.hasLiveMetrics) {
            SignalMath.recordIntoVoxel(
              voxels = baseVoxels,
              azimuthDeg = orientation.azimuthDeg,
              pitchDeg = orientation.pitchDeg,
              rollDeg = orientation.rollDeg,
              reading = reading,
            ).first
          } else {
            baseVoxels
          }

          val updatedSectors = if (orientation.hasValidReading && reading.hasLiveMetrics) {
            SignalMath.recordIntoSector(
              sectors = baseSectors,
              azimuthDeg = orientation.azimuthDeg,
              pitchDeg = orientation.pitchDeg,
              rollDeg = orientation.rollDeg,
              reading = reading,
            )
          } else {
            baseSectors
          }

          val newHistory = if (reading.hasLiveMetrics) {
            val rsrpVal = reading.rsrpDbm ?: reading.dbmFallback ?: -120
            val point = SignalHistoryPoint(
              timestampMs = reading.timestampMs,
              rsrpDbm = rsrpVal,
              sinrDb = reading.sinrDb,
              score = reading.qualityScore,
              azimuthDeg = orientation.azimuthDeg,
              pitchDeg = orientation.pitchDeg,
            )
            (baseHistory + point).takeLast(60)
          } else {
            baseHistory
          }

          // ALWAYS auto-lock and continuously recalibrate whenever a better 3D direction+tilt is found!
          val candidatePeak = SignalMath.findBestPeakFromVoxels(updatedVoxels)
            ?: SignalMath.findBestPeakTarget(updatedSectors)

          val prevAuto = if (shouldAutoReset) null else state.autoBestTarget
          val nextAuto = if (SignalMath.shouldUpgradeAutoPeak(prevAuto, candidatePeak)) {
            if (prevAuto != null && candidatePeak != null) {
              val movedAz = abs(SignalMath.shortestAngleDelta(prevAuto.azimuthDeg, candidatePeak.azimuthDeg))
              val movedEl = abs(prevAuto.pitchDeg - candidatePeak.pitchDeg)
              if (movedAz > 12f || movedEl > 16f) {
                previousPeak = prevAuto
                upgradedPeak = candidatePeak
              }
            }
            candidatePeak
          } else {
            prevAuto
          }

          val updatedMeta = if (reading.hasLiveMetrics) {
            ScanSessionMeta(
              lastCellId = newCell ?: prevMeta.lastCellId,
              lastTac = newTac ?: prevMeta.lastTac,
              lastPci = reading.pci ?: prevMeta.lastPci,
              lastOperator = reading.operatorName.ifBlank { prevMeta.lastOperator },
              lastUpdatedMs = reading.timestampMs,
            )
          } else prevMeta

          val nextAlert = when {
            shouldAutoReset -> null
            towerChangedDetected -> towerAlertText
            else -> state.towerChangedAlert
          }

          state.copy(
            signal = reading,
            voxels = updatedVoxels,
            sectors = updatedSectors,
            history = newHistory,
            autoBestTarget = nextAuto,
            sampledSectorCount = updatedSectors.count { it.isSampled },
            sampledVoxelCount = updatedVoxels.size,
            totalSamples = if (reading.hasLiveMetrics) baseSamples + 1 else baseSamples,
            lastModemAgeMs = 0L,
            lastMeta = updatedMeta,
            towerChangedAlert = nextAlert,
            snackbarMessage = if (shouldAutoReset) "New cell tower — scan auto-reset" else state.snackbarMessage,
          )
        }

        if (towerChangedDetected) {
          SinfigLogger.warn(TraceCategory.TELEPHONY, "Tower/Location change detected", towerAlertText.orEmpty())
          if (_uiState.value.preferences.autoResetOnTowerChange) {
            viewModelScope.launch { scanCacheRepo.clearAll() }
          }
        }

        if (upgradedPeak != null && previousPeak != null) {
          val up = upgradedPeak!!
          val old = previousPeak!!
          SinfigLogger.info(
            TraceCategory.PEAK,
            "Auto-peak recalibrated",
            "${up.azimuthDeg.roundToInt()}°/${up.pitchDeg.roundToInt()}° (${up.referenceRsrpDbm ?: "—"} dBm, SINR ${up.referenceSinrDb ?: "—"}) beat ${old.azimuthDeg.roundToInt()}°/${old.pitchDeg.roundToInt()}° (${old.referenceRsrpDbm ?: "—"} dBm)",
          )
          feedbackManager.pulsePeakUpgraded(
            haptics = _uiState.value.preferences.hapticsEnabled,
            audio = _uiState.value.preferences.audioTickEnabled,
          )
        }

        if (reading.hasLiveMetrics) {
          scheduleAutoSave()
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
      scanCacheRepo.clearAll()
    }
    SinfigLogger.info(TraceCategory.TELEPHONY, "Switched active SIM", "subId=$subscriptionId")
    _uiState.update {
      it.copy(
        activeSubId = subscriptionId,
        voxels = emptyMap(),
        sectors = SignalMath.emptySectors(),
        history = emptyList(),
        autoBestTarget = null,
        spotGuideTarget = null,
        isGuidanceModeOpen = false,
        sampledSectorCount = 0,
        sampledVoxelCount = 0,
        totalSamples = 0,
        towerChangedAlert = null,
        snackbarMessage = "Switched active SIM & cleared scan",
      )
    }
    _subTrigger.update { (subscriptionId to it.second + 1) }
  }

  /**
   * Opens the dedicated Apple Find My full-screen precision guidance UI
   * targeting the live auto-locked 3D best direction & elevation angle.
   */
  fun openGuideToBest() {
    val state = _uiState.value
    if (state.autoBestTarget == null) {
      _uiState.update {
        it.copy(snackbarMessage = "Move slightly to capture your first signal sample")
      }
      return
    }
    SinfigLogger.info(
      TraceCategory.PEAK,
      "Entered Find My guidance",
      "target=${state.autoBestTarget.azimuthDeg.roundToInt()}°/${state.autoBestTarget.pitchDeg.roundToInt()}°",
    )
    _uiState.update {
      it.copy(
        spotGuideTarget = null,
        isGuidanceModeOpen = true,
        currentDestination = AppDestination.FIND,
      )
    }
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
      pci = spot.pci,
      fromSavedSpotId = spot.id,
      isAutoBest = false,
    )
    SinfigLogger.info(TraceCategory.PEAK, "Guiding to saved spot", "${spot.name} @ ${spot.azimuthDeg.roundToInt()}°/${spot.pitchDeg.roundToInt()}°")
    _uiState.update {
      it.copy(
        spotGuideTarget = target,
        isGuidanceModeOpen = true,
        currentDestination = AppDestination.FIND,
      )
    }
  }

  fun closeGuidanceMode() {
    _uiState.update {
      it.copy(
        isGuidanceModeOpen = false,
        spotGuideTarget = null,
      )
    }
  }

  fun dismissTowerAlert() {
    _uiState.update { it.copy(towerChangedAlert = null) }
  }

  fun resetScan() {
    viewModelScope.launch {
      scanCacheRepo.clearAll()
    }
    SinfigLogger.info(TraceCategory.STORAGE, "Scan manually reset")
    _uiState.update {
      it.copy(
        voxels = emptyMap(),
        sectors = SignalMath.emptySectors(),
        history = emptyList(),
        autoBestTarget = null,
        spotGuideTarget = null,
        isGuidanceModeOpen = false,
        isAlignedLocked = false,
        alignmentScore = 0f,
        sampledSectorCount = 0,
        sampledVoxelCount = 0,
        totalSamples = 0,
        restoredFromDisk = false,
        towerChangedAlert = null,
        snackbarMessage = "3D scan & cache cleared for new location",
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
      pci = target?.pci ?: state.signal.pci,
      note = note.trim(),
    )
    viewModelScope.launch {
      spotRepo.saveSpot(spot)
      SinfigLogger.info(TraceCategory.STORAGE, "Saved spot", "${spot.name} @ ${az.roundToInt()}°/${pitch.roundToInt()}°")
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
        val clearSpot = state.spotGuideTarget?.fromSavedSpotId == id
        state.copy(
          spotGuideTarget = if (clearSpot) null else state.spotGuideTarget,
          isGuidanceModeOpen = if (clearSpot) false else state.isGuidanceModeOpen,
          snackbarMessage = "Spot removed",
        )
      }
    }
  }

  fun runSpeedProbe() {
    val state = _uiState.value
    if (state.probeResult.isRunning) return
    SinfigLogger.info(TraceCategory.PROBE, "Speed probe started", "az=${state.orientation.azimuthDeg.roundToInt()}°, pitch=${state.orientation.pitchDeg.roundToInt()}°")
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

  fun clearLogs() {
    SinfigLogger.clear()
    SinfigLogger.info(TraceCategory.SYSTEM, "Trace logs cleared")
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

  fun setAudioTick(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAudioTick(enabled) }
    SinfigLogger.info(TraceCategory.AUDIO, if (enabled) "Satellite tick sound ON" else "Satellite tick sound MUTED")
  }

  fun setTickSoundMode(mode: TickSoundMode) {
    viewModelScope.launch { prefsRepo.setTickSoundMode(mode) }
    SinfigLogger.info(TraceCategory.AUDIO, "Tick mode changed", mode.label)
  }

  fun setAutoResetOnTowerChange(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAutoResetOnTowerChange(enabled) }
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
    tickLoopJob?.cancel()
    super.onCleared()
  }
}
