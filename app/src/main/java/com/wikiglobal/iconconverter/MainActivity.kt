package com.wikiglobal.iconconverter

import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.wikiglobal.iconconverter.autoadapt.PackageChangeReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import com.wikiglobal.iconconverter.ui.IconConverterScreen
import com.wikiglobal.iconconverter.ui.IconConverterViewModel
import com.wikiglobal.iconconverter.ui.HyperIconTheme

class MainActivity : ComponentActivity() {
    private val viewModel: IconConverterViewModel by viewModels()
    // Manifest delivery alone missed install/update events on API 34.
    // Use the same settings gate and deduplicating queue while visible.
    private val packageChanges = PackageChangeReceiver()

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageChanges, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        unregisterReceiver(packageChanges)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsState()
            val openApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::selectApk) }
            val saveIcons = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(viewModel::generateTo) }
            val saveReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { it?.let(viewModel::exportDiagnosticReport) }
            val saveRouteReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { it?.let(viewModel::exportLastApplyRouteReport) }
            val saveAutoAdaptReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { it?.let(viewModel::exportAutoAdaptReport) }
            val saveMaterialReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { it?.let(viewModel::exportMaterialSourceReport) }
            HyperIconTheme {
                Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    IconConverterScreen(
                        state = state,
                        onSelect = { openApk.launch(arrayOf("application/vnd.android.package-archive")) },
                        onOpenPicker = viewModel::openIconPicker,
                        onClosePicker = viewModel::closeIconPicker,
                        onPickerPack = viewModel::selectPickerIconPack,
                        onSearchIcons = viewModel::searchIcons,
                        onChooseIcon = viewModel::chooseIcon,
                        onRestoreAutomatic = viewModel::restoreAutomaticIcon,
                        onSetActivePack = viewModel::setActiveIconPack,
                        onDeletePack = viewModel::deleteIconPack,
                        onGenerate = { saveIcons.launch("icons") },
                        onCheckHyperOs = viewModel::checkHyperOsCompatibility,
                        onExportReport = { saveReport.launch("hyperos3-theme-report.txt") },
                        onExportRouteReport = { saveRouteReport.launch("theme-route-report.txt") },
                        onAutoAdaptEnabled = viewModel::setAutoAdaptEnabled,
                        onExportAutoAdaptReport = { saveAutoAdaptReport.launch("auto-adapt-dry-run-report.txt") },
                        onToolsVisible = viewModel::refreshAutoAdaptSummary,
                        onExportMaterialReport = { saveMaterialReport.launch("material-source-report.txt") },
                        onCheckRoot = viewModel::checkRoot,
                        onApplyTheme = viewModel::applyCurrentModeToSystem,
                        onRestoreTheme = viewModel::restoreOriginalTheme,
                        onRefreshCache = viewModel::refreshIconCache,
                        onForceRestart = viewModel::forceRestartLauncher,
                        onThemeMode = viewModel::selectThemeMode,
                        onMonetPreview = viewModel::generateMonetPreview,
                        onApplyMonet = viewModel::applyMonetToSystem,
                        onMaterialOverride = viewModel::setMaterialOverride,
                        onMaterialStyle = viewModel::updateMaterialStyle,
                        onIconPackStyle = viewModel::updateIconPackStyle,
                        onConfirmRebase = viewModel::confirmRebaseAndApply,
                        onDismissRebase = viewModel::dismissRebaseConfirmation
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Preview-only palette reconciliation. This never asks for Root or applies a theme.
        viewModel.refreshSystemMonetPreviewIfChanged()
    }
}
