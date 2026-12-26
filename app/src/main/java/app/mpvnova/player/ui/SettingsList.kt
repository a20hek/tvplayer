package app.mpvnova.player.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import app.mpvnova.player.BuildConfig
import app.mpvnova.player.COMMON_SUBTITLE_LANGUAGES
import app.mpvnova.player.OpenSubtitlesClient
import app.mpvnova.player.OpenSubtitlesSettings
import app.mpvnova.player.Preferences
import app.mpvnova.player.SubDlSubtitlesClient
import app.mpvnova.player.SubtitleProvider
import app.mpvnova.player.SubtitleProviderSettings
import app.mpvnova.player.TmdbKeyVerification
import app.mpvnova.player.TmdbKeyVerifier
import app.mpvnova.player.TmdbSettings
import app.mpvnova.player.WyzieSubtitlesClient
import app.mpvnova.player.isValidApiKey
import app.mpvnova.player.library.DetailsStore
import app.mpvnova.player.library.Library
import app.mpvnova.player.playback.DECODER_COPY
import app.mpvnova.player.playback.DECODER_HARDWARE
import app.mpvnova.player.playback.DECODER_SOFTWARE
import app.mpvnova.player.playback.DEFAULT_LANGUAGE
import app.mpvnova.player.playback.PREF_AUDIO_LANGUAGE
import app.mpvnova.player.playback.PREF_DECODER
import app.mpvnova.player.playback.PREF_PASS_THROUGH
import app.mpvnova.player.playback.PREF_PLAY_NEXT
import app.mpvnova.player.playback.PREF_SKIP_SECONDS
import app.mpvnova.player.playback.PREF_SUBTITLE_LANGUAGE
import app.mpvnova.player.playback.PREF_TEXT_SIZE
import app.mpvnova.player.playback.TextSize
import app.mpvnova.player.subtitleFailureText
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/** A preference with a few values to step through. The first value is what an unset one means. */
private class Choice(val key: String, val options: List<Pair<String, String>>)

/** What can be set, and nothing that isn't needed: the rest is decided well enough on its own. */
internal class SettingsList(private val browser: Browser, private val changed: () -> Unit) {
    private val stage = browser.stage
    private val context: Context = stage.context
    private val saved = Preferences.of(context)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "settings").apply { isDaemon = true } }

    val groups: List<Pair<String, List<Setting>>> = listOf(
        "Playback" to listOf(
            switch(Icon.PLAY, "Play Next Episode", PREF_PLAY_NEXT, "Goes on with the next episode when one ends."),
            choice(Icon.AGAIN, "Skip Length", SKIP, "How far Left and Right jump while a video plays."),
            choice(
                Icon.CHIP, "Video Decoder", DECODER,
                "Automatic is right for nearly every file. Try another one if a video stutters or stays black.",
            ),
        ),
        "Subtitles" to listOf(
            language(
                Icon.SUBTITLES, "Language", PREF_SUBTITLE_LANGUAGE,
                "Chosen first when a video has more than one, and searched for online.",
            ),
            textSize(),
            Setting(
                Icon.SEARCH, "Find Online",
                "Where to look for subtitles a file doesn’t have. It looks only when you ask, and keys stay " +
                    "encrypted on this TV.",
                { SubtitleProviderSettings.enabledProviders(context).joinToString { it.displayName }.ifEmpty { OFF } },
                ::chooseProvider,
            ),
        ),
        "Sound" to listOf(
            language(
                Icon.AUDIO, "Language", PREF_AUDIO_LANGUAGE,
                "Chosen first when a video has more than one.", "Original",
            ),
            Setting(
                Icon.SPEAKER, "Surround Sound",
                "Pass Through sends Dolby and DTS untouched to a receiver or soundbar. Changing the speed doesn’t " +
                    "work with it.",
                { if (saved.getBoolean(PREF_PASS_THROUGH, false)) "Pass Through" else "Played by This TV" },
                { saved.edit { putBoolean(PREF_PASS_THROUGH, !saved.getBoolean(PREF_PASS_THROUGH, false)) } },
            ),
        ),
        "Library" to listOf(
            Setting(
                Icon.IMAGE, "Posters",
                "Posters, logos and descriptions from TMDB, with a free key of your own. Only a title, its year and " +
                    "season numbers are sent.",
                { if (DetailsStore.isOn(context)) "TMDB" else "Frames From Files" }, ::choosePosters,
            ),
            switch(
                Icon.HIDDEN, "Hide Spoilers", PREF_HIDE_SPOILERS,
                "Episodes after the next one keep their name, picture and description to themselves until you " +
                    "get there.",
            ),
            Setting(
                Icon.DRIVE, "Storage",
                "Looks through your drives again. Files are only read, never changed or deleted.",
                { browser.shelf.drives.firstOrNull { it.removable }?.name ?: "This TV" },
                {
                    if (!browser.access.granted) browser.access.ask()
                    else {
                        Library.refresh(context)
                        stage.toast(Icon.DRIVE, "Looking for Videos")
                    }
                },
            ),
        ),
        "About" to listOf(
            Setting(
                Icon.INFO, "Licenses",
                "TV Player is free software under the GPL. It is built on mpv, FFmpeg and mpvNova.",
                { BuildConfig.VERSION_NAME }, { Reader(stage, LEGAL) },
            ),
        ),
    )

    private fun switch(icon: Icon, title: String, key: String, about: String) = Setting(
        icon, title, about, { if (saved.getBoolean(key, true)) "On" else OFF },
        { saved.edit { putBoolean(key, !saved.getBoolean(key, true)) } },
    )

    private fun choice(icon: Icon, title: String, choice: Choice, about: String): Setting {
        fun index() = choice.options.indexOfFirst { it.first == saved.getString(choice.key, null) }.coerceAtLeast(0)
        return Setting(icon, title, about, { choice.options[index()].second }) {
            val next = choice.options[(index() + 1) % choice.options.size].first
            saved.edit { putString(choice.key, next) }
        }
    }

    private fun textSize() = Setting(
        Icon.SIZE, "Text Size", "You can also change this while watching.", { TextSize.of(saved).title },
    ) {
        val next = (TextSize.of(saved).ordinal + 1) % TextSize.entries.size
        saved.edit { putInt(PREF_TEXT_SIZE, next) }
    }

    private fun language(icon: Icon, title: String, key: String, about: String, none: String? = null): Setting {
        fun current() = saved.getString(key, DEFAULT_LANGUAGE).orEmpty()
        fun name() = if (current().isEmpty()) none.orEmpty()
            else Locale.forLanguageTag(current().substringBefore(',')).getDisplayLanguage(Locale.ENGLISH)
        return Setting(icon, title, about, ::name) {
            val names = COMMON_SUBTITLE_LANGUAGES.map { it.code.substringBefore('-') }.distinct()
                .map { code -> code to Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH) }
            val all = listOfNotNull(none?.let { "" to it }) + names.sortedBy { it.second }
            menu(all.map { (code, shown) ->
                Entry(shown, chosen = shown == name()) {
                    val both = if (code.isEmpty()) "" else "$code,${Locale.forLanguageTag(code).isO3Language}"
                    saved.edit { putString(key, both) }
                    if (none == null) OpenSubtitlesSettings.setLanguage(context, code)
                    changed()
                }
            })
        }
    }

    private fun menu(entries: List<Entry>) { Menu(stage, entries, Corner(left = 540, top = 190)) }

    /* ---------- subtitles from the internet ---------- */

    private fun hasKey(provider: SubtitleProvider) = if (provider == SubtitleProvider.OPENSUBTITLES) {
        OpenSubtitlesSettings.credentials(context) != null
    } else SubtitleProviderSettings.apiKey(context, provider) != null

    private fun switchKeyOf(provider: SubtitleProvider) = when (provider) {
        SubtitleProvider.OPENSUBTITLES -> OpenSubtitlesSettings.ENABLED
        SubtitleProvider.WYZIE -> SubtitleProviderSettings.WYZIE_ENABLED
        SubtitleProvider.SUBDL -> SubtitleProviderSettings.SUBDL_ENABLED
    }

    private fun chooseProvider() {
        val on = SubtitleProviderSettings.enabledProviders(context)
        menu(listOf(Entry("Look For Subtitles At")) + SubtitleProvider.entries.map { provider ->
            Entry(provider.displayName, chosen = provider in on, more = true) {
                if (hasKey(provider)) openProvider(provider) else askForKey(provider)
            }
        })
    }

    private fun openProvider(provider: SubtitleProvider) {
        val isOn = provider in SubtitleProviderSettings.enabledProviders(context)
        val account = OpenSubtitlesSettings.username(context)
        val signIn = when {
            provider != SubtitleProvider.OPENSUBTITLES -> null
            account.isEmpty() -> Entry("Sign In", Icon.INFO) { signIn() }
            else -> Entry("Sign Out", Icon.INFO) { signOut() }
        }
        menu(
            listOfNotNull(
                Entry(provider.displayName),
                Entry(if (isOn) "Turn Off" else "Turn On", Icon.CHECK) {
                    saved.edit { putBoolean(switchKeyOf(provider), !isOn) }
                    changed()
                },
                signIn,
                Entry("Change Key", Icon.KEY) { askForKey(provider) },
                Entry("Remove Key", Icon.MINUS) { removeKey(provider) },
            ),
        )
    }

    private fun askForKey(provider: SubtitleProvider) {
        val address = when (provider) {
            SubtitleProvider.OPENSUBTITLES -> "opensubtitles.com/en/consumers"
            SubtitleProvider.WYZIE -> "sub.wyzie.io/redeem"
            SubtitleProvider.SUBDL -> "subdl.com/panel/api"
        }
        val question = Question("${provider.displayName} Key", "Get a free key at $address and type it here.")
        TextEntry(stage, question) { key, answer ->
            if (!isValidApiKey(key)) return@TextEntry answer("That doesn’t look like a key.")
            check(answer, "Key Saved") {
                when (provider) {
                    SubtitleProvider.OPENSUBTITLES -> {
                        OpenSubtitlesClient().verifyApiKey(key)
                        OpenSubtitlesSettings.saveKey(context, key)
                    }
                    SubtitleProvider.WYZIE -> {
                        WyzieSubtitlesClient().verifyApiKey(key)
                        SubtitleProviderSettings.saveKey(context, provider, key)
                    }
                    SubtitleProvider.SUBDL -> {
                        SubDlSubtitlesClient().verifyApiKey(key)
                        SubtitleProviderSettings.saveKey(context, provider, key)
                    }
                }
                saved.edit { putBoolean(switchKeyOf(provider), true) }
            }
        }
    }

    private fun removeKey(provider: SubtitleProvider) {
        try {
            if (provider == SubtitleProvider.OPENSUBTITLES) OpenSubtitlesSettings.clear(context)
            else SubtitleProviderSettings.clear(context, provider)
            stage.toast(Icon.KEY, "Key Removed")
        } catch (_: IOException) {
            stage.toast(Icon.KEY, "The Key Could Not Be Removed")
        }
        changed()
    }

    private fun signIn() {
        val key = OpenSubtitlesSettings.credentials(context)?.apiKey ?: return
        val who = Question("OpenSubtitles User Name", "Signing in allows more downloads a day.", Icon.INFO)
        TextEntry(stage, who) { name, next ->
            next(null)
            val question = Question("OpenSubtitles Password", "It is sent once and not kept.", hidden = true)
            TextEntry(stage, question) { password, answer ->
                check(answer, "Signed In") {
                    OpenSubtitlesSettings.saveSession(context, OpenSubtitlesClient().login(key, name, password))
                }
            }
        }
    }

    private fun signOut() {
        val account = OpenSubtitlesSettings.credentials(context) ?: return
        check({}, "Signed Out") {
            OpenSubtitlesSettings.clearSession(context)
            OpenSubtitlesClient().logout(account)
        }
    }

    /* ---------- posters ---------- */

    private fun choosePosters() {
        if (TmdbSettings.key(context).isEmpty()) return askForTmdbKey()
        val isOn = DetailsStore.isOn(context)
        menu(
            listOf(
                Entry("TMDB"),
                Entry(if (isOn) "Turn Off" else "Turn On", Icon.CHECK) {
                    saved.edit { putBoolean(TmdbSettings.ENABLED, !isOn) }
                    postersChanged()
                },
                Entry("Change Key", Icon.KEY) { askForTmdbKey() },
                Entry("Remove Key", Icon.MINUS) {
                    if (!savedTmdbKey("")) stage.toast(Icon.KEY, "The Key Could Not Be Removed")
                    postersChanged()
                },
            ),
        )
    }

    private fun askForTmdbKey() {
        val question = Question(
            "TMDB Key",
            "Get a free API key at themoviedb.org/settings/api and type it here. It has 32 letters and digits.",
        )
        TextEntry(stage, question) { key, answer ->
            if (!TmdbSettings.validApiKeyInput(key)) return@TextEntry answer("A TMDB key has 32 letters and digits.")
            worker.execute {
                val problem = when (TmdbKeyVerifier().verify(key)) {
                    TmdbKeyVerification.REJECTED -> "TMDB doesn’t know this key."
                    TmdbKeyVerification.UNAVAILABLE -> "TMDB can’t be reached right now."
                    TmdbKeyVerification.VERIFIED ->
                        if (savedTmdbKey(key)) null else "The key could not be saved. Is the TV’s storage full?"
                }
                main.post {
                    answer(problem)
                    if (problem != null) return@post
                    saved.edit { putBoolean(TmdbSettings.ENABLED, true) }
                    stage.toast(Icon.CHECK, "Key Saved")
                    postersChanged()
                }
            }
        }
    }

    private fun savedTmdbKey(key: String): Boolean = try {
        TmdbSettings.saveKey(context, key)
        true
    } catch (_: IOException) {
        false
    }

    private fun postersChanged() {
        DetailsStore.clear(context)
        browser.refresh()
        changed()
    }

    /** Runs [work] off the main thread, then says how it went. */
    private fun check(answer: (String?) -> Unit, done: String, work: () -> Unit) = worker.execute {
        val problem = try {
            work()
            null
        } catch (error: IOException) {
            subtitleFailureText(error)
        }
        main.post {
            answer(problem)
            stage.toast(if (problem == null) Icon.CHECK else Icon.INFO, problem ?: done)
            changed()
        }
    }

    private companion object {
        const val OFF = "Off"
        val LEGAL = listOf(
            "PRIVACY_SUMMARY.txt", "THIRD_PARTY_LICENSES.txt", "LICENSE.MIT", "LICENSE.Inter.txt", "COPYING.GPLv3",
        )
        val SKIP = Choice(PREF_SKIP_SECONDS, listOf("10" to "10 Seconds", "15" to "15 Seconds", "30" to "30 Seconds"))
        val DECODER = Choice(
            PREF_DECODER,
            listOf(
                "" to "Automatic", DECODER_HARDWARE to "Hardware",
                DECODER_COPY to "Hardware, Copied", DECODER_SOFTWARE to "Software",
            ),
        )
    }
}
