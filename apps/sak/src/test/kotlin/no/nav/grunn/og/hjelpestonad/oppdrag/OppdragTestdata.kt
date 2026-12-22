package no.nav.grunn.og.hjelpestonad.oppdrag

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import java.time.LocalDate
import java.util.UUID

/** Testdata for oppdrag. Oppdraget beregnes med [lagUtbetalingsoppdrag], slik produksjonskoden gjør. */
object OppdragTestdata {
    /** Beregner oppdraget for [grunnlag]. Feiler hvis beregningen ikke gir et beregnet oppdrag. */
    fun beregnUtbetalingsoppdrag(grunnlag: Oppdragsgrunnlag): Oppdragsberegning.Beregnet {
        val oppdragsberegning = lagUtbetalingsoppdrag(grunnlag)
        return when (oppdragsberegning) {
            is Oppdragsberegning.Beregnet -> oppdragsberegning
            else -> error("Forventet Oppdragsberegning.Beregnet, fikk $oppdragsberegning")
        }
    }

    fun utbetalingsoppdrag(
        behandlingId: UUID = UUID.randomUUID(),
        eksternBehandlingId: Long = 1L,
        eksternFagsakId: Long = 2L,
        personIdent: String = "12345678910",
        saksbehandlerId: String = "Z123456",
        vedtaksdato: LocalDate = LocalDate.of(2026, 11, 1),
        andelerTilkjentYtelse: List<AndelTilkjentYtelse> =
            listOf(
                AndelTilkjentYtelse(
                    beløp = 1000.toBigDecimal(),
                    fom = LocalDate.of(2026, 11, 1),
                    tom = LocalDate.of(2026, 11, 30),
                    kildeBehandlingId = behandlingId,
                ),
            ),
    ): Utbetalingsoppdrag =
        beregnUtbetalingsoppdrag(
            Oppdragsgrunnlag(
                behandlingId = behandlingId,
                eksternBehandlingId = eksternBehandlingId,
                eksternFagsakId = eksternFagsakId,
                personIdent = personIdent,
                saksbehandlerId = saksbehandlerId,
                vedtaksdato = vedtaksdato,
                andelerTilkjentYtelse = andelerTilkjentYtelse,
            ),
        ).utbetalingsoppdrag
}
