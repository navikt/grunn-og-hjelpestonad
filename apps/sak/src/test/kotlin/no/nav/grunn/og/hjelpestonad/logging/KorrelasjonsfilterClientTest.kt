package no.nav.grunn.og.hjelpestonad.logging

import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanContext
import io.opentelemetry.api.trace.TraceFlags
import io.opentelemetry.api.trace.TraceState
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveClient
import no.nav.grunn.og.hjelpestonad.saksbehandler.EntraProxyClient
import no.nav.grunn.og.hjelpestonad.texas.StubTexasClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.net.URI

class KorrelasjonsfilterClientTest {
    private val traceId = "0123456789abcdef0123456789abcdef"

    @Test
    fun `Oppgave mottar trace-ID fra aktiv span via filteret`() {
        val restClientBuilder = RestClient.builder()
        val mockRestServiceServer = MockRestServiceServer.bindTo(restClientBuilder).build()
        val oppgaveClient =
            OppgaveClient(
                texasClient = StubTexasClient(),
                oppgaveUrl = "http://oppgave",
                oppgaveScope = URI.create("api://oppgave/.default"),
                restClientBuilder = restClientBuilder,
            )
        mockRestServiceServer
            .expect(requestTo("http://oppgave/api/v1/oppgaver/123"))
            .andExpect(header("X-Correlation-ID", traceId))
            .andRespond(withSuccess("""{"id":123,"tema":"GRU","oppgavetype":"BEH_SAK"}""", MediaType.APPLICATION_JSON))

        medSporingskontekst {
            assertThat(oppgaveClient.hentOppgaveM2M(123).id).isEqualTo(123L)
        }
        mockRestServiceServer.verify()
    }

    @Test
    fun `Entra-proxy mottar trace-ID fra aktiv span via filteret`() {
        val restClientBuilder = RestClient.builder()
        val mockRestServiceServer = MockRestServiceServer.bindTo(restClientBuilder).build()
        val entraProxyClient =
            EntraProxyClient(
                entraProxyUrl = "http://entra-proxy",
                entraProxyAudience = "api://entra-proxy/.default",
                texasClient = StubTexasClient(),
                restClientBuilder = restClientBuilder,
            )
        mockRestServiceServer
            .expect(requestTo("http://entra-proxy/api/v1/ansatt/Z123456"))
            .andExpect(header("X-Correlation-ID", traceId))
            .andRespond(
                withSuccess(
                    """
                    {
                        "navIdent": "Z123456",
                        "visningNavn": "Test Saksbehandler",
                        "fornavn": "Test",
                        "etternavn": "Saksbehandler",
                        "tIdent": "T123456",
                        "epost": "test@epost.no",
                        "enhet": {"enhetnummer": "1234", "navn": "Testenhet"}
                    }
                    """.trimIndent(),
                    MediaType.APPLICATION_JSON,
                ),
            )

        medSporingskontekst {
            assertThat(entraProxyClient.hentSaksbehandlerInfo("Z123456").navIdent).isEqualTo("Z123456")
        }
        mockRestServiceServer.verify()
    }

    private fun medSporingskontekst(filterkjede: () -> Unit) {
        val spanContext = SpanContext.create(traceId, "0123456789abcdef", TraceFlags.getSampled(), TraceState.getDefault())
        Span.wrap(spanContext).makeCurrent().use {
            Korrelasjonsfilter().doFilter(MockHttpServletRequest(), MockHttpServletResponse()) { _, _ ->
                filterkjede()
            }
        }
    }
}
