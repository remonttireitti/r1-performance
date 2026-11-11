package fi.remonttireitti.r1.measurement

/**
 * Anturikanavan yhteyden laatu.
 *
 * @param ageSeconds sekuntia viimeisimmästä lukemasta, null jos ei ole ollut lukemaa
 * @param dropoutCount katkojen määrä käynnistyksen jälkeen
 * @param reconnectCount uudelleenyhdistymisten määrä käynnistyksen jälkeen
 * @param stability vakauden arvio (vakaa / epävakaa / katkennut)
 * @param text suomenkielinen tilateksti käyttöliittymään
 */
data class SensorLinkStatus(
    val ageSeconds: Long?,
    val dropoutCount: Int,
    val reconnectCount: Int,
    val stability: SensorStability,
    val text: String,
)

/** Anturiyhteyden vakaus. */
enum class SensorStability {
    /** Lukema on tuore eikä katkoja ole kertynyt. */
    Good,

    /** Lukema on tuore, mutta yhteys on katkennut toistuvasti. */
    Unstable,

    /** Lukemaa ei ole tai se on vanhentunut. */
    Lost,
    ;

    /** Suomenkielinen lyhyt nimi. */
    val label: String
        get() = when (this) {
            Good -> "vakaa"
            Unstable -> "epävakaa"
            Lost -> "katkennut"
        }
}

/**
 * Seuraa kunkin anturikanavan lukemien ikää ja katkoja.
 *
 * Jokainen Testo-kanava (avain: `sarja#kanava`) saa oman tilan: milloin
 * viimeisin lukema saapui, montako kertaa yhteys on katkennut ja palannut,
 * sekä vakauden arvion. Näin käyttäjä näkee, onko yksittäinen anturi
 * epävakaa, vaikka muut näkyisivätkin.
 */
class SensorLinkTracker(
    /** Ajanlähde (testit voivat antaa oman kellon). */
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private val links = linkedMapOf<String, Link>()

    /**
     * Kirjaa tämän hetken kanavat.
     *
     * @param presentKeys kanavat, joista saatiin juuri numeerinen lukema
     * @param knownKeys kaikki tässä päivityksessä nähdyt kanavat (myös tyhjät)
     * @param nowMillis päivityksen ajankohta
     */
    fun observe(
        presentKeys: Set<String>,
        knownKeys: Set<String> = presentKeys,
        nowMillis: Long = clock(),
    ) {
        for (key in knownKeys + presentKeys) {
            links.getOrPut(key) { Link() }
        }

        for (key in presentKeys) {
            val link = links.getValue(key)
            val wasLost = link.inGap || (link.lastSeenAtMillis != null && !link.present)
            if (wasLost && link.lastSeenAtMillis != null) {
                link.reconnectCount += 1
            }
            link.lastSeenAtMillis = nowMillis
            link.present = true
            link.inGap = false
        }

        val missing = (links.keys + knownKeys) - presentKeys
        for (key in missing) {
            val link = links.getOrPut(key) { Link() }
            if (!link.present && link.inGap) continue
            if (link.lastSeenAtMillis == null && key in knownKeys && !link.present) {
                // Kanava on listassa, mutta lukemaa ei ole vielä saatu.
                link.present = false
                continue
            }
            if (link.lastSeenAtMillis == null) continue
            if (!link.inGap) {
                link.dropoutCount += 1
            }
            link.present = false
            link.inGap = true
        }
    }

    /**
     * Merkitsee vanhentuneet lukemat katkenneiksi.
     *
     * Kutsutaan tilapäivityksessä, jotta katko kirjataan myös silloin, kun
     * Testo-yhteys on poikki eikä uutta snapshotia tule.
     */
    fun expireStale(nowMillis: Long = clock(), timeoutMs: Long = DATA_TIMEOUT_MS) {
        for (link in links.values) {
            if (link.inGap) continue
            val last = link.lastSeenAtMillis ?: continue
            if (nowMillis - last > timeoutMs) {
                link.dropoutCount += 1
                link.present = false
                link.inGap = true
            }
        }
    }

    /** Yhden kanavan tila käyttöliittymää varten. */
    fun status(key: String, nowMillis: Long = clock()): SensorLinkStatus {
        val link = links[key] ?: return SensorLinkStatus(
            ageSeconds = null,
            dropoutCount = 0,
            reconnectCount = 0,
            stability = SensorStability.Lost,
            text = formatText(null, 0, 0, SensorStability.Lost),
        )
        return link.toStatus(nowMillis)
    }

    /** Kaikkien seurattujen kanavien tila. */
    fun snapshot(nowMillis: Long = clock()): Map<String, SensorLinkStatus> =
        links.mapValues { it.value.toStatus(nowMillis) }

    private fun Link.toStatus(nowMillis: Long): SensorLinkStatus {
        val age = lastSeenAtMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        val stability = stabilityOf(nowMillis)
        return SensorLinkStatus(
            ageSeconds = age,
            dropoutCount = dropoutCount,
            reconnectCount = reconnectCount,
            stability = stability,
            text = formatText(age, dropoutCount, reconnectCount, stability),
        )
    }

    private fun Link.stabilityOf(nowMillis: Long): SensorStability {
        val last = lastSeenAtMillis ?: return SensorStability.Lost
        if (inGap || nowMillis - last > DATA_TIMEOUT_MS) return SensorStability.Lost
        if (dropoutCount >= UNSTABLE_DROPOUT_COUNT) return SensorStability.Unstable
        return SensorStability.Good
    }

    private class Link {
        var lastSeenAtMillis: Long? = null
        var present: Boolean = false
        var inGap: Boolean = false
        var dropoutCount: Int = 0
        var reconnectCount: Int = 0
    }

    companion object {
        /** Lukema vanhenee, kun sitä ei ole saatu 15 sekuntiin. */
        const val DATA_TIMEOUT_MS = 15_000L

        /** Vähintään näin monta katkoa merkitsee yhteyden epävakaaksi. */
        const val UNSTABLE_DROPOUT_COUNT = 2

        /** Suomenkielinen tilateksti. */
        fun formatText(
            ageSeconds: Long?,
            dropoutCount: Int,
            reconnectCount: Int,
            stability: SensorStability,
        ): String {
            val ageText = if (ageSeconds == null) "ei lukemaa" else "$ageSeconds s sitten"
            return "$ageText · $dropoutCount katkoa · $reconnectCount paluuta · ${stability.label}"
        }
    }
}
