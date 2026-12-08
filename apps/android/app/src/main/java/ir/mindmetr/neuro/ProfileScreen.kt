package ir.mindmetr.neuro

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.mindmetr.neuro.design.SectionCard
import ir.mindmetr.neuro.model.Profile

@Composable
internal fun ProfileScreen(vm: NeuroViewModel, profile: Profile?) {
    val account by vm.accountId.collectAsStateWithLifecycle()
    val code by vm.link.collectAsStateWithLifecycle()
    Screen {
        Header(R.string.profile)
        if (account == null) AccountForm(vm)
        else {
            var confirmDelete by rememberSaveable { mutableStateOf(false) }
            if (profile != null) {
                SectionCard(profile.username) {
                    var selected by rememberSaveable(profile.audience) { mutableStateOf(profile.audience) }
                    var consent by rememberSaveable(profile.consent) { mutableStateOf(profile.consent != null) }
                    AudienceSelector(selected) { selected = it }
                    Consent(consent) { consent = it }
                    OutlinedButton(onClick = { vm.preferences(selected, consent) }) { Text(stringResource(R.string.save)) }
                }
            }
            SectionCard(stringResource(R.string.telegram)) {
                Button(onClick = { vm.requestLink() }) { Text(stringResource(R.string.get_code)) }
                code?.let {
                    Text(stringResource(R.string.telegram_instruction))
                    SelectionContainer { Text(it) }
                }
                TextButton(onClick = { vm.unlink() }) { Text(stringResource(R.string.unlink)) }
            }
            TextButton(onClick = { vm.signOut(false) }) { Text(stringResource(R.string.logout)) }
            TextButton(onClick = { confirmDelete = true }) {
                Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error)
            }
            if (confirmDelete) AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.delete_account)) },
                text = { Text(stringResource(R.string.delete_prompt)) },
                confirmButton = {
                    TextButton(onClick = { confirmDelete = false; vm.signOut(true) }) {
                        Text(stringResource(R.string.delete_account))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        SectionCard(stringResource(R.string.settings)) {
            Text(stringResource(R.string.language))
            Row {
                TextButton(onClick = { vm.language("fa-IR") }) { Text("فارسی") }
                TextButton(onClick = { vm.language("en") }) { Text("English") }
            }
            Text(stringResource(R.string.theme))
            Row {
                listOf("system" to R.string.system, "light" to R.string.light, "dark" to R.string.dark).forEach { (mode, label) ->
                    TextButton(onClick = { vm.theme(mode) }) { Text(stringResource(label)) }
                }
            }
        }
    }
}

@Composable
private fun AccountForm(vm: NeuroViewModel) {
    var register by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var audience by rememberSaveable { mutableStateOf("family") }
    var consent by rememberSaveable { mutableStateOf(false) }
    SectionCard(stringResource(if (register) R.string.register else R.string.account_login)) {
        OutlinedTextField(username, { username = it }, label = { Text(stringResource(R.string.username)) }, singleLine = true)
        OutlinedTextField(
            password, { password = it }, label = { Text(stringResource(R.string.password)) },
            visualTransformation = PasswordVisualTransformation(), singleLine = true,
        )
        if (register) {
            AudienceSelector(audience) { audience = it }
            Consent(consent) { consent = it }
            Text(stringResource(R.string.consent_info))
        }
        Button(
            enabled = username.trim().length >= 3 && password.length >= 12 && (!register || consent),
            onClick = { vm.authenticate(username, password, if (register) audience else null, consent); password = "" },
        ) { Text(stringResource(if (register) R.string.register else R.string.account_login)) }
        TextButton(onClick = { register = !register }) {
            Text(stringResource(if (register) R.string.account_login else R.string.register))
        }
    }
}

@Composable
private fun AudienceSelector(value: String, changed: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(stringResource(audiences.getValue(value))) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            audiences.forEach { (id, label) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { changed(id); expanded = false })
            }
        }
    }
}

@Composable
private fun Consent(value: Boolean, changed: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, changed)
        Text(stringResource(R.string.consent))
    }
}
