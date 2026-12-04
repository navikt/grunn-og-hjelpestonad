package no.nav.grunn.og.hjelpestonad.logging

import efterlatte.prosessering.Sporing
import io.opentelemetry.api.trace.Span
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

@Component
class Korrelasjonsfilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val korrelasjonsId =
            Span
                .current()
                .spanContext
                .takeIf { it.isValid }
                ?.traceId
                ?: UUID.randomUUID().toString()

        Sporing.kjorMedTraceId(korrelasjonsId) {
            filterChain.doFilter(request, response)
        }
    }
}
