package no.nav.grunn.og.hjelpestonad.migrering

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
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
    private val migreringService: MigreringService,
    private val tilgangService: TilgangService,
) {
    @PostMapping
    @PreAuthorize("hasRole('SAKSBEHANDLER')")
    @Operation(
        summary = "Start migrering av person",
        description = "Validerer personen og lagrer resultatet. Godkjent validering oppretter en task som ikke gjennomfører migreringen ennå.",
    )
    fun startAsyncMigrering(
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

    @PostMapping("/manuell")
    @ApiResponse(responseCode = "201", description = "Migreringsbehandlingen er opprettet.")
    @PreAuthorize("hasRole('SAKSBEHANDLER')")
    @Operation(
        summary = "Opprett migreringsbehandling fra manuelt grunnlag",
        description =
            "Oppretter en migreringsbehandling og fyller ut stegene med grunnlaget som er sendt inn. " +
                "Med fullt grunnlag og utbetaling neste måned iverksettes behandlingen mot Oppdrag uten simulering, " +
                "totrinnskontroll og vedtaksbrev.",
    )
    fun opprettManuellMigrering(
        @RequestBody manuellMigreringRequest: ManuellMigreringRequest,
    ): ResponseEntity<ManuellMigreringResponse> {
        validerErPersonident(manuellMigreringRequest.personident)
        tilgangService.validerTilgangTilPerson(manuellMigreringRequest.personident)
        val manuellMigreringResponse = migreringService.opprettMigreringsbehandling(manuellMigreringRequest)
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(manuellMigreringResponse)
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
