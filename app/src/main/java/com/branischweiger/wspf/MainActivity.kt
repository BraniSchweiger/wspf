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
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/**
 * Единственный экран: выбор порта в главном окне (ручной ввод + проверка),
 * внешний порт — следующий доступный автоматически или вручную,
 * одна большая кнопка «Запустить/Остановить проброс», трафик под ней.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(store: RuleStore) {
    val context = LocalContext.current
    val rule by store.rule.collectAsStateWithLifecycle()
    val running by ServiceState.running.collectAsStateWithLifecycle()
    val wifiIp by ServiceState.wifiIp.collectAsStateWithLifecycle()
    val ruleStatus by ServiceState.ruleStatus.collectAsStateWithLifecycle()

    var localPort by rememberSaveable { mutableStateOf(rule?.localPort?.toString() ?: "") }
    var externalPort by rememberSaveable { mutableStateOf(rule?.externalPort?.toString() ?: "") }
    var checkResult by remember { mutableStateOf<String?>(null) } // null | "checking" | "ok" | "fail"
    var suggestedPort by remember { mutableStateOf<Int?>(null) }

    // счётчики трафика обновляем раз в секунду
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            tick++
        }
    }
    val traffic = remember(tick) { ServiceState.trafficSnapshot() }

    // проверка активности локального порта
    LaunchedEffect(localPort) {
        val p = localPort.toIntOrNull()
        if (p == null || p !in 1..65534) {
            checkResult = null
            return@LaunchedEffect
        }
        checkResult = "checking"
        checkResult = if (PortProber.isListening(p)) "ok" else "fail"
    }

    // внешний порт по умолчанию — следующий свободный после локального
    LaunchedEffect(localPort) {
        val p = localPort.toIntOrNull()
        if (p == null || p !in 1..65534) {
            suggestedPort = null
            return@LaunchedEffect
        }
        var candidate = p + 1
        while (candidate <= 65535 && PortProber.isListening(candidate)) candidate++
        suggestedPort = if (candidate <= 65535) candidate else null
    }

    val local = localPort.toIntOrNull()
    val validLocal = local != null && local in 1..65534
    val extManual = externalPort.toIntOrNull()
    val ext = extManual ?: suggestedPort
    val validExt = ext != null && ext in 1..65535
    // внешний порт не может совпадать с внутренним
    val portConflict = validLocal && validExt && local == ext
    val valid = validLocal && validExt && !portConflict

    // автосохранение правила при валидных значениях (debounce, чтобы не
    // пересоздавать сокеты на каждый символ ввода)
    LaunchedEffect(localPort, externalPort) {
        delay(800)
        if (valid) store.save(local!!, ext!!)
    }

    val status = rule?.id?.let { ruleStatus[it] }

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
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // --- большая круглая кнопка запуска/остановки ---
                FloatingActionButton(
                    onClick = {
                        if (running) {
                            stopForwardService(context)
                        } else if (valid) {
                            (context as? MainActivity)?.ensureNotifPermission()
                            store.save(local!!, ext!!)
                            startForwardService(context)
                        }
                        // при невалидных полях кнопка молчит — ошибка видна под полями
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
                        if (validLocal && validExt && !portConflict) {
                            "Готово к запуску: 127.0.0.1:$local → порт $ext на Wi-Fi-адресе"
                        } else {
                            "Проброс остановлен"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                    wifiIp == null -> Text(
                        "Ожидание Wi-Fi-адреса…",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> {
                        val t = rule?.id?.let { traffic[it] }
                        Text(
                            "$wifiIp:$ext\n" +
                                "↓ ${formatBytes(t?.get(0) ?: 0L)}   ↑ ${formatBytes(t?.get(1) ?: 0L)}",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (status != null) {
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }

                // --- выбор портов ---
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextField(
                            value = localPort,
                            onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) localPort = v },
                            label = { Text("Порт на телефоне (127.0.0.1)") },
                            singleLine = true,
                            isError = checkResult == "fail",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            trailingIcon = {
                                when (checkResult) {
                                    "ok" -> Text("✔", color = MaterialTheme.colorScheme.primary)
                                    "fail" -> Text("✖", color = MaterialTheme.colorScheme.error)
                                    else -> { /* пусто или "checking" */ }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        when (checkResult) {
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
                        TextField(
                            value = externalPort,
                            onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) externalPort = v },
                            label = { Text("Внешний порт (на Wi-Fi-адрес)") },
                            singleLine = true,
                            isError = portConflict,
                            supportingText = if (externalPort.isBlank() && suggestedPort != null) {
                                { Text("автоматически: ${suggestedPort}") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (portConflict) {
                            Text(
                                "Внешний порт должен отличаться от порта на телефоне",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                if (!running && localPort.isEmpty()) {
                    Text(
                        "Введите порт, который слушается на 127.0.0.1 " +
                            "(например, WebSocket-прокси Telegram).",
                        style = MaterialTheme.typography.bodySmall,
                    )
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

/** Кнопка: зелёная — проброс активен, серая — остановлен. */
private val FwdActiveColor = Color(0xFF2E7D32)
private val FwdInactiveColor = Color(0xFF9E9E9E)

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b Б"
    b < 1024 * 1024 -> "${b / 1024} КБ"
    b < 1024L * 1024 * 1024 -> "${b / (1024 * 1024)} МБ"
    else -> "${b / (1024L * 1024 * 1024)} ГБ"
}