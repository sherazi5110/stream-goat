package io.github.sherazi5110.cloudstream

/**
 * Avatars you make yourself (Edit profile → Create your own), drawn by DiceBear (dicebear.com, free): an avatar is a
 * short recipe of choices ("dicebear:avataaars?top=bob&mouth=smile…"), kept with the profile so it moves with backups
 * and sync and looks the same on every device; the picture comes from DiceBear's free service and is cached.
 * The same code is in the desktop app.
 */
object AvatarMaker {
    data class Recipe(val style: String, val opts: Map<String, String>)

    /** One choice in the editor: an option and its values, or a colour and its swatches. "" = none. */
    data class Part(val key: String, val label: String, val values: List<String>, val colour: Boolean = false, val names: Map<String, String> = emptyMap())
    data class Tab(val label: String, val parts: List<Part>)

    const val PREFIX = "dicebear:"
    val styles = linkedMapOf("avataaars" to "Classic", "adventurer" to "Playful")

    fun parse(avatar: String): Recipe? {
        val a = avatar.substringBefore('|')
        if (!a.startsWith(PREFIX)) return null
        val style = a.removePrefix(PREFIX).substringBefore('?').takeIf { it in styles } ?: return null
        val opts = a.substringAfter('?', "").split('&').mapNotNull { kv ->
            kv.split('=', limit = 2).takeIf { it.size == 2 && it[0].matches(Regex("[a-zA-Z]+")) && it[1].matches(Regex("[a-zA-Z0-9]*")) }?.let { it[0] to it[1] }
        }.toMap()
        return Recipe(style, opts)
    }

    fun encode(r: Recipe): String = PREFIX + r.style + "?" + r.opts.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }

    /** The picture: DiceBear's PNG for the recipe, transparent (the background colour is drawn by the app). */
    fun url(r: Recipe, size: Int = 256): String {
        val o = r.opts
        val p = LinkedHashMap<String, String>()
        p["size"] = size.toString()
        p["seed"] = "streamgoat"
        o.forEach { (k, v) -> if (v.isNotEmpty()) p[k] = v }
        // "None" for an optional part is its probability set to 0; a chosen one is always shown.
        fun optional(key: String, prob: String) { p[prob] = if (o[key].isNullOrEmpty()) "0" else "100" }
        when (r.style) {
            "avataaars" -> {
                optional("accessories", "accessoriesProbability"); optional("facialHair", "facialHairProbability"); optional("top", "topProbability")
            }
            "adventurer" -> {
                optional("glasses", "glassesProbability"); optional("earrings", "earringsProbability"); optional("features", "featuresProbability")
            }
        }
        return "https://api.dicebear.com/9.x/${r.style}/png?" + p.entries.joinToString("&") { "${it.key}=${it.value}" }
    }

    // ---------- the choices (from DiceBear's own option lists, version 9) ----------

    private val hairColours = listOf("2c1b18", "4a312c", "724133", "a55728", "b58143", "d6b370", "c93305", "f59797", "ecdcbf", "e8e1e1")
    private val clothColours = listOf("262e33", "3c4f5c", "25557c", "5199e4", "65c9ff", "a7ffc4", "ffffb1", "ffafb9", "ff488e", "ff5c5c", "929598", "e6e6e6", "ffffff")

    private fun v(n: Int, prefix: String = "variant") = (1..n).map { "$prefix%02d".format(it) }

    fun tabs(style: String): List<Tab> = when (style) {
        "adventurer" -> listOf(
            Tab("Hair", listOf(
                Part("hair", "Short", v(19, "short")), Part("hair", "Long", v(26, "long")),
                Part("hairColor", "Hair colour", listOf("0e0e0e", "562306", "6a4e35", "796a45", "ac6511", "cb6820", "ab2a18", "b9a05f", "e5d7a3", "afafaf", "3eac2c", "85c2c6", "dba3be", "592454"), colour = true),
            )),
            Tab("Face", listOf(Part("skinColor", "Skin", listOf("f2d3b1", "ecad80", "9e5622", "763900"), colour = true),
                Part("features", "Details", listOf("", "freckles", "blush", "birthmark", "mustache"), names = mapOf("" to "None")))),
            Tab("Expression", listOf(Part("eyes", "Eyes", v(26)), Part("eyebrows", "Eyebrows", v(15)), Part("mouth", "Mouth", v(30)))),
            Tab("Extras", listOf(Part("glasses", "Glasses", listOf("") + v(5), names = mapOf("" to "None")), Part("earrings", "Earrings", listOf("") + v(6), names = mapOf("" to "None")))),
        )
        else -> listOf(
            Tab("Hair", listOf(
                Part("top", "Short", listOf("shortFlat", "shortRound", "shortWaved", "shortCurly", "theCaesar", "theCaesarAndSidePart", "sides", "shavedSides", "frizzle", "shaggy", "shaggyMullet", "dreads01", "dreads02", "")),
                Part("top", "Long", listOf("bob", "bun", "curly", "curvy", "straight01", "straight02", "straightAndStrand", "longButNotTooLong", "miaWallace", "bigHair", "frida", "fro", "froBand", "dreads")),
                Part("top", "Covered", listOf("hat", "winterHat1", "winterHat02", "winterHat03", "winterHat04", "hijab", "turban")),
                Part("hairColor", "Hair colour", hairColours, colour = true),
                Part("hatColor", "Hat colour", clothColours, colour = true),
            )),
            Tab("Face", listOf(
                Part("skinColor", "Skin", listOf("614335", "ae5d29", "d08b5b", "edb98a", "ffdbb4", "fd9841", "f8d25c"), colour = true),
                Part("facialHair", "Facial hair", listOf("", "beardLight", "beardMedium", "beardMajestic", "moustacheFancy", "moustacheMagnum"), names = mapOf("" to "None")),
                Part("facialHairColor", "Facial hair colour", hairColours, colour = true),
            )),
            Tab("Expression", listOf(
                Part("eyes", "Eyes", listOf("default", "happy", "wink", "winkWacky", "squint", "side", "closed", "surprised", "hearts", "eyeRoll", "xDizzy", "cry")),
                Part("eyebrows", "Eyebrows", listOf("defaultNatural", "default", "raisedExcitedNatural", "raisedExcited", "flatNatural", "upDownNatural", "upDown", "sadConcernedNatural", "frownNatural", "angryNatural", "angry", "unibrowNatural")),
                Part("mouth", "Mouth", listOf("smile", "default", "twinkle", "tongue", "serious", "eating", "concerned", "disbelief", "grimace", "sad", "screamOpen")),
            )),
            Tab("Extras", listOf(
                Part("accessories", "Glasses", listOf("", "round", "prescription01", "prescription02", "wayfarers", "sunglasses", "kurt", "eyepatch"), names = mapOf("" to "None")),
                Part("accessoriesColor", "Glasses colour", clothColours, colour = true),
            )),
            Tab("Clothes", listOf(
                Part("clothing", "Clothes", listOf("hoodie", "blazerAndShirt", "blazerAndSweater", "collarAndSweater", "shirtCrewNeck", "shirtScoopNeck", "shirtVNeck", "overall", "graphicShirt")),
                Part("clothingGraphic", "T-shirt print", listOf("bat", "bear", "cumbia", "deer", "diamond", "hola", "pizza", "resist", "skull", "skullOutline")),
                Part("clothesColor", "Clothes colour", clothColours, colour = true),
            )),
        )
    }

    /** Starting looks: they only pick hair and facial hair to begin with; everything stays open to everyone. */
    fun start(style: String, look: String): Recipe = when (style) {
        "adventurer" -> Recipe(style, mapOf("hair" to if (look == "woman") "long03" else if (look == "man") "short05" else "short15",
            "hairColor" to "562306", "skinColor" to "ecad80", "eyes" to "variant01", "eyebrows" to "variant01", "mouth" to "variant01",
            "glasses" to "", "earrings" to if (look == "woman") "variant01" else "", "features" to ""))
        else -> Recipe(style, mapOf("top" to when (look) { "woman" -> "longButNotTooLong"; "man" -> "shortFlat"; else -> "shortCurly" },
            "hairColor" to "2c1b18", "skinColor" to "edb98a", "facialHair" to if (look == "man") "beardLight" else "", "facialHairColor" to "2c1b18",
            "eyes" to "happy", "eyebrows" to "defaultNatural", "mouth" to "smile", "accessories" to "", "accessoriesColor" to "262e33",
            "clothing" to "hoodie", "clothesColor" to "5199e4", "clothingGraphic" to "bear", "hatColor" to "262e33"))
    }

    /** Surprise me: a random choice for every part (keeping the style). */
    fun surprise(style: String): Recipe {
        val o = HashMap<String, String>()
        tabs(style).flatMap { it.parts }.groupBy { it.key }.forEach { (k, parts) -> o[k] = parts.flatMap { it.values }.random() }
        if (style == "avataaars") { o["accessories"] = listOf("", "", "", "round", "sunglasses", "wayfarers").random(); o["facialHair"] = listOf("", "", "beardLight", "beardMedium").random() }
        return Recipe(style, o)
    }

    /** A readable name for an option value ("winterHat02" → "Winter hat 2", "variant07" → "7"). */
    fun nameOf(part: Part, value: String): String = part.names[value] ?: value.replace(Regex("^variant0?"), "")
        .replace(Regex("([a-z])([A-Z0-9])"), "$1 $2").replace(Regex(" 0(\\d)"), " $1").lowercase().replaceFirstChar { it.uppercase() }
}
