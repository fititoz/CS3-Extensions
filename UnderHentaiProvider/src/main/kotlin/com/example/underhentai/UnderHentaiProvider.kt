package com.example.underhentai

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.nodes.Element
import java.net.URLEncoder

class UnderHentaiProvider : MainAPI() {

    override var mainUrl = "https://www.underhentai.net"
    override var name = "UnderHentai"
    override var lang = "multi"
    override val hasMainPage = true
    override val hasChromecastSupport = true
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Anime)

    override val mainPage = mainPageOf(
        Pair("$mainUrl/page/", "Latest"),
        Pair("$mainUrl/releases/page/", "Releases"),
        Pair("$mainUrl/uncensored/page/", "Uncensored"),
        Pair("$mainUrl/top/page/", "Top"),
    )

    private fun Element.toSearchResponse(): AnimeSearchResponse? {
        val anchor = this.selectFirst("a[href]") ?: return null
        val title = this.selectFirst("h3")?.text()?.trim() ?: return null
        if (title.isEmpty()) return null
        // La grilla incluye tarjetas publicitarias (p. ej. landing.hentaipros.com):
        // los enlaces reales son relativos o apuntan a underhentai.net
        val rawHref = anchor.attr("href")
        if (rawHref.startsWith("http") && !rawHref.contains("underhentai.net")) return null
        val href = fixUrl(rawHref)
        val img = this.selectFirst("img")
        val poster = img?.attr("src")?.ifEmpty { img.attr("srcset").substringBefore(" ") }?.ifEmpty { img.attr("data-src") }

        return newAnimeSearchResponse(title, href) {
            this.posterUrl = poster?.let { fixUrl(it) }
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        // Releases (/releases/<año>/) y Top (/top/week/) no tienen paginación real
        // /page/N/: cualquier número redirige siempre a la misma página, por lo que
        // se cargan una única vez y sin página siguiente.
        val isReleases = request.data.contains("/releases/")
        val isTop = request.data.contains("/top/")
        val url = when {
            isReleases -> "$mainUrl/releases/"
            isTop -> "$mainUrl/top/"
            else -> "${request.data}$page/"
        }
        val doc = app.get(url).document

        val home = doc.select("article.post-card").mapNotNull { it.toSearchResponse() }

        // El enlace "siguiente" (.next.page-numbers) no tiene texto (es un icono)
        val hasNext = !isReleases && !isTop && (
            doc.selectFirst("a.next.page-numbers") != null ||
                doc.select("a[href*='/page/']").any {
                    it.text().contains("Next", ignoreCase = true) || it.text().contains("»")
                }
            )

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home
            ),
            hasNext = hasNext
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        // WordPress standard search: /?s=query (codificar espacios y caracteres especiales)
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val doc = app.get("$mainUrl/?s=$encodedQuery").document
        return doc.select("article.post-card").mapNotNull { it.toSearchResponse() }
    }

    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url).document

        // El título está en un <h1 class="text-truncate-2"> (antes era h2)
        val title = doc.selectFirst("h1.text-truncate-2")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("h2.text-truncate-2")?.text()?.trim()
            ?: ""
        val poster = doc.selectFirst("aside.post-sidebar a.glightbox")?.attr("href")?.ifEmpty { null }
            ?: doc.selectFirst("aside.post-sidebar img")?.attr("src")
        val description = doc.selectFirst("div.row-desc p")?.text()?.trim()
        val genres = doc.select("ul.tags-list li a.label").map { it.text().trim() }

        // (número de episodio del header -> Episode) para ordenar al final;
        // el número NO se setea en el Episode (ver comentario más abajo)
        val episodes = ArrayList<Pair<Int, Episode>>()

        // Cada .ep-box = un episodio (Episode 01, Episode 02, etc.)
        val epBoxes = doc.select(".ep-box")
        for (box in epBoxes) {
            // Número de episodio desde el header: "Episode 01" -> 1
            // El texto está en .ep-header pero puede tener whitespace/newlines
            val epHeaderText = box.selectFirst(".ep-header")?.text()?.trim()
                ?: box.selectFirst(":contains(Episode)")?.text()?.trim()
                ?: "Episode"
            val epNum = Regex("\\d+").find(epHeaderText)?.value?.toIntOrNull() ?: 0

            // Cada variante (Raw, Subbed ENG, Subbed ESP) tiene su propio link "Watch"
            val watchLinks = box.select("a.actions-value[href*='/watch/']")

            for (a in watchLinks) {
                val href = fixUrl(a.attr("href"))

                // Detectar subtítulos desde .variant-meta.
                // Estructura por variante: .variant-header -> .variant-meta -> .variant-actions
                // .variant-meta es el hermano anterior INMEDIATO de .variant-actions
                // (ir dos hermanos atrás cae en .variant-header, sin .meta-item: todo salía RAW)
                val actions = a.closest(".variant-actions")
                var meta = actions?.previousElementSibling()
                while (meta != null && !meta.hasClass("variant-meta")) {
                    meta = meta.previousElementSibling()
                }

                val subsItem = meta?.select(".meta-item")?.find { it.text().contains("Subs", ignoreCase = true) }
                val subsValue = subsItem?.selectFirst(".meta-value, span")?.text()?.trim() ?: ""

                val subLabel = when {
                    subsValue.contains("English", ignoreCase = true) -> "SUB ENG"
                    subsValue.contains("Spanish", ignoreCase = true) -> "SUB ESP"
                    subsValue.contains("None", ignoreCase = true) || subsValue.isEmpty() -> "RAW"
                    else -> "SUB ${subsValue.uppercase().take(3)}"
                }

                val finalName = "$epHeaderText [$subLabel]"

                // Evitar duplicados por href
                if (episodes.none { it.second.data == href }) {
                    episodes.add(
                        epNum to newEpisode(href) {
                            this.name = finalName
                            // OJO: no setear this.episode. La UI de CloudStream arma un
                            // ID por episodio con (número + temporada + DubStatus) y
                            // descarta IDs repetidos: las variantes RAW/ENG/ESP del
                            // mismo episodio colapsaban a la primera (solo se veía RAW).
                            // Sin número, la UI asigna un índice único por posición.
                        }
                    )
                }
            }
        }

        return newAnimeLoadResponse(title, url, TvType.Anime) {
            posterUrl = poster?.let { fixUrl(it) }
            addEpisodes(DubStatus.Subbed, episodes.sortedBy { it.first }.map { it.second })
            plot = description
            tags = genres
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val doc = app.get(data, referer = mainUrl).document

        // URLs de iframe sin duplicar (el paso 2 solía repetir los del paso 1)
        val iframeUrls = LinkedHashSet<String>()

        // 1. Iframe del servidor activo: .tab-content > .tab-pane (antes era div.tabpanel)
        doc.select(".tab-pane iframe, div.tabpanel iframe").forEach { iframe ->
            val src = iframe.attr("src").ifEmpty { iframe.attr("data-src") }
            if (src.isNotBlank() && src.startsWith("http")) {
                iframeUrls.add(fixUrl(src))
            }
        }

        // 2. Fallback: buscar CUALQUIER otro iframe externo en la página (por si cambian la estructura)
        doc.select("iframe").forEach { iframe ->
            val src = iframe.attr("src").ifEmpty { iframe.attr("data-src") }
            if (src.isNotBlank() && src.startsWith("http") && !src.contains("underhentai.net")) {
                iframeUrls.add(fixUrl(src))
            }
        }

        iframeUrls.forEach { loadExtractor(it, data, subtitleCallback, callback) }

        // 3. Fallback: scripts con URLs de video directas (mp4, m3u8)
        val seenVideoUrls = HashSet<String>()
        doc.select("script").forEach { script ->
            val scriptData = script.data()
            val videoRegex = Regex("""(https?://[^'"]+\.(?:mp4|m3u8)[^'"]*)""")
            videoRegex.findAll(scriptData).forEach { match ->
                val videoUrl = match.groupValues[1]
                if (!seenVideoUrls.add(videoUrl)) return@forEach
                callback(
                    newExtractorLink(
                        source = name,
                        name = name,
                        url = videoUrl,
                    ) {
                        this.referer = data
                        this.quality = Qualities.Unknown.value
                    }
                )
            }
        }

        return true
    }
}