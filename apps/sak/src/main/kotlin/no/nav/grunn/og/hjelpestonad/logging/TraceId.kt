package no.nav.grunn.og.hjelpestonad.logging

import io.opentelemetry.api.trace.Span
import org.slf4j.MDC
import java.util.UUID

private const val MDC_TRACE_ID = "trace_id"

fun gjeldendeTraceId(): String? = MDC.get(MDC_TRACE_ID)

fun <T> kjørMedTraceId(blokk: () -> T): T {
    val traceId =
        Span
            .current()
            .spanContext
            .takeIf { it.isValid }
            ?.traceId
            ?: UUID.randomUUID().toString()

    val tidligereTraceId = MDC.get(MDC_TRACE_ID)
    MDC.put(MDC_TRACE_ID, traceId)
    return try {
        blokk()
    } finally {
        if (tidligereTraceId == null) {
            MDC.remove(MDC_TRACE_ID)
        } else {
            MDC.put(MDC_TRACE_ID, tidligereTraceId)
        }
    }
}
