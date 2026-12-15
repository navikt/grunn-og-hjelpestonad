package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class KonsistensavstemmingPlanleggingServiceTest {
    private val konsistensavstemmingPlanleggingRepository = mockk<KonsistensavstemmingPlanleggingRepository>()
    private val lagKonsistensavstemmingsplanTask = mockk<LagKonsistensavstemmingsplanTask>()
    private val avstemmingsdatoer = listOf(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 2, 2))

    @Test
    fun `aktivering oppretter bare første kommende task før klokken 22`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns null
        every { lagKonsistensavstemmingsplanTask.opprett(any(), any()) } returns TaskId(1)

        planleggingService("2027-01-07T20:59:59Z").aktiver()

        verify(exactly = 1) { lagKonsistensavstemmingsplanTask.opprett(any(), Instant.parse("2027-01-07T21:00:00Z")) }
        verify(exactly = 1) { lagKonsistensavstemmingsplanTask.opprett(any(), any()) }
    }

    @Test
    fun `aktivering utelater kjøretidspunkter som er passert eller nådd`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns null
        every { lagKonsistensavstemmingsplanTask.opprett(any(), any()) } returns TaskId(1)

        planleggingService("2027-01-07T21:00:00Z").aktiver()

        verify(exactly = 1) { lagKonsistensavstemmingsplanTask.opprett(any(), Instant.parse("2027-02-02T21:00:00Z")) }
    }

    @Test
    fun `allerede aktivert kjede oppretter ingen ny task`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns avstemmingsdatoer.first()

        planleggingService("2027-01-01T12:00:00Z").aktiver()

        verify { lagKonsistensavstemmingsplanTask wasNot Called }
    }

    @Test
    fun `fullføring velger første dato etter fullført dato fra gjeldende liste`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns LocalDate.of(2027, 1, 7)
        every { lagKonsistensavstemmingsplanTask.opprett(any(), any()) } returns TaskId(1)

        planleggingService("2027-03-01T12:00:00Z").opprettNesteKjøring(LocalDate.of(2027, 1, 7))

        verify(exactly = 1) { lagKonsistensavstemmingsplanTask.opprett(any(), Instant.parse("2027-02-02T21:00:00Z")) }
    }

    @Test
    fun `fullføring oppretter ikke enda en task når neste dato allerede er aktivert`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns LocalDate.of(2027, 2, 2)

        planleggingService("2027-01-07T22:00:00Z").opprettNesteKjøring(LocalDate.of(2027, 1, 7))

        verify { lagKonsistensavstemmingsplanTask wasNot Called }
    }

    @Test
    fun `siste dato avslutter kjeden uten ny task`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns avstemmingsdatoer.last()

        planleggingService("2027-02-02T22:00:00Z").opprettNesteKjøring(avstemmingsdatoer.last())

        verify { lagKonsistensavstemmingsplanTask wasNot Called }
    }

    @Test
    fun `utløpt datoliste avvises uten taskopprettelse`() {
        every { konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() } returns null

        assertThatThrownBy { planleggingService("2027-02-02T21:00:00Z").aktiver() }.isInstanceOf(Feil::class.java)

        verify { lagKonsistensavstemmingsplanTask wasNot Called }
    }

    private fun planleggingService(tidspunkt: String) =
        KonsistensavstemmingPlanleggingService(
            konsistensavstemmingPlanleggingRepository = konsistensavstemmingPlanleggingRepository,
            lagKonsistensavstemmingsplanTask = lagKonsistensavstemmingsplanTask,
            clock = Clock.fixed(Instant.parse(tidspunkt), ZoneId.of("Europe/Oslo")),
            avstemmingsdatoer = avstemmingsdatoer,
        )
}
