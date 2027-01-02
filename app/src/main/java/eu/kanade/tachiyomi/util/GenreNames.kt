package eu.kanade.tachiyomi.util

/**
 * Same genre, different spelling across sources.
 * First name is English, second is Indonesian, the rest are other spellings.
 * Add a line here to support more genres.
 */
private val GENRES = listOf(
    listOf("Action", "Aksi"),
    listOf("Adventure", "Petualangan"),
    listOf("Comedy", "Komedi"),
    listOf("Drama"),
    listOf("Fantasy", "Fantasi"),
    listOf("Romance", "Romantis", "Percintaan", "Romansa"),
    listOf("Horror", "Horor"),
    listOf("Mystery", "Misteri"),
    listOf("Thriller", "Menegangkan"),
    listOf("Slice of Life", "Kehidupan Sehari-hari", "Sepotong Kehidupan", "Slice of life"),
    listOf("School Life", "Kehidupan Sekolah"),
    listOf("School", "Sekolah"),
    listOf("Supernatural", "Supranatural"),
    listOf("Martial Arts", "Seni Bela Diri", "Bela Diri", "Martial Art"),
    listOf("Historical", "Sejarah", "Kerajaan", "History"),
    listOf("Sports", "Olahraga", "Sport"),
    listOf("Psychological", "Psikologis"),
    listOf("Tragedy", "Tragedi"),
    listOf("Magic", "Sihir"),
    listOf("Reincarnation", "Reinkarnasi"),
    listOf("Regression", "Regresi"),
    listOf("Sci-Fi", "Fiksi Ilmiah", "Sci-fi", "Science Fiction"),
    listOf("Superhero", "Pahlawan Super", "Super Hero"),
    listOf("Crime", "Kejahatan", "Kriminal"),
    listOf("War", "Perang"),
    listOf("Survival", "Bertahan Hidup"),
    listOf("Family", "Keluarga"),
    listOf("Cooking", "Memasak"),
)

private val BY_NAME = GENRES.flatMap { group -> group.map { it.lowercase() to group } }.toMap()

/** The genre written in the app language, or unchanged if it is not in the list. */
fun localizedGenre(name: String, language: String): String {
    val group = BY_NAME[name.trim().lowercase()] ?: return name
    return when (language) {
        "in", "id" -> group.getOrElse(1) { group.first() }
        "en" -> group.first()
        else -> name
    }
}

/** Whether two genre names mean the same thing. */
fun isSameGenre(first: String, second: String): Boolean {
    val a = first.trim()
    val b = second.trim()
    if (a.equals(b, ignoreCase = true)) return true
    val group = BY_NAME[a.lowercase()] ?: return false
    return group.any { it.equals(b, ignoreCase = true) }
}
