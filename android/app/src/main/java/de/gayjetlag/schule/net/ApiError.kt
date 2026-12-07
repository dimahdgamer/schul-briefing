package de.gayjetlag.schule.net

/**
 * Error of an API call, with the German texts of frontend/js/api.js.
 * status 0 = no connection. detail = the server's "detail" text, if it sent one.
 */
class ApiError(
    val status: Int,
    message: String,
    val detail: String? = null,
) : Exception(message) {
    override val message: String get() = super.message ?: ""

    companion object {
        const val NO_CONNECTION = "Keine Verbindung. Angezeigt wird der zuletzt geladene Stand, falls vorhanden."
        const val NOT_LOGGED_IN = "Nicht angemeldet"

        fun offline() = ApiError(0, NO_CONNECTION)

        /** Message for a non-2xx answer (api.js:33-38). */
        fun messageFor(status: Int, detail: String?): String = when {
            !detail.isNullOrEmpty() -> detail
            status == 502 || status == 503 || status == 504 ->
                "Der Server antwortet gerade nicht ($status). Bitte gleich noch einmal versuchen."
            else -> "Fehler $status"
        }
    }
}
