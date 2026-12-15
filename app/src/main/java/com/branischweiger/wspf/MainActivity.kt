package com.branischweiger.wspf

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.Serializable

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Тема только светлая — иконки статус-бара принудительно тёмные,
        // иначе на свежих Android авто-выбор даёт белый текст на светлом фоне.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = 0,
                darkScrim = 0,
            ),
        )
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
    // с портами других правил). Ключ — только порты: ввод названия не
    // перезапускает проверку.
    val probeKey = drafts.map { Triple(it.id, it.localPort, it.externalPort) }
    LaunchedEffect(probeKey) {
        val manualExts = drafts.mapNotNull { it.externalPort.toIntOrNull() }
        var newProbes = emptyMap<Long, String>()
        var newSuggestions = emptyMap<Long, Int?>()
        for (d in drafts) {
            val p = d.localPort.toIntOrNull()
            if (p == null || p !in 1..65534) continue
            newProbes = newProbes + (d.id to "checking")
            probes = newProbes
            newProbes = newProbes + (d.id to if (PortProber.isListening(p)) "ok" else "fail")
            val used = drafts.filter { it.id != d.id }
                .mapNotNull { it.localPort.toIntOrNull() } + manualExts
            var candidate = p + 1
            while (candidate <= 65535 &&
                (PortProber.isListening(candidate) || candidate in used)
            ) candidate++
            newSuggestions = newSuggestions + (d.id to candidate.takeIf { it <= 65535 })
        }
        probes = newProbes
        suggestions = newSuggestions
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

    PortsForwardsTheme {
        Scaffold(
            bottomBar = {
                Text(
                    "wspf ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(8.dp),
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // --- фиксированный верх: кнопка запуска и статус ---
                FloatingActionButton(
                    onClick = {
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
                    },
                    modifier = Modifier.size(112.dp),
                    shape = CircleShape,
                    containerColor = if (running) FwdActiveColor else FwdInactiveColor,
                    contentColor = Color.White,
                ) {
                    Icon(
                        painter = painterResource(
                            if (running) R.drawable.ic_button_stop else R.drawable.ic_button_play
                        ),
                        contentDescription = if (running) "Остановить проброс" else "Запустить проброс",
                        modifier = Modifier.size(48.dp),
                    )
                }

                // --- статус под кнопкой ---
                when {
                    !running -> Text(
                        if (completeRules.isEmpty()) {
                            "Проброс остановлен"
                        } else {
                            "Готово к запуску:\n" + completeRules.joinToString("\n") { r ->
                                val name = if (r.name.isNotBlank()) "${r.name}: " else ""
                                "${name}127.0.0.1:${r.localPort} → Wi-Fi:${r.externalPort}"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                    wifiIp == null -> Text(
                        "Ожидание Wi-Fi-адреса…",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> {
                        val totalIn = traffic.values.sumOf { it[0] }
                        val totalOut = traffic.values.sumOf { it[1] }
                        Text(
                            "$wifiIp\n" +
                                "↓ ${formatBytes(totalIn)}   ↑ ${formatBytes(totalOut)}",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // --- прокручиваемый блок правил ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    uiRules.forEachIndexed { index, r ->
                        val d = drafts[index]
                        RuleCard(
                            index = index,
                            rule = r,
                            nameText = d.name,
                            localText = d.localPort,
                            externalText = d.externalPort,
                            onNameChange = { v ->
                                drafts = drafts.map {
                                    if (it.id == r.id) it.copy(name = v) else it
                                }
                            },
                            onLocalChange = { v ->
                                drafts = drafts.map {
                                    if (it.id == r.id) it.copy(localPort = v) else it
                                }
                            },
                            onExternalChange = { v ->
                                drafts = drafts.map {
                                    if (it.id == r.id) it.copy(externalPort = v) else it
                                }
                            },
                            onDelete = { drafts = drafts.filterNot { it.id == r.id } },
                        )
                    }

                    // --- добавление правила ---
                    TextButton(onClick = {
                        drafts = drafts + RuleDraft(System.currentTimeMillis(), "", "", "")
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("  Добавить правило")
                    }

                    if (drafts.isEmpty() || (drafts.size == 1 && drafts[0].localPort.isEmpty())) {
                        Text(
                            "Введите порт, который слушается на 127.0.0.1 " +
                                "(например, WebSocket-прокси Telegram).",
                            style = MaterialTheme.typography.bodySmall,
                        )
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
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Правило ${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                )
                TextField(
                    value = nameText,
                    onValueChange = onNameChange,
                    label = { Text("Название (необязательно)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Удалить правило ${index + 1}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                TextField(
                    value = localText,
                    onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) onLocalChange(v) },
                    label = { Text("Телефон") },
                    singleLine = true,
                    isError = rule.probe == "fail",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    trailingIcon = {
                        when (rule.probe) {
                            "ok" -> Text("✔", color = MaterialTheme.colorScheme.primary)
                            "fail" -> Text("✖", color = MaterialTheme.colorScheme.error)
                            else -> { /* пусто или "checking" */ }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                TextField(
                    value = externalText,
                    onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) onExternalChange(v) },
                    label = { Text("Внешний") },
                    singleLine = true,
                    isError = rule.error != null && rule.localPort != null,
                    supportingText = if (rule.externalPort == null && rule.suggestedExternal != null) {
                        { Text("авто: ${rule.suggestedExternal}") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            when (rule.probe) {
                "checking" -> Text(
                    "Проверяю, слушается ли порт…",
                    style = MaterialTheme.typography.bodySmall,
                )
                "ok" -> Text(
                    "Порт слушается на 127.0.0.1 — можно пробрасывать",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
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

/** Кнопка: зелёная — проброс активен, серая — остановлен. */
private val FwdActiveColor = Color(0xFF2E7D32)
private val FwdInactiveColor = Color(0xFF9E9E9E)

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b Б"
    b < 1024 * 1024 -> "${b / 1024} КБ"
    b < 1024L * 1024 * 1024 -> "${b / (1024 * 1024)} МБ"
    else -> "${b / (1024L * 1024 * 1024)} ГБ"
}