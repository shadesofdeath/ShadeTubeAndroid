package com.app.shadetube.ui.collection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.app.shadetube.AppGraph
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

internal fun playlistKey(uri: String) = uri.removePrefix("spotify:playlist:").takeIf {
    it.matches(Regex("[A-Za-z0-9]{22}"))
}

private fun jpeg(data: ByteArray): ByteArray {
    require(data.size <= 12_000_000)
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    require(opts.outWidth in 1..16000 && opts.outHeight in 1..16000)
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 1536)
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    val b = requireNotNull(BitmapFactory.decodeByteArray(data, 0, data.size, opts))
    val n = minOf(b.width, b.height)
    val square = Bitmap.createBitmap(b, (b.width - n)/2, (b.height - n)/2, n, n)
    val side = n.coerceAtMost(640)
    val scaled = Bitmap.createScaledBitmap(square, side, side, true)
    for (quality in listOf(92, 82, 70, 55, 35)) {
        val output = ByteArrayOutputStream()
        if (scaled.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() <= 192000)
            return output.toByteArray()
    }
    error("Image too large")
}

@Composable
internal fun SpotifyCover(uri: String, draft: ((ByteArray) -> Unit)? = null, original: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var accepted by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun message(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { image ->
        if (image != null) scope.launch {
            busy = true
            try {
                preview = withContext(Dispatchers.IO) {
                    val data = requireNotNull(context.contentResolver.openInputStream(image)).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16384)
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            require(read + out.size() <= 12_000_000)
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                    jpeg(data)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message("Choose a readable image under 12 MB.") }
            finally { busy = false }
        }
    }
    Box(Modifier.size(if (draft == null) 148.dp else 104.dp).clickable(enabled = !busy, onClickLabel = "Change Spotify cover") {
        pick.launch("image/*")
    }) {
        val bytes = accepted
        if (bytes == null) original() else Image(remember(bytes) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
        }, null, Modifier.fillMaxSize())
        if (draft != null) com.app.shadetube.ui.components.ShadeIcon(com.app.shadetube.R.drawable.ic_edit,
            "Change cover", modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(8.dp),
            tint = androidx.compose.ui.graphics.Color.White, size = 24.dp)
    }
    val bytes = preview ?: return
    AlertDialog(onDismissRequest = { if (!busy) preview = null },
        title = { Text("Update Spotify playlist cover?") },
        text = { Column {
            Image(remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap() },
                "Cropped cover", Modifier.size(208.dp))
            Text("This replaces the playlist image for everyone on Spotify.")
        } },
        confirmButton = { TextButton(enabled = !busy, onClick = {
            if (draft != null) {
                draft(bytes)
                accepted = bytes
                preview = null
            } else {
            busy = true
            scope.launch {
                try {
                    when (val status = AppGraph.session.api.uploadCover(uri, bytes)) {
                        200, 202, 204 -> { accepted = bytes; preview = null; message("Spotify accepted the cover.") }
                        401, 403 -> message("Spotify denied access. Check playlist ownership and image upload permission.")
                        429 -> message("Spotify is busy. Try again later.")
                        else -> message("Spotify rejected the cover (HTTP $status).")
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { message("Could not confirm upload. Check Spotify before retrying.") }
                finally { busy = false }
            }
            }
        }) { Text(if (draft != null) "Use cover" else if (busy) "Uploading…" else "Upload") } },
        dismissButton = { TextButton(enabled = !busy, onClick = { preview = null }) { Text("Cancel") } })
}
