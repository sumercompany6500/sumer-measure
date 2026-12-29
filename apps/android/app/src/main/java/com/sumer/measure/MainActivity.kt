package com.sumer.measure

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sumer.measure.data.LocalSurveyStore
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.engine.SidewalkStationModel
import com.sumer.measure.ui.screens.ArCameraScreen
import com.sumer.measure.ui.screens.BoqAndQcScreen
import com.sumer.measure.ui.screens.SidewalkStationsScreen
import com.sumer.measure.ui.screens.SmartPlanScreen
import com.sumer.measure.ui.theme.BorderSubtle
import com.sumer.measure.ui.theme.InkPrimary
import com.sumer.measure.ui.theme.InkSecondary
import com.sumer.measure.ui.theme.ObsidianBg
import com.sumer.measure.ui.theme.PrecisionAmber
import com.sumer.measure.ui.theme.SumerMeasureTheme
import com.sumer.measure.ui.theme.SurfaceCard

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
            SumerMeasureTheme {
                SumerMeasureApp(
                    store = store,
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
    hasCameraPermission: Boolean,
    onRequestCamera: () -> Unit
) {
    var isArabic by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=AR Camera, 1=Stations, 2=Smart Plan, 3=BOQ & QC
    var stations by remember { mutableStateOf(store.getStations()) }
    var exclusions by remember { mutableStateOf(store.getExclusions()) }

    val summary = remember(stations, exclusions) {
        EngineeringCalc.calculateSidewalk(stations, exclusions)
    }

    val tabs = remember {
        listOf(
            NavTab("كاميرا AR", "AR Measure", Icons.Rounded.CameraAlt),
            NavTab("الذرعات", "Stations", Icons.Rounded.Straighten),
            NavTab("المخطط", "2D Plan", Icons.Rounded.Architecture),
            NavTab("الكميات", "BOQ & QC", Icons.Rounded.Calculate)
        )
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Scaffold(
            containerColor = ObsidianBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = SurfaceCard,
                        titleContentColor = InkPrimary
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(PrecisionAmber.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Straighten,
                                    contentDescription = null,
                                    tint = PrecisionAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (isArabic) "سومر ميجر" else "Sumer Measure",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = InkPrimary
                                )
                                Text(
                                    text = if (isArabic) "شارع 62 — الكرادة (SES-KRD-001)" else "Street 62 — Al-Karrada",
                                    fontSize = 11.sp,
                                    color = InkSecondary
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { isArabic = !isArabic }) {
                            Icon(Icons.Rounded.Language, contentDescription = "Switch Language", tint = InkPrimary)
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = SurfaceCard,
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
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(if (active) PrecisionAmber else BorderSubtle),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = null,
                                            tint = if (active) ObsidianBg else InkPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    Icon(imageVector = tab.icon, contentDescription = null)
                                }
                            },
                            label = {
                                Text(
                                    text = if (isArabic) tab.labelAr else tab.labelEn,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = PrecisionAmber,
                                selectedTextColor = PrecisionAmber,
                                unselectedIconColor = InkSecondary,
                                unselectedTextColor = InkSecondary,
                                indicatorColor = ObsidianBg
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (selectedTab) {
                    0 -> ArCameraScreen(
                        isArabic = isArabic,
                        hasCameraPermission = hasCameraPermission,
                        suggestedNextStationM = (stations.maxOfOrNull { it.stationM } ?: 0.0) + 5.0,
                        onRequestCameraPermission = onRequestCamera,
                        onSaveWidthStation = { staM, widthM, method ->
                            store.addStation(
                                SidewalkStationModel(
                                    stationM = staM,
                                    widthM = widthM,
                                    method = method,
                                    note = "ARCore Capture"
                                )
                            )
                            stations = store.getStations()
                            selectedTab = 1
                        }
                    )

                    1 -> SidewalkStationsScreen(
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

                    2 -> SmartPlanScreen(
                        isArabic = isArabic,
                        stations = stations,
                        summary = summary
                    )

                    3 -> BoqAndQcScreen(
                        isArabic = isArabic,
                        summary = summary
                    )
                }
            }
        }
    }
}
