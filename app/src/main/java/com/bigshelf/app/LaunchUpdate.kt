package com.bigshelf.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import com.bigshelf.app.data.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class LaunchUpdateModel : ViewModel() {
    var release by mutableStateOf<Updater.Release?>(null)
    var downloading by mutableStateOf(false)
    var submitted by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            try {
                release = Updater.checkRelease()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Updater", "Launch check failed", e)
            }
        }
    }

    fun install(context: Context) {
        val update = release ?: return
        if (downloading) return
        if (!Updater.canInstall(context)) {
            error = "Allow BigShelf to install updates in Android settings to continue."
            return
        }
        downloading = true
        error = null
        Updater.outcome.value = null
        viewModelScope.launch {
            try {
                Updater.install(context, update, interactive = true)
                submitted = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Updater", "Download or installation failed", e)
                error = "Couldn't download or start the update. Try again."
            } finally {
                downloading = false
            }
        }
    }
}

@Composable
internal fun LaunchUpdate(model: LaunchUpdateModel = viewModel()) {
    val context = LocalContext.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.install(context.applicationContext)
    }
    val confirmation by Updater.confirmation.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
    LifecycleResumeEffect(confirmation) {
        confirmation?.let {
            if (Updater.confirmation.compareAndSet(it, null)) {
                try {
                    context.startActivity(it)
                    androidx.core.app.NotificationManagerCompat.from(context).cancel(3)
                    model.release = null
                } catch (_: ActivityNotFoundException) {
                    model.error = "Android couldn't open the installer."
                }
            }
        }
        onPauseOrDispose {}
    }
    val update = model.release ?: return
    val outcome by Updater.outcome.collectAsStateWithLifecycle()
    val waiting = model.submitted && outcome == null && model.error == null
    val busy = model.downloading || waiting
    val dismiss = { model.release = null }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("BigShelf ${update.tag} is available") },
        text = {
            Text(when {
                model.downloading -> "Downloading update…"
                waiting -> "Opening Android installer…"
                else -> model.error ?: outcome?.takeIf { model.submitted } ?: "You're using v${BuildConfig.VERSION_NAME}. Installing the update will restart BigShelf."
            })
        },
        confirmButton = {
            if (!busy) TextButton(onClick = {
                if (Updater.canInstall(context)) model.install(context.applicationContext)
                else try {
                    settings.launch(Updater.allowIntent(context))
                } catch (_: ActivityNotFoundException) {
                    model.error = "Open Android settings and allow BigShelf to install unknown apps."
                }
            }) { Text(if (Updater.canInstall(context)) "Install" else "Allow and install") }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(if (busy) "Hide" else "Later") }
        },
    )
}
