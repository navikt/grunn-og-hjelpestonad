package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.inst2.Inst2Client
import no.nav.grunn.og.hjelpestonad.oppgave.AnsvarligSaksbehandlerService
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Institusjonsopphold fra inst2 som faktagrunnlag for behandlingen (ADR-0021).
 *
 * Kalleren må ha sjekket tilgang til behandlingen før metodene kalles.
 */
@Service
class Inst2FaktagrunnlagService(
    private val inst2Client: Inst2Client,
    private val behandlingService: BehandlingService,
    private val ansvarligSaksbehandlerService: AnsvarligSaksbehandlerService,
    private val fagsakService: FagsakService,
    private val inst2FaktagrunnlagDbService: Inst2FaktagrunnlagDbService,
) {
    fun hent(behandlingId: UUID): Inst2Faktagrunnlag? = inst2FaktagrunnlagDbService.hent(behandlingId)

    /** Saksbehandler henter på nytt. Feil fra inst2 går til saksbehandler, og det lagrede grunnlaget blir stående. */
    fun innhentFaktagrunnlagFraInst2(behandlingId: UUID): Inst2Faktagrunnlag {
        behandlingService.validerBehandlingErRedigerbar(behandlingId)
        ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId)
        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        return innhentFaktagrunnlagFraInst2(behandling)
    }

    /** Henter fra inst2 og erstatter det som er lagret for behandlingen. Brukes av [HentInstitusjonsoppholdFraInst2Task]. */
    fun innhentFaktagrunnlagFraInst2(behandling: Behandling): Inst2Faktagrunnlag {
        val institusjonsopphold = inst2Client.hentInstitusjonsopphold(personident = fagsakService.hentAktivIdent(behandling.fagsakId))
        return inst2FaktagrunnlagDbService.erstatt(behandling.id, institusjonsopphold)
    }
}
