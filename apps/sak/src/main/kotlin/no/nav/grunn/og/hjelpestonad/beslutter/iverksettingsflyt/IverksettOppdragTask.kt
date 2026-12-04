package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.beslutter.TotrinnskontrollService
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat.IngentingÅSende
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragIverksettingService
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vedtak.endrerUtbetaling
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

/**
 * Sender oppdraget for en godkjent behandling til OS hvis vedtaket endrer utbetalingen. Iverksettingsflyten velger
 * neste task ut fra [no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat], se [Iverksettingssteg.IverksettOppdrag].
 *
 * Et nytt forsøk etter feil sender det lagrede oppdraget på nytt bare når statusen fortsatt er `OPPRETTET`. Var det
 * sendt før, svarer `familie-oppdrag-backend` med 409, og tasken går videre som om sendingen lyktes. Er statusen
 * `LAGT_PÅ_KØ` eller en kvittering, sendes ingenting.
 */
@Service
class IverksettOppdragTask(
    private val oppdragIverksettingService: OppdragIverksettingService,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val vedtakService: VedtakService,
    private val totrinnskontrollService: TotrinnskontrollService,
) : TaskStep<IverksettingTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 3) { 15.minutes }

    override fun utfor(kontekst: TaskKontekst<IverksettingTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        val iverksettingsresultat = iverksettingsresultat(behandlingId)
        logger.info("Behandling={} fikk iverksettingsresultat={}", behandlingId, iverksettingsresultat::class.simpleName)

        kontekst.opprettNesteIverksettingstask(Iverksettingssteg.IverksettOppdrag(iverksettingsresultat.erResultatIverksatt()), clock)
    }

    private fun iverksettingsresultat(behandlingId: UUID): Iverksettingsresultat {
        val vedtak = vedtakService.hentVedtakEllerKast(behandlingId)

        return when (vedtak.resultatType.endrerUtbetaling()) {
            true -> oppdragIverksettingService.iverksett(behandlingId, hentSaksbehandlerSomSendteTilBeslutter(behandlingId))
            false -> IngentingÅSende
        }
    }

    /**
     * Saksbehandleren som sendte behandlingen til beslutter, som i EF. Står i oppdraget som `saksbehandlerId`, som
     * `familie-oppdrag-backend` også bruker som attestant i OS.
     */
    private fun hentSaksbehandlerSomSendteTilBeslutter(behandlingId: UUID): String = totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId)

    companion object {
        val TYPE = lagTaskType<IverksettingTaskData>("iverksettOppdrag")
    }
}
