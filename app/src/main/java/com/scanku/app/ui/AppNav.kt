package com.scanku.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

object Routes {
    const val HOME = "home"
    const val CAMERA = "camera"
    const val REVIEW = "review"
    const val QR = "qr"
    const val SIGNATURES = "signatures"
    const val TRASH = "trash"

    fun crop(index: Int) = "crop/$index"
    fun doc(id: Long) = "doc/$id"
    fun pages(id: Long) = "pages/$id"
    fun annotate(pageId: Long) = "annotate/$pageId"
    fun ocr(pageId: Long) = "ocr/$pageId"
}

@Composable
fun AppNav(vm: MainViewModel) {
    val nav = rememberNavController()
    val ctx = LocalContext.current
    val incoming by vm.incoming.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    // Gambar/PDF yang dikirim dari aplikasi lain.
    LaunchedEffect(incoming) {
        when (val inc = incoming) {
            is Incoming.Images -> {
                vm.incoming.value = null
                vm.startSession()
                vm.addImages(inc.uris) { nav.navigate(Routes.REVIEW) }
            }
            is Incoming.Pdf -> {
                vm.incoming.value = null
                vm.importPdf(inc.uri) { id ->
                    if (id > 0) nav.navigate(Routes.doc(id))
                    else ctx.toast("PDF tidak dapat dibuka (mungkin dilindungi kata sandi).")
                }
            }
            null -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.fillMaxSize()) {
            composable(Routes.HOME) { HomeScreen(vm, nav) }
            composable(Routes.CAMERA) { CameraScreen(vm, nav) }
            composable(Routes.REVIEW) { ReviewScreen(vm, nav) }
            composable(
                "crop/{index}",
                arguments = listOf(navArgument("index") { type = NavType.IntType })
            ) { CropScreen(vm, nav, it.arguments?.getInt("index") ?: 0) }
            composable(
                "doc/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { DocScreen(vm, nav, it.arguments?.getLong("id") ?: 0L) }
            composable(
                "pages/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { PageManagerScreen(vm, nav, it.arguments?.getLong("id") ?: 0L) }
            composable(
                "annotate/{pageId}",
                arguments = listOf(navArgument("pageId") { type = NavType.LongType })
            ) { AnnotateScreen(vm, nav, it.arguments?.getLong("pageId") ?: 0L) }
            composable(
                "ocr/{pageId}",
                arguments = listOf(navArgument("pageId") { type = NavType.LongType })
            ) { OcrScreen(vm, nav, it.arguments?.getLong("pageId") ?: -1L) }
            composable(Routes.QR) { QrScreen(nav) }
            composable(Routes.SIGNATURES) { SignaturesScreen(nav) }
            composable(Routes.TRASH) { TrashScreen(vm, nav) }
        }
        LoadingOverlay(busy)
    }
}

/** Membuka dokumen; meminta autentikasi lebih dulu bila dokumen dikunci. */
fun openDocument(
    nav: NavHostController,
    ctx: android.content.Context,
    id: Long,
    locked: Boolean
) {
    if (!locked) {
        nav.navigate(Routes.doc(id))
        return
    }
    val activity = ctx.findActivity()
    if (activity == null) {
        nav.navigate(Routes.doc(id))
        return
    }
    BiometricHelper.authenticate(
        activity,
        title = "Dokumen terkunci",
        onSuccess = { nav.navigate(Routes.doc(id)) },
        onFailure = { msg -> if (msg.isNotBlank()) ctx.toast(msg) }
    )
}
