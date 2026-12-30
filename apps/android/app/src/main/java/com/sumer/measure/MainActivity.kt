package com.sumer.measure

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.sumer.measure.data.LocalSurveyStore
import com.sumer.measure.engine.DisplayUnit
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.engine.SidewalkStationModel
import com.sumer.measure.ui.screens.ArCameraScreen
import com.sumer.measure.ui.screens.BoqAndQcScreen
import com.sumer.measure.ui.screens.PrecisionToolsScreen
import com.sumer.measure.ui.screens.SidewalkStationsScreen
import com.sumer.measure.ui.screens.SmartPlanScreen
import com.sumer.measure.ui.theme.SumerMeasureTheme
import com.sumer.measure.ui.theme.SumerTheme

private data class NavTab(val labelAr: String, val labelEn: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {

    private var cameraPermissionState = mutableStateOf(false)

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            cameraPermissionState.value = granted
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraPermissionState.value = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val store = LocalSurveyStore(this)

        setContent {
            var isDarkMode by remember { mutableStateOf(false) }

            SumerMeasureTheme(darkTheme = isDarkMode) {
                val pal = SumerTheme.palette
                val view = LocalView.current
                if (!view.isInEditMode) {
                    SideEffect {
                        val window = (view.context as Activity).window
                        @Suppress("DEPRECATION")
                        window.statusBarColor = pal.bgSurface.toArgb()
                        @Suppress("DEPRECATION")
                        window.navigationBarColor = pal.bgSurface.toArgb()
                        val insetsController = WindowCompat.getInsetsController(window, view)
                        insetsController.isAppearanceLightStatusBars = !isDarkMode
                        insetsController.isAppearanceLightNavigationBars = !isDarkMode
                    }
                }

                SumerMeasureApp(
                    store = store,
                    isDarkMode = isDarkMode,
                    onToggleDarkMode = { isDarkMode = !isDarkMode },
                    hasCameraPermission = cameraPermissionState.value,
                    onRequestCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SumerMeasureApp(
    store: LocalSurveyStore,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    hasCameraPermission: Boolean,
    onRequestCamera: () -> Unit
) {
    val pal = SumerTheme.palette
    var isArabic by remember { mutableStateOf(true) }
    var displayUnit by remember { mutableStateOf(DisplayUnit.METERS) }
    // 0=AR Measure, 1=Precision Tools (Height/Level/Ruler), 2=Stations, 3=CAD Plan, 4=BOQ & QC
    var selectedTab by remember { mutableIntStateOf(0) }
    var stations by remember { mutableStateOf(store.getStations()) }
    var exclusions by remember { mutableStateOf(store.getExclusions()) }

    val summary = remember(stations, exclusions) {
        EngineeringCalc.calculateSidewalk(stations, exclusions)
    }

    val tabs = remember {
        listOf(
            NavTab("كاميرا AR", "Measure", Icons.Rounded.CameraAlt),
            NavTab("أدوات", "Tools", Icons.Rounded.Explore),
            NavTab("الذرعات", "Survey", Icons.Rounded.Straighten),
            NavTab("المخطط", "CAD 2D", Icons.Rounded.Architecture),
            NavTab("الكميات", "BOQ", Icons.Rounded.Calculate)
        )
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Scaffold(
            containerColor = pal.bgCanvas,
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = pal.bgSurface,
                            titleContentColor = pal.inkPrimary
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.sumer_logo),
                                    contentDescription = "Sumer Measure Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, pal.borderMain, RoundedCornerShape(8.dp))
                                )
                                Column {
                                    Text(
                                        text = if (isArabic) "سومر ميجر" else "Sumer Measure",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = pal.inkPrimary
                                    )
                                    Text(
                                        text = if (isArabic) "SES-KRD-001 · شارع 62" else "SES-KRD-001 · St. 62",
                                        fontSize = 10.sp,
                                        color = pal.inkSecondary
                                    )
                                }
                            }
                        },
                        actions = {
                            // 1-Tap Instant Unit Switcher (m / cm / mm / ft-in)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(pal.bgSubtle)
                                    .border(1.dp, pal.borderMain, RoundedCornerShape(8.dp))
                                    .clickable {
                                        val units = DisplayUnit.entries
                                        displayUnit = units[(units.indexOf(displayUnit) + 1) % units.size]
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = displayUnit.shortLabel,
                                    color = pal.accentLaser,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            IconButton(onClick = onToggleDarkMode) {
                                Icon(
                                    imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Toggle Theme",
                                    tint = if (isDarkMode) pal.warningAmber else pal.inkPrimary
                                )
                            }
                            IconButton(onClick = { isArabic = !isArabic }) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = "Switch Language",
                                    tint = pal.inkPrimary
                                )
                            }
                        }
                    )
                    HorizontalDivider(color = pal.borderMain, thickness = 1.dp)
                }
            },
            bottomBar = {
                Column {
                    HorizontalDivider(color = pal.borderMain, thickness = 1.dp)
                    NavigationBar(
                        containerColor = pal.bgSurface,
                        tonalElevation = 0.dp
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            val active = selectedTab == idx
                            NavigationBarItem(
                                selected = active,
                                onClick = { selectedTab = idx },
                                icon = {
                                    if (idx == 0) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(if (active) pal.accentLaser else pal.bgSubtle)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (active) pal.accentLaser else pal.borderMain,
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = null,
                                                tint = if (active) Color.White else pal.accentLaser,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isArabic) tab.labelAr else tab.labelEn,
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = pal.accentLaser,
                                    selectedTextColor = if (idx == 0) pal.accentLaser else pal.inkPrimary,
                                    unselectedIconColor = pal.inkMuted,
                                    unselectedTextColor = pal.inkMuted,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (selectedTab) {
                    0 -> ArCameraScreen(
                        isArabic = isArabic,
                        displayUnit = displayUnit,
                        hasCameraPermission = hasCameraPermission,
                        suggestedNextStationM = (stations.maxOfOrNull { it.stationM } ?: 0.0) + 5.0,
                        onRequestCameraPermission = onRequestCamera,
                        onSaveWidthStation = { staM, widthM, method ->
                            store.addStation(
                                SidewalkStationModel(
                                    stationM = staM,
                                    widthM = widthM,
                                    method = method,
                                    note = if (method == MeasurementMethod.BLUETOOTH_LASER) "Laser Projection" else "ARCore Capture"
                                )
                            )
                            stations = store.getStations()
                            selectedTab = 2
                        }
                    )

                    1 -> PrecisionToolsScreen(
                        isArabic = isArabic,
                        displayUnit = displayUnit,
                        hasCameraPermission = hasCameraPermission,
                        onRequestCameraPermission = onRequestCamera,
                        onSaveDistanceToSurvey = { distM ->
                            val nextSta = (stations.maxOfOrNull { it.stationM } ?: 0.0) + 5.0
                            store.addStation(
                                SidewalkStationModel(
                                    stationM = nextSta,
                                    widthM = distM,
                                    method = MeasurementMethod.ARCORE_VIO,
                                    note = "Camera Sighting"
                                )
                            )
                            stations = store.getStations()
                            selectedTab = 2
                        }
                    )

                    2 -> SidewalkStationsScreen(
                        isArabic = isArabic,
                        stations = stations,
                        exclusions = exclusions,
                        summary = summary,
                        onOpenArCapture = { selectedTab = 0 },
                        onAddManualStation = { sta, w, note ->
                            store.addStation(
                                SidewalkStationModel(
                                    stationM = sta,
                                    widthM = w,
                                    method = MeasurementMethod.MANUAL_TAPE,
                                    note = note
                                )
                            )
                            stations = store.getStations()
                        },
                        onDeleteStation = { id ->
                            store.deleteStation(id)
                            stations = store.getStations()
                        },
                        onToggleExclusion = { id, approved ->
                            store.toggleExclusionApproval(id, approved)
                            exclusions = store.getExclusions()
                        }
                    )

                    3 -> SmartPlanScreen(
                        isArabic = isArabic,
                        stations = stations,
                        summary = summary
                    )

                    4 -> BoqAndQcScreen(
                        isArabic = isArabic,
                        summary = summary
                    )
                }
            }
        }
    }
}
