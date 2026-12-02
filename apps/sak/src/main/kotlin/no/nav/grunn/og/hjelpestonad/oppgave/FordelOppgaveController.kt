package no.nav.grunn.og.hjelpestonad.oppgave

import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.context.annotation.Profile
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class FordelOppgaveRequest(
    val behandlingId: UUID,
    val saksbehandler: String,
)

@RestController
@Profile("(dev | local-mock) & !prod")
@RequestMapping(path = ["/api/oppgave"])
class FordelOppgaveController(
    private val oppgaveService: OppgaveService,
    private val tilgangService: TilgangService,
) {
    @PostMapping("/fordel")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER')")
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
