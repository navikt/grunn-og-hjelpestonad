package no.nav.grunn.og.hjelpestonad.behandling.dev

import io.swagger.v3.oas.annotations.responses.ApiResponse
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragSimuleringService
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.context.annotation.Profile
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@Profile("(dev | local-mock) & !prod")
@PreAuthorize("hasRole('SAKSBEHANDLER')")
@RequestMapping("/api/dev/behandling")
class DevFyllUtBehandlingController(
    private val devFyllUtBehandlingService: DevFyllUtBehandlingService,
    private val oppdragSimuleringService: OppdragSimuleringService,
    private val tilgangService: TilgangService,
) {
    @PostMapping("/{behandlingId}/fyll-ut")
    @ApiResponse(responseCode = "204", description = "Behandlingen er fylt ut med standardverdier for dev.")
    fun fyllUtBehandling(
        @PathVariable behandlingId: UUID,
    ): ResponseEntity<Void> {
        tilgangService.validerTilgangTilBehandling(behandlingId)
        devFyllUtBehandlingService.fyllUtBehandling(behandlingId)
        // Kjøres her og ikke i servicen: transaksjonen er committet når fyllUtBehandling returnerer, så kallet mot
        // Oppdrag holder ikke databasetilkobling.
        oppdragSimuleringService.simulerEtterNyTilkjentYtelse(behandlingId)
        return ResponseEntity.noContent().build()
    }
}
