package vad.dashing.tbox

/** App font presets: system families and bundled Google Fonts. */
enum class TboxFontFamily(val id: Int, val slug: String) {
    Default(0, "default"),
    SansSerif(1, "sans_serif"),
    Serif(2, "serif"),
    Monospace(3, "monospace"),
    Cabin(5, "cabin"),
    Nunito(6, "nunito"),
    Roboto(7, "roboto"),
    ;

    companion object {
        val all: List<TboxFontFamily> = entries

        fun fromId(id: Int): TboxFontFamily =
            all.firstOrNull { it.id == id } ?: Default

        fun fromSlug(slug: String?): TboxFontFamily? =
            slug?.takeIf { it.isNotBlank() }?.let { s -> all.firstOrNull { it.slug == s } }
    }
}
