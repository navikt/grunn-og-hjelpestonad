package no.nav.grunn.og.hjelpestonad.tilkjentytelse

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class LagAndelerTilkjentYtelseTest {
    private val behandlingId = UUID.randomUUID()

    @Test
    fun `beholder åpen periode og beløp uten avrunding`() {
        val andelTilkjentYtelse = lagAndelerTilkjentYtelse(listOf(UtledetAndel(YearMonth.of(2026, 4), null, "829.125".toBigDecimal())), behandlingId).single()
        assertThat(andelTilkjentYtelse.fom).isEqualTo(LocalDate.of(2026, 4, 1))
        assertThat(andelTilkjentYtelse.tom).isNull()
        assertThat(andelTilkjentYtelse.beløp).isEqualByComparingTo("829.125")
        assertThat(andelTilkjentYtelse.kildeBehandlingId).isEqualTo(behandlingId)
    }

    @Test
    fun `mapper eksplisitte sluttmåneder til siste dag i måneden`() {
        val andelerTilkjentYtelse =
            lagAndelerTilkjentYtelse(
                listOf(
                    UtledetAndel(YearMonth.of(2025, 1), YearMonth.of(2025, 6), 752.toBigDecimal()),
                    UtledetAndel(YearMonth.of(2029, 12), YearMonth.of(2035, 1), 1146.toBigDecimal()),
                ),
                behandlingId,
            )
        assertThat(andelerTilkjentYtelse.map { it.tom }).containsExactly(LocalDate.of(2025, 6, 30), LocalDate.of(2035, 1, 31))
    }

    @Test
    fun `beholder fremtidige perioder uten sluttdato`() {
        val andelerTilkjentYtelse =
            lagAndelerTilkjentYtelse(
                listOf(UtledetAndel(YearMonth.of(2029, 12), null, 1146.toBigDecimal())),
                behandlingId,
            )
        assertThat(andelerTilkjentYtelse.single().fom).isEqualTo(LocalDate.of(2029, 12, 1))
        assertThat(andelerTilkjentYtelse.single().tom).isNull()
    }
}
