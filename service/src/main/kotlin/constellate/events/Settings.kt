package constellate.events

/** What the environment tells the service. It does not start on a missing or unusable value. */
class Settings(environment: Map<String, String>) {
    val port: Int = environment["CONSTELLATE_EVENTS_PORT"]?.toInt() ?: 8080
    val databaseUrl: String = environment.required("CONSTELLATE_EVENTS_DATABASE_URL")
    val databaseUser: String = environment.required("CONSTELLATE_EVENTS_DATABASE_USER")
    val databasePassword: String = environment.required("CONSTELLATE_EVENTS_DATABASE_PASSWORD")

    /** What a calendar address holds, the only thing that guards it. */
    val feedToken: String = environment.required("CONSTELLATE_EVENTS_FEED_TOKEN")

    init {
        // Other characters would not stand in a path as they are, and no address would match.
        require(Regex("[A-Za-z0-9._~-]{32,}").matches(feedToken)) {
            "CONSTELLATE_EVENTS_FEED_TOKEN needs at least 32 letters, digits, '.', '_', '~', '-'."
        }
    }
}

private fun Map<String, String>.required(name: String): String =
    requireNotNull(get(name)) { "$name is not set." }
