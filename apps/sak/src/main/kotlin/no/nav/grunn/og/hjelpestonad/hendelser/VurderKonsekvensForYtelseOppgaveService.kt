package no.nav.grunn.og.hjelpestonad.hendelser

import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.hendelser.personhendelse.DødsfallRegler
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import no.nav.grunn.og.hjelpestonad.oppdrag.UtbetalingsoppdragService
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * Oppretter vurder konsekvens for ytelse-oppgaven for en hendelse om en person. Behandlingen velges med
 * [HendelseRegler.finnSistOpprettedeÅpneBehandling] og, uten åpen behandling, [HendelseRegler.harLøpendeYtelse] for INST2
 * eller [DødsfallRegler.harUtbetalingEtterDødsmåneden] for dødsfall.
 */
@Service
class VurderKonsekvensForYtelseOppgaveService(
    private val behandlingService: BehandlingService,
    private val utbetalingsoppdragService: UtbetalingsoppdragService,
    private val oppgaveService: OppgaveService,
) {
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    /**
     * For INST2-hendelser. Åpen behandling går foran løpende ytelse, se ADR-0023. Har fagsaken en åpen behandling,
     * hentes verken siste iverksatte behandling eller andelene.
     */
    fun opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
        fagsakId: UUID,
        publiseringsmåned: YearMonth,
        beskrivelse: String,
        idempotensUuid: UUID,
    ) {
        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
            fagsakId = fagsakId,
            beskrivelse = beskrivelse,
            idempotensUuid = idempotensUuid,
            harLøpendeYtelse = { utbetalingsandelerFraSisteIverksatteBehandling ->
                HendelseRegler.harLøpendeYtelse(
                    utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsandelerFraSisteIverksatteBehandling,
                    publiseringsmåned = publiseringsmåned,
                )
            },
        )
    }

    /**
     * For dødsfall. Åpen behandling går foran, som for INST2. Uten åpen behandling lages oppgaven når siste iverksatte
     * behandling har utbetaling etter dødsmåneden, se [DødsfallRegler.harUtbetalingEtterDødsmåneden] og ADR-0024.
     */
    fun opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
        fagsakId: UUID,
        dødsdato: LocalDate,
        beskrivelse: String,
        idempotensUuid: UUID,
    ) {
        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
            fagsakId = fagsakId,
            beskrivelse = beskrivelse,
            idempotensUuid = idempotensUuid,
            harLøpendeYtelse = { utbetalingsandelerFraSisteIverksatteBehandling ->
                DødsfallRegler.harUtbetalingEtterDødsmåneden(
                    utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsandelerFraSisteIverksatteBehandling,
                    dødsdato = dødsdato,
                )
            },
        )
    }

    private fun opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
        fagsakId: UUID,
        beskrivelse: String,
        idempotensUuid: UUID,
        harLøpendeYtelse: (utbetalingsandelerFraSisteIverksatteBehandling: List<Utbetalingsandel>) -> Boolean,
    ) {
        val sistOpprettedeÅpneBehandling =
            HendelseRegler.finnSistOpprettedeÅpneBehandling(
                behandlingerPåFagsaken = behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId),
            )
        if (sistOpprettedeÅpneBehandling != null) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = sistOpprettedeÅpneBehandling.id,
                beskrivelse = beskrivelse,
                idempotensUuid = idempotensUuid,
            )
            return
        }

        val sisteIverksatteBehandling = behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId)
        if (sisteIverksatteBehandling == null) {
            secureLogger.info(
                "Oppretter ikke vurder konsekvens-oppgave for hendelse på fagsak={}: Fagsaken har ingen åpen behandling og ingen iverksatt behandling.",
                fagsakId,
            )
            return
        }

        val utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsoppdragService.hentUtbetalingsandeler(sisteIverksatteBehandling.id)
        if (!harLøpendeYtelse(utbetalingsandelerFraSisteIverksatteBehandling)) {
            secureLogger.info(
                "Oppretter ikke vurder konsekvens-oppgave for hendelse på fagsak={}: Siste iverksatte behandling har ingen utbetalingsandel som er løpende.",
                fagsakId,
            )
            return
        }

        oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
            behandlingId = sisteIverksatteBehandling.id,
            beskrivelse = beskrivelse,
            idempotensUuid = idempotensUuid,
        )
    }
}
