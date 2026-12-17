package com.alishahabi.kokua.ui.onboarding

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.AiProvider
import com.alishahabi.kokua.api.AiProviders
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.ModelInfo
import com.alishahabi.kokua.device.DeviceAccess
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.IconTile
import com.alishahabi.kokua.ui.components.ModelRow
import com.alishahabi.kokua.ui.components.KokuaAvatar
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.StatusPill
import com.alishahabi.kokua.ui.theme.KokuaColors
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(container: AppContainer, settings: AppSettings) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    // System Back steps backwards through onboarding; on the Welcome step it exits the app.
    BackHandler(enabled = step > 0) { step -= 1 }
    val capture by container.captureStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) container.refreshCaptureStatusAsync()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(color = KokuaColors.current.bg, modifier = Modifier.fillMaxSize()) {
        when (step) {
            0 -> WelcomeStep(
                demoAvailable = BuildConfig.DEBUG,
                avatarStyle = settings.avatarStyle,
                onStart = { step = 1 },
                onDemo = {
                    container.settings.setDemoMode(true)
                    container.completeOnboarding()
                },
            )
            1 -> ConnectStep(
                container = container,
                settings = settings,
                onBack = { step = 0 },
                onConnected = { step = 2 },
            )
            2 -> ModelStep(
                container = container,
                settings = settings,
                onBack = { step = 1 },
                onContinue = { step = 3 },
            )
            else -> AccessStep(
                container = container,
                settings = settings,
                capture = capture,
                onBack = { step = 2 },
                onFinish = {
                    container.completeOnboarding()
                },
            )
        }
    }
}

@Composable
private fun WelcomeStep(demoAvailable: Boolean, avatarStyle: String, onStart: () -> Unit, onDemo: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        KokuaAvatar(size = 116.dp, showPresence = true, working = true, style = avatarStyle)
        Spacer(Modifier.height(24.dp))
        Text("Meet Kōkua", style = MaterialTheme.typography.displaySmall, color = KokuaColors.current.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "Your personal agent on this phone. One continuous chat that remembers you, notices what matters, searches the web when you ask, and is always on your side.",
            style = MaterialTheme.typography.bodyLarge,
            color = KokuaColors.current.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureRow(Icons.Rounded.AutoAwesome, "One chat, long memory", "Kōkua compacts old turns and keeps the facts that matter, so it never loses the thread.")
            FeatureRow(
                Icons.Rounded.NotificationsNone,
                "Notices what matters",
                if (BuildConfig.SMS_INBOX) "Reads texts and notifications on-device, and speaks up only when something deserves you."
                else "Reads notifications on-device, and speaks up only when something deserves you.",
            )
            FeatureRow(Icons.Rounded.Public, "Searches & browses the web", "Looks things up with web search and reads pages when you ask — with clickable sources.")
            FeatureRow(Icons.Rounded.Lock, "Private by design", "Your messages and notifications stay on this phone. Only needed excerpts go to your chosen AI provider with your key.")
        }
        Spacer(Modifier.height(28.dp))
        PrimaryButton("Get started", onClick = onStart, modifier = Modifier.fillMaxWidth())
        if (demoAvailable) {
            TextButton(onClick = onDemo) {
                Text("Preview in demo mode (debug only)", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textTertiary)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, body: String) {
    CardSurface(modifier = Modifier.fillMaxWidth(), color = KokuaColors.current.surface, border = false, corner = 24.dp) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            IconTile(icon = icon, tint = KokuaColors.current.blue, background = KokuaColors.current.card, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.text)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp), color = KokuaColors.current.textSecondary)
            }
        }
    }
}

@Composable
private fun StepHeader(onBack: (() -> Unit)?, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (onBack != null) {
            IconCircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, background = KokuaColors.current.surface)
            Spacer(Modifier.height(18.dp))
        } else Spacer(Modifier.height(36.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = KokuaColors.current.text)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textSecondary)
    }
}

@Composable
private fun ProviderOption(provider: AiProvider, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = KokuaColors.current.surface,
        border = if (selected) BorderStroke(1.5.dp, KokuaColors.current.blue) else BorderStroke(1.dp, KokuaColors.current.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(provider.brandColor)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    provider.badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(provider.name, style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.text)
                Spacer(Modifier.height(1.dp))
                Text(
                    provider.tagline,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = KokuaColors.current.textSecondary,
                    maxLines = 2,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) KokuaColors.current.blue else Color.Transparent)
                    .then(if (selected) Modifier else Modifier.border(1.5.dp, KokuaColors.current.border, CircleShape)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = KokuaColors.current.onBlue, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
private fun ConnectStep(container: AppContainer, settings: AppSettings, onBack: () -> Unit, onConnected: () -> Unit) {
    var providerId by rememberSaveable {
        mutableStateOf(settings.connectedProviders.firstOrNull() ?: AiProviders.OPENCODE)
    }
    val provider = AiProviders.byId(providerId)
    val isCustom = providerId == AiProviders.CUSTOM
    var key by rememberSaveable(providerId) { mutableStateOf("") }
    var baseUrl by rememberSaveable(providerId) { mutableStateOf(settings.customBaseUrl) }
    var modelId by rememberSaveable(providerId) { mutableStateOf("") }
    var visible by rememberSaveable(providerId) { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun connect() {
        if (connecting) return
        if (isCustom && baseUrl.isBlank()) return
        if (!isCustom && key.isBlank()) return
        connecting = true
        error = null
        scope.launch {
            runCatching {
                container.connectProvider(
                    providerId = providerId,
                    rawKey = key,
                    baseUrl = if (isCustom) baseUrl else null,
                    manualModel = if (isCustom) modelId else null,
                )
            }
                .onSuccess {
                    connecting = false
                    onConnected()
                }
                .onFailure {
                    error = it.message ?: "Couldn't connect. Check the key and try again."
                    connecting = false
                }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        StepHeader(
            onBack = onBack,
            title = "Connect an AI provider",
            subtitle = "Use your own API key — no email login needed. Pick a provider below; you can add more keys and switch anytime in Settings.",
        )
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AiProviders.all.forEach { option ->
                ProviderOption(
                    provider = option,
                    selected = option.id == providerId,
                    onClick = {
                        providerId = option.id
                        error = null
                    },
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        if (isCustom) {
            Text(
                "Base URL (OpenAI-compatible, e.g. https://api.example.com/v1)",
                style = MaterialTheme.typography.labelMedium,
                color = KokuaColors.current.textSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
            Surface(shape = RoundedCornerShape(20.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    if (baseUrl.isEmpty()) {
                        Text("https://api.example.com/v1", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                    }
                    BasicTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it.trim(); error = null },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                        cursorBrush = SolidColor(KokuaColors.current.blue),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        Text(
            if (isCustom) "API key (optional if your server doesn't need one)" else "API key for ${provider.name}",
            style = MaterialTheme.typography.labelMedium,
            color = KokuaColors.current.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Surface(shape = RoundedCornerShape(20.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                    if (key.isEmpty()) {
                        Text(provider.keyHint, style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                    }
                    BasicTextField(
                        value = key,
                        onValueChange = { key = it.trim(); error = null },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                        cursorBrush = SolidColor(KokuaColors.current.blue),
                        singleLine = true,
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (visible) "Hide key" else "Show key",
                        tint = KokuaColors.current.textSecondary,
                    )
                }
            }
        }
        if (isCustom) {
            Spacer(Modifier.height(14.dp))
            Text(
                "Model id (optional — only if your endpoint doesn't list models)",
                style = MaterialTheme.typography.labelMedium,
                color = KokuaColors.current.textSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
            Surface(shape = RoundedCornerShape(20.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    if (modelId.isEmpty()) {
                        Text("e.g. llama-3.1-70b or gpt-4o-mini", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                    }
                    BasicTextField(
                        value = modelId,
                        onValueChange = { modelId = it.trim(); error = null },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                        cursorBrush = SolidColor(KokuaColors.current.blue),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp), color = KokuaColors.current.red, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            text = if (connecting) "Checking your key…" else "Connect ${provider.shortName}",
            onClick = { connect() },
            enabled = (if (isCustom) baseUrl.isNotBlank() else key.isNotBlank()) && !connecting,
            loading = connecting,
            modifier = Modifier.fillMaxWidth(),
        )
        if (provider.consoleUrl.isNotBlank() && provider.consoleLabel.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = KokuaColors.current.textSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    provider.consoleLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = KokuaColors.current.blue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { DeviceAccess.openUrl(context, provider.consoleUrl) }
                        .padding(4.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        CardSurface(color = KokuaColors.current.surface, border = false, corner = 18.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Good to know", style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    "• Your key is stored encrypted on this device with Android Keystore — never in plain text.\n" +
                        "• You can keep keys for several providers at once and switch between them in Settings.\n" +
                        "• ${provider.notice}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                    color = KokuaColors.current.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ModelStep(container: AppContainer, settings: AppSettings, onBack: () -> Unit, onContinue: () -> Unit) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var refreshError by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(query, settings.models) {
        val q = query.trim()
        if (q.isEmpty()) settings.models
        else settings.models.filter { m ->
            m.id.contains(q, true) || m.name.contains(q, true) || m.description.contains(q, true)
        }
    }
    val selected = settings.models.firstOrNull { it.id == settings.modelId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        StepHeader(
            onBack = onBack,
            title = "Pick a model",
            subtitle = "These models are available to your ${settings.provider.name} key. Featured ones are a great default; you can switch anytime from the chat.",
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "${settings.models.size} models with tool support",
                style = MaterialTheme.typography.labelMedium,
                color = KokuaColors.current.textSecondary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                if (refreshing) return@TextButton
                refreshing = true
                refreshError = null
                scope.launch {
                    runCatching { container.refreshModels() }
                        .onFailure { refreshError = it.message ?: "Couldn't refresh models." }
                    refreshing = false
                }
            }) {
                if (refreshing) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = KokuaColors.current.blue, modifier = Modifier.size(15.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("Refresh", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.blue)
            }
        }
        if (refreshError != null) {
            Text(refreshError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = KokuaColors.current.red, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (settings.models.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(50), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(modifier = Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = KokuaColors.current.textSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f).padding(vertical = 11.dp)) {
                        if (query.isEmpty()) {
                            Text("Search models", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it.take(80) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                            cursorBrush = SolidColor(KokuaColors.current.blue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = KokuaColors.current.textSecondary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (settings.models.isNotEmpty() && filtered.isEmpty()) {
                item(key = "no_model_match") {
                    Text(
                        "No models match \"${query.trim()}\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KokuaColors.current.textSecondary,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
            items(filtered, key = { it.id }) { model ->
                ModelRow(
                    model = model,
                    selected = model.id == settings.modelId,
                    onClick = { container.settings.selectModel(model) },
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            if (selected != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Selected: ${selected.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = KokuaColors.current.textSecondary,
                        maxLines = 1,
                    )
                }
            }
            PrimaryButton("Continue", onClick = onContinue, enabled = selected != null, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AccessStep(
    container: AppContainer,
    settings: AppSettings,
    capture: com.alishahabi.kokua.device.CaptureStatus,
    onBack: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        container.applicationScope.launch { container.syncSms() }
        container.refreshCaptureStatusAsync()
    }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        container.refreshCaptureStatusAsync()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        StepHeader(
            onBack = onBack,
            title = "Let Kōkua see what matters",
            subtitle = "A few permissions power the agent. All are optional, and you stay in control.",
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AccessCard(
                icon = Icons.Rounded.NotificationsNone,
                title = "Notifications",
                body = "Reads notifications from other apps so Kōkua can notice important ones and reach out when it matters.",
                granted = capture.notificationAccess,
                grantedLabel = if (capture.notificationAccess && !capture.listenerConnected) "Enabled · connecting…" else "On",
                actionLabel = if (capture.notificationAccess) "Manage" else "Enable",
                onAction = { DeviceAccess.openNotificationAccessSettings(context) },
            )
            if (BuildConfig.SMS_INBOX) {
                AccessCard(
                    icon = Icons.Rounded.Sms,
                    title = "Messages",
                    body = "Indexes your SMS on this phone so Kōkua can search, summarize and remember what matters.",
                    granted = capture.smsPermission,
                    actionLabel = if (capture.smsPermission) "Granted" else "Allow",
                    onAction = {
                        smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS))
                    },
                )
            }
            AccessCard(
                icon = Icons.Rounded.NotificationsActive,
                title = "Kōkua notifications",
                body = "Lets Kōkua post a native Android notification when a proactive message matters. Tapping it opens the chat.",
                granted = capture.canPostNotifications,
                actionLabel = if (capture.canPostNotifications) "Granted" else "Allow",
                onAction = {
                    if (DeviceAccess.needsPostNotificationPermission(context)) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        DeviceAccess.openAppNotificationSettings(context)
                    }
                },
            )
            CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    ToggleRow(
                        title = "Learn automatically",
                        body = if (BuildConfig.SMS_INBOX) "Quietly save lasting facts from texts, notifications and chats."
                        else "Quietly save lasting facts from notifications and chats.",
                        checked = settings.autoMemory,
                        onCheckedChange = { container.settings.setAutoMemory(it) },
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(KokuaColors.current.divider))
                    Spacer(Modifier.height(10.dp))
                    ToggleRow(
                        title = "Reach out proactively",
                        body = if (BuildConfig.SMS_INBOX) "When a notification or text needs you, Kōkua speaks up in the chat."
                        else "When a notification needs you, Kōkua speaks up in the chat.",
                        checked = settings.proactiveEnabled,
                        onCheckedChange = { container.settings.setProactiveEnabled(it) },
                    )
                }
            }
            CardSurface(color = KokuaColors.current.blueSoft.copy(alpha = 0.5f), border = false, corner = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (BuildConfig.SMS_INBOX) "Your texts and notifications stay on this device. When Kōkua replies, saves a memory, or checks whether a notification matters, only the needed excerpts are sent to your chosen AI provider with your key. You can clear everything in Settings."
                        else "Your notifications and chats stay on this device. When Kōkua replies, saves a memory, or checks whether a notification matters, only the needed excerpts are sent to your chosen AI provider with your key. You can clear everything in Settings.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                        color = KokuaColors.current.text,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Start using Kōkua", onClick = onFinish, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
            Text("I'll set this up later", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.textSecondary)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AccessCard(
    icon: ImageVector,
    title: String,
    body: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    grantedLabel: String = "On",
) {
    CardSurface(color = KokuaColors.current.card, border = true, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon = icon, tint = if (granted) KokuaColors.current.blue else KokuaColors.current.textSecondary, background = KokuaColors.current.surface)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text)
                    Spacer(Modifier.height(3.dp))
                    StatusPill(if (granted) grantedLabel else "Off", granted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp), color = KokuaColors.current.textSecondary)
            Spacer(Modifier.height(12.dp))
            if (granted) {
                Surface(
                    onClick = onAction,
                    shape = RoundedCornerShape(50),
                    color = KokuaColors.current.surface,
                    modifier = Modifier.height(38.dp).fillMaxWidth(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.text)
                    }
                }
            } else {
                Surface(
                    onClick = onAction,
                    shape = RoundedCornerShape(50),
                    color = KokuaColors.current.blue,
                    modifier = Modifier.height(38.dp).fillMaxWidth(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.onBlue)
                    }
                }
            }
        }
    }
}

@Composable
fun ToggleRow(title: String, body: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp), color = KokuaColors.current.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = KokuaColors.current.onBlue,
                checkedTrackColor = KokuaColors.current.blue,
                uncheckedThumbColor = KokuaColors.current.onBlue,
                uncheckedTrackColor = KokuaColors.current.uncheckedTrack,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
