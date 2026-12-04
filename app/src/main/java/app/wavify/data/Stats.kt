package app.wavify.data

import app.wavify.tr
import java.util.Calendar

enum class Period {
    Week, Month, Year, All;

    val label: String
        get() = when (this) {
            Week -> tr("Semana", "Week")
            Month -> tr("Mes", "Month")
            Year -> tr("Año", "Year")
            All -> tr("Siempre", "All time")
        }
}

data class TopTrack(val trackId: String, val title: String, val artist: String, val cover: String?, val plays: Int, val ms: Long)
data class TopArtist(val name: String, val plays: Int, val ms: Long)
data class Bucket(val label: String, val ms: Long, val current: Boolean)

data class StatsSummary(
    val period: Period,
    val totalMs: Long,
    /** Mismo periodo anterior (semana pasada, mes pasado…), para comparar; null en «Siempre» */
    val previousMs: Long?,
    val plays: Int,
    val buckets: List<Bucket>,
    val topTracks: List<TopTrack>,
    val topArtists: List<TopArtist>,
    val distinctSongs: Int,
    /** Canciones que escuchaste por primera vez en este periodo */
    val discovered: Int,
    /** Hora del día en la que más escuchas (0-23), o null si no hay datos */
    val favoriteHour: Int?,
    /** Días seguidos escuchando algo, contando hasta hoy */
    val streakDays: Int,
)

/**
 * Estadísticas de escucha calculadas en el propio móvil a partir del historial.
 * Una escucha cuenta como reproducción si sonó al menos 30 s (o casi entera si es más corta).
 */
object Stats {
    private const val MIN_PLAY_MS = 30_000L

    /**
     * Una misma canción puede aparecer con dos identidades: escuchada en línea (`stream:<enlace>`)
     * y después descargada (id propio). Aquí se unen: las escuchas en línea pasan a contar para la
     * canción de la biblioteca (mismo enlace, o mismo título y artista), con su título y portada.
     * Así no se «duplica» la canción, pero sí se suman todas sus reproducciones.
     */
    fun unify(all: List<Listen>, tracks: List<Track>): List<Listen> {
        if (tracks.isEmpty()) return all
        val byId = tracks.associateBy { it.id }
        val byStream = tracks.filter { it.sourceUrl != null }.associateBy { Track.streamId(it.sourceUrl!!) }
        val byName = tracks.groupBy { songKey(it.title) }
        fun find(l: Listen): Track? = byId[l.trackId] ?: byStream[l.trackId] ?: if (!l.trackId.startsWith("stream:")) null else {
            val a = songKey(l.artist)
            byName[songKey(l.title)]?.firstOrNull { t -> songKey(t.artist).let { x -> x == a || x.contains(a) || a.contains(x) } }
        }
        return all.map { l ->
            val t = find(l) ?: return@map l
            if (t.id == l.trackId && t.title == l.title && t.artist == l.artist && t.cover == l.cover) l
            else l.copy(trackId = t.id, title = t.title, artist = t.artist, cover = t.cover ?: l.cover)
        }
    }

    fun compute(all: List<Listen>, period: Period, now: Long = System.currentTimeMillis()): StatsSummary {
        val (from, to) = range(period, now)
        val inRange = all.filter { it.at in from until to }
        val previousMs = previousRange(period, now)?.let { (a, b) -> all.filter { it.at in a until b }.sumOf { it.ms } }

        // Agrupar trozos por escucha
        val sessions = inRange.groupBy { it.sid }.values.map { parts ->
            val first = parts.first()
            Triple(first, parts.sumOf { it.ms }, first.at)
        }
        val counted = sessions.filter { it.second >= MIN_PLAY_MS }

        val topTracks = inRange.groupBy { it.trackId }.map { (id, parts) ->
            val last = parts.maxBy { it.at }
            TopTrack(
                trackId = id, title = last.title, artist = last.artist, cover = parts.firstNotNullOfOrNull { it.cover },
                plays = counted.count { it.first.trackId == id },
                ms = parts.sumOf { it.ms },
            )
        }.sortedWith(compareByDescending<TopTrack> { it.plays }.thenByDescending { it.ms }).take(10)

        val topArtists = inRange.groupBy { it.artist.trim().lowercase() }.map { (_, parts) ->
            TopArtist(
                name = parts.groupingBy { it.artist }.eachCount().maxBy { it.value }.key,
                plays = counted.count { it.first.artist.trim().lowercase() == parts.first().artist.trim().lowercase() },
                ms = parts.sumOf { it.ms },
            )
        }.sortedByDescending { it.ms }.take(5)

        val firstEver = all.groupBy { it.trackId }.mapValues { (_, l) -> l.minOf { it.at } }
        val discovered = inRange.map { it.trackId }.distinct().count { (firstEver[it] ?: 0) >= from }

        val cal = Calendar.getInstance()
        val byHour = LongArray(24)
        inRange.forEach { cal.timeInMillis = it.at; byHour[cal.get(Calendar.HOUR_OF_DAY)] += it.ms }
        val favoriteHour = byHour.indices.maxByOrNull { byHour[it] }?.takeIf { byHour[it] > 0 }

        return StatsSummary(
            period = period,
            totalMs = inRange.sumOf { it.ms },
            previousMs = previousMs,
            plays = counted.size,
            buckets = buckets(inRange, period, from, now),
            topTracks = topTracks,
            topArtists = topArtists,
            distinctSongs = inRange.map { it.trackId }.distinct().size,
            discovered = discovered,
            favoriteHour = favoriteHour,
            streakDays = streak(all, now),
        )
    }

    private fun startOfDay(t: Long) = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    /** [desde, hasta) del periodo actual: semana de lunes a domingo, mes natural, año natural */
    fun range(period: Period, now: Long): Pair<Long, Long> {
        val c = startOfDay(now)
        return when (period) {
            Period.Week -> {
                c.firstDayOfWeek = Calendar.MONDAY
                c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                if (c.timeInMillis > now) c.add(Calendar.WEEK_OF_YEAR, -1)
                c.timeInMillis to c.apply { add(Calendar.DAY_OF_YEAR, 7) }.timeInMillis
            }
            Period.Month -> {
                c.set(Calendar.DAY_OF_MONTH, 1)
                c.timeInMillis to c.apply { add(Calendar.MONTH, 1) }.timeInMillis
            }
            Period.Year -> {
                c.set(Calendar.DAY_OF_YEAR, 1)
                c.timeInMillis to c.apply { add(Calendar.YEAR, 1) }.timeInMillis
            }
            Period.All -> 0L to Long.MAX_VALUE
        }
    }

    private fun previousRange(period: Period, now: Long): Pair<Long, Long>? {
        val (from, _) = range(period, now)
        val c = Calendar.getInstance().apply { timeInMillis = from }
        when (period) {
            Period.Week -> c.add(Calendar.DAY_OF_YEAR, -7)
            Period.Month -> c.add(Calendar.MONTH, -1)
            Period.Year -> c.add(Calendar.YEAR, -1)
            Period.All -> return null
        }
        // Comparación justa: el periodo anterior hasta el mismo punto (p. ej. lunes-miércoles vs lunes-miércoles)
        val elapsed = now - from
        return c.timeInMillis to (c.timeInMillis + elapsed)
    }

    private fun buckets(items: List<Listen>, period: Period, from: Long, now: Long): List<Bucket> {
        val c = Calendar.getInstance()
        return when (period) {
            Period.Week -> {
                val names = listOf("L", "M", "X", "J", "V", "S", "D")
                val sums = LongArray(7)
                items.forEach { sums[((it.at - from) / DAY).toInt().coerceIn(0, 6)] += it.ms }
                val today = ((now - from) / DAY).toInt()
                names.mapIndexed { i, n -> Bucket(n, sums[i], i == today) }
            }
            Period.Month -> {
                c.timeInMillis = from
                val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
                val sums = LongArray(days)
                items.forEach { c.timeInMillis = it.at; sums[c.get(Calendar.DAY_OF_MONTH) - 1] += it.ms }
                c.timeInMillis = now
                val today = c.get(Calendar.DAY_OF_MONTH) - 1
                (0 until days).map { i -> Bucket(if ((i + 1) % 5 == 0 || i == 0) "${i + 1}" else "", sums[i], i == today) }
            }
            Period.Year -> {
                val names = listOf("E", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
                val sums = LongArray(12)
                items.forEach { c.timeInMillis = it.at; sums[c.get(Calendar.MONTH)] += it.ms }
                c.timeInMillis = now
                val month = c.get(Calendar.MONTH)
                names.mapIndexed { i, n -> Bucket(n, sums[i], i == month) }
            }
            Period.All -> {
                // Últimos 12 meses
                val sums = LongArray(12)
                val labels = Array(12) { "" }
                val monthNames = listOf("E", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
                c.timeInMillis = now
                val nowIndex = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
                for (k in 0 until 12) labels[k] = monthNames[((nowIndex - 11 + k) % 12 + 12) % 12]
                items.forEach {
                    c.timeInMillis = it.at
                    val k = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH) - (nowIndex - 11)
                    if (k in 0..11) sums[k] += it.ms
                }
                (0 until 12).map { Bucket(labels[it], sums[it], it == 11) }
            }
        }
    }

    /** Días seguidos con algo escuchado (si hoy aún no, cuenta desde ayer) */
    private fun streak(all: List<Listen>, now: Long): Int {
        if (all.isEmpty()) return 0
        val days = all.mapTo(HashSet()) { startOfDay(it.at).timeInMillis }
        var day = startOfDay(now)
        if (day.timeInMillis !in days) day.add(Calendar.DAY_OF_YEAR, -1)
        var n = 0
        while (day.timeInMillis in days) {
            n++
            day.add(Calendar.DAY_OF_YEAR, -1)
        }
        return n
    }

    private const val DAY = 24 * 60 * 60 * 1000L
}
