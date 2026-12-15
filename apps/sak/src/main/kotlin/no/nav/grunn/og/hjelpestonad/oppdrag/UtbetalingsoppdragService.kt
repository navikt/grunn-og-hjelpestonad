package no.nav.grunn.og.hjelpestonad.oppdrag

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseService
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * Lager utbetalingsoppdraget for en behandling, kjedet mot andelene som allerede er sendt på fagsaken (ADR-0011).
 * Brukes av både simulering og iverksetting.
 */
@Service
class UtbetalingsoppdragService(
    private val behandlingService: BehandlingService,
    private val fagsakRepository: FagsakRepository,
    private val fagsakService: FagsakService,
    private val tilkjentYtelseService: TilkjentYtelseService,
    private val oppdragResultatRepository: OppdragResultatRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val logger = LoggerFactory.getLogger(UtbetalingsoppdragService::class.java)

    /**
     * Til simulering. Leser kjeden på fagsaken, men lagrer ingenting.
     * Returnerer `null` når simuleringen ikke har noe å sende til Oppdrag: ingen andeler og ingen kjede å opphøre,
     * eller ingen endring fra forrige behandling. Ellers returneres oppdraget som skal simuleres.
     */
    fun lagUtbetalingsoppdragForSimulering(
        behandlingId: UUID,
        saksbehandlerId: String,
    ): Utbetalingsoppdrag? {
        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        return when (val oppdragsberegning = beregnUtbetalingsoppdrag(behandling, saksbehandlerId)) {
            is Oppdragsberegning.Beregnet -> oppdragsberegning.utbetalingsoppdrag.takeIf { oppdragsberegning.harEndringFraForrigeBehandling }
            Oppdragsberegning.IngenUtbetalingOgIngenKjederÅOpphøre -> null
        }
    }

    /**
     * Til iverksetting. Lager oppdraget og lagrer det med andelene. Transaksjonen er alltid ny, slik at
     * oppdraget er committet før det sendes: et nytt forsøk sender da det samme oppdraget, og lager ikke et nytt.
     *
     * Finnes oppdraget for behandlingen fra før, returneres det lagrede uten ny generering.
     *
     * Kaster [IllegalStateException] hvis behandlingen verken har andeler å utbetale eller en tidligere kjede å opphøre:
     * vedtak som ikke skal til OS skal allerede være stoppet før iverksetting.
     *
     * Stopper hvis forrige oppdrag på fagsaken ikke er kvittert OK: da vet vi ikke om OS har andelene vi ville kjedet
     * mot. Et avvist oppdrag må rettes før fagsaken kan få nye oppdrag.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun lagOgLagreUtbetalingsoppdrag(
        behandlingId: UUID,
        saksbehandlerId: String,
    ): OppdragResultat {
        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        oppdragResultatRepository.findByIdOrNull(behandlingId)?.let { lagretOppdragResultat ->
            logger.info("Oppdrag for behandling={} finnes fra før med status={}, bruker det lagrede", behandlingId, lagretOppdragResultat.status)
            return lagretOppdragResultat
        }

        val statusPåForrige = oppdragResultatRepository.finnStatusPåSisteOppdrag(behandling.fagsakId, unntattBehandlingId = behandlingId)
        if (statusPåForrige != null && statusPåForrige !in OppdragStatus.FERDIG) {
            throw Feil(
                "Forrige oppdrag på fagsaken har status $statusPåForrige. Det må være kvittert OK før et nytt oppdrag kan sendes.",
                HttpStatus.CONFLICT,
            )
        }

        val beregnetOppdrag =
            when (val oppdragsberegning = beregnUtbetalingsoppdrag(behandling, saksbehandlerId)) {
                is Oppdragsberegning.Beregnet -> oppdragsberegning
                Oppdragsberegning.IngenUtbetalingOgIngenKjederÅOpphøre -> error("Behandling=$behandlingId har verken andeler å utbetale eller en tidligere kjede å opphøre")
            }

        val oppdragResultat = beregnetOppdrag.tilOppdragResultat(behandling)

        oppdragResultatRepository.insert(oppdragResultat)
        logger.info(
            "Lagret oppdrag for behandling={}: status={}, {} perioder, {} andeler",
            behandlingId,
            oppdragResultat.status,
            oppdragResultat.utbetalingsoppdrag.utbetalingsperiode.size,
            oppdragResultat.andeler.size,
        )
        return oppdragResultat
    }

    /** ID-en `familie-oppdrag-backend` bruker for oppdraget til behandlingen, se [OppdragId]. */
    fun lagOppdragId(behandlingId: UUID): OppdragId {
        val behandling = behandlingService.hentBehandlingEllerKast(behandlingId)
        return OppdragId(
            fagsystem = GrunnOgHjelpFagsystem.IT28.kode,
            personIdent = fagsakService.hentAktivIdent(behandling.fagsakId),
            behandlingsId = behandling.eksternId.toString(),
        )
    }

    /** Utbetalingsandelene som er lagret for behandlingen. Tom liste når behandlingen ikke har lagret oppdrag. */
    fun hentUtbetalingsandeler(behandlingId: UUID): List<Utbetalingsandel> =
        oppdragResultatRepository
            .findByIdOrNull(behandlingId)
            ?.andeler
            ?.toList()
            .orEmpty()

    private fun beregnUtbetalingsoppdrag(
        behandling: Behandling,
        saksbehandlerId: String,
    ): Oppdragsberegning {
        val fagsak = fagsakRepository.findByIdOrNull(behandling.fagsakId) ?: error("Fant ikke fagsak for behandling=${behandling.id}")
        val tilkjentYtelse = tilkjentYtelseService.hentTilkjentYtelse(behandling.id)
        val utbetalingsandelerForrigeBehandling = oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = behandling.id)
        val sisteUtbetalingsandelPerKjedeIFagsak = oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, unntattBehandlingId = behandling.id)

        check(tilkjentYtelse != null || sisteUtbetalingsandelPerKjedeIFagsak.isEmpty()) {
            "Behandling=${behandling.id} mangler tilkjent ytelse, men fagsak=${fagsak.id} har tidligere utbetalingskjede"
        }

        return lagUtbetalingsoppdrag(
            Oppdragsgrunnlag(
                behandlingId = behandling.id,
                eksternBehandlingId = behandling.eksternId,
                eksternFagsakId = fagsak.eksternId,
                personIdent = fagsakService.hentAktivIdent(fagsak.id),
                saksbehandlerId = saksbehandlerId,
                vedtaksdato = LocalDate.now(clock),
                andelerTilkjentYtelse = tilkjentYtelse?.andelerTilkjentYtelse.orEmpty().toList(),
                utbetalingsandelerForrigeBehandling = utbetalingsandelerForrigeBehandling,
                sisteAndelIHverKjedeForFagsak = sisteUtbetalingsandelPerKjedeIFagsak,
            ),
        )
    }
}

private fun Oppdragsberegning.Beregnet.tilOppdragResultat(
    behandling: Behandling,
): OppdragResultat =
    OppdragResultat(
        behandlingId = behandling.id,
        fagsakId = behandling.fagsakId,
        utbetalingsoppdrag = utbetalingsoppdrag,
        status = if (harEndringFraForrigeBehandling) OppdragStatus.OPPRETTET else OppdragStatus.INGEN_ENDRING,
        andeler = utbetalingsandeler.toSet(),
    )
