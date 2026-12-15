package no.nav.grunn.og.hjelpestonad.hendelser

import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import java.time.YearMonth

/**
 * Regler for hvilken behandling en hendelse om en person gjelder. Den sist opprettede åpne behandlingen går foran
 * siste iverksatte behandling med løpende ytelse. Gjelder ingen av dem, skal hendelsen ikke gi en oppgave.
 */
object HendelseRegler {
    const val ANTALL_MÅNEDER_TILBAKE_FOR_LØPENDE_YTELSE = 12L

    /** En behandling er åpen når status er ulik [BehandlingStatus.FERDIGSTILT]. Med flere åpne velges den sist opprettede. */
    fun finnSistOpprettedeÅpneBehandling(behandlingerPåFagsaken: List<Behandling>): Behandling? =
        behandlingerPåFagsaken
            .filter { behandling -> behandling.status != BehandlingStatus.FERDIGSTILT }
            .maxByOrNull { behandling -> behandling.sporbar.opprettetTid }

    /**
     * Ytelsen er løpende når minst én andel gjelder første dag i måneden [ANTALL_MÅNEDER_TILBAKE_FOR_LØPENDE_YTELSE]
     * måneder før publiseringsmåneden, eller senere. En andel uten til og med-dato er løpende.
     */
    fun harLøpendeYtelse(
        utbetalingsandelerFraSisteIverksatteBehandling: List<Utbetalingsandel>,
        publiseringsmåned: YearMonth,
    ): Boolean {
        val tidligsteAksepterteSluttdatoForLøpendeYtelse = publiseringsmåned.minusMonths(ANTALL_MÅNEDER_TILBAKE_FOR_LØPENDE_YTELSE).atDay(1)
        return utbetalingsandelerFraSisteIverksatteBehandling.any { utbetalingsandel ->
            val tilOgMed = utbetalingsandel.tom
            tilOgMed == null || !tilOgMed.isBefore(tidligsteAksepterteSluttdatoForLøpendeYtelse)
        }
    }
}
