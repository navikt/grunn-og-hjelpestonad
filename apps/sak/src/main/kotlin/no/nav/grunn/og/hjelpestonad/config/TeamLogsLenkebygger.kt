package no.nav.grunn.og.hjelpestonad.config

import java.net.URLEncoder
import kotlin.text.Charsets.UTF_8

/**
 * Lager lenke til Team Logs i Google Cloud Console, filtrert på appens container og én trace-ID.
 *
 * Gir `null` når appnavn eller GCP-prosjekt mangler, for eksempel lokalt og i tester, eller når
 * trace-ID-en ikke er en W3C trace-ID. Da står meldingen uten lenke i stedet for med en lenke som
 * ikke finner noe.
 */
class TeamLogsLenkebygger(
    private val appnavn: String,
    private val gcpProsjekt: String,
) {
    fun lagLenkeMedTraceId(traceId: String?): String? {
        if (appnavn.isBlank() || gcpProsjekt.isBlank() || traceId == null || !GYLDIG_TRACE_ID.matches(traceId)) {
            return null
        }
        val loggspørring = "resource.labels.container_name=\"$appnavn\"\njsonPayload.trace_id=\"$traceId\""
        return "https://console.cloud.google.com/logs/query" +
            ";query=${URLEncoder.encode(loggspørring, UTF_8)}" +
            ";duration=$SØKEPERIODE" +
            "?project=${URLEncoder.encode(gcpProsjekt, UTF_8)}"
    }

    private companion object {
        private val GYLDIG_TRACE_ID = Regex("^[0-9a-f]{32}$")
        private const val SØKEPERIODE = "P30D"
    }
}
