package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpFagsystem
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultat
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultatRepository
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@Service
class KonsistensavstemmingService(
    private val oppdragResultatRepository: OppdragResultatRepository,
    private val fagsakService: FagsakService,
    private val konsistensavstemmingStatusRepository: KonsistensavstemmingStatusRepository,
) {
    @Transactional
    fun opprettAvstemmingsplan(
        transaksjonId: UUID,
        avstemmingstidspunkt: LocalDateTime,
    ) {
        check(!oppdragResultatRepository.harUavklarteOppdragTilAvstemming(avstemmingstidspunkt, OppdragStatus.FERDIG)) {
            "Konsistensavstemming krever at siste oppdrag på alle fagsaker er avklart"
        }
        val behandlingIderPerBatch =
            oppdragResultatRepository
                .finnSisteOppdragTilAvstemming(
                    oppdragOpprettetTilOgMed = avstemmingstidspunkt,
                    avstemmingsdato = avstemmingstidspunkt.toLocalDate(),
                ).map { it.behandlingId }
                .chunked(BATCHSTØRRELSE)
                .mapIndexed { indeks, behandlingIder -> (indeks + 1) to behandlingIder }
                .toMap()
        val konsistensavstemmingsplan = Konsistensavstemmingsplan(transaksjonId, avstemmingstidspunkt, behandlingIderPerBatch)
        konsistensavstemmingStatusRepository.opprett(konsistensavstemmingsplan)
    }

    @Transactional(readOnly = true)
    fun erAvstemmingsplanOpprettet(transaksjonId: UUID): Boolean = konsistensavstemmingStatusRepository.erAvstemmingOpprettet(transaksjonId)

    @Transactional(readOnly = true)
    fun lagAvstemmingsgrunnlagForBatch(konsistensavstemmingBatchData: KonsistensavstemmingBatchData): SendKonsistensavstemmingBatchTaskData {
        val avstemmingstidspunkt = konsistensavstemmingStatusRepository.hentAvstemmingstidspunkt(konsistensavstemmingBatchData.transaksjonId)
        val avstemmingsdato = avstemmingstidspunkt.toLocalDate()
        val behandlingIder = konsistensavstemmingStatusRepository.hentBehandlingIder(konsistensavstemmingBatchData)
        val sisteOppdragPerFagsak = hentOgKontrollerOppdragTilBatch(behandlingIder)
        val kildeBehandlingIder =
            sisteOppdragPerFagsak
                .flatMap { it.andeler }
                .filter { (it.tom == null || !it.tom.isBefore(avstemmingsdato)) && it.beløp != 0 }
                .map { it.kildeBehandlingId }
                .toSet()
        val kildeOppdragPerBehandlingId = oppdragResultatRepository.findAllById(kildeBehandlingIder).associateBy { it.behandlingId }
        val utbetalingsoppdrag =
            lagOgKontrollerAvstemmingsoppdrag(
                sisteOppdragPerFagsak = sisteOppdragPerFagsak,
                kildeOppdragPerBehandlingId = kildeOppdragPerBehandlingId,
                avstemmingsdato = avstemmingsdato,
            )
        return SendKonsistensavstemmingBatchTaskData(
            KonsistensavstemmingRequest(GrunnOgHjelpFagsystem.IT28.kode, utbetalingsoppdrag, avstemmingstidspunkt),
            konsistensavstemmingBatchData,
        )
    }

    private fun hentOgKontrollerOppdragTilBatch(behandlingIder: List<UUID>): List<OppdragResultat> {
        val oppdragPerBehandlingId = oppdragResultatRepository.findAllById(behandlingIder).associateBy { it.behandlingId }
        return behandlingIder.map { behandlingId ->
            checkNotNull(oppdragPerBehandlingId[behandlingId]) { "Mangler oppdrag i avstemmingsbatch for behandling=$behandlingId" }
        }
    }

    private fun lagOgKontrollerAvstemmingsoppdrag(
        sisteOppdragPerFagsak: List<OppdragResultat>,
        kildeOppdragPerBehandlingId: Map<UUID, OppdragResultat>,
        avstemmingsdato: LocalDate,
    ): List<Utbetalingsoppdrag> {
        val utbetalingsoppdrag =
            sisteOppdragPerFagsak.mapNotNull { sisteOppdragResultat ->
                lagKonsistensavstemmingsoppdrag(
                    sisteOppdragResultat,
                    kildeOppdragPerBehandlingId,
                    fagsakService.hentAktivIdent(sisteOppdragResultat.fagsakId),
                    avstemmingsdato,
                )
            }
        check(utbetalingsoppdrag.all { it.fagSystem == GrunnOgHjelpFagsystem.IT28.kode }) { "Avstemmingen inneholder et annet fagområde" }
        return utbetalingsoppdrag
    }

    companion object {
        const val BATCHSTØRRELSE = 500
    }
}
