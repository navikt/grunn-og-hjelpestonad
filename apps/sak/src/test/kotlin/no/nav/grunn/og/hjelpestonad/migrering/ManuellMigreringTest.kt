package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Hjemmelbokstav
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Sats
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class ManuellMigreringTest {
    private val personident = "12345678901"
    private val januar = YearMonth.of(2027, 1)

    @Test
    fun `bare personident er gyldig`() {
        validerRekkefølge(ManuellMigreringRequest(personident = personident))
    }

    @Test
    fun `fullt grunnlag er gyldig`() {
        validerRekkefølge(
            ManuellMigreringRequest(
                personident = personident,
                diagnosekode = "K900",
                sats = Sats.SATS_1,
                trygdetidIÅr = 40,
                hjemmelbokstav = Hjemmelbokstav.F,
            ),
        )
    }

    @Test
    fun `trygdetid uten diagnose hopper over et steg`() {
        assertThatThrownBy { validerRekkefølge(ManuellMigreringRequest(personident = personident, trygdetidIÅr = 40)) }
            .isInstanceOf(UgyldigInput::class.java)
            .hasMessage("Fyll ut diagnose før sats, trygdetid og hjemmelbokstav.")
    }

    @Test
    fun `blank diagnose regnes som manglende diagnose`() {
        assertThatThrownBy {
            validerRekkefølge(
                ManuellMigreringRequest(personident = personident, diagnosekode = " ", sats = Sats.SATS_1, hjemmelbokstav = Hjemmelbokstav.F),
            )
        }.isInstanceOf(UgyldigInput::class.java)
            .hasMessage("Fyll ut diagnose før sats, trygdetid og hjemmelbokstav.")
    }

    @Test
    fun `sats uten hjemmelbokstav avvises`() {
        assertThatThrownBy {
            validerRekkefølge(ManuellMigreringRequest(personident = personident, diagnosekode = "K900", sats = Sats.SATS_1))
        }.isInstanceOf(UgyldigInput::class.java)
            .hasMessage("Sats og hjemmelbokstav må fylles ut sammen.")
    }

    @Test
    fun `løpende andel med beløp over 0 kr gir utbetaling i måneden`() {
        assertThat(harUtbetalingIMåned(listOf(andel(fom = "2027-01-01", tom = null, beløp = "1000")), januar)).isTrue()
    }

    @Test
    fun `andel som starter måneden etter gir ingen utbetaling i måneden`() {
        assertThat(harUtbetalingIMåned(listOf(andel(fom = "2027-02-01", tom = null, beløp = "1000")), januar)).isFalse()
    }

    @Test
    fun `andel som slutter måneden før gir ingen utbetaling i måneden`() {
        assertThat(harUtbetalingIMåned(listOf(andel(fom = "2026-01-01", tom = "2026-12-31", beløp = "1000")), januar)).isFalse()
    }

    @Test
    fun `beløp som avrundes til 0 kr gir ingen utbetaling`() {
        assertThat(harUtbetalingIMåned(listOf(andel(fom = "2027-01-01", tom = null, beløp = "0.49")), januar)).isFalse()
    }

    @Test
    fun `beløp som avrundes til 1 kr gir utbetaling`() {
        assertThat(harUtbetalingIMåned(listOf(andel(fom = "2027-01-01", tom = null, beløp = "0.50")), januar)).isTrue()
    }

    private fun andel(
        fom: String,
        tom: String?,
        beløp: String,
    ) = AndelTilkjentYtelse(
        beløp = beløp.toBigDecimal(),
        fom = LocalDate.parse(fom),
        tom = tom?.let(LocalDate::parse),
        kildeBehandlingId = UUID.randomUUID(),
    )
}
