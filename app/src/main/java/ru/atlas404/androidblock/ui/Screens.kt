package ru.atlas404.androidblock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.data.PinResult
import ru.atlas404.androidblock.domain.PinPolicy
import ru.atlas404.androidblock.domain.PinProblem

@Composable
fun Page(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}

@Composable
fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable
fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

@Composable
fun ErrorText(text: String?) {
    if (text != null) Text(text, color = Color(0xFFB3261E), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun PinField(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it in '0'..'9' }.take(PinPolicy.MAX_LENGTH)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun pinProblemText(p: PinProblem): String = stringResource(
    when (p) {
        PinProblem.TOO_SHORT -> R.string.pin_too_short
        PinProblem.TOO_LONG -> R.string.pin_too_long
        PinProblem.NOT_DIGITS -> R.string.pin_not_digits
    },
)

@Composable
fun formatWait(ms: Long): String {
    val res = LocalContext.current.resources
    val total = ((ms + 999) / 1000).toInt()
    return if (total >= 60) {
        val min = (total + 59) / 60
        res.getQuantityString(R.plurals.minutes, min, min)
    } else {
        res.getQuantityString(R.plurals.seconds, total, total)
    }
}

/** Код восстановления не должен попадать в «Недавние» и на скриншоты. */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current as? android.app.Activity ?: return
    DisposableEffect(Unit) {
        activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

// ---------------- Мастер ----------------

@Composable
fun WizardScreen(vm: AppViewModel) {
    val step by vm.wizardStep.collectAsState()
    when (step) {
        WizardStep.WELCOME -> Page {
            Title(stringResource(R.string.wizard_welcome_title))
            Body(stringResource(R.string.wizard_welcome_body))
            Button(onClick = { vm.wizardGo(WizardStep.PIN) }) { Text(stringResource(R.string.wizard_start)) }
        }
        WizardStep.PIN -> NewPinStep(vm, repeat = false)
        WizardStep.PIN_REPEAT -> NewPinStep(vm, repeat = true)
        WizardStep.RECOVERY -> RecoveryStep(vm)
        else -> Page {
            Title(stringResource(R.string.wizard_perm_title))
            Body(stringResource(R.string.wizard_perm_body))
            var a11y by remember { mutableStateOf(false) }
            PermissionsList(onLeave = vm::expectReturnFromExternal, onState = { a11y = it.a11y })
            if (!a11y) ErrorText(stringResource(R.string.wizard_done_need_a11y))
            Button(onClick = { vm.wizardFinish() }, enabled = a11y) { Text(stringResource(R.string.wizard_done)) }
        }
    }
}

/** Ошибка «не совпал» живёт между шагами PIN и повтором. */
private var mismatchShown by mutableStateOf(false)

@Composable
private fun NewPinStep(vm: AppViewModel, repeat: Boolean) {
    var pin by remember(repeat) { mutableStateOf("") }
    var problem by remember(repeat) { mutableStateOf<String?>(null) }
    val tooShort = pinProblemText(PinProblem.TOO_SHORT)
    val tooLong = pinProblemText(PinProblem.TOO_LONG)
    val notDigits = pinProblemText(PinProblem.NOT_DIGITS)
    val mismatch = stringResource(R.string.wizard_pin_mismatch)
    Page {
        Title(stringResource(if (repeat) R.string.wizard_pin_repeat_title else R.string.wizard_pin_title))
        if (!repeat) Body(stringResource(R.string.wizard_pin_body))
        PinField(pin, { pin = it; problem = null }, stringResource(R.string.settings_new_pin))
        ErrorText(problem ?: if (!repeat && mismatchShown) mismatch else null)
        Button(onClick = {
            if (repeat) {
                if (!vm.wizardRepeatPin(pin)) mismatchShown = true
            } else {
                mismatchShown = false
                problem = when (vm.wizardSetPin(pin)) {
                    PinProblem.TOO_SHORT -> tooShort
                    PinProblem.TOO_LONG -> tooLong
                    PinProblem.NOT_DIGITS -> notDigits
                    null -> null
                }
            }
        }) { Text(stringResource(R.string.next)) }
    }
}

@Composable
private fun RecoveryStep(vm: AppViewModel) {
    val code by vm.recoveryCode.collectAsState()
    var ack by remember { mutableStateOf(false) }
    SecureScreen()
    Page {
        Title(stringResource(R.string.wizard_recovery_title))
        Body(stringResource(R.string.wizard_recovery_body))
        Text(code ?: "", fontFamily = FontFamily.Monospace, fontSize = 28.sp, modifier = Modifier.padding(vertical = 8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(value = ack, role = Role.Checkbox, onValueChange = { ack = it }),
        ) {
            Checkbox(checked = ack, onCheckedChange = null)
            Text(stringResource(R.string.wizard_recovery_ack))
        }
        Button(onClick = { vm.wizardConfirmRecovery() }, enabled = ack && code != null) {
            Text(stringResource(R.string.next))
        }
    }
}

// ---------------- Вход по PIN ----------------

@Composable
fun PinScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var lockedMs by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    val wrongFmt = stringResource(R.string.pin_wrong)
    val lockedFmt = stringResource(R.string.pin_locked)
    val waitText = formatWait(lockedMs)

    LaunchedEffect(Unit) { lockedMs = vm.remainingLockMs() }
    LaunchedEffect(lockedMs > 0) {
        while (lockedMs > 0) {
            delay(1_000)
            lockedMs = vm.remainingLockMs()
        }
    }

    Page {
        Title(stringResource(R.string.pin_enter_title))
        PinField(pin, { pin = it; message = null }, stringResource(R.string.pin_enter_title), enabled = lockedMs == 0L && !busy)
        ErrorText(if (lockedMs > 0) lockedFmt.format(waitText) else message)
        Button(
            enabled = lockedMs == 0L && !busy && pin.isNotEmpty(),
            onClick = {
                busy = true
                scope.launch {
                    when (val r = vm.enterPin(pin)) {
                        PinResult.Ok -> Unit
                        is PinResult.Wrong -> {
                            lockedMs = r.lockedMs
                            message = if (r.lockedMs > 0) null else wrongFmt.format(r.attemptsLeft)
                        }
                        is PinResult.Locked -> { lockedMs = r.remainingMs; message = null }
                    }
                    pin = ""
                    busy = false
                }
            },
        ) { Text(stringResource(if (busy) R.string.checking else R.string.pin_enter)) }
        TextButton(onClick = { vm.openRecovery() }) { Text(stringResource(R.string.pin_forgot)) }
    }
}

// ---------------- Восстановление ----------------

@Composable
fun RecoveryScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var lockedMs by remember { mutableLongStateOf(0L) }
    val wrong = stringResource(R.string.recovery_wrong)
    val lockedFmt = stringResource(R.string.pin_locked)
    val waitText = formatWait(lockedMs)
    LaunchedEffect(Unit) { lockedMs = vm.remainingLockMs() }
    LaunchedEffect(lockedMs > 0) {
        while (lockedMs > 0) {
            delay(1_000)
            lockedMs = vm.remainingLockMs()
        }
    }
    SecureScreen()

    if (!verified) {
        Page {
            Title(stringResource(R.string.recovery_title))
            Body(stringResource(R.string.recovery_body))
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(20); error = null },
                label = { Text(stringResource(R.string.recovery_hint)) },
                enabled = lockedMs == 0L,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(if (lockedMs > 0) lockedFmt.format(waitText) else error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { vm.closeRecovery() }) { Text(stringResource(R.string.back)) }
                Button(enabled = !busy && code.isNotBlank() && lockedMs == 0L, onClick = {
                    busy = true
                    scope.launch {
                        when (val r = vm.checkRecovery(code)) {
                            PinResult.Ok -> verified = true
                            is PinResult.Wrong -> { error = wrong; lockedMs = r.lockedMs }
                            is PinResult.Locked -> lockedMs = r.remainingMs
                        }
                        busy = false
                    }
                }) { Text(stringResource(if (busy) R.string.checking else R.string.next)) }
            }
        }
    } else {
        NewPinForm(
            title = stringResource(R.string.recovery_new_pin_title),
            onSave = { pin -> vm.setPinAfterRecovery(pin); null },
        )
    }
}

/** Форма «новый PIN ×2». [onSave] возвращает текст ошибки или null. */
@Composable
fun NewPinForm(title: String, withOld: Boolean = false, onCancel: (() -> Unit)? = null, onSave: suspend (String) -> String?, onSaveWithOld: (suspend (String, String) -> String?)? = null) {
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val mismatch = stringResource(R.string.wizard_pin_mismatch)
    val problems = mapOf(
        PinProblem.TOO_SHORT to pinProblemText(PinProblem.TOO_SHORT),
        PinProblem.TOO_LONG to pinProblemText(PinProblem.TOO_LONG),
        PinProblem.NOT_DIGITS to pinProblemText(PinProblem.NOT_DIGITS),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(if (withOld) 0.dp else 24.dp)) {
        Title(title)
        if (withOld) PinField(old, { old = it; error = null }, stringResource(R.string.settings_old_pin))
        PinField(a, { a = it; error = null }, stringResource(R.string.settings_new_pin))
        PinField(b, { b = it; error = null }, stringResource(R.string.settings_new_pin_repeat))
        ErrorText(error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            onCancel?.let { TextButton(onClick = it) { Text(stringResource(R.string.cancel)) } }
            Button(enabled = !busy, onClick = {
                val p = PinPolicy.validate(a)
                error = when {
                    p != null -> problems[p]
                    a != b -> mismatch
                    else -> null
                }
                if (error == null) {
                    busy = true
                    scope.launch {
                        error = if (withOld && onSaveWithOld != null) onSaveWithOld(old, a) else onSave(a)
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        }
    }
}
