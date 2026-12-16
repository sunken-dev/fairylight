package fairylight.sunken.dev.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import fairylight.sunken.dev.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The installed app as one file another phone can install; null when it is installed in split parts (from an app bundle). */
fun shareableApk(sourceDir: String?, splitSourceDirs: Array<String>?): File? =
    if (sourceDir == null || !splitSourceDirs.isNullOrEmpty()) null else File(sourceDir)

/** A copy of [source] named after the app and [version], in [cacheDir]/apk, ready to share. */
fun apkCopy(source: File, cacheDir: File, version: String): File {
    val dir = File(cacheDir, "apk").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    return File(dir, "Fairylight-$version.apk").also { source.copyTo(it, overwrite = true) }
}

/**
 * Opens the share sheet with this app's own APK, so it can be passed on without a store (e.g.
 * offline at the event). Returns false when the app is installed in split parts and cannot be
 * shared as one file.
 */
suspend fun shareApp(context: Context, title: String): Boolean {
    val info = context.applicationInfo
    val apk = shareableApk(info.sourceDir, info.splitSourceDirs) ?: return false
    val copy = withContext(Dispatchers.IO) { apkCopy(apk, context.cacheDir, BuildConfig.VERSION_NAME) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.codes", copy)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/vnd.android.package-archive")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newUri(context.contentResolver, title, uri)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return true
}
