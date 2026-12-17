package tech.printbuddy.mobile

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** One shared text or `content://` file payload forwarded from [ShareImportActivity] to [MainActivity]. */
data class SharedImportPayload(
    val rawText: String? = null,
    val streamUri: Uri? = null,
    val mimeType: String? = null,
    val nonce: Long = nextNonce.incrementAndGet(),
) {
    companion object {
        private val nextNonce = AtomicLong(0L)
    }
}

/**
 * Authenticated handoff between the exported [ShareImportActivity] and
 * [MainActivity] so arbitrary external apps cannot spoof `ACTION_SHARED_IMPORT`
 * directly onto `MainActivity` or spawn it inside the sender's task.
 */
internal object SharedImportRelay {
    const val ACTION_SHARED_IMPORT = "tech.printbuddy.mobile.ACTION_SHARED_IMPORT"
    private const val EXTRA_TOKEN = "shared_import_token"
    private const val EXTRA_MIME_TYPE = "shared_import_mime_type"
    private const val PREFS_NAME = "shared_import_relay"
    private const val MAX_SHARED_TEXT_CHARS = 8_192

    fun forwardIntent(context: Context, text: String): Intent {
        val clipped = text.take(MAX_SHARED_TEXT_CHARS)
        return Intent(context, MainActivity::class.java)
            .setAction(ACTION_SHARED_IMPORT)
            .putExtra(Intent.EXTRA_TEXT, clipped)
            .putExtra(EXTRA_TOKEN, token(context))
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
    }

    fun forwardFileIntent(context: Context, uri: Uri, mimeType: String?): Intent {
        return Intent(context, MainActivity::class.java)
            .setAction(ACTION_SHARED_IMPORT)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .apply {
                mimeType?.trim()?.takeIf { it.isNotEmpty() }?.let { putExtra(EXTRA_MIME_TYPE, it) }
                // Attach ClipData so Android delegates the sender's read URI grant before this activity finishes.
                clipData = ClipData.newRawUri(null, uri)
            }
            .putExtra(EXTRA_TOKEN, token(context))
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
    }

    fun consume(context: Context, intent: Intent?): SharedImportPayload? {
        if (intent == null || intent.action != ACTION_SHARED_IMPORT) return null
        val launchedFromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (launchedFromHistory) return null
        val supplied = intent.getStringExtra(EXTRA_TOKEN)?.toByteArray(Charsets.UTF_8) ?: return null
        val expected = token(context).toByteArray(Charsets.UTF_8)
        if (!MessageDigest.isEqual(supplied, expected)) return null
        val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)?.trim()?.takeIf { it.isNotEmpty() }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.removeExtra(EXTRA_MIME_TYPE)
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(EXTRA_TOKEN)
        if (stream != null) {
            if (!stream.scheme.equals("content", ignoreCase = true)) return null
            return SharedImportPayload(streamUri = stream, mimeType = mimeType)
        }
        return text?.let { SharedImportPayload(rawText = it) }
    }

    private fun token(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(EXTRA_TOKEN, null)
            ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(EXTRA_TOKEN, it).apply()
            }
    }
}

/**
 * Phone-only Android share sheet target ("Import to Printbuddy").
 *
 * Android launches a share target inside the sharing app's task; keeping this
 * as a `Theme.NoDisplay` forwarding activity lets us transfer the shared text
 * or `content://` file into Printbuddy's own task and exit immediately before `onResume`.
 */
class ShareImportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND) {
            val extraStream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            val stream = extraStream ?: if (!intent.type.equals("text/plain", ignoreCase = true)) {
                intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            } else {
                null
            }
            if (stream != null) {
                if (stream.scheme.equals("content", ignoreCase = true)) {
                    val mime = intent.type?.trim()?.takeIf { it.isNotEmpty() }
                        ?: runCatching { contentResolver.getType(stream) }.getOrNull()
                    runCatching { startActivity(SharedImportRelay.forwardFileIntent(this, stream, mime)) }
                }
            } else {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() }
                if (text != null) {
                    runCatching { startActivity(SharedImportRelay.forwardIntent(this, text)) }
                }
            }
        }
        // Must finish before onResume when using Theme.NoDisplay.
        finish()
    }
}
