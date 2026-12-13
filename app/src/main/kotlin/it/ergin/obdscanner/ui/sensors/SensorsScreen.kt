package it.ergin.obdscanner.ui.sensors

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.obd.pid.PidDefinition

@Composable
fun SensorsScreen(viewModel: SensorsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()

    if (!state.connected) {
        Text(
            text = stringResource(R.string.sensori_non_connesso),
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.cerca_sensore)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
        )

        LazyRow(
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { viewModel.setCategory(null) },
                    label = { Text("Tutti") },
                )
            }
            items(state.categories) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { viewModel.setCategory(cat) },
                    label = { Text(cat) },
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.sensors, key = { it.pid.id }) { item ->
                SensorRow(pid = item.pid, reading = item.reading)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SensorRow(pid: PidDefinition, reading: Reading?) {
    ListItem(
        headlineContent = { Text(pid.name) },
        supportingContent = { Text(pid.id) },
        trailingContent = {
            when {
                reading != null -> Text(
                    text = pid.format(reading.value),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                pid.decoder == null -> Text(
                    text = stringResource(R.string.sensori_solo_grezzo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(
                    text = stringResource(R.string.nessun_dato),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    )
}
