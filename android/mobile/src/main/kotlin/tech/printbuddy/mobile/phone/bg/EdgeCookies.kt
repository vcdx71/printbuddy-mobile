package tech.printbuddy.mobile.phone.bg

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager

/**
 * Reads and clears the WebView cookie store for Cloudflare Access sign-in.
 */
object EdgeCookies {
    /**
     * Returns the `Cookie` header the WebView would send to [url], including
     * `HttpOnly` cookies such as `CF_Authorization`, or `null` when absent.
     */
    fun header(url: String): String? = CookieManager.getInstance().getCookie(url)

    /**
     * Removes all WebView cookies and flushes the store to disk on a background
     * thread before invoking [done] on the main thread, preventing a subsequent
     * process kill from restoring the cleared session cookie.
     */
    fun clear(done: () -> Unit = {}) {
        val cookies = CookieManager.getInstance()
        val main = Handler(Looper.getMainLooper())
        cookies.removeAllCookies {
            Thread {
                cookies.flush()
                main.post(done)
            }.start()
        }
    }
}
