package no.nav.grunn.og.hjelpestonad.oppgave

import no.nav.grunn.og.hjelpestonad.oppgave.dto.AnsvarligSaksbehandlerResponse
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class HentAnsvarligSaksbehandlerRequest(
    val behandlingId: UUID,
)

data class FordelOppgaveRequest(
    val behandlingId: UUID,
    val saksbehandler: String,
)

@RestController
@PreAuthorize("hasRole('SAKSBEHANDLER')")
@RequestMapping(path = ["/api/oppgave"])
class OppgaveController(
    private val ansvarligSaksbehandlerService: AnsvarligSaksbehandlerService,
    private val oppgaveService: OppgaveService,
    private val tilgangService: TilgangService,
) {
    @PostMapping("/ansvarlig-saksbehandler")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER') or hasRole('LESETILGANG')")
    fun hentAnsvarligSaksbehandler(
        @RequestBody request: HentAnsvarligSaksbehandlerRequest,
    ): ResponseEntity<AnsvarligSaksbehandlerResponse> {
        tilgangService.validerTilgangTilBehandling(request.behandlingId)
        val ansvarligSaksbehandler = ansvarligSaksbehandlerService.hentAnsvarligSaksbehandler(request.behandlingId)
        return ResponseEntity.ok(ansvarligSaksbehandler)
    }

    @PostMapping("/fordel")
    fun fordelOppgave(
        @RequestBody request: FordelOppgaveRequest,
    ): ResponseEntity<Long> {
        tilgangService.validerTilgangTilBehandling(request.behandlingId)
        val oppgaveId =
            oppgaveService.fordelOppgave(
                behandlingId = request.behandlingId,
                saksbehandler = request.saksbehandler,
            )
        return ResponseEntity.ok(oppgaveId)
    }
}
