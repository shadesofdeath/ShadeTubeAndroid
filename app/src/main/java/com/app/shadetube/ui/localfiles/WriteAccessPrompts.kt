package com.app.shadetube.ui.localfiles

import android.Manifest
import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.localfiles.LocalPaths
import com.app.shadetube.localfiles.LocalPlatform
import com.app.shadetube.localfiles.tags.EditableFile
import com.app.shadetube.localfiles.tags.LocalWriteAccess
import com.app.shadetube.localfiles.tags.WriteAccess
import com.app.shadetube.ui.components.ShadeDialog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext

/** Asks the user for write access to a music file. Lives in a view model; [WriteAccessPrompts] shows the questions. */
class WriteAccessFlow {
    private val asks = Channel<WriteAccess>(Channel.CONFLATED)
    internal val questions = asks.receiveAsFlow()
    internal var folder by mutableStateOf<WriteAccess.AskFolder?>(null)
        private set
    private var answer: CompletableDeferred<Boolean>? = null

    /** null = not allowed. Suspends while the user is asked. */
    suspend fun obtain(key: String): EditableFile? = obtainAll(listOf(key))[key]

    /** The files of [keys] that may be changed, after asking for the others: each question once, a refusal is final. */
    suspend fun obtainAll(keys: Collection<String>): Map<String, EditableFile> {
        val ready = LinkedHashMap<String, EditableFile>()
        val asked = HashSet<String>()
        while (true) {
            val left = keys.filter { it !in ready }
            val check = withContext(AppDispatchers.io) { LocalWriteAccess.check(AppGraph.context, left, asked) }
            ready += check.ready
            val question = check.question ?: return ready
            asked += question.id
            val reply = CompletableDeferred<Boolean>()
            answer = reply
            if (question is WriteAccess.AskFolder) folder = question else asks.send(question)
            reply.await()
        }
    }

    internal fun answer(ok: Boolean) {
        folder = null
        answer?.complete(ok)
        answer = null
    }

    /** The explanation was read: the picker opens, the answer follows. */
    internal fun hideFolderQuestion() {
        folder = null
    }
}

@Composable
fun WriteAccessPrompts(flow: WriteAccessFlow) {
    val context = LocalContext.current
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        flow.answer(it.resultCode == Activity.RESULT_OK)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { flow.answer(it) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        // Another folder doesn't help: only the one the song was found in is asked for, and kept.
        val listed = uri != null && SettingsStore.current.localFolders.any {
            LocalPaths.isTreeUri(it) && LocalPaths.treeIdOf(it) == LocalPaths.treeIdOf(uri.toString()) &&
                LocalPaths.authorityOf(it) == LocalPaths.authorityOf(uri.toString())
        }
        flow.answer(listed && LocalPlatform.takeTreePermission(context, uri!!))
    }
    LaunchedEffect(flow) {
        flow.questions.collect {
            when (it) {
                is WriteAccess.AskSystem -> system.launch(IntentSenderRequest.Builder(it.request).build())
                WriteAccess.AskPermission -> permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                is WriteAccess.AskFolder -> Unit // a dialog, below
            }
        }
    }
    flow.folder?.let { ask ->
        ShadeDialog(
            onDismissRequest = { flow.answer(false) },
            title = stringResource(R.string.tags_folder_title),
            text = stringResource(R.string.tags_folder_body),
            confirmLabel = stringResource(R.string.tags_folder_confirm),
            onConfirm = {
                flow.hideFolderQuestion()
                runCatching { picker.launch(ask.start) }.onFailure { flow.answer(false) }
            },
        )
    }
}
