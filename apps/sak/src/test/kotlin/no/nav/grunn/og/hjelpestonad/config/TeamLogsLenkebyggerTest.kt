package no.nav.grunn.og.hjelpestonad.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TeamLogsLenkebyggerTest {
    private val teamLogsLenkebygger = TeamLogsLenkebygger(appnavn = "grunn-og-hjelpestonad", gcpProsjekt = "grunn-og-hjelp-dev-bda6")

    @Test
    fun `lenker til team logs filtrert på container og trace-ID`() {
        val lenkeTilTeamLogs = teamLogsLenkebygger.lagLenkeMedTraceId("c3a78dd65cf52cfa23da3153b151debc")

        assertThat(lenkeTilTeamLogs).isEqualTo(
            "https://console.cloud.google.com/logs/query" +
                ";query=resource.labels.container_name%3D%22grunn-og-hjelpestonad%22" +
                "%0AjsonPayload.trace_id%3D%22c3a78dd65cf52cfa23da3153b151debc%22" +
                ";duration=P30D" +
                "?project=grunn-og-hjelp-dev-bda6",
        )
    }

    @Test
    fun `gir ingen lenke uten trace-ID`() {
        assertThat(teamLogsLenkebygger.lagLenkeMedTraceId(null)).isNull()
    }

    @Test
    fun `gir ingen lenke når trace-ID ikke er en W3C trace-ID`() {
        assertThat(teamLogsLenkebygger.lagLenkeMedTraceId("c3a78dd65cf52cfa")).isNull()
        assertThat(teamLogsLenkebygger.lagLenkeMedTraceId("C3A78DD65CF52CFA23DA3153B151DEBC")).isNull()
        assertThat(teamLogsLenkebygger.lagLenkeMedTraceId("c3a78dd65cf52cfa23da3153b151debc\" OR \"")).isNull()
    }

    @Test
    fun `gir ingen lenke når appnavn eller GCP-prosjekt mangler`() {
        val traceId = "c3a78dd65cf52cfa23da3153b151debc"

        assertThat(TeamLogsLenkebygger(appnavn = "", gcpProsjekt = "grunn-og-hjelp-dev-bda6").lagLenkeMedTraceId(traceId)).isNull()
        assertThat(TeamLogsLenkebygger(appnavn = "grunn-og-hjelpestonad", gcpProsjekt = "").lagLenkeMedTraceId(traceId)).isNull()
    }
}
