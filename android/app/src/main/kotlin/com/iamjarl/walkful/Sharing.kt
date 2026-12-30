package com.iamjarl.walkful

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hands the progress card to Android's share sheet. The picture is written to the app's cache, which
 * no backup copies, and only the app the person picks may read it. It has to stay there while that
 * app sends it, so [clearOld] takes it away the next time Walkful opens.
 */
object Sharing {
    private const val FOLDER = "shared"
    private const val PICTURE = "walkful-progress.png"
    private const val KEEP_MS = 60 * 60 * 1000L

    /** Draws [card] and opens the share sheet. Throws when the picture can't be written. */
    suspend fun share(activity: Activity, card: ShareCard) {
        val file = withContext(Dispatchers.IO) {
            val folder = folder(activity)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("no cache folder")
            File(folder, PICTURE).also { file ->
                file.outputStream().use {
                    if (!card.render(activity).compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("no picture")
                }
            }
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The share sheet draws its preview from this.
        send.clipData = ClipData.newRawUri(null, uri)
        activity.startActivity(Intent.createChooser(send, null))
    }

    /** Deletes a shared picture that is more than an hour old. */
    fun clearOld(context: Context) {
        val limit = System.currentTimeMillis() - KEEP_MS
        folder(context).listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }

    private fun folder(context: Context) = File(context.cacheDir, FOLDER)
}
