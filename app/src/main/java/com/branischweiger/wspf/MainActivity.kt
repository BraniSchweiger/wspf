package com.branischweiger.wspf

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable
import kotlin.math.hypot

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = (application as PortForwardsApp).ruleStore
        setContent {
            MainScreen(store)
        }
    }

    /** Разрешение на уведомления запрашиваем по нажатию «Старт». */
    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Activity из произвольного Context (распутываем обёртки). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Черновик правила для редактирования: порты как строки (пустые = не заданы). */
private data class RuleDraft(
    val id: Long,
    val name: String,
    val localPort: String,
    val externalPort: String,
) : Serializable

/** Правила, собранные из черновиков: валидность и ошибки для отображения. */
private data class RuleUi(
    val id: Long,
    val name: String,
    val localPort: Int?,
    val probe: String?,          // null | "checking" | "ok" | "fail"
    val externalPort: Int?,      // итоговый: ручной или авто-предложенный
    val suggestedExternal: Int?,
    val error: String?,
    val ruleStatus: String?,     // ошибка привязки от сервиса
) {
    val complete: Boolean get() = localPort != null && externalPort != null && error == null
}

/**
 * Главный экран: список правил проброса (добавление/удаление, ручной ввод +
 * проверка портов), внешний порт — следующий свободный автоматически или
 * вручную, одна большая кнопка «Запустить/Остановить проброс», суммарный
 * трафик под ней. Контент прокручивается — в горизонтальной ориентации и на
 * коротких экранах всё доступно.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(store: RuleStore) {
    val context = LocalContext.current
    val running by ServiceState.running.collectAsStateWithLifecycle()
    val wifiIp by ServiceState.wifiIp.collectAsStateWithLifecycle()
    val ruleStatus by ServiceState.ruleStatus.collectAsStateWithLifecycle()

    // Тема: по умолчанию системная; ручное переключение в шапке
    // фиксируется и запоминается (override = light|dark).
    val themePrefs = remember {
        context.getSharedPreferences("theme", Context.MODE_PRIVATE)
    }
    var darkOverride by remember {
        mutableStateOf(themePrefs.getString("override", null)?.let { it == "dark" })
    }
    val darkTheme = darkOverride ?: isSystemInDarkTheme()

    // Иконки статус/навиг-бара выставляем явно через insets-controller:
    // на MIUI стили enableEdgeToEdge отрабатывают через раз, а
    // isAppearanceLightStatusBars применяется надёжно.
    val view = LocalView.current
    SideEffect {
        view.context.findActivity()?.let { act ->
            WindowCompat.getInsetsController(act.window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // --- настройки: фоновый режим + экран настроек ---
    val settingsPrefs = remember {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }
    var backgroundMode by remember {
        mutableStateOf(settingsPrefs.getBoolean("background", true))
    }
    var showSettings by remember { mutableStateOf(false) }
    var updateCheckBusy by remember { mutableStateOf(false) }
    // тик возврата в приложение: при ON_RESUME перепроверяем порты заново
    var resumeTick by remember { mutableIntStateOf(0) }
    // счётчик скачиваний GitHub (сумма download_count всех APK-ассетов
    // последнего релиза): грузим при входе в настройки, ошибки тихие
    var downloads by remember { mutableStateOf<Int?>(null) }
    var downloadsLoading by remember { mutableStateOf(false) }

    // экран настроек существует только в портретном виде (решение
    // пользователя): при входе фиксируем портрет, при выходе — снимаем
    LaunchedEffect(showSettings) {
        view.context.findActivity()?.requestedOrientation =
            if (showSettings) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
    }

    // счётчик скачиваний GitHub обновляется при каждом входе в настройки
    LaunchedEffect(showSettings) {
        if (showSettings) {
            downloadsLoading = true
            val fetched = withContext(Dispatchers.IO) {
                UpdateChecker.fetchTotalDownloads()
            }
            if (fetched != null) downloads = fetched
            downloadsLoading = false
        }
    }

    // перепроверка портов при возврате в приложение + остановка проброса
    // при уходе с экрана, если фоновый режим выключен
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumeTick++
                Lifecycle.Event.ON_STOP -> {
                    val act = view.context.findActivity()
                    if (!backgroundMode &&
                        act?.isChangingConfigurations != true &&
                        ServiceState.running.value
                    ) {
                        stopForwardService(context)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val saved = store.rules.value
    var drafts by rememberSaveable {
        mutableStateOf(
            if (saved.isEmpty()) listOf(RuleDraft(System.currentTimeMillis(), "", "", ""))
            else saved.map {
                RuleDraft(it.id, it.name, it.localPort.toString(), it.externalPort.toString())
            },
        )
    }

    // результаты проверки локальных портов и авто-предложения внешних,
    // по id каждого черновика
    var probes by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var suggestions by remember { mutableStateOf<Map<Long, Int?>>(emptyMap()) }

    // счётчики трафика обновляем раз в секунду
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            tick++
        }
    }
    val traffic = remember(tick) { ServiceState.trafficSnapshot() }

    // для каждого черновика: слушается ли локальный порт и какой внешний
    // предложить (следующий свободный после локального, не пересекающийся
    // с портами других правил). Предложения пересчитываются при смене
    // портов и возврате в приложение; локальные порты ещё и ПЕРИОДИЧЕСКИ
    // перепроверяются (раз в 3 с) — слушающее приложение могло стартовать
    // после wspf, и раньше «галочка» не появлялась.
    val probeKey = drafts.map { Triple(it.id, it.localPort, it.externalPort) }
    LaunchedEffect(probeKey, resumeTick) {
        val manualExts = drafts.mapNotNull { it.externalPort.toIntOrNull() }
        var newSuggestions = emptyMap<Long, Int?>()
        for (d in drafts) {
            val p = d.localPort.toIntOrNull()
            if (p == null || p !in 1..65534) continue
            val used = drafts.filter { it.id != d.id }
                .mapNotNull { it.localPort.toIntOrNull() } + manualExts
            var candidate = p + 1
            while (candidate <= 65535 &&
                (PortProber.isListening(candidate) || candidate in used)
            ) candidate++
            newSuggestions = newSuggestions + (d.id to candidate.takeIf { it <= 65535 })
        }
        suggestions = newSuggestions

        var newProbes = emptyMap<Long, String>()
        for (d in drafts) {
            val p = d.localPort.toIntOrNull()
            if (p == null || p !in 1..65534) continue
            newProbes = newProbes + (d.id to "checking")
            probes = newProbes
            newProbes = newProbes + (d.id to if (PortProber.isListening(p)) "ok" else "fail")
        }
        probes = newProbes

        // тихая периодическая перепроверка локальных портов
        while (true) {
            delay(3_000)
            val updated = newProbes.toMutableMap()
            var changed = false
            for (d in drafts) {
                val p = d.localPort.toIntOrNull() ?: continue
                if (p !in 1..65534) continue
                val res = if (PortProber.isListening(p)) "ok" else "fail"
                if (updated[d.id] != res) {
                    updated[d.id] = res
                    changed = true
                }
            }
            if (changed) {
                newProbes = updated
                probes = updated
            }
        }
    }

    // внешние порты, вручную введённые более чем в одном правиле
    val dupManualExts = drafts.mapNotNull { it.externalPort.toIntOrNull() }
        .groupingBy { it }.eachCount()
        .filterValues { it > 1 }.keys

    val uiRules = remember(drafts, probes, suggestions, dupManualExts, ruleStatus) {
        drafts.map { d ->
            val local = d.localPort.toIntOrNull()?.takeIf { it in 1..65534 }
            val extManual = d.externalPort.toIntOrNull()?.takeIf { it in 1..65535 }
            val ext = extManual ?: suggestions[d.id]
            val error = when {
                d.externalPort.isNotBlank() && extManual == null ->
                    "Введите корректный внешний порт (1–65535)"
                local != null && ext != null && local == ext ->
                    "Внешний порт должен отличаться от порта на телефоне"
                extManual != null && extManual in dupManualExts ->
                    "Внешний порт уже используется в другом правиле"
                else -> null
            }
            RuleUi(
                id = d.id,
                name = d.name,
                localPort = local,
                probe = probes[d.id],
                externalPort = ext,
                suggestedExternal = suggestions[d.id],
                error = error,
                ruleStatus = ruleStatus[d.id],
            )
        }
    }
    val completeRules = uiRules.filter { it.complete }

    // автосохранение полностью валидных правил (debounce, чтобы не
    // пересоздавать сокеты на каждый символ ввода)
    LaunchedEffect(uiRules) {
        delay(800)
        store.save(
            completeRules.map {
                ForwardRule(it.id, it.name, it.localPort!!, it.externalPort!!)
            },
        )
    }

    // проверка новой версии на GitHub Releases — раз в запуск;
    // если пользователь уже скрыл уведомление об этой версии — не показываем
    val updatePrefs = remember {
        context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    }
    var newVersion by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val tag = withContext(Dispatchers.IO) {
            UpdateChecker.checkLatestVersion(BuildConfig.VERSION_NAME)
        }
        if (tag != null && tag != updatePrefs.getString("dismissed", null)) {
            newVersion = tag
        }
    }

    // --- круговая анимация переключения темы ---
    // базой рисуем «старую» тему, поверх — новую, обрезанную кругом,
    // растущим от кнопки переключения (450 мс)
    val scope = rememberCoroutineScope()
    val reveal = remember { Animatable(0f) }
    var animating by remember { mutableStateOf(false) }
    var animFromDark by remember { mutableStateOf(false) }
    var animCenter by remember { mutableStateOf(Offset.Zero) }
    var toggleCenter by remember { mutableStateOf(Offset.Zero) }

    val toggleTheme: () -> Unit = {
        val newDark = !darkTheme
        darkOverride = newDark
        themePrefs.edit()
            .putString("override", if (newDark) "dark" else "light")
            .apply()
        animFromDark = darkTheme
        animCenter = toggleCenter.takeIf { it != Offset.Zero }
            ?: Offset(view.width / 2f, view.height / 3f)
        scope.launch {
            animating = true
            reveal.snapTo(0f)
            val w = view.width.toFloat()
            val h = view.height.toFloat()
            val c = animCenter
            val maxDist = hypot(maxOf(c.x, w - c.x), maxOf(c.y, h - c.y))
            reveal.animateTo(maxDist, tween(450, easing = FastOutSlowInEasing))
            animating = false
        }
    }

    // запуск/остановка проброса по кнопке FAB
    val toggleForward = {
        if (running) {
            stopForwardService(context)
        } else if (completeRules.isNotEmpty()) {
            (context as? MainActivity)?.ensureNotifPermission()
            store.save(
                completeRules.map {
                    ForwardRule(it.id, it.name, it.localPort!!, it.externalPort!!)
                },
            )
            startForwardService(context)
        }
        // без валидных правил кнопка молчит — ошибки видны в карточках
    }

    // ручная проверка обновлений с экрана настроек
    val checkUpdates: () -> Unit = {
        if (!updateCheckBusy) {
            updateCheckBusy = true
            scope.launch {
                val tag = withContext(Dispatchers.IO) {
                    UpdateChecker.checkLatestVersion(BuildConfig.VERSION_NAME)
                }
                updateCheckBusy = false
                if (tag != null) {
                    newVersion = tag
                } else {
                    Toast.makeText(
                        context,
                        "Новых версий не найдено (или нет сети)",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // переключение фонового режима: выключили при работающем пробросе —
    // сразу останавливаем (дальше он не перезапустится при уходе с экрана)
    val setBackgroundMode: (Boolean) -> Unit = { enabled ->
        backgroundMode = enabled
        settingsPrefs.edit().putBoolean("background", enabled).apply()
        if (!enabled && ServiceState.running.value) {
            stopForwardService(context)
        }
    }

    // весь UI — функция от темы: в анимации два слоя используют одни
    // и те же поднятые состояния и эффекты MainScreen
    val body: @Composable (Boolean) -> Unit = { dark ->
        PortsForwardsTheme(darkTheme = dark) {
            val focusManager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            Scaffold { padding ->
                if (showSettings) {
                    SettingsScreen(
                        backgroundMode = backgroundMode,
                        onBackgroundChange = setBackgroundMode,
                        updateCheckBusy = updateCheckBusy,
                        onCheckUpdates = checkUpdates,
                        downloads = downloads,
                        downloadsLoading = downloadsLoading,
                        onOpenReleases = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(UpdateChecker.RELEASES_PAGE),
                                    )
                                )
                            }
                        },
                        onBack = { showSettings = false },
                        modifier = Modifier
                            .padding(padding)
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    )
                } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .navigationBarsPadding()
                        // тап вне полей ввода — убрать фокус (курсор) и клавиатуру;
                        // сами поля и кнопки события потребляют, сюда доходит
                        // только «пустой» тап
                        .pointerInput(Unit) {
                            detectTapGestures {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }
                        },
                ) {
                    if (maxWidth >= 600.dp) {
                        // --- ландшафт: слева фиксированная панель управления,
                        // справа прокручиваемые правила ---
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(300.dp)
                                    .fillMaxHeight(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AppHeader(
                                    dark,
                                    toggleTheme,
                                    onSettingsClick = {
                                        focusManager.clearFocus()
                                        keyboard?.hide()
                                        showSettings = true
                                    },
                                    stacked = true,
                                    onTogglePlaced = { toggleCenter = it },
                                )
                                Spacer(Modifier.height(12.dp))
                                FabButton(running, fabSize = 84.dp, onClick = toggleForward)
                                StatusBlock(
                                    running = running,
                                    wifiIp = wifiIp,
                                    completeCount = completeRules.size,
                                    totalIn = traffic.values.sumOf { it[0] },
                                    totalOut = traffic.values.sumOf { it[1] },
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 8.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant),
                            )
                            RulesList(
                                uiRules = uiRules,
                                drafts = drafts,
                                onPatch = { id, f ->
                                    drafts = drafts.map { if (it.id == id) f(it) else it }
                                },
                                onDelete = { id -> drafts = drafts.filterNot { it.id == id } },
                                onAdd = {
                                    drafts = drafts + RuleDraft(System.currentTimeMillis(), "", "", "")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        // --- портрет ---
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AppHeader(
                                dark,
                                toggleTheme,
                                onSettingsClick = {
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    showSettings = true
                                },
                                onTogglePlaced = { toggleCenter = it },
                            )
                            Spacer(Modifier.height(16.dp))
                            FabButton(running, onClick = toggleForward)
                            StatusBlock(
                                running = running,
                                wifiIp = wifiIp,
                                completeCount = completeRules.size,
                                totalIn = traffic.values.sumOf { it[0] },
                                totalOut = traffic.values.sumOf { it[1] },
                            )
                            RulesList(
                                uiRules = uiRules,
                                drafts = drafts,
                                onPatch = { id, f ->
                                    drafts = drafts.map { if (it.id == id) f(it) else it }
                                },
                                onDelete = { id -> drafts = drafts.filterNot { it.id == id } },
                                onAdd = {
                                    drafts = drafts + RuleDraft(System.currentTimeMillis(), "", "", "")
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 16.dp),
                            )
                        }
                    }
                }
                }
            }

            // --- новая версия доступна: просто предлагаем открыть страницу релизов ---
            newVersion?.let { tag ->
                AlertDialog(
                    onDismissRequest = {
                        updatePrefs.edit().putString("dismissed", tag).apply()
                        newVersion = null
                    },
                    title = { Text("Доступна новая версия wspf") },
                    text = { Text("Вышла версия $tag (у вас ${BuildConfig.VERSION_NAME}). Открыть страницу последнего релиза на GitHub?") },
                    confirmButton = {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.RELEASES_PAGE))
                                )
                            }
                            newVersion = null
                        }) { Text("Открыть") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            updatePrefs.edit().putString("dismissed", tag).apply()
                            newVersion = null
                        }) { Text("Позже") }
                    },
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        body(if (animating) animFromDark else darkTheme)
        if (animating) {
            val r = reveal.value
            val shape = object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ) = Outline.Generic(
                    Path().apply {
                        addOval(
                            Rect(
                                animCenter.x - r,
                                animCenter.y - r,
                                animCenter.x + r,
                                animCenter.y + r,
                            ),
                        )
                    },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape),
            ) {
                body(darkTheme)
            }
        }
    }
}

/** Шапка: «wspf», кнопка темы ( centre её нужен для анимации) и чип версии. */
@Composable
private fun AppHeader(
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSettingsClick: () -> Unit,
    onTogglePlaced: (Offset) -> Unit,
    stacked: Boolean = false,
) {
    val controls = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(
                onClick = onSettingsClick,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = "Настройки",
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.onGloballyPositioned { coords ->
                    val b = coords.boundsInWindow()
                    onTogglePlaced(Offset(b.center.x, b.center.y))
                },
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    if (dark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                    contentDescription = if (dark) {
                        "Переключить на светлую тему"
                    } else {
                        "Переключить на тёмную тему"
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(
                        horizontal = 12.dp,
                        vertical = 6.dp,
                    ),
                )
            }
        }
    }
    if (stacked) {
        // ландшафт: название сверху, контролы по центру под ним (в строку
        // в узкой панели тесно)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "wspf",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            controls()
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "wspf",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            controls()
        }
    }
}

/** Большая круглая кнопка запуска/остановки с градиентом. */
@Composable
private fun FabButton(
    running: Boolean,
    onClick: () -> Unit,
    fabSize: Dp = 104.dp,
) {
    val fabBrush = if (running) {
        Brush.linearGradient(listOf(Color(0xFF35A03D), Color(0xFF2E7D32)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF9E9E9E), Color(0xFF7C7C7C)))
    }
    Box(
        modifier = Modifier
            .size(fabSize)
            .clip(CircleShape)
            .background(fabBrush)
            .clickable(
                indication = ripple(color = Color.White),
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .semantics {
                contentDescription =
                    if (running) "Остановить проброс" else "Запустить проброс"
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (running) R.drawable.ic_button_stop else R.drawable.ic_button_play
            ),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(fabSize * if (running) 0.345f else 0.40f),
        )
    }
}

/** Статус под кнопкой: остановлен/активен, ip и чипы трафика. */
@Composable
private fun StatusBlock(
    running: Boolean,
    wifiIp: String?,
    completeCount: Int,
    totalIn: Long,
    totalOut: Long,
) {
    when {
        !running -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(
                "Проброс остановлен",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (completeCount == 0) {
                    "Нет валидных правил"
                } else {
                    val plural = when {
                        completeCount % 10 == 1 && completeCount % 100 != 11 -> "правило готов"
                        completeCount % 10 in 2..4 &&
                            (completeCount % 100 < 10 || completeCount % 100 >= 20) ->
                            "правила готовы"
                        else -> "правил готово"
                    }
                    "$completeCount $plural к запуску"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        wifiIp == null -> Text(
            "Ожидание Wi-Fi-адреса…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        else -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(
                "Проброс активен",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                wifiIp ?: "",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TrafficChip("↓ ${formatBytes(totalIn)}")
                TrafficChip("↑ ${formatBytes(totalOut)}")
            }
        }
    }
}

/** Прокручиваемый список правил + кнопка добавления. */
@Composable
private fun RulesList(
    uiRules: List<RuleUi>,
    drafts: List<RuleDraft>,
    onPatch: (Long, (RuleDraft) -> RuleDraft) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        uiRules.forEachIndexed { index, r ->
            val d = drafts[index]
            RuleCard(
                index = index,
                rule = r,
                nameText = d.name,
                localText = d.localPort,
                externalText = d.externalPort,
                onNameChange = { v -> onPatch(r.id) { it.copy(name = v) } },
                onLocalChange = { v -> onPatch(r.id) { it.copy(localPort = v) } },
                onExternalChange = { v -> onPatch(r.id) { it.copy(externalPort = v) } },
                onDelete = { onDelete(r.id) },
            )
        }

        // --- добавление правила: pill-кнопка на всю ширину ---
        OutlinedButton(
            onClick = onAdd,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Добавить правило",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }

        if (drafts.isEmpty() || (drafts.size == 1 && drafts[0].localPort.isEmpty())) {
            Text(
                "Введите порт, который слушается на 127.0.0.1 " +
                    "(например, WebSocket-прокси Telegram).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Карточка одного правила: название, два поля портов в ряд, ошибки, удаление. */
@Composable
private fun RuleCard(
    index: Int,
    rule: RuleUi,
    nameText: String,
    localText: String,
    externalText: String,
    onNameChange: (String) -> Unit,
    onLocalChange: (String) -> Unit,
    onExternalChange: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- название правила (плейсхолдер «Правило N»), без рамки ---
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = nameText,
                    onValueChange = onNameChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    decorationBox = { inner ->
                        Box {
                            if (nameText.isEmpty()) {
                                Text(
                                    "Правило ${index + 1}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Удалить правило ${index + 1}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // --- два поля портов в ряд: лейбл сверху, значение снизу ---
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                PortField(
                    label = "Телефон",
                    value = localText,
                    onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) onLocalChange(v) },
                    isError = rule.probe == "fail",
                    trailing = when (rule.probe) {
                        "ok" -> {{
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Порт слушается",
                                tint = FwdOkColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }}
                        "fail" -> {{
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Порт не слушается",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }}
                        else -> null
                    },
                    modifier = Modifier.weight(1f),
                )
                PortField(
                    label = "Внешний",
                    value = externalText,
                    onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) onExternalChange(v) },
                    isError = rule.error != null && rule.localPort != null,
                    supporting = if (rule.externalPort == null && rule.suggestedExternal != null) {
                        "авто: ${rule.suggestedExternal}"
                    } else null,
                    modifier = Modifier.weight(1f),
                )
            }
            when (rule.probe) {
                "checking" -> Text(
                    "Проверяю, слушается ли порт…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                "ok" -> Text(
                    "Порт слушается на 127.0.0.1",
                    style = MaterialTheme.typography.bodySmall,
                    color = FwdOkColor,
                )
                "fail" -> Text(
                    "На порту никто не слушает — проброс работать не будет",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                null -> {}
            }
            rule.error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            rule.ruleStatus?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * Поле ввода порта в стиле макета: скруглённый бокс (16dp) с фоном,
 * маленький лейбл сверху, крупное моноширинное значение снизу.
 */
@Composable
private fun PortField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    trailing: (@Composable () -> Unit)? = null,
    supporting: String? = null,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column {
                Text(
                    label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.7.sp, // ~0.06em как в макете
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            // «галочка» на клавиатуре: убрать фокус и клавиатуру
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (trailing != null) {
                        Spacer(Modifier.width(6.dp))
                        trailing()
                    }
                }
            }
        }
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp),
            )
        }
    }
}

/** Пилюля трафика/метрик под статусом: ↓ 15 КБ / ↑ 10 КБ. */
@Composable
private fun TrafficChip(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
            ),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

/** Зелёный «всё хорошо» для проверенных портов (одинаков в обеих темах). */
private val FwdOkColor = Color(0xFF2E9E44)

/** Заголовок секции на экране настроек. */
@Composable
private fun SettingsSection(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 0.7.sp,
        // как в макете: .ssection имеет собственный padding-top 8px,
        // а расстояние до карточек даёт общий gap 12px колонки
        modifier = Modifier.padding(start = 6.dp, top = 8.dp),
    )
}

/** Строка-карточка экрана настроек (как в макете: иконка-кружок + заголовок + описание). */
@Composable
private fun SettingsRow(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    trailing: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

/** Экран настроек: фоновый режим, ручная проверка обновлений, релизы GitHub. */
@Composable
private fun SettingsScreen(
    backgroundMode: Boolean,
    onBackgroundChange: (Boolean) -> Unit,
    updateCheckBusy: Boolean,
    onCheckUpdates: () -> Unit,
    downloads: Int?,
    downloadsLoading: Boolean,
    onOpenReleases: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        // как в макете: .sbody — flex column с gap 12px между всеми
        // элементами (заголовки секций и карточки-строки)
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад",
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                "Настройки",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        SettingsSection("Проброс")
        SettingsRow(
            icon = {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            },
            title = "Работать в фоне",
            description = "Продолжать проброс, когда приложение свёрнуто или закрыто",
            trailing = {
                Switch(checked = backgroundMode, onCheckedChange = onBackgroundChange)
            },
        )

        SettingsSection("Обновления")
        SettingsRow(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_action_restart),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            },
            title = "Проверить обновления",
            description = if (updateCheckBusy) {
                "Проверяю…"
            } else {
                "Установлена версия ${BuildConfig.VERSION_NAME} · GitHub Releases"
            },
            trailing = {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            onClick = onCheckUpdates,
        )
        SettingsRow(
            icon = {
                Icon(
                    Icons.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            },
            title = "Релизы GitHub",
            description = "Открыть страницу релизов в браузере",
            trailing = {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            onClick = onOpenReleases,
        )
        SettingsRow(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_github),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            },
            title = "Скачивания GitHub",
            description = when {
                downloads != null ->
                    "$downloads раз · все APK всех релизов"
                downloadsLoading -> "Загружаю…"
                else -> "Счётчик недоступен (нет сети)"
            },
            trailing = {},
        )
    }
}

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b Б"
    b < 1024 * 1024 -> "${b / 1024} КБ"
    b < 1024L * 1024 * 1024 -> "${b / (1024 * 1024)} МБ"
    else -> "${b / (1024L * 1024 * 1024)} ГБ"
}