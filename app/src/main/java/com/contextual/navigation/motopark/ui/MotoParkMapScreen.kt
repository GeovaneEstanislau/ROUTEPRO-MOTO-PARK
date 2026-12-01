package com.contextual.navigation.motopark.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import com.contextual.navigation.R
import com.contextual.navigation.motopark.data.NewParkingSuggestionInput
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.ParkingType
import java.util.Locale

@Composable
fun MotoParkMapScreen(
    viewModel: MotoParkViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val delivery = state.deliveryBridgeContext?.delivery

    Box(modifier = modifier.fillMaxSize()) {
        MotoParkMap(
            points = state.filteredPoints,
            selectedPoint = state.selectedPoint,
            cityViewport = state.cityViewport,
            cameraCommand = state.cameraCommand,
            userLatitude = state.userLatitude,
            userLongitude = state.userLongitude,
            tileProviderSpec = state.tileProviderSpec,
            isPickingCoordinate = state.isPickingCoordinateForSuggestion,
            deliveryLatitude = delivery?.latitude,
            deliveryLongitude = delivery?.longitude,
            deliveryLabel = delivery?.recipientName,
            onMarkerSelected = { viewModel.selectPoint(it) },
            onMapCoordinatePicked = viewModel::onMapCoordinatePicked,
            onMapEmptyTap = { viewModel.selectPoint(null) }
        )

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.action_exit),
                tint = Color.White
            )
        }

        Button(
            onClick = { viewModel.startSuggestNewPoint(initialFromMapPicker = true) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            Text(stringResource(R.string.motopark_action_suggest_point))
        }

        if (state.isPickingCoordinateForSuggestion) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp),
                color = Color.Black.copy(alpha = 0.76f)
            ) {
                Text(
                    text = stringResource(R.string.motopark_pick_map_location),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (state.showSuggestionForm) {
            state.pickedCoordinateForSuggestion?.let { coordinate ->
                ParkingSuggestionSheet(
                    coordinate = coordinate,
                    city = state.cityViewport.cityName,
                    isSubmitting = state.isSubmittingSuggestion,
                    onDismiss = viewModel::dismissSuggestionForm,
                    onSubmit = viewModel::submitNewSuggestion
                )
            }
        }

        state.selectedPointContributions
            .firstOrNull { it.type == ContributionType.NEW_SUGGESTION }
            ?.let { contribution ->
                ContributionSyncBadge(
                    status = contribution.status,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                )
            }

        (state.errorMessage ?: state.feedbackMessage)?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
                color = MotoParkSurfaceElevated
            ) {
                Text(
                    text = message,
                    color = MotoParkTextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ParkingSuggestionSheet(
    coordinate: Pair<Double, Double>,
    city: String,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (NewParkingSuggestionInput) -> Unit
) {
    var title by remember(coordinate) { mutableStateOf("") }
    var reference by remember(coordinate) { mutableStateOf("") }
    var operatingHours by remember(coordinate) { mutableStateOf("") }
    var notes by remember(coordinate) { mutableStateOf("") }
    var selectedType by remember(coordinate) { mutableStateOf(ParkingType.DEDICATED_MOTOFRETE) }
    var typeMenuExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.motopark_suggestion_form_title),
                color = MotoParkTextPrimary,
                fontSize = 20.sp
            )
            Text(
                text = String.format(
                    Locale("pt", "BR"),
                    stringResource(R.string.motopark_suggestion_coordinates),
                    coordinate.first,
                    coordinate.second
                ),
                color = MotoParkTextSecondary
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.motopark_suggestion_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = reference,
                onValueChange = { reference = it },
                label = { Text(stringResource(R.string.motopark_suggestion_reference)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Box {
                OutlinedButton(
                    onClick = { typeMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("${stringResource(R.string.motopark_suggestion_type)}: ${selectedType.labelPt}")
                }
                DropdownMenu(
                    expanded = typeMenuExpanded,
                    onDismissRequest = { typeMenuExpanded = false }
                ) {
                    ParkingType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.labelPt) },
                            onClick = {
                                selectedType = type
                                typeMenuExpanded = false
                            }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = operatingHours,
                onValueChange = { operatingHours = it },
                label = { Text(stringResource(R.string.motopark_suggestion_hours)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.motopark_suggestion_notes)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSubmitting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_exit))
                }
                Button(
                    onClick = {
                        onSubmit(
                            NewParkingSuggestionInput(
                                name = title,
                                latitude = coordinate.first,
                                longitude = coordinate.second,
                                address = reference,
                                neighborhood = null,
                                city = city,
                                parkingType = selectedType,
                                capacity = null,
                                operatingHours = operatingHours,
                                operatingDays = null,
                                sourceNote = "Contribuição comunitária",
                                notes = notes
                            )
                        )
                    },
                    enabled = !isSubmitting && title.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                    }
                    Text(stringResource(R.string.motopark_suggestion_submit))
                }
            }
        }
    }
}
