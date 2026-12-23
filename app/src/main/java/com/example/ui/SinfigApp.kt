package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.model.AppDestination
import com.example.ui.components.CompassCalibrateSheet
import com.example.ui.components.SaveSpotDialog
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.FindScreen
import com.example.ui.screens.SpotsScreen
import com.example.ui.viewmodel.SinfigViewModel

@Composable
fun SinfigApp(
  viewModel: SinfigViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val snackbarHostState = remember { SnackbarHostState() }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) {
    viewModel.refreshPermissionsAndSims()
  }

  // Refresh permission & dual-SIM state whenever user returns from system settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionsAndSims()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  // Surface transient user feedback via Snackbar
  LaunchedEffect(state.snackbarMessage) {
    state.snackbarMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearSnackbar()
    }
  }

  // Proper back navigation for secondary tabs
  if (state.currentDestination != AppDestination.FIND) {
    BackHandler {
      viewModel.selectDestination(AppDestination.FIND)
    }
  }

  val requestSignalPermissions: () -> Unit = {
    permissionLauncher.launch(
      arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_PHONE_STATE,
      ),
    )
  }

  val openAppSettings: () -> Unit = {
    val intent = Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.fromParts("package", context.packageName, null),
    )
    context.startActivity(intent)
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isExpanded = maxWidth >= 600.dp

    if (isExpanded) {
      Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
      ) { innerPadding ->
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        ) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxHeight(),
          ) {
            AppDestination.entries.forEach { dest ->
              val selected = state.currentDestination == dest
              NavigationRailItem(
                selected = selected,
                onClick = { viewModel.selectDestination(dest) },
                icon = { DestinationIcon(dest = dest, selected = selected) },
                label = { Text(stringResource(destinationLabelRes(dest))) },
                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
              )
            }
          }
          Box(modifier = Modifier.weight(1f)) {
            DestinationContent(
              destination = state.currentDestination,
              viewModel = viewModel,
              state = state,
              onRequestPermissions = requestSignalPermissions,
              onOpenAppSettings = openAppSettings,
            )
          }
        }
      }
    } else {
      Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.windowInsetsPadding(WindowInsets(0, 0, 0, 0)),
          ) {
            AppDestination.entries.forEach { dest ->
              val selected = state.currentDestination == dest
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectDestination(dest) },
                icon = { DestinationIcon(dest = dest, selected = selected) },
                label = { Text(stringResource(destinationLabelRes(dest))) },
                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
              )
            }
          }
        },
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        ) {
          DestinationContent(
            destination = state.currentDestination,
            viewModel = viewModel,
            state = state,
            onRequestPermissions = requestSignalPermissions,
            onOpenAppSettings = openAppSettings,
          )
        }
      }
    }
  }

  if (state.showSaveSpotDialog) {
    SaveSpotDialog(
      orientation = state.orientation,
      signal = state.signal,
      target = state.activeTarget,
      onDismiss = { viewModel.openSaveSpotDialog(false) },
      onSave = { name, note -> viewModel.saveSpot(name, note) },
    )
  }

  if (state.showCalibrateSheet) {
    CompassCalibrateSheet(
      accuracyLabel = state.orientation.accuracy.label,
      sensorSource = state.orientation.sensorSource,
      onDismiss = { viewModel.setShowCalibrateSheet(false) },
    )
  }
}

@Composable
private fun DestinationContent(
  destination: AppDestination,
  viewModel: SinfigViewModel,
  state: com.example.ui.viewmodel.SinfigUiState,
  onRequestPermissions: () -> Unit,
  onOpenAppSettings: () -> Unit,
) {
  Crossfade(
    targetState = destination,
    animationSpec = tween(220),
    label = "destinationCrossfade",
  ) { dest ->
    when (dest) {
      AppDestination.FIND -> FindScreen(
        state = state,
        onRequestPermissions = onRequestPermissions,
        onLockBest = viewModel::lockBestTarget,
        onUnlock = viewModel::unlockTarget,
        onSaveSpot = { viewModel.openSaveSpotDialog(true) },
        onResetScan = viewModel::resetScan,
        onOpenCalibrate = { viewModel.setShowCalibrateSheet(true) },
      )
      AppDestination.SIGNAL -> AnalyzeScreen(
        state = state,
        onSelectSim = viewModel::selectSim,
        onRunSpeedProbe = viewModel::runSpeedProbe,
      )
      AppDestination.SPOTS -> SpotsScreen(
        state = state,
        onGuideToSpot = viewModel::guideToSpot,
        onDeleteSpot = viewModel::deleteSpot,
        onOpenSaveSpot = { viewModel.openSaveSpotDialog(true) },
        onOpenCalibrate = { viewModel.setShowCalibrateSheet(true) },
        onOpenAppSettings = onOpenAppSettings,
        onToggleHaptics = viewModel::setHaptics,
        onToggleAudio = viewModel::setAudioPing,
        onSmoothingChange = viewModel::setSmoothingAlpha,
        onToleranceChange = viewModel::setToleranceDeg,
        onThemeChange = viewModel::setTheme,
      )
    }
  }
}

@Composable
private fun DestinationIcon(dest: AppDestination, selected: Boolean) {
  val icon = when (dest) {
    AppDestination.FIND -> if (selected) Icons.Rounded.Radar else Icons.Outlined.Radar
    AppDestination.SIGNAL -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
    AppDestination.SPOTS -> if (selected) Icons.Rounded.Bookmarks else Icons.Outlined.Bookmarks
  }
  Icon(
    imageVector = icon,
    contentDescription = stringResource(destinationLabelRes(dest)),
  )
}

private fun destinationLabelRes(dest: AppDestination): Int = when (dest) {
  AppDestination.FIND -> R.string.nav_find
  AppDestination.SIGNAL -> R.string.nav_analyze
  AppDestination.SPOTS -> R.string.nav_spots
}
