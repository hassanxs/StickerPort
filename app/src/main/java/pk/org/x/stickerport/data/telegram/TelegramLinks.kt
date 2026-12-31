package pk.org.x.stickerport.data.telegram

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Opens Telegram links in the Telegram app when it is installed, and in a browser when it is not.
 *
 * A plain https://t.me link often lands in the browser (Telegram's app link isn't always verified), and
 * a t.me/addstickers link can even come back to StickerPort, which offers itself for those. Telegram's
 * own tg:// scheme only opens Telegram, so it goes first.
 *
 * Package visibility: startActivity() needs no <queries> entry; with no Telegram app it throws
 * [ActivityNotFoundException], which is the cue to fall back.
 */
object TelegramLinks {

    private val NAME = Regex("[A-Za-z0-9_]{1,64}")

    /** tg://resolve link for [bot], with an optional /start parameter. */
    fun botAppLink(bot: String, start: String? = null): String =
        "tg://resolve?domain=$bot" + (start?.let { "&start=$it" } ?: "")

    /** https://t.me link for [bot], with an optional /start parameter. */
    fun botWebLink(bot: String, start: String? = null): String =
        "https://t.me/$bot" + (start?.let { "?start=$it" } ?: "")

    /** tg://addstickers link for a t.me/addstickers (or telegram.me) [webLink], or null for any other link. */
    fun appLinkFor(webLink: String): String? {
        val uri = webLink.toUri()
        val host = uri.host?.lowercase()
        if (host != "t.me" && host != "telegram.me") return null
        val parts = uri.pathSegments
        if (parts.size != 2 || parts[0] != "addstickers" || !NAME.matches(parts[1])) return null
        return "tg://addstickers?set=${parts[1]}"
    }

    /** Opens [bot] in Telegram, else on the web. False when nothing on the phone could open it. */
    fun openBot(context: Context, bot: String, start: String? = null): Boolean =
        open(context, botAppLink(bot, start), botWebLink(bot, start))

    /** Opens a t.me [webLink] in Telegram when it has a tg:// form, else on the web. */
    fun open(context: Context, webLink: String): Boolean = open(context, appLinkFor(webLink), webLink)

    private fun open(context: Context, appLink: String?, webLink: String): Boolean {
        if (appLink != null && start(context, Intent(Intent.ACTION_VIEW, appLink.toUri()))) return true
        // The default browser first, so a t.me/addstickers link can't loop back into StickerPort.
        val inBrowser = Intent(Intent.ACTION_VIEW, webLink.toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
        }
        return start(context, inBrowser) || start(context, Intent(Intent.ACTION_VIEW, webLink.toUri()))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
