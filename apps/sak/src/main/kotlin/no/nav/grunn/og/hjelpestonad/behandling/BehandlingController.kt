package no.nav.grunn.og.hjelpestonad.behandling

import no.nav.grunn.og.hjelpestonad.behandling.henleggBehandling.HenleggBehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.oppretteBehandling.OpprettBehandlingService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class OpprettRequest(
    val fagsakId: UUID,
)

data class HenleggRequest(
    val behandlingId: UUID,
)

data class OpprettBehandlingResponse(
    val behandlingId: UUID,
)

@RestController
@PreAuthorize("hasRole('SAKSBEHANDLER')")
@RequestMapping(path = ["/api/behandling"])
class BehandlingController(
    private val behandlingService: BehandlingService,
    private val opprettBehandlingService: OpprettBehandlingService,
    private val henleggBehandlingService: HenleggBehandlingService,
    private val endringshistorikkService: EndringshistorikkService,
    private val tilgangService: TilgangService,
) {
    @PostMapping("/opprett")
    fun opprettBehandling(
        @RequestBody opprettRequest: OpprettRequest,
    ): ResponseEntity<OpprettBehandlingResponse> {
        tilgangService.validerTilgangTilFagsak(opprettRequest.fagsakId)
        val behandling = opprettBehandlingService.opprettBehandling(opprettRequest.fagsakId)

        return ResponseEntity.ok(OpprettBehandlingResponse(behandlingId = behandling.id))
    }

    @PostMapping("/henlegg")
    fun henleggBehandling(
        @RequestBody henleggRequest: HenleggRequest,
    ): ResponseEntity<Void> {
        tilgangService.validerTilgangTilBehandling(henleggRequest.behandlingId)
        henleggBehandlingService.henleggBehandling(behandlingId = henleggRequest.behandlingId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/fagsak/{fagsakId}")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER') or hasRole('LESETILGANG')")
    fun hentBehandlinger(
        @PathVariable fagsakId: UUID,
    ): ResponseEntity<List<BehandlingResponse>> {
        tilgangService.validerTilgangTilFagsak(fagsakId)

        val behandlinger = behandlingService.hentBehandlingerFraFagsak(fagsakId)
        return ResponseEntity.ok(
            behandlinger.map {
                val sisteEndring = endringshistorikkService.hentSisteEndring(it.id)
                it.tilResponse(sisteEndring)
            },
        )
    }

    @GetMapping("/{behandlingId}")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER') or hasRole('LESETILGANG')")
    fun hentBehandling(
        @PathVariable behandlingId: UUID,
    ): ResponseEntity<BehandlingResponse> {
        tilgangService.validerTilgangTilBehandling(behandlingId)

        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        val sisteEndring = endringshistorikkService.hentSisteEndring(behandling.id)
        return ResponseEntity.ok(behandling.tilResponse(sisteEndring))
    }
}
