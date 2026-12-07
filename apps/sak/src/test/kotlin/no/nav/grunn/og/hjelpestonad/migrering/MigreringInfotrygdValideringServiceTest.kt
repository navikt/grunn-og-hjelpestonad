package no.nav.grunn.og.hjelpestonad.migrering

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.infotrygd.InfotrygdClient
import no.nav.grunn.og.hjelpestonad.infotrygd.InfotrygdTestdata
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.StonaderRequest
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.StonaderResponse
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException

class MigreringInfotrygdValideringServiceTest {
    private val infotrygdClient = mockk<InfotrygdClient>()
    private val migreringInfotrygdValideringService = MigreringInfotrygdValideringService(infotrygdClient)
    private val personident = "12345678901"

    @Test
    fun `henter grunnstønad og hjelpestønad fra Infotrygd og validerer dem samlet`() {
        every { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.GRUNNSTØNAD) } returns
            StonaderResponse(stønader = emptyList())
        every { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.HJELPESTØNAD) } returns
            StonaderResponse(stønader = listOf(InfotrygdTestdata.stønad(InfotrygdTestdata.vedtak(vedtakId = 1L)).copy(kodeRutine = "HS")))

        val infotrygdblokkeringer = migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident)

        assertThat(infotrygdblokkeringer).containsExactlyInAnyOrder(
            InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD,
            InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD,
        )
        verify(exactly = 1) { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.GRUNNSTØNAD) }
        verify(exactly = 1) { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.HJELPESTØNAD) }
    }

    @Test
    fun `teknisk feil fra Infotrygd propagerer uten å bli en faglig blokkering`() {
        val feilFraInfotrygd = Feil("Kunne ikke hente stønader fra Infotrygd")
        every { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.GRUNNSTØNAD) } throws feilFraInfotrygd

        assertThatThrownBy { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) }.isSameAs(feilFraInfotrygd)
    }

    @Test
    fun `tilgangsavslag fra Infotrygd propagerer uten å bli en faglig blokkering`() {
        val tilgangsavslagFraInfotrygd =
            HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", HttpHeaders(), ByteArray(0), null)
        every { infotrygdClient.hentStønader(personident, StonaderRequest.Stønadstype.GRUNNSTØNAD) } throws tilgangsavslagFraInfotrygd

        assertThatThrownBy { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) }
            .isSameAs(tilgangsavslagFraInfotrygd)
    }
}
