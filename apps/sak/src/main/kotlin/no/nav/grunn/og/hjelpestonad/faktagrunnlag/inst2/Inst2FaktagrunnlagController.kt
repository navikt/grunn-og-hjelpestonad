package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/** Svarene inneholder helseopplysninger og opplysninger om straffbare forhold, derfor no-store. */
@RestController
@PreAuthorize("hasRole('SAKSBEHANDLER')")
@RequestMapping("/api/behandling/{behandlingId}/faktagrunnlag/inst2")
class Inst2FaktagrunnlagController(
    private val inst2FaktagrunnlagService: Inst2FaktagrunnlagService,
    private val tilgangService: TilgangService,
) {
    @GetMapping("/institusjonsopphold")
    @PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER') or hasRole('LESETILGANG')")
    fun hentInstitusjonsoppholdFaktagrunnlag(
        @PathVariable behandlingId: UUID,
    ): ResponseEntity<InstitusjonsoppholdFaktagrunnlagResponse> {
        tilgangService.validerTilgangTilBehandling(behandlingId)
        val institusjonsoppholdFaktagrunnlag = inst2FaktagrunnlagService.hent(behandlingId)
        return ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(institusjonsoppholdFaktagrunnlag.tilInstitusjonsoppholdFaktagrunnlagResponse())
    }

    @PostMapping
    fun innhentFaktagrunnlagFraInst2(
        @PathVariable behandlingId: UUID,
    ): ResponseEntity<InstitusjonsoppholdFaktagrunnlagResponse> {
        tilgangService.validerTilgangTilBehandling(behandlingId)
        val institusjonsoppholdFaktagrunnlag = inst2FaktagrunnlagService.innhentFaktagrunnlagFraInst2(behandlingId)
        return ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(institusjonsoppholdFaktagrunnlag.tilInstitusjonsoppholdFaktagrunnlagResponse())
    }
}
