package no.nav.grunn.og.hjelpestonad.behandling.årsak

import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.util.UUID
import kotlin.jvm.JvmName

data class ÅrsakBehandlingRequest(
    val kravdato: LocalDate,
    @get:JvmName("getÅrsak")
    val årsak: Årsak,
    val beskrivelse: String = "",
)

@RestController
@PreAuthorize("hasRole('SAKSBEHANDLER')")
@RequestMapping("/api/arsak")
class ÅrsakBehandlingController(
    private val årsakBehandlingService: ÅrsakBehandlingService,
    private val tilgangService: TilgangService,
) {
    @GetMapping("/{behandlingId}")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER') or hasRole('LESETILGANG')")
    fun hentÅrsakBehandling(
        @PathVariable behandlingId: UUID,
    ): ResponseEntity<ÅrsakBehandlingResponse> {
        tilgangService.validerTilgangTilBehandling(behandlingId)
        val årsak = årsakBehandlingService.hentÅrsakBehandling(behandlingId)

        return if (årsak == null) {
            ResponseEntity.noContent().build()
        } else {
            ResponseEntity.ok(årsak.tilResponse())
        }
    }

    @PostMapping("/{behandlingId}")
    fun lagreÅrsakBehandling(
        @PathVariable behandlingId: UUID,
        @RequestBody årsakBehandlingRequest: ÅrsakBehandlingRequest,
    ): ResponseEntity<ÅrsakBehandlingResponse> {
        tilgangService.validerTilgangTilBehandling(behandlingId)
        årsakBehandlingService.validerKanSettesAvSaksbehandler(behandlingId, årsakBehandlingRequest.årsak)
        val årsak = årsakBehandlingService.lagreÅrsakForBehandling(behandlingId, årsakBehandlingRequest)
        return ResponseEntity.ok(årsak.tilResponse())
    }
}
