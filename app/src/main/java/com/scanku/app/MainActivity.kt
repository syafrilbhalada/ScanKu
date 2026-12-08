package com.scanku.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanku.app.ui.AppNav
import com.scanku.app.ui.BiometricHelper
import com.scanku.app.ui.Incoming
import com.scanku.app.ui.MainViewModel
import com.scanku.app.ui.ScanKuTheme
import com.scanku.app.ui.VmFactory
import com.scanku.app.ui.findActivity
import com.scanku.app.ui.toast

class MainActivity : FragmentActivity() {

    private val vm by viewModels<MainViewModel> {
        VmFactory { MainViewModel((application as ScanKuApp).container) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val s = settings
            if (s != null) {
                ScanKuTheme(s.theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (s.appLock && !vm.unlocked) {
                            LockScreen(onUnlocked = { vm.unlocked = true })
                        } else {
                            AppNav(vm)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Menerima gambar (Bagikan → ScanKu) dan PDF (Buka dengan → ScanKu) dari aplikasi lain. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = streamUri(intent) ?: return
                vm.incoming.value =
                    if (intent.type == "application/pdf") Incoming.Pdf(uri) else Incoming.Images(listOf(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = streamUris(intent)
                if (uris.isNotEmpty()) vm.incoming.value = Incoming.Images(uris)
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                vm.incoming.value = Incoming.Pdf(uri)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamUris(intent: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)) ?: emptyList()
}

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    fun prompt() {
        activity ?: return
        BiometricHelper.authenticate(
            activity,
            title = "Buka ScanKu",
            onSuccess = onUnlocked,
            onFailure = { msg -> if (msg.isNotBlank()) ctx.toast(msg) }
        )
    }
    LaunchedEffect(Unit) { prompt() }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("ScanKu terkunci", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = { prompt() }) { Text("Buka kunci") }
    }
}
