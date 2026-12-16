package com.example.underhentai

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.extractors.GUpload
import com.lagradost.cloudstream3.extractors.LuluStream
import com.lagradost.cloudstream3.extractors.helper.JwPlayerHelper
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.JsUnpacker

// Los iframes actuales de /watch/ apuntan a luplaylu.com, dominio para el que no
// existe extractor registrado (LuluStream cubre luluvdo/luluvdoo/lulustream/kinoger).
// Es el mismo software ("clon" de LuluStream): POST a /dl con op=embed + file_code.
// Ojo: luplaylu sirve el setup de JWPlayer EMPAQUETADO (Dean Edwards packer), así
// que el getUrl heredado de LuluStream no encuentra "sources" y devuelve cero
// enlaces ("No Links Found"). Hay que desempaquetar con JsUnpacker antes de
// pasarlo a JwPlayerHelper.
class LuPlayLu : ExtractorApi() {
    override val name = "LuluStream"
    override var mainUrl = "https://luplaylu.com"
    override val requiresReferer = true

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val fileCode = url.substringAfterLast("/")
        val postUrl = "$mainUrl/dl"
        val doc = app.post(
            postUrl,
            data = mapOf(
                "op" to "embed",
                "file_code" to fileCode,
                "auto" to "1",
                "referer" to (referer ?: "")
            )
        ).document

        val script = doc.selectFirst("script:containsData(vplayer)")?.data()
            ?: doc.select("script").firstOrNull { it.data().contains("function(p,a,c,k,e,d)") }?.data()
            ?: return

        val unpackedScript = JsUnpacker(script).unpack() ?: script
        JwPlayerHelper.extractStreamLinks(unpackedScript, name, mainUrl, callback, subtitleCallback)
    }
}

@CloudstreamPlugin
class UnderHentaiPlugin : BasePlugin() {
    override fun load() {
        registerMainAPI(UnderHentaiProvider())
        registerExtractorAPI(GUpload())
        registerExtractorAPI(LuluStream())
        registerExtractorAPI(LuPlayLu())
    }
}
