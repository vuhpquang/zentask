package com.vuhpquang.zentask.appearance

import kotlin.math.pow

/**
 * One colour theme for one appearance (light or dark), the same on every platform. Colours are `#RRGGBB`.
 * Designed in the revamp canvas (2026-12-19, page "Colour palettes"): every option pulls the white down a step,
 * darkens text and lines and uses a deeper, less saturated accent than round 4, so long sessions don't glare.
 * Ids are stored in each device's settings: add palettes, never rename an id.
 */
data class ThemePalette(
    val id: String,
    val name: String,
    val isDark: Boolean,
    /** Window background. */
    val window: String,
    /** Cards and the detail column. */
    val card: String,
    /** Rail and sidebar. */
    val sidebar: String,
    /** Hover, chips, empty day dots and other quiet fills on a card. */
    val chip: String,
    /** Card edges and dividers. */
    val line: String,
    val text: String,
    /** Secondary text and captions. */
    val secondary: String,
    /** Rail icons and labels that aren't selected. */
    val rail: String,
    /** Placeholder text and decorative marks (≥ 3:1 on cards in the new palettes). */
    val faint: String,
    val accent: String,
    /** Accent-coloured text on [selected] (the selected rail item and tab). */
    val accentInk: String,
    /** The selected rail item / tab pill. */
    val selected: String,
    /** A selected row inside a card. */
    val selectedRow: String,
    /** Text and icons on the accent (add buttons). */
    val onAccent: String,
    val high: String,
    val medium: String,
    val low: String,
    val done: String,
    val overdue: String,
)

object ThemePalettes {
    const val DEFAULT_LIGHT = "graphite"
    const val DEFAULT_DARK = "dim"
    /** Round 4, ZenTask's look before the palettes: kept as "Classic" so nothing that was chosen disappears. */
    const val CLASSIC = "classic"

    val graphite = ThemePalette(
        id = "graphite", name = "Graphite", isDark = false,
        window = "#E9E9EE", card = "#FBFBFC", sidebar = "#E0E0E7", chip = "#DEDEE5", line = "#CFCFD9", text = "#121219",
        secondary = "#3D3F50", rail = "#3A3C4C", faint = "#8A8C9F", accent = "#4044BE", accentInk = "#2B2E86",
        selected = "#D9DAF4", selectedRow = "#E8E8F7", onAccent = "#FFFFFF",
        high = "#C8403C", medium = "#CF7C31", low = "#3D70C6", done = "#2D875E", overdue = "#982E31",
    )
    val slate = ThemePalette(
        id = "slate", name = "Slate", isDark = false,
        window = "#E6EAF0", card = "#F9FAFC", sidebar = "#DCE2EA", chip = "#D9DFE8", line = "#C7D0DB", text = "#0F1724",
        secondary = "#394558", rail = "#354154", faint = "#8492A5", accent = "#2D62C8", accentInk = "#1C3E84",
        selected = "#D4E0F6", selectedRow = "#E4ECF9", onAccent = "#FFFFFF",
        high = "#C7423F", medium = "#CC7B32", low = "#3A72C4", done = "#2A875C", overdue = "#992F32",
    )
    val warmPaper = ThemePalette(
        id = "warm", name = "Warm paper", isDark = false,
        window = "#ECE8E1", card = "#FBF9F5", sidebar = "#E3DED5", chip = "#E0DAD0", line = "#D0C8BB", text = "#1C1A16",
        secondary = "#4A443B", rail = "#454037", faint = "#978F82", accent = "#4747B0", accentInk = "#2E2E7C",
        selected = "#DEDBEF", selectedRow = "#EBE8F3", onAccent = "#FFFFFF",
        high = "#BF443B", medium = "#C6782C", low = "#4370B9", done = "#36845A", overdue = "#93322B",
    )
    val sage = ThemePalette(
        id = "sage", name = "Sage", isDark = false,
        window = "#E8EDEA", card = "#FAFBFA", sidebar = "#DEE5E1", chip = "#DBE2DE", line = "#C6D1CA", text = "#101915",
        secondary = "#3A4842", rail = "#36443E", faint = "#87958E", accent = "#1E7A6C", accentInk = "#124F46",
        selected = "#D1E7E1", selectedRow = "#E2F0EC", onAccent = "#FFFFFF",
        high = "#C3433E", medium = "#CA7A30", low = "#4271BF", done = "#2C8757", overdue = "#96322D",
    )
    val plum = ThemePalette(
        id = "plum", name = "Plum", isDark = false,
        window = "#ECE7EA", card = "#FBF9FA", sidebar = "#E3DCE0", chip = "#E0D9DD", line = "#D0C6CC", text = "#1B1519",
        secondary = "#4A3F46", rail = "#463B42", faint = "#968A93", accent = "#8A3D78", accentInk = "#5E2752",
        selected = "#EDDCE8", selectedRow = "#F3E9F0", onAccent = "#FFFFFF",
        high = "#C2423D", medium = "#C9792F", low = "#4370BA", done = "#2F8559", overdue = "#952F2B",
    )
    val dim = ThemePalette(
        id = "dim", name = "Dim", isDark = true,
        window = "#1B1C22", card = "#24262E", sidebar = "#17181D", chip = "#2B2D37", line = "#353744", text = "#E7E8EF",
        secondary = "#B0B3C3", rail = "#AEB1C1", faint = "#74778B", accent = "#8D91F2", accentInk = "#BBBDFA",
        selected = "#33355E", selectedRow = "#2A2C4A", onAccent = "#17181D",
        high = "#EF706B", medium = "#EFA35D", low = "#79A5EF", done = "#5BC394", overdue = "#F28984",
    )
    val ocean = ThemePalette(
        id = "ocean", name = "Ocean", isDark = true,
        window = "#141D2A", card = "#1C2737", sidebar = "#101823", chip = "#233042", line = "#2E3C51", text = "#E4EBF5",
        secondary = "#A9B6C9", rail = "#A6B3C6", faint = "#6B798F", accent = "#5FB0F0", accentInk = "#A6D4F8",
        selected = "#1F3E5C", selectedRow = "#1B3249", onAccent = "#0F1722",
        high = "#F0716C", medium = "#EFA35D", low = "#76A2EC", done = "#57C292", overdue = "#F38A85",
    )
    val mocha = ThemePalette(
        id = "mocha", name = "Mocha", isDark = true,
        window = "#201C1A", card = "#2A2522", sidebar = "#1B1816", chip = "#332D29", line = "#403935", text = "#EEE7E1",
        secondary = "#BCB1A8", rail = "#B9AEA5", faint = "#7D7268", accent = "#E3967C", accentInk = "#F2C3B2",
        selected = "#4A332B", selectedRow = "#3A2C26", onAccent = "#1B1816",
        high = "#EE6F69", medium = "#E8AA5E", low = "#7EA4E6", done = "#62C08F", overdue = "#F18882",
    )

    /** Round 4 (light). */
    val classicLight = ThemePalette(
        id = CLASSIC, name = "Classic", isDark = false,
        window = "#F3F3F8", card = "#FFFFFF", sidebar = "#EBEBF2", chip = "#EBEBF2", line = "#DEDEE8", text = "#1D1D29",
        secondary = "#4F5163", rail = "#4A4C5E", faint = "#A4A6B8", accent = "#5357D6", accentInk = "#33378F",
        selected = "#E3E4F8", selectedRow = "#EFEFFB", onAccent = "#FFFFFF",
        high = "#D9534F", medium = "#CC8530", low = "#4F86D6", done = "#3E9D73", overdue = "#A93D40",
    )
    /** Round 4 (dark). */
    val classicDark = ThemePalette(
        id = CLASSIC, name = "Classic", isDark = true,
        window = "#121218", card = "#1F1F26", sidebar = "#17171D", chip = "#2C2C36", line = "#34343F", text = "#E6E6EE",
        secondary = "#A9AABB", rail = "#B4B5C6", faint = "#6E6F80", accent = "#8F92EE", accentInk = "#C9CAF7",
        selected = "#2B2D52", selectedRow = "#2A2B45", onAccent = "#FFFFFF",
        high = "#F07A76", medium = "#E8A65A", low = "#7DA8EE", done = "#4FB386", overdue = "#E8888A",
    )

    /** The light looks, in the order Settings shows them (Classic last). */
    val light: List<ThemePalette> = listOf(graphite, slate, warmPaper, sage, plum, classicLight)
    /** The dark looks, in the order Settings shows them (Classic last). */
    val dark: List<ThemePalette> = listOf(dim, ocean, mocha, classicDark)

    /** The light look with this id; unknown or a dark id → Graphite. */
    fun light(id: String?): ThemePalette = light.firstOrNull { it.id == id } ?: graphite

    /** The dark look with this id; unknown or a light id → Dim. */
    fun dark(id: String?): ThemePalette = dark.firstOrNull { it.id == id } ?: dim

    /** WCAG contrast ratio of two `#RRGGBB` colours (1…21). */
    fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    fun luminance(hex: String): Double {
        val v = hex.removePrefix("#").toLong(16)
        fun channel(shift: Int): Double {
            val c = ((v shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
