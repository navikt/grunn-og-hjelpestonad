package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpYtelsestype
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.util.UUID

class DødsfallReglerTest {
    private val dødsdato = LocalDate.of(2024, 12, 15)

    @Test
    fun `andel uten tom gir utbetaling etter dødsmåneden`() {
        assertThat(harUtbetalingEtterDødsmåneden(andel(tom = null))).isTrue()
    }

    @Test
    fun `andel med tom første dag i måneden etter dødsmåneden gir utbetaling etter dødsmåneden`() {
        assertThat(harUtbetalingEtterDødsmåneden(andel(tom = LocalDate.of(2025, 1, 1)))).isTrue()
    }

    @Test
    fun `andel som slutter i dødsmåneden gir ikke utbetaling etter dødsmåneden`() {
        assertThat(harUtbetalingEtterDødsmåneden(andel(tom = LocalDate.of(2024, 12, 31)))).isFalse()
    }

    @Test
    fun `ingen andeler gir ikke utbetaling etter dødsmåneden`() {
        assertThat(DødsfallRegler.harUtbetalingEtterDødsmåneden(utbetalingsandelerFraSisteIverksatteBehandling = emptyList(), dødsdato = dødsdato)).isFalse()
    }

    private fun harUtbetalingEtterDødsmåneden(utbetalingsandel: Utbetalingsandel): Boolean = DødsfallRegler.harUtbetalingEtterDødsmåneden(utbetalingsandelerFraSisteIverksatteBehandling = listOf(utbetalingsandel), dødsdato = dødsdato)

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
