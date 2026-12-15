package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.felles.sporbar.Sporbar
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpYtelsestype
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

class Inst2HendelseReglerTest {
    private val fagsakId = UUID.randomUUID()
    private val publiseringsmåned = YearMonth.of(2026, 2)

    @Test
    fun `alle statuser unntatt FERDIGSTILT regnes som åpen behandling`() {
        BehandlingStatus.entries
            .filter { status -> status != BehandlingStatus.FERDIGSTILT }
            .forEach { status ->
                val åpenBehandling = behandling(status = status)

                assertThat(Inst2HendelseRegler.finnSistOpprettedeÅpneBehandling(behandlingerPåFagsaken = listOf(åpenBehandling)))
                    .describedAs("status=$status")
                    .isSameAs(åpenBehandling)
            }
    }

    @Test
    fun `med to åpne behandlinger velges den sist opprettede`() {
        val eldsteÅpenBehandling = behandling(status = BehandlingStatus.OPPRETTET, opprettetTid = LocalDateTime.of(2026, 1, 1, 10, 0))
        val nyesteÅpenBehandling = behandling(status = BehandlingStatus.FATTER_VEDTAK, opprettetTid = LocalDateTime.of(2026, 1, 15, 10, 0))

        val sistOpprettedeÅpneBehandling =
            Inst2HendelseRegler.finnSistOpprettedeÅpneBehandling(
                behandlingerPåFagsaken = listOf(nyesteÅpenBehandling, eldsteÅpenBehandling),
            )

        assertThat(sistOpprettedeÅpneBehandling).isSameAs(nyesteÅpenBehandling)
    }

    @Test
    fun `ferdigstilt behandling er ikke åpen`() {
        val avslåttBehandling = behandling(status = BehandlingStatus.FERDIGSTILT, resultat = BehandlingResultat.AVSLÅTT)

        assertThat(Inst2HendelseRegler.finnSistOpprettedeÅpneBehandling(behandlingerPåFagsaken = listOf(avslåttBehandling))).isNull()
    }

    @Test
    fun `andel uten tom er løpende`() {
        assertThat(harLøpendeYtelse(listOf(andel(tom = null)))).isTrue()
    }

    @Test
    fun `andel med tom på første dag i måneden 12 måneder før publiseringsmåneden er løpende`() {
        assertThat(harLøpendeYtelse(listOf(andel(tom = LocalDate.of(2025, 2, 1))))).isTrue()
    }

    @Test
    fun `andel med tom dagen før grensen er ikke løpende`() {
        assertThat(harLøpendeYtelse(listOf(andel(tom = LocalDate.of(2025, 1, 31))))).isFalse()
    }

    @Test
    fun `ingen andeler er ikke løpende`() {
        assertThat(harLøpendeYtelse(emptyList())).isFalse()
    }

    private fun harLøpendeYtelse(utbetalingsandelerFraSisteIverksatteBehandling: List<Utbetalingsandel>): Boolean =
        Inst2HendelseRegler.harLøpendeYtelse(
            utbetalingsandelerFraSisteIverksatteBehandling = utbetalingsandelerFraSisteIverksatteBehandling,
            publiseringsmåned = publiseringsmåned,
        )

    private fun behandling(
        status: BehandlingStatus = BehandlingStatus.UTREDES,
        resultat: BehandlingResultat = BehandlingResultat.IKKE_SATT,
        opprettetTid: LocalDateTime = LocalDateTime.of(2025, 6, 1, 12, 0),
    ) = Behandling(
        fagsakId = fagsakId,
        status = status,
        resultat = resultat,
        sporbar = Sporbar(opprettetTid = opprettetTid),
    )

    private fun andel(tom: LocalDate?) =
        Utbetalingsandel(
            fom = LocalDate.of(2024, 1, 1),
            tom = tom,
            beløp = 1000,
            ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
            periodeId = 0L,
            forrigePeriodeId = null,
            kildeBehandlingId = UUID.randomUUID(),
        )
}
