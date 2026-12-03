package no.nav.grunn.og.hjelpestonad.migrering

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/migrering")
@Tag(name = "Migrering")
class MigreringController(
    private val migreringValideringService: MigreringValideringService,
) {
    @PostMapping("/valider")
    @PreAuthorize("hasRole('SAKSBEHANDLER')")
    @Operation(
        summary = "Valider person for migrering",
        description =
            "Kontrollerer dødsfall og falsk identitet i PDL uten å opprette person, fagsak eller behandling. " +
                "kanMigreres betyr at de implementerte kontrollene er bestått. Infotrygd kontrolleres ikke ennå, " +
                "og resultatet gir ingen reservasjon eller garanti for senere migrering.",
    )
    fun validerMigrering(
        @RequestBody migreringValideringRequest: MigreringValideringRequest,
    ): ResponseEntity<MigreringValideringResponse> {
        val migreringValideringResponse = migreringValideringService.validerMigrering(migreringValideringRequest.personident)
        return ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(migreringValideringResponse)
    }
}
