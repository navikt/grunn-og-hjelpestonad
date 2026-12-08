package no.nav.grunn.og.hjelpestonad.logging

import efterlatte.prosessering.Sporing
import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanContext
import io.opentelemetry.api.trace.TraceFlags
import io.opentelemetry.api.trace.TraceState
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.MDC
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.util.UUID

class KorrelasjonsfilterTest {
    private val korrelasjonsfilter = Korrelasjonsfilter()
    private var opprinneligMdc: Map<String, String>? = null

    @BeforeEach
    fun klargjorMdc() {
        opprinneligMdc = MDC.getCopyOfContextMap()
        MDC.clear()
    }

    @AfterEach
    fun gjenopprettMdc() {
        val opprinneligKontekst = opprinneligMdc
        if (opprinneligKontekst == null) {
            MDC.clear()
        } else {
            MDC.setContextMap(opprinneligKontekst)
        }
    }

    @Test
    fun `oppretter korrelasjons-ID uten aktiv span`() {
        filtrer {
            val korrelasjonsId = requireNotNull(Sporing.gjeldendeTraceId())
            assertThat(UUID.fromString(korrelasjonsId).toString()).isEqualTo(korrelasjonsId)
            assertThat(MDC.get("callId")).isNull()
        }

        assertThat(MDC.get("trace_id")).isNull()
        assertThat(MDC.get("callId")).isNull()
    }

    @Test
    fun `henter trace-ID fra aktiv span selv om trådens MDC er tom`() {
        val traceId = "0123456789abcdef0123456789abcdef"
        assertThat(MDC.get("trace_id")).isNull()
        MDC.put("annenKontekst", "beholdes")

        medAktivSpan(traceId) {
            filtrer {
                assertThat(Sporing.gjeldendeTraceId()).isEqualTo(traceId)
                assertThat(Span.current().spanContext.traceId).isEqualTo(traceId)
                assertThat(MDC.get("callId")).isNull()
                assertThat(MDC.get("annenKontekst")).isEqualTo("beholdes")
            }
            assertThat(Span.current().spanContext.traceId).isEqualTo(traceId)
        }

        assertThat(MDC.get("trace_id")).isNull()
        assertThat(MDC.get("callId")).isNull()
        assertThat(MDC.get("annenKontekst")).isEqualTo("beholdes")
    }

    @Test
    fun `gjenbruker trace-ID fra en gyldig span selv om den ikke samples`() {
        val traceId = "0123456789abcdef0123456789abcdef"

        medAktivSpan(traceId, traceFlags = TraceFlags.getDefault()) {
            filtrer {
                assertThat(Sporing.gjeldendeTraceId()).isEqualTo(traceId)
            }
        }
    }

    @Test
    fun `aktiv span har forrang over gamle MDC-verdier som gjenopprettes etterpå`() {
        val traceId = "0123456789abcdef0123456789abcdef"
        MDC.put("trace_id", "eksisterende-trace-id")
        MDC.put("callId", "eksisterende-call-id")

        medAktivSpan(traceId) {
            filtrer {
                assertThat(Sporing.gjeldendeTraceId()).isEqualTo(traceId)
                assertThat(MDC.get("callId")).isEqualTo("eksisterende-call-id")
            }
        }

        assertThat(MDC.get("trace_id")).isEqualTo("eksisterende-trace-id")
        assertThat(MDC.get("callId")).isEqualTo("eksisterende-call-id")
    }

    @Test
    fun `ugyldig span gir ny korrelasjons-ID i stedet for gamle MDC-verdier`() {
        MDC.put("trace_id", "eksisterende-trace-id")
        MDC.put("callId", "eksisterende-call-id")

        Span.getInvalid().makeCurrent().use {
            filtrer {
                val korrelasjonsId = requireNotNull(Sporing.gjeldendeTraceId())
                assertThat(UUID.fromString(korrelasjonsId).toString()).isEqualTo(korrelasjonsId)
                assertThat(MDC.get("callId")).isEqualTo("eksisterende-call-id")
            }
        }

        assertThat(MDC.get("trace_id")).isEqualTo("eksisterende-trace-id")
        assertThat(MDC.get("callId")).isEqualTo("eksisterende-call-id")
    }

    @Test
    fun `gjenoppretter konteksten og videreformidler feil fra filterkjeden`() {
        MDC.put("annenKontekst", "beholdes")
        val opprinneligException = IllegalStateException("Feil i filterkjeden")

        val kastetException =
            assertThrows<IllegalStateException> {
                medAktivSpan("0123456789abcdef0123456789abcdef") {
                    filtrer { throw opprinneligException }
                }
            }

        assertThat(kastetException).isSameAs(opprinneligException)
        assertThat(MDC.getCopyOfContextMap()).containsExactlyEntriesOf(mapOf("annenKontekst" to "beholdes"))
    }

    @Test
    fun `separate forespørsler får forskjellige korrelasjons-ID-er`() {
        val korrelasjonsIder = mutableListOf<String>()
        repeat(2) {
            filtrer { korrelasjonsIder.add(requireNotNull(Sporing.gjeldendeTraceId())) }
        }

        assertThat(korrelasjonsIder).hasSize(2).doesNotHaveDuplicates()
    }

    private fun filtrer(filterkjede: () -> Unit) {
        korrelasjonsfilter.doFilter(MockHttpServletRequest(), MockHttpServletResponse()) { _, _ ->
            filterkjede()
        }
    }

    private fun medAktivSpan(
        traceId: String,
        traceFlags: TraceFlags = TraceFlags.getSampled(),
        filterkjede: () -> Unit,
    ) {
        val spanContext = SpanContext.create(traceId, "0123456789abcdef", traceFlags, TraceState.getDefault())
        Span.wrap(spanContext).makeCurrent().use {
            filterkjede()
        }
    }
}
