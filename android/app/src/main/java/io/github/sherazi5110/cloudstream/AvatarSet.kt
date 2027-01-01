// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

/**
 * Profile pictures: a person ("person:p07") in front of nothing, a colour or a pattern ("person:p07|#ff3366",
 * "person:p07|pattern:kente"). The same pictures and names are in the desktop app, so a profile looks the same in both.
 * Pictures of older versions (drawn avatars, goats) become one of these people, always the same one.
 */
object AvatarSet {
    val people: List<String> = (1..70).map { "person:p%02d".format(java.util.Locale.ROOT, it) }
    /** Each pattern's file and its name. */
    val patterns: Map<String, String> = linkedMapOf("ajrak" to "Ajrak", "mosaic" to "Mosaic", "patchwork" to "Patchwork", "batik" to "Batik", "brocade" to "Brocade",
        "dots" to "Dot painting", "kente" to "Kente", "paisley" to "Paisley", "knot" to "Celtic knot", "birds" to "Birds and flowers", "waves" to "Waves", "beads" to "Beads",
        "andes" to "Andes", "tartan" to "Tartan", "tiles" to "Tiles", "clouds" to "Clouds", "southwest" to "Diamonds", "bandhani" to "Bandhani", "nordic" to "Nordic", "tulips" to "Tulips")

    fun personOf(avatar: String): String = avatar.substringBefore('|').let { a -> if (a in people) a else people[Math.floorMod(a.hashCode(), people.size)] }

    /** The colour behind the person; null for none or a pattern. */
    fun colourOf(avatar: String): String? = backOf(avatar)?.takeIf { it.startsWith("#") }
    fun patternOf(avatar: String): String? = backOf(avatar)?.removePrefix("pattern:")?.takeIf { it in patterns }
    /** What is behind the person: "#rrggbb", "pattern:name" or null. */
    fun backOf(avatar: String): String? = avatar.substringAfter('|', "").takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) || it.removePrefix("pattern:").let { p -> it != p && p in patterns } }
    fun withBack(avatar: String, back: String?): String = avatar.substringBefore('|') + (back?.let { "|$it" } ?: "")

    /** For a new profile: anyone, in front of a pattern or a colour. */
    fun random(colours: List<String>): String = withBack(people.random(), if (kotlin.random.Random.nextBoolean()) "pattern:" + patterns.keys.random() else colours.random())
}
