package com.example.underhentai

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.extractors.GUpload
import com.lagradost.cloudstream3.extractors.LuluStream

// Los iframes actuales de /watch/ apuntan a luplaylu.com, dominio para el que no
// existe extractor registrado (LuluStream cubre luluvdo/luluvdoo/lulustream/kinoger).
// Es el mismo software ("clon" de LuluStream): POST a /dl con op=embed + file_code,
// así que basta una subclase con su mainUrl para que loadExtractor lo resuelva.
class LuPlayLu : LuluStream() {
    override var mainUrl = "https://luplaylu.com"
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
