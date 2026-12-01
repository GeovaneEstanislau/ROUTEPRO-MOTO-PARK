package com.contextual.navigation.motopark.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.contextual.navigation.R
import com.contextual.navigation.motopark.domain.CityViewportConfig
import com.contextual.navigation.motopark.domain.ContributionStatus
import com.contextual.navigation.motopark.domain.FieldVerificationState
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import com.contextual.navigation.ui.GlassBorder
import com.contextual.navigation.ui.OrvioAmber
import com.contextual.navigation.ui.OrvioCyan
import com.contextual.navigation.ui.OrvioDanger
import com.contextual.navigation.ui.OrvioNavy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Moto Park semantic palette extending Orvio's high-contrast outdoor theme
val MotoParkSurface = Color(0xFF131A33)
val MotoParkSurfaceElevated = Color(0xFF1B2444)
val MotoParkOfficialGreen = Color(0xFF10B981)
val MotoParkConfirmedBlue = Color(0xFF00E5FF)
val MotoParkUnverifiedAmber = Color(0xFFFFC107)
val MotoParkReviewRed = Color(0xFFFF5252)
val MotoParkDisabledGray = Color(0xFF64748B)
val MotoParkTextPrimary = Color(0xFFF8FAFC)
val MotoParkTextSecondary = Color(0xFFB6C2D9)

@Composable
fun ParkingStatusBadge(
    status: ParkingVerificationStatus,
    modifier: Modifier = Modifier
) {
    val (color, icon, label) = when (status) {
        ParkingVerificationStatus.OFFICIAL_ACTIVE ->
            Triple(MotoParkOfficialGreen, Icons.Default.Verified, stringResource(R.string.motopark_status_official))
        ParkingVerificationStatus.COMMUNITY_CONFIRMED ->
            Triple(MotoParkConfirmedBlue, Icons.Default.Groups, stringResource(R.string.motopark_status_confirmed))
        ParkingVerificationStatus.UNVERIFIED ->
            Triple(MotoParkUnverifiedAmber, Icons.Default.HourglassTop, stringResource(R.string.motopark_status_unverified))
        ParkingVerificationStatus.UNDER_REVIEW ->
            Triple(MotoParkReviewRed, Icons.Default.Warning, stringResource(R.string.motopark_status_under_review))
        ParkingVerificationStatus.DISABLED ->
            Triple(MotoParkDisabledGray, Icons.Default.ErrorOutline, stringResource(R.string.motopark_status_disabled))
    }

    StatusPill(
        label = label,
        color = color,
        icon = icon,
        modifier = modifier
    )
}

@Composable
fun ParkingSourceBadge(
    sourceType: ParkingSourceType,
    modifier: Modifier = Modifier
) {
    val (color, icon, label) = when (sourceType) {
        ParkingSourceType.OFFICIAL -> Triple(MotoParkOfficialGreen, Icons.Default.Shield, stringResource(R.string.motopark_source_official))
        ParkingSourceType.COMMUNITY -> Triple(OrvioCyan, Icons.Default.LocationOn, stringResource(R.string.motopark_source_community))
        ParkingSourceType.MANUAL_IMPORT -> Triple(OrvioAmber, Icons.Default.UploadFile, stringResource(R.string.motopark_source_manual))
        ParkingSourceType.EXTERNAL -> Triple(MotoParkTextSecondary, Icons.Default.Info, stringResource(R.string.motopark_source_external))
    }

    StatusPill(
        label = label,
        color = color,
        icon = icon,
        modifier = modifier
    )
}

@Composable
fun ContributionSyncBadge(
    status: ContributionStatus,
    modifier: Modifier = Modifier
) {
    val (color, icon, label) = when (status) {
        ContributionStatus.PENDING_SYNC ->
            Triple(OrvioAmber, Icons.Default.HourglassTop, stringResource(R.string.motopark_sync_pending))
        ContributionStatus.SYNCED ->
            Triple(MotoParkOfficialGreen, Icons.Default.Verified, stringResource(R.string.motopark_sync_complete))
        ContributionStatus.SYNC_FAILED ->
            Triple(OrvioDanger, Icons.Default.ErrorOutline, stringResource(R.string.motopark_sync_failed))
        else ->
            Triple(MotoParkTextSecondary, Icons.Default.Info, status.labelPt)
    }

    StatusPill(label = label, color = color, icon = icon, modifier = modifier)
}

@Composable
fun FieldVerificationBadge(
    state: FieldVerificationState,
    localConfirmations: Int,
    modifier: Modifier = Modifier
) {
    val (color, label) = when (state) {
        FieldVerificationState.NOT_RECENTLY_VERIFIED ->
            MotoParkTextSecondary to stringResource(R.string.motopark_field_not_verified)
        FieldVerificationState.LOCALLY_CONFIRMED ->
            MotoParkConfirmedBlue to stringResource(R.string.motopark_field_confirmed_local, localConfirmations)
        FieldVerificationState.ISSUE_REPORTED_LOCALLY ->
            MotoParkReviewRed to stringResource(R.string.motopark_field_issue_reported)
    }

    StatusPill(
        label = label,
        color = color,
        icon = Icons.Default.Info,
        modifier = modifier
    )
}

@Composable
private fun StatusPill(
    label: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LocationPermissionState(
    hasPermission: Boolean,
    hasUserCoordinates: Boolean,
    cityViewport: CityViewportConfig,
    onRequestLocationPermission: () -> Unit,
    onCenterCity: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (hasPermission && hasUserCoordinates) return

    val text = if (!hasPermission) {
        stringResource(R.string.motopark_location_denied, cityViewport.cityName, cityViewport.stateCode)
    } else {
        stringResource(R.string.motopark_waiting_gps, cityViewport.cityName, cityViewport.stateCode)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MotoParkSurfaceElevated.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, OrvioAmber.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (!hasPermission) Icons.Default.GpsOff else Icons.Default.MyLocation,
                contentDescription = null,
                tint = OrvioAmber,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                color = MotoParkTextPrimary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            if (!hasPermission) {
                TextButton(onClick = onRequestLocationPermission) {
                    Text(
                        stringResource(R.string.motopark_action_authorize),
                        color = OrvioCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            } else {
                TextButton(onClick = onCenterCity) {
                    Text(
                        stringResource(R.string.motopark_action_center),
                        color = OrvioCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun OfflineStaleBanner(
    isOnline: Boolean,
    latestImport: ParkingImportMetadata?,
    onRetrySync: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isOnline && latestImport != null) return

    val updatedText = latestImport?.let { meta ->
        val formattedDate = formatShortDate(meta.importedAt)
        stringResource(R.string.motopark_local_cache_date, formattedDate, meta.uniqueLocationCount)
    } ?: stringResource(R.string.motopark_no_local_cache)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MotoParkSurfaceElevated.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = OrvioAmber,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (!isOnline) {
                    stringResource(R.string.motopark_offline_mode, updatedText)
                } else {
                    stringResource(R.string.motopark_sync_prompt)
                },
                color = MotoParkTextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            if (isOnline) {
                TextButton(onClick = onRetrySync) {
                    Text(
                        stringResource(R.string.motopark_action_refresh),
                        color = OrvioCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun RiderSafetyNotice(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = OrvioNavy.copy(alpha = 0.88f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = OrvioCyan,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = stringResource(R.string.motopark_rider_safety_notice),
                color = MotoParkTextSecondary,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun ParkingLoadingState(
    message: String? = null,
    modifier: Modifier = Modifier
) {
    val resolvedMessage = message ?: stringResource(R.string.motopark_loading_points)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OrvioNavy.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            CircularProgressIndicator(color = OrvioCyan)
            Text(
                text = resolvedMessage,
                color = MotoParkTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ParkingErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MotoParkSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, OrvioDanger.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = OrvioDanger,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = stringResource(R.string.motopark_error_title),
                    color = MotoParkTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = message,
                    color = MotoParkTextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = OrvioCyan, contentColor = OrvioNavy)
                ) {
                    Text(stringResource(R.string.motopark_action_retry), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun EmptyParkingState(
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit,
    onSuggestPoint: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MotoParkSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, GlassBorder)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(OrvioCyan.copy(alpha = 0.14f))
                        .border(1.dp, OrvioCyan.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalParking,
                        contentDescription = null,
                        tint = OrvioCyan,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = if (hasActiveFilters) {
                        stringResource(R.string.motopark_empty_filtered_title)
                    } else {
                        stringResource(R.string.motopark_empty_default_title)
                    },
                    color = MotoParkTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (hasActiveFilters) {
                        stringResource(R.string.motopark_empty_filtered_subtitle)
                    } else {
                        stringResource(R.string.motopark_empty_default_subtitle)
                    },
                    color = MotoParkTextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasActiveFilters) {
                        OutlinedButton(onClick = onClearFilters) {
                            Text(stringResource(R.string.motopark_action_clear_filters), color = OrvioCyan)
                        }
                    }
                    Button(
                        onClick = onSuggestPoint,
                        colors = ButtonDefaults.buttonColors(containerColor = OrvioCyan, contentColor = OrvioNavy)
                    ) {
                        Text(stringResource(R.string.motopark_action_suggest_point), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

fun formatShortDate(millis: Long): String {
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(millis))
}

fun formatSourceTimestamp(raw: String?): String {
    if (raw.isNullOrBlank()) return "Não informada"
    return raw.take(10).let { ymd ->
        val parts = ymd.split("-")
        if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else raw
    }
}
