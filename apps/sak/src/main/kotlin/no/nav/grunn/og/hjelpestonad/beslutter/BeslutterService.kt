package no.nav.grunn.og.hjelpestonad.beslutter

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStegService
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.beslutter.dto.BeslutteVedtakRequest
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.DistribuerVedtaksbrevTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.HentOppdragStatusTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.IverksettOppdragTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.IverksettingTaskData
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.JournalførVedtaksbrevTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.LagPdfTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.hentFørsteIverksettingstask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.hentNesteIverksettingstask
import no.nav.grunn.og.hjelpestonad.brev.BrevService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringType
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.oppgave.AnsvarligSaksbehandlerService
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveService
import no.nav.grunn.og.hjelpestonad.oppgave.OppgavetypeGRU
import no.nav.grunn.og.hjelpestonad.task.FerdigstillOppgaveTask
import no.nav.grunn.og.hjelpestonad.task.FerdigstillOppgaveTaskData
import no.nav.grunn.og.hjelpestonad.task.OpprettOppgaveTask
import no.nav.grunn.og.hjelpestonad.task.OpprettOppgaveTaskData
import no.nav.grunn.og.hjelpestonad.task.SendVedtakTilInfotrygdFeedTask
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vedtak.tilBehandlingResultat
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class BeslutterService(
    private val behandlingService: BehandlingService,
    private val behandlingStegService: BehandlingStegService,
    private val brevService: BrevService,
    private val endringshistorikkService: EndringshistorikkService,
    private val oppgaveService: OppgaveService,
    private val totrinnskontrollService: TotrinnskontrollService,
    private val taskService: TaskService,
    private val ansvarligSaksbehandlerService: AnsvarligSaksbehandlerService,
    private val vedtakService: VedtakService,
) {
    @Transactional
    fun sendTilBeslutter(behandlingId: UUID) {
        ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId)
        behandlingStegService.validerKanEndreSteg(behandlingId, BehandlingSteg.VEDTAK_OG_BREV)
        validerKanSendeTilBeslutter(behandlingId)
        vedtakService.lagreVedtakFraBehandlingsgrunnlag(behandlingId)
        vedtakService.validerVedtaksresultatMotBeregning(behandlingId)

        brevService.oppdaterSaksbehandlerForBrev(behandlingId)
        behandlingService.oppdaterBehandlingStatus(
            behandlingId = behandlingId,
            status = BehandlingStatus.FATTER_VEDTAK,
        )
        endringshistorikkService.registrerEndring(
            behandlingId = behandlingId,
            endringType = EndringType.SENDT_TIL_BESLUTTER,
        )

        val aktivOppgavetype = oppgaveService.hentAktivOppgavetype(behandlingId)

        taskService.opprett(
            FerdigstillOppgaveTask.TYPE,
            FerdigstillOppgaveTaskData(behandlingId = behandlingId, oppgavetype = aktivOppgavetype),
        )

        taskService.opprett(
            OpprettOppgaveTask.TYPE,
            OpprettOppgaveTaskData(behandlingId = behandlingId, oppgavetype = OppgavetypeGRU.BEH_VED),
        )
    }

    @Transactional
    fun besluttVedtak(
        behandlingId: UUID,
        beslutteVedtakRequest: BeslutteVedtakRequest,
    ) {
        ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId)
        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        if (behandling.status != BehandlingStatus.FATTER_VEDTAK) {
            throw Feil(
                "Behandlingen kan bare besluttes når den venter på beslutning. Status: ${behandling.status}",
                HttpStatus.BAD_REQUEST,
            )
        }
        totrinnskontrollService.validerAtBeslutterIkkeErSammeSomSaksbehandler(behandlingId)

        if (beslutteVedtakRequest.godkjent) {
            godkjennVedtak(behandlingId)
        } else {
            underkjennVedtak(behandlingId = behandlingId, beslutteVedtakRequest = beslutteVedtakRequest)
        }
    }

    private fun godkjennVedtak(behandlingId: UUID) {
        val vedtak = vedtakService.hentVedtakEllerKast(behandlingId)
        vedtakService.validerVedtaksresultatMotBeregning(behandlingId)
        val behandlingResultat = vedtak.resultatType.tilBehandlingResultat()
        oppdaterBehandlingResultatOgStatus(behandlingId, behandlingResultat)
        oppdaterBehandlingshistorikk(behandlingId)
        lagFerdigstillBeslutteroppgaveTask(behandlingId)
        lagInformerInfotrygdTask(behandlingId)
        brevService.leggTilBesluttersignaturIBrev(behandlingId)
        startIverksettingsFlyt(behandlingId)
    }

    /**
     * Starter iverksettingen av et godkjent vedtak. Rekkefølgen står i [hentNesteIverksettingstask]:
     *
     * 1. [LagPdfTask] lager PDF av vedtaksbrevet med riktig beslutter signatur.
     * 2. [IverksettOppdragTask] sender oppdraget til OS hvis vedtaket endrer utbetalingen. Ellers går den rett til
     *    journalføring.
     * 3. [HentOppdragStatusTask] venter på `KVITTERT_OK` fra OS.
     * 4. [JournalførVedtaksbrevTask] journalfører brevet.
     * 5. [DistribuerVedtaksbrevTask] sender brevet til brukeren.
     * 6. [FerdigstillBehandlingTask] setter behandlingen til `FERDIGSTILT`.
     *
     * [FerdigstillOppgaveTask] og [SendVedtakTilInfotrygdFeedTask] kjører ved siden av kjeden.
     * Se ADR-0022 for diagram og begrunnelse.
     */
    private fun startIverksettingsFlyt(behandlingId: UUID) {
        taskService.opprett(hentFørsteIverksettingstask(), IverksettingTaskData(behandlingId))
    }

    private fun oppdaterBehandlingResultatOgStatus(
        behandlingId: UUID,
        behandlingResultat: BehandlingResultat,
    ) {
        behandlingService.oppdaterBehandlingResultat(
            behandlingId = behandlingId,
            resultat = behandlingResultat,
        )
        behandlingService.oppdaterBehandlingStatus(
            behandlingId = behandlingId,
            status = BehandlingStatus.IVERKSETTER_VEDTAK,
        )
    }

    private fun oppdaterBehandlingshistorikk(behandlingId: UUID) {
        endringshistorikkService.registrerEndring(
            behandlingId = behandlingId,
            endringType = EndringType.BESLUTTER_GODKJENT,
        )
    }

    private fun lagInformerInfotrygdTask(
        behandlingId: UUID,
    ) {
        taskService.opprett(SendVedtakTilInfotrygdFeedTask.TYPE, behandlingId)
    }

    private fun validerUnderkjennelse(dto: BeslutteVedtakRequest): Pair<ÅrsakUnderkjent, String> {
        val årsak = requireNotNull(dto.årsakUnderkjent) { "Årsak for underkjennelse må være satt" }
        val begrunnelse = requireNotNull(dto.begrunnelse?.takeIf { it.isNotBlank() }) { "Begrunnelse for underkjennelse må være utfylt" }
        return årsak to begrunnelse
    }

    private fun underkjennVedtak(
        behandlingId: UUID,
        beslutteVedtakRequest: BeslutteVedtakRequest,
    ) {
        val (årsakUnderkjent, begrunnelse) = validerUnderkjennelse(beslutteVedtakRequest)

        val saksbehandlerSomSendteTilBeslutter =
            totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId)

        behandlingService.oppdaterBehandlingStatus(
            behandlingId = behandlingId,
            status = BehandlingStatus.UTREDES,
        )

        endringshistorikkService.registrerUnderkjennelse(
            behandlingId = behandlingId,
            årsakUnderkjent = årsakUnderkjent,
            begrunnelse = begrunnelse,
        )

        lagFerdigstillBeslutteroppgaveTask(behandlingId)

        taskService.opprett(
            OpprettOppgaveTask.TYPE,
            OpprettOppgaveTaskData(
                behandlingId = behandlingId,
                oppgavetype = OppgavetypeGRU.BEH_SAK,
                tilordnetSaksbehandler = saksbehandlerSomSendteTilBeslutter,
            ),
        )
    }

    private fun lagFerdigstillBeslutteroppgaveTask(behandlingId: UUID) {
        taskService.opprett(
            FerdigstillOppgaveTask.TYPE,
            FerdigstillOppgaveTaskData(behandlingId = behandlingId, oppgavetype = OppgavetypeGRU.BEH_VED),
        )
    }

    fun validerKanSendeTilBeslutter(behandlingId: UUID) {
        val behandling =
            behandlingService.hentBehandling(behandlingId)
                ?: throw IllegalStateException("Fant ikke behandling med id $behandlingId")

        if (behandling.status != BehandlingStatus.UTREDES) {
            throw IllegalStateException("Behandling må være i status UTREDES for å kunne sendes til beslutter")
        }

        val oppgave =
            oppgaveService.hentOppgaveForBehandling(behandlingId)
                ?: throw IllegalStateException("Fant ikke oppgave for behandling med id $behandlingId")

        val finnesFatterVedtakOppgaveFraFør = oppgave.type == OppgavetypeGRU.BEH_VED.name
        if (finnesFatterVedtakOppgaveFraFør) {
            throw IllegalStateException(
                "Det finnes allerede en oppgave av typen Behandle vedtak for behandling med id $behandlingId. " +
                    "Behandlingen kan ikke sendes til beslutter på nytt før eksisterende oppgave er ferdigstilt.",
            )
        }
    }
}
