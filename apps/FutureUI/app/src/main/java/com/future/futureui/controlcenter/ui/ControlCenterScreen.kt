package com.future.futureui.controlcenter.ui

import com.future.sharednav.icons.FutureIcons

import com.future.sharednav.i18n.tr

import com.future.sharednav.theme.FutureMotion
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.futureui.controlcenter.logic.ControlLayoutManager
import com.future.futureui.controlcenter.logic.ControlManager
import com.future.futureui.controlcenter.logic.GridCatalog
import com.future.futureui.controlcenter.logic.GridControlManager
import com.future.futureui.controlcenter.ui.components.*
import com.future.futureui.utils.cascadeIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.*
import com.future.sharednav.focus.animateFocusColor

@Composable
fun ControlCenterScreen(
    modifier: Modifier = Modifier,
    isVisibleByDefault: Boolean = false,
    isEditModeByDefault: Boolean = false,
    wallpaper: ImageBitmap? = null,
    controlManager: ControlManager? = null,
    onPowerClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onSwitchToNotificationCenter: () -> Unit = {},
    onRequestClose: () -> Unit = {},
    /** פתיחה/סגירה בשליטת השירות - כך היציאה רצה לפני שהחלון מוסר. */
    motion: com.future.futureui.utils.OverlayMotion? = null,
    onExitFinished: () -> Unit = {},
) {
    val context = LocalContext.current
    val manager = controlManager ?: remember { ControlManager(context) }
    val layoutManager = remember { ControlLayoutManager(context) }

    var isVisible by remember { mutableStateOf(isVisibleByDefault) }
    var isExpanded by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(isEditModeByDefault) }
    var isGridEditing by remember { mutableStateOf(isEditModeByDefault) }
    var isCenterKeyPressed by remember { mutableStateOf(false) }

    var topToggleIds by remember { mutableStateOf(layoutManager.getTopToggleIds()) }
    var bottomToggleIds by remember { mutableStateOf(layoutManager.getBottomToggleIds()) }
    var activeControlIds by remember { mutableStateOf(layoutManager.getActiveLayout()) }
    val gridManager = remember { GridControlManager(context) }
    DisposableEffect(gridManager) { onDispose { gridManager.dispose() } }
    var sectionOrder by remember { mutableStateOf(layoutManager.getSectionOrder()) }
    var movingSectionId by remember { mutableStateOf<String?>(null) }
    // יציאה (BACK) באמצע מצב עריכה שומרת את השינויים במקום לאבד אותם בשקט (SU-30)
    DisposableEffect(Unit) {
        onDispose {
            if (isEditMode) {
                layoutManager.saveLayout(activeControlIds)
                layoutManager.saveSectionOrder(sectionOrder)
                layoutManager.saveTopToggleIds(topToggleIds)
                layoutManager.saveBottomToggleIds(bottomToggleIds)
            }
        }
    }

    // בלי בקשת פוקוס ראשונית מפורש, אף אלמנט לא ממוקד כשהמסך נפתח - ואז מקשי
    // הכיוונים/OK של השלט לא מגיעים לשום מקום, וכל הכפתורים נראים "לא עובדים".
    val initialFocusRequester = remember { FocusRequester() }

    // המצבים מתעדכנים משידורי המערכת (startLiveUpdates) ולא מסקירה של 500ms. ריענון
    // מלא איטי (כל 3 שניות) נשאר כגיבוי למה שאין לו שידור, ולמתג שלא הצליח בפועל.
    // הכל רק כשהמסך דולק - החלון נשאר מורכב גם כשהמסך כבה מעליו.
    val screenOn by com.future.futureui.utils.rememberScreenInteractive()
    DisposableEffect(manager) {
        val stop = manager.startLiveUpdates()
        onDispose { stop() }
    }
    LaunchedEffect(Unit) { isVisible = true }
    LaunchedEffect(screenOn) {
        if (!screenOn) return@LaunchedEffect
        while (true) {
            manager.updateStates()
            manager.updateMediaController()
            delay(3000)
        }
    }
    // פס ההתקדמות של המדיה: רק בזמן ניגון, פעם בשנייה
    LaunchedEffect(manager, screenOn) {
        if (!screenOn) return@LaunchedEffect
        snapshotFlow { manager.isPlaying }.collectLatest { playing ->
            if (!playing) return@collectLatest
            while (true) {
                manager.updateProgress()
                delay(1000)
            }
        }
    }

    // מצב פקדי הרשת נקרא בקצב איטי יותר - חלק מהקריאות עוברות דרך root (סשן su אחד לכל ריענון)
    LaunchedEffect(activeControlIds, screenOn) {
        if (!screenOn) return@LaunchedEffect
        while (true) {
            gridManager.refresh(activeControlIds)
            delay(2000)
        }
    }

    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }

    val hebrewDateFormat = remember {
        android.icu.text.DateFormat.getDateInstance(
            android.icu.text.DateFormat.FULL,
            android.icu.util.ULocale.forLanguageTag("he-IL-u-ca-hebrew")
        )
    }

    // פורמט השעה לפי הגדרת 12/24 של המערכת, והעדכון בגבול הדקה (F18)
    val timePattern = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm"
    LaunchedEffect(timePattern) {
        while (true) {
            val now = Calendar.getInstance().time
            currentTime = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
            currentDate = hebrewDateFormat.format(now)
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            delay(150)
            try { initialFocusRequester.requestFocus() } catch (t: Throwable) {
                android.util.Log.w("ControlCenterScreen", "ControlCenterScreen failed", t)
            }
        }
    }

    val scrollState = rememberScrollState()
    val isDarkBackground = wallpaper != null
    val clockColor = if (isDarkBackground) Color.White else Color.Black
    val dateColor = if (isDarkBackground) Color.White.copy(alpha = 0.88f) else Color(0xFF48484A)

    CompositionLocalProvider(
        LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection,
        com.future.futureui.controlcenter.ui.components.LocalOverlayIsDark provides isDarkBackground,
    ) {
        // השכבה נופלת מהקצה העליון בקפיץ (או נכנסת מהצד, במעבר ממרכז
        // ההתראות), והקבוצות שבה נכנסות בגל (cascadeIn). העיצוב לא השתנה.
        val overlay = motion ?: remember { com.future.futureui.utils.OverlayMotion().also { it.enter() } }
        if (motion != null) com.future.futureui.utils.OverlayExitWatcher(motion, onExitFinished)
        AnimatedVisibility(
            visibleState = overlay.visible,
            enter = overlay.enterTransition(),
            exit = overlay.exitTransition(),
        ) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .onKeyEvent { event ->
                        if (event.key == Key.DirectionRight) {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 8) {
                                onSwitchToNotificationCenter()
                                return@onKeyEvent true
                            }
                        }
                        false
                    }
            ) {
                if (wallpaper != null) {
                    Image(
                        bitmap = wallpaper,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(40.dp),
                        contentScale = ContentScale.Crop
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (wallpaper != null) Color.White.copy(alpha = 0.2f)
                            else Color(0xCCFFFFFF)
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = com.future.futureui.statusbar.logic.StatusBarLayoutManager.HEIGHT_DP.dp)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().cascadeIn(0),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = currentTime,
                                fontSize = FutureTypography.display,
                                fontWeight = FontWeight.Bold,
                                color = clockColor,
                                style = androidx.compose.ui.text.TextStyle(
                                    shadow = androidx.compose.ui.graphics.Shadow(color = Color.Black.copy(alpha = 0.3f), blurRadius = 8f)
                                )
                            )
                            Text(
                                text = currentDate,
                                fontSize = FutureTypography.caption,
                                color = dateColor,
                                style = androidx.compose.ui.text.TextStyle(
                                    shadow = androidx.compose.ui.graphics.Shadow(color = Color.Black.copy(alpha = 0.3f), blurRadius = 8f)
                                )
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeaderActionButton(
                                icon = if (isEditMode) FutureIcons.Check else FutureIcons.Edit,
                                color = clockColor,
                                onClick = { 
                                    if (isEditMode) {
                                        layoutManager.saveLayout(activeControlIds)
                                        layoutManager.saveSectionOrder(sectionOrder)
                                        layoutManager.saveTopToggleIds(topToggleIds)
                                        layoutManager.saveBottomToggleIds(bottomToggleIds)
                                        movingSectionId = null
                                        isGridEditing = false
                                    }
                                    isEditMode = !isEditMode 
                                }
                            )
                            HeaderActionButton(icon = FutureIcons.Settings, color = clockColor, onClick = onSettingsClick)
                            HeaderActionButton(icon = FutureIcons.PowerSettingsNew, color = clockColor, onClick = onPowerClick, isPower = true)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    sectionOrder.forEachIndexed { sectionIndex, sectionId ->
                        if (sectionId == "available") return@forEachIndexed
                        
                        val isMoving = movingSectionId == sectionId
                        
                        // key: כשמזיזים קבוצות במצב עריכה, הגל לא יורץ מחדש על הקבוצה שזזה.
                        androidx.compose.runtime.key(sectionId) {
                        Box(modifier = Modifier.cascadeIn(sectionIndex + 1)) {
                        FocusableSection(
                            id = sectionId,
                            isEditMode = isEditMode,
                            isMoving = isMoving,
                            isGridEditing = if (sectionId == "grid") isGridEditing else false,
                            onLongClick = {
                                movingSectionId = if (isMoving) null else sectionId
                            },
                            onMove = { direction ->
                                val currentIndex = sectionOrder.indexOf(sectionId)
                                val newIndex = (currentIndex + direction).coerceIn(0, sectionOrder.size - 1)
                                if (currentIndex != newIndex) {
                                    val newList = sectionOrder.toMutableList()
                                    Collections.swap(newList, currentIndex, newIndex)
                                    sectionOrder = newList
                                }
                            },
                            onMenuClick = {
                                if (sectionId == "grid") {
                                    isGridEditing = !isGridEditing
                                }
                            }
                        ) {
                            when (sectionId) {
                                "toggles" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        topToggleIds.forEachIndexed { index, id ->
                                            val info = layoutManager.getControlById(id) ?: return@forEachIndexed
                                            TogglePill(
                                                label = info.label,
                                                icon = if (id == "wifi" && !manager.getControlState(id)) FutureIcons.WifiOff else info.icon,
                                                isOn = manager.getControlState(id),
                                                onToggle = { manager.handleControlToggle(id) },
                                                modifier = Modifier.weight(1f),
                                                isEditMode = isEditMode,
                                                onOptionPressed = {
                                                    val all = layoutManager.allAvailableControls
                                                    val currIdx = all.indexOfFirst { it.id == id }
                                                    val nextIdx = (currIdx + 1) % all.size
                                                    val newList = topToggleIds.toMutableList()
                                                    newList[index] = all[nextIdx].id
                                                    topToggleIds = newList
                                                },
                                                focusRequester = if (index == 0) initialFocusRequester else null,
                                                // SY3: הכיתוב על אריח הזכוכית הבהיר תמיד כהה, בלי קשר לטפט.
                                                labelColor = Color(0xFF111114)
                                            )
                                        }
                                    }
                                }
                                "grid" -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateContentSize(animationSpec = tween(FutureMotion.DurationSlow))
                                            .clip(SystemGlass.shape)
                                            .background(SystemGlass.panel)
                                            .border(
                                                width = if (isGridEditing) 2.dp else SystemGlass.hairlineWidth,
                                                color = if (isGridEditing) Color.Red else SystemGlass.hairline,
                                                shape = SystemGlass.shape
                                            )
                                            .onKeyEvent { event ->
                                                if (isEditMode && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                                                    if (event.type == KeyEventType.KeyDown) {
                                                        isCenterKeyPressed = true
                                                    } else if (event.type == KeyEventType.KeyUp) {
                                                        isCenterKeyPressed = false
                                                    }
                                                    true
                                                } else false
                                            }
                                            .padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (isGridEditing) {
                                            val availableControls = GridCatalog.all.filter { 
                                                it.id !in activeControlIds 
                                            }
                                            if (availableControls.isNotEmpty()) {
                                                Text(
                                                    text = tr("הוספת כפתורים ({0}/{1})", activeControlIds.size, GridCatalog.MAX_CONTROLS),
                                                    color = clockColor.copy(alpha = 0.7f),
                                                    fontSize = FutureTypography.label,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(bottom = 8.dp)
                                                )
                                                // קבוצה לכל קטגוריה (קול, מסך, כלים...) - במקום רשימה אחת ארוכה
                                                availableControls.groupBy { it.category }.toSortedMap().forEach { (category, controls) ->
                                                    Text(
                                                        text = category.title,
                                                        color = clockColor.copy(alpha = 0.6f),
                                                        fontSize = FutureTypography.caption,
                                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 8.dp, end = 8.dp)
                                                    )
                                                    val rows = (controls.size + 4) / 5
                                                    repeat(rows) { rowIndex ->
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                                            horizontalArrangement = Arrangement.SpaceEvenly
                                                        ) {
                                                            repeat(5) { iconIndex ->
                                                                val index = rowIndex * 5 + iconIndex
                                                                if (index < controls.size) {
                                                                    val control = controls[index]
                                                                    FocusableIcon(
                                                                        icon = control.icon,
                                                                        label = control.label,
                                                                        isOn = false,
                                                                        onToggle = {
                                                                            if (activeControlIds.size < GridCatalog.MAX_CONTROLS) {
                                                                                activeControlIds = activeControlIds + control.id
                                                                            }
                                                                        },
                                                                        showLabel = true,
                                                                        isEditMode = true,
                                                                        isRemove = false,
                                                                        onMenuClick = { isGridEditing = false },
                                                                        labelColor = clockColor
                                                                    )
                                                                } else {
                                                                    Spacer(modifier = Modifier.width(54.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .padding(vertical = 12.dp)
                                                        .fillMaxWidth(0.95f)
                                                        .height(1.5.dp)
                                                        .background(Color.White.copy(alpha = 0.6f))
                                                )
                                            }
                                        }

                                        val gridControls = activeControlIds.mapNotNull { id ->
                                            val info = GridCatalog.get(id) ?: return@mapNotNull null
                                            object {
                                                val id = id
                                                val label = gridManager.labelOf(info)
                                                val icon = gridManager.iconOf(info)
                                                val isOn = info.isToggle && gridManager.isOn(id)
                                                val onToggle = {
                                                    gridManager.activate(id)
                                                    if (info.closesPanel) onRequestClose()
                                                }
                                            }
                                        }

                                        if (gridControls.isEmpty() && !isGridEditing) {
                                            Text(
                                                text = tr("אין פקדים - היכנס לעריכה ולחץ Options על הרשת כדי להוסיף (עד {0})", GridCatalog.MAX_CONTROLS),
                                                color = clockColor.copy(alpha = 0.7f),
                                                fontSize = FutureTypography.label,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        }

                                        // UI1: שם הפקד הממוקד, כשהשמות מוסתרים (מצב מקופל)
                                        var focusedGridLabel by remember { mutableStateOf<String?>(null) }
                                        val totalRows = (gridControls.size + 4) / 5
                                        val maxRows = if (isExpanded || isEditMode) totalRows else minOf(2, totalRows)
                                        repeat(maxRows) { rowIndex ->
                                            AnimatedVisibility(
                                                visible = isExpanded || isEditMode || rowIndex < 2,
                                                enter = expandVertically() + fadeIn(),
                                                exit = shrinkVertically() + fadeOut()
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                                    horizontalArrangement = Arrangement.SpaceEvenly
                                                ) {
                                                    repeat(5) { iconIndex ->
                                                        val index = rowIndex * 5 + iconIndex
                                                        if (index < gridControls.size) {
                                                            val item = gridControls[index]
                                                            FocusableIcon(
                                                                icon = item.icon,
                                                                label = item.label,
                                                                isOn = item.isOn,
                                                                onToggle = {
                                                                    if (isGridEditing) {
                                                                        activeControlIds = activeControlIds.filter { it != item.id }
                                                                    } else {
                                                                        item.onToggle()
                                                                    }
                                                                },
                                                                showLabel = isExpanded || isEditMode,
                                                                isEditMode = isGridEditing,
                                                                isRemove = true,
                                                                onMenuClick = { if (isGridEditing) isGridEditing = false },
                                                                labelColor = clockColor,
                                                                onFocusChanged = { focused ->
                                                                    if (focused) focusedGridLabel = item.label
                                                                    else if (focusedGridLabel == item.label) focusedGridLabel = null
                                                                },
                                                            )
                                                        } else {
                                                            Spacer(modifier = Modifier.width(54.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (!isExpanded && !isEditMode && gridControls.isNotEmpty()) {
                                            // שורה בגובה קבוע: השם מתחלף ב-crossfade ולא מזיז את הרשת
                                            AnimatedContent(
                                                targetState = focusedGridLabel.orEmpty(),
                                                transitionSpec = { fadeIn(tween(FutureMotion.DurationStandard)) togetherWith fadeOut(tween(FutureMotion.DurationFast)) },
                                                label = "ccGridLabel",
                                                modifier = Modifier.fillMaxWidth().height(20.dp),
                                                contentAlignment = Alignment.Center,
                                            ) { label ->
                                                Text(
                                                    text = label,
                                                    fontSize = FutureTypography.caption,
                                                    color = clockColor,
                                                    maxLines = 1,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                )
                                            }
                                        }

                                        if (!isEditMode) {
                                            val indicatorInteractionSource = remember { MutableInteractionSource() }
                                            val isIndicatorFocused by indicatorInteractionSource.collectIsFocusedAsState()
                                            val indicatorShape = FutureShapes.md
                                            Box(
                                                modifier = Modifier.width(80.dp).height(20.dp).focusEffect(isIndicatorFocused, indicatorShape)
                                                    .clip(indicatorShape)
                                                    .clickable(interactionSource = indicatorInteractionSource, indication = null, onClick = { isExpanded = !isExpanded })
                                                    .focusable(interactionSource = indicatorInteractionSource).padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(modifier = Modifier.width(36.dp).height(4.dp).clip(CircleShape)
                                                    .background(animateFocusColor(isIndicatorFocused, Color(0xFF525252), Color(0xFFBDBDBD)).value))
                                            }
                                        }
                                    }
                                }
                                "media" -> {
                                    // בלי animateContentSize: הוא חותך את הטבעת של הכרטיס הממוקד
                                    Box {
                                        MusicPlayerCard(manager = manager, labelColor = clockColor)
                                    }
                                }
                                "sliders" -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SliderBar(icon = FutureIcons.Brightness6, label = tr("בהירות"), value = manager.brightnessLevel, onValueChange = { manager.setBrightness(it) }, labelColor = clockColor)
                                        SliderBar(icon = FutureIcons.AutoMirrored.VolumeUp, label = tr("עוצמת קול"), value = manager.volumeLevel, onValueChange = { manager.setVolume(it) }, labelColor = clockColor)
                                    }
                                }
                                "bottom_toggles" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        bottomToggleIds.forEachIndexed { index, id ->
                                            val info = layoutManager.getControlById(id) ?: return@forEachIndexed
                                            TogglePill(
                                                label = info.label,
                                                icon = if (id == "wifi" && !manager.getControlState(id)) FutureIcons.WifiOff else info.icon,
                                                isOn = manager.getControlState(id),
                                                onToggle = { manager.handleControlToggle(id) },
                                                modifier = Modifier.weight(1f),
                                                isEditMode = isEditMode,
                                                onOptionPressed = {
                                                    val all = layoutManager.allAvailableControls
                                                    val currIdx = all.indexOfFirst { it.id == id }
                                                    val nextIdx = (currIdx + 1) % all.size
                                                    val newList = bottomToggleIds.toMutableList()
                                                    newList[index] = all[nextIdx].id
                                                    bottomToggleIds = newList
                                                },
                                                labelColor = Color(0xFF111114)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Preview(widthDp = 640, heightDp = 960)
@Composable
fun ControlCenterPreview() {
    ControlCenterScreen(isVisibleByDefault = true)
}
