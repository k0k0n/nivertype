package app.nivert.keyboard.ota

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.nivert.keyboard.R
import app.nivert.keyboard.t
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Na czym stoi aktualizacja. */
enum class Stage { IDLE, CHECKING, LATEST, AVAILABLE, DOWNLOADING, READY, INSTALLING, ERROR }

/** [note]: opis błędu albo dopisek, czemu instalacja nie doszła do skutku. */
class UpdateState(val stage: Stage, val update: Ota.Update? = null, val progress: Float = 0f, val note: String = "") {
    val busy get() = stage == Stage.CHECKING || stage == Stage.DOWNLOADING || stage == Stage.INSTALLING
    fun to(stage: Stage, progress: Float = 0f, note: String = "") = UpdateState(stage, update, progress, note)
}

/**
 * Jedna aktualizacja dla popupu i zadania w tle (oba żyją w procesie ":ota"). Wszystko idzie przez jedną kolejkę,
 * więc plik nigdy nie pobiera się dwa razy naraz, a zamknięty popup nie przerywa pobierania.
 */
object Updates {
    @Volatile var state = UpdateState(Stage.IDLE)
        private set

    /** Otwarty popup. Wołane w głównym wątku po każdej zmianie. */
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val queue = Executors.newSingleThreadExecutor { Thread(it, "aktualizacje").apply { isDaemon = true } }

    /** Ktoś czeka przy popupie, więc po pobraniu od razu instalujemy. Zamknięcie popupu to odwołuje. */
    @Volatile private var installWhenReady = false

    /** Rośnie przy anulowaniu: trwające pobieranie widzi, że nikt już na nie nie czeka. */
    @Volatile private var round = 0
    private val stuck = Runnable { if (state.stage == Stage.INSTALLING) set(state.to(Stage.READY, note = withBlockerHint(""))) }

    internal fun set(s: UpdateState) {
        state = s
        main.post { onChange?.invoke() }
    }

    private class Cancelled : IOException()

    /** Sprawdzenie na prośbę: widać, że trwa, i widać błąd. */
    fun check(ctx: Context) {
        if (state.busy) return
        set(UpdateState(Stage.CHECKING))
        val app = ctx.applicationContext
        queue.execute { look(Ota(app)) }
    }

    /** Stuknięte powiadomienie: pobiera i instaluje bez pytania o nic więcej. Proces mógł się w międzyczasie zamknąć. */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (state.update != null) { run(app); return }
        if (state.busy) return
        set(UpdateState(Stage.CHECKING))
        queue.execute {
            look(Ota(app))
            if (state.stage == Stage.AVAILABLE || state.stage == Stage.READY) main.post { run(app) }
        }
    }

    /** Główny przycisk popupu: instaluje pobrany plik albo najpierw go pobiera. */
    fun run(ctx: Context) {
        val app = ctx.applicationContext
        when (state.stage) {
            Stage.READY -> { set(state.to(Stage.INSTALLING)); queue.execute { install(Ota(app)) } }
            Stage.AVAILABLE -> download(app)
            Stage.DOWNLOADING -> installWhenReady = true
            // Nieudane pobieranie zna już wydanie, więc próbuje od razu jeszcze raz.
            Stage.ERROR -> if (state.update != null) download(app) else check(app)
            Stage.IDLE, Stage.LATEST -> check(app)
            Stage.CHECKING, Stage.INSTALLING -> Unit
        }
    }

    @Synchronized
    fun cancel() {
        if (state.stage != Stage.DOWNLOADING) return
        round++
        installWhenReady = false
        set(state.to(Stage.AVAILABLE))
    }

    /** Zamknięty popup: pobieranie leci dalej, ale klawiatura nie zniknie nikomu spod palca, żeby się zainstalować. */
    fun windowClosed() { installWhenReady = false }

    /** System odmówił albo ktoś anulował jego pytanie. Plik zostaje, więc można od razu spróbować jeszcze raz. */
    fun notInstalled(note: String) {
        main.removeCallbacks(stuck)
        if (state.update != null) set(state.to(Stage.READY, note = note))
    }

    /** Automatyczna blokada Samsunga zatrzymuje instalację, a system nie mówi tego wprost: dopisujemy, gdzie ją sprawdzić. */
    internal fun withBlockerHint(why: String) = when {
        !Build.MANUFACTURER.equals("samsung", ignoreCase = true) -> why
        why.isEmpty() -> t(R.string.samsung_auto_blocker)
        else -> why + "\n" + t(R.string.samsung_auto_blocker)
    }

    /** Okresowe zadanie: sprawdza i w sieci bez limitu od razu pobiera. Bez [ask] bierze ostatnią znaną odpowiedź. [then] dostaje to, co się znalazło. */
    fun background(ctx: Context, ask: Boolean = true, then: (Ota, Throwable?) -> Unit) {
        val app = ctx.applicationContext
        queue.execute {
            val ota = Ota(app)
            val error = try {
                if (!state.busy) {
                    val u = if (ask) ota.check() else ota.known()
                    val known = state
                    if (u != null) {
                        set(found(ota, u))
                        if (state.stage == Stage.AVAILABLE && (ota.wifiDownload || ota.auto) && !metered(app)) fetch(ota, round)
                    } else if (known.stage != Stage.ERROR && known.stage != Stage.LATEST) set(UpdateState(Stage.IDLE))
                }
                null
            } catch (e: Cancelled) {
                null
            } catch (e: Exception) {
                // Pobieranie w tle nie wyszło: popup ma dalej proponować aktualizację, a nie straszyć błędem.
                if (state.stage == Stage.DOWNLOADING) set(if (installWhenReady) state.to(Stage.ERROR, note = words(e)) else state.to(Stage.AVAILABLE))
                e
            }
            then(ota, error)
        }
    }

    private fun metered(ctx: Context) =
        ctx.getSystemService(ConnectivityManager::class.java)?.let { it.activeNetwork == null || it.isActiveNetworkMetered } != false

    private fun found(ota: Ota, u: Ota.Update) = UpdateState(if (ota.downloaded(u.asset) != null) Stage.READY else Stage.AVAILABLE, u)

    private fun look(ota: Ota) = guarded {
        // Bez sieci wystarczy pobrany plik i ostatnia znana odpowiedź.
        val u = try { ota.check() } catch (e: IOException) { ota.known()?.takeIf { ota.downloaded(it.asset) != null } ?: throw e }
        set(if (u == null) UpdateState(Stage.LATEST) else found(ota, u))
    }

    private fun download(app: Context) {
        installWhenReady = true
        val mine = round
        set(state.to(Stage.DOWNLOADING))
        queue.execute { load(Ota(app), mine) }
    }

    internal fun load(ota: Ota, mine: Int = round) = guarded {
        try {
            fetch(ota, mine)
        } catch (e: Exception) {
            // Połączenie zerwane już po „Anuluj” nikogo nie obchodzi.
            if (mine != round) throw Cancelled()
            throw e
        }
    }

    /** Następny krok pobierania, chyba że ktoś je właśnie anulował. */
    @Synchronized
    private fun step(mine: Int, stage: Stage, part: Float = 0f) {
        if (mine != round) throw Cancelled()
        set(state.to(stage, part))
    }

    private fun fetch(ota: Ota, mine: Int) {
        val u = state.update ?: return
        step(mine, Stage.DOWNLOADING)
        var shown = 0
        ota.download(u.asset) { part ->
            if (mine != round) throw Cancelled()
            val percent = (part * 100).toInt()
            if (percent != shown) { shown = percent; step(mine, Stage.DOWNLOADING, part) }
        }
        // Zły podpis wychodzi od razu, a nie dopiero przy instalacji.
        ota.checked(u.asset)
        step(mine, if (installWhenReady) Stage.INSTALLING else Stage.READY)
        if (state.stage == Stage.INSTALLING) install(ota)
    }

    /** Od razu w tym wątku: zadanie w tle nie może się skończyć, zanim odda plik systemowi. */
    internal fun installHere(ota: Ota) {
        set(state.to(Stage.INSTALLING))
        install(ota)
    }

    private fun install(ota: Ota) = guarded {
        installWhenReady = false
        val u = state.update ?: return@guarded
        ota.install(u.asset)
        // Bez odpowiedzi systemu przycisk wraca, żeby dało się spróbować jeszcze raz.
        main.removeCallbacks(stuck)
        main.postDelayed(stuck, ANSWER_MS)
    }

    private fun guarded(work: () -> Unit) {
        try {
            work()
        } catch (e: Cancelled) {
            // Stan ustawiło już anulowanie.
        } catch (e: Exception) {
            set(state.to(Stage.ERROR, note = words(e)))
        }
    }

    private fun words(e: Throwable) = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> t(R.string.no_internet_connection)
        is java.net.SocketTimeoutException -> t(R.string.github_isnt_responding_try_again)
        else -> e.message ?: e.javaClass.simpleName
    }

    private const val ANSWER_MS = 45_000L
}
