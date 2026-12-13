package it.ergin.obdscanner.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.data.AppPreferences
import it.ergin.obdscanner.ui.statistics.FuelPriceDialog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: AppPreferences,
) : ViewModel() {
    val multiPid: StateFlow<Boolean> = prefs.multiPidEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val dpfThreshold: StateFlow<Float> = prefs.dpfTempThreshold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 450f)
    val sootThreshold: StateFlow<Float> = prefs.sootAlertThreshold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 80f)
    val oilLifeAlert: StateFlow<Int> = prefs.oilLifeAlertPct
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 20)

    val fuelPrice: StateFlow<Float?> = prefs.fuelPricePerLiter
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setFuelPrice(v: Float?) = viewModelScope.launch { prefs.setFuelPricePerLiter(v) }
    fun setMultiPid(v: Boolean) = viewModelScope.launch { prefs.setMultiPidEnabled(v) }
    fun setDpfThreshold(v: Float) = viewModelScope.launch { prefs.setDpfTempThreshold(v) }
    fun setSootThreshold(v: Float) = viewModelScope.launch { prefs.setSootAlertThreshold(v) }
    fun setOilLifeAlert(v: Int) = viewModelScope.launch { prefs.setOilLifeAlertPct(v) }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val multiPid by viewModel.multiPid.collectAsState()
    val dpfThreshold by viewModel.dpfThreshold.collectAsState()
    val sootThreshold by viewModel.sootThreshold.collectAsState()
    val oilLifeAlert by viewModel.oilLifeAlert.collectAsState()
    val fuelPrice by viewModel.fuelPrice.collectAsState()
    var showPriceDialog by rememberSaveable { mutableStateOf(false) }

    if (showPriceDialog) {
        FuelPriceDialog(
            current = fuelPrice,
            onDismiss = { showPriceDialog = false },
            onConfirm = {
                viewModel.setFuelPrice(it)
                showPriceDialog = false
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { showPriceDialog = true }.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.impostazioni_prezzo_carburante))
                Text(fuelPrice?.let { "%.3f €".format(it) } ?: stringResource(R.string.non_impostato))
            }
        }
        item {
            SettingSwitch(
                label = stringResource(R.string.multi_pid),
                checked = multiPid,
                onCheckedChange = { viewModel.setMultiPid(it) },
            )
        }
        item {
            SettingSlider(
                label = stringResource(R.string.soglia_temp_dpf),
                value = dpfThreshold,
                range = 350f..600f,
                onValueChange = { viewModel.setDpfThreshold(it) },
                format = "%.0f °C",
            )
        }
        item {
            SettingSlider(
                label = stringResource(R.string.soglia_soot),
                value = sootThreshold,
                range = 50f..120f,
                onValueChange = { viewModel.setSootThreshold(it) },
                format = "%.0f %%",
            )
        }
        item {
            SettingSlider(
                label = stringResource(R.string.soglia_vita_olio),
                value = oilLifeAlert.toFloat(),
                range = 5f..50f,
                onValueChange = { viewModel.setOilLifeAlert(it.toInt()) },
                format = "%.0f %%",
            )
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    format: String,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(format.format(value))
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
