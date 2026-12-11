package no.nav.grunn.og.hjelpestonad.migrering

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.grunn.og.hjelpestonad.fagsak.validerErPersonident
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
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
    private val startMigreringService: StartMigreringService,
    private val tilgangService: TilgangService,
) {
    @PostMapping
    @PreAuthorize("hasRole('SAKSBEHANDLER')")
    @Operation(
        summary = "Start migrering av person",
        description = "Validerer personen og lagrer resultatet. Godkjent validering oppretter en task som ikke gjennomfører migreringen ennå.",
    )
    fun startMigrering(
        @RequestBody migreringValideringRequest: MigreringValideringRequest,
    ): ResponseEntity<MigreringResponse> {
        validerErPersonident(migreringValideringRequest.personident)
        tilgangService.validerTilgangTilPerson(migreringValideringRequest.personident)
        val opprettMigreringResultat = startMigreringService.start(migreringValideringRequest.personident)
        return ResponseEntity
            .status(if (opprettMigreringResultat.opprettet) HttpStatus.CREATED else HttpStatus.OK)
            .cacheControl(CacheControl.noStore())
            .body(MigreringResponse(opprettMigreringResultat.migrering))
    }

    @PostMapping("/valider")
    @PreAuthorize("hasRole('SAKSBEHANDLER')")
    @Operation(
        summary = "Valider person for migrering",
        description =
            "Kontrollerer dødsfall og falsk identitet i PDL og stønadene i Infotrygd, uten å opprette person, fagsak " +
                "eller behandling. Personen må ha nøyaktig ett grunnstønadsvedtak, som er et løpende førstegangsvedtak, " +
                "og ingen løpende hjelpestønad. PDL-kontrollen er slått av i dev. kanMigreres betyr at de implementerte " +
                "kontrollene er bestått, og resultatet gir ingen reservasjon eller garanti for senere migrering.",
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
