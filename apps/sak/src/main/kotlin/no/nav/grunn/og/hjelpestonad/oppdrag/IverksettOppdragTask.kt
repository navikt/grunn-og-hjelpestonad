package no.nav.grunn.og.hjelpestonad.oppdrag

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalførVedtaksbrevTask
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalførVedtaksbrevTask.JournalførVedtaksbrevTaskData
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat.IngentingÅSende
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vedtak.endrerUtbetaling
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

/**
 * Sender oppdraget for en godkjent behandling til OS, og oppretter [HentOppdragStatusTask] når oppdraget er sendt.
 *
 * Et nytt forsøk etter feil sender det lagrede oppdraget på nytt bare når statusen fortsatt er `OPPRETTET`. Var det
 * sendt før, svarer `familie-oppdrag-backend` med 409, og tasken går videre som om sendingen lyktes. Er statusen
 * `LAGT_PÅ_KØ` eller en kvittering, sendes ingenting.
 *
 * Journalføring:
 * Alle godkjente vedtak går til Iverksett (mot økonomi). I denne tasken sjekker vi om det er noe å iverksette. Hvis det er noe å iverksette er det HentOppdragStatusTask som starter journalføring.
 * Hvis det ikke er noe å iverksette skjer Journalføring rett fra IverksettOppdragTask
 *
 */
@Service
class IverksettOppdragTask(
    private val oppdragIverksettingService: OppdragIverksettingService,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val taskService: TaskService,
    private val vedtakService: VedtakService,
) : TaskStep<IverksettOppdragTask.IverksettOppdragTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 3) { 15.minutes }

    override fun utfor(kontekst: TaskKontekst<IverksettOppdragTaskData>) {
        val behandlingId = kontekst.payload.behandlingId


            val iverksettingsresultat = iverksettingsresultat(behandlingId, kontekst)

            when (iverksettingsresultat) {
                is Iverksettingsresultat.Sendt,
                is Iverksettingsresultat.AlleredeIverksatt,
                    -> {
                    opprettHentOppdragStatusTask(kontekst, behandlingId)
                }
                // Ingenting er sendt til OS, så det finnes ingen kvittering å hente.
                IngentingÅSende,
                is Iverksettingsresultat.IngenEndring,
                    -> {
                    opprettJournalføringForVedtakUtenEndring(kontekst.payload.behandlingId)
                    logger.info("Behandling={} er ikke iverksatt mot oppdrag fordi den ikke endrer utbetalingen", behandlingId)
                }
            }
        }



private fun iverksettingsresultat(
    behandlingId: UUID,
    kontekst: TaskKontekst<IverksettOppdragTaskData>,
): Iverksettingsresultat {
    val vedtak = vedtakService.hentVedtakEllerKast(behandlingId)

    return when (vedtak.resultatType.endrerUtbetaling()) {
        false -> IngentingÅSende
        true -> oppdragIverksettingService.iverksett(behandlingId, kontekst.payload.saksbehandlerId)
    }
}

    private fun opprettJournalføringForVedtakUtenEndring(behandlingId: UUID) {
        // lag journalfør Task
        taskService.opprett(
            JournalførVedtaksbrevTask.TYPE,
            JournalførVedtaksbrevTaskData(behandlingId),
        )
    }

    private fun opprettHentOppdragStatusTask(
        kontekst: TaskKontekst<IverksettOppdragTaskData>,
        behandlingId: UUID,
    ) {
        kontekst.opprettNesteTask(
            type = HentOppdragStatusTask.TYPE,
            payload = HentOppdragStatusTask.HentOppdragStatusTaskData(behandlingId = behandlingId),
            triggerTid = clock.instant().plus(VENTETID_FØR_STATUS),
        )
    }

    companion object {
        val TYPE = lagTaskType<IverksettOppdragTaskData>("iverksettOppdrag")
        private val VENTETID_FØR_STATUS: Duration = Duration.ofSeconds(30)
    }

    /**
     * @param saksbehandlerId saksbehandleren som sendte behandlingen til beslutter, som i EF. Står i oppdraget som
     * `saksbehandlerId`, som `familie-oppdrag-backend` også bruker som attestant i OS.
     */
    data class IverksettOppdragTaskData(
        val behandlingId: UUID,
        val saksbehandlerId: String,
    )
}
