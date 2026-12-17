package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.spring.TaskService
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
import java.time.LocalDateTime

class KonsistensavstemmingPlanleggingServiceTest {
    private val konsistensavstemmingPlanleggingRepository = mockk<KonsistensavstemmingPlanleggingRepository>()
    private val taskService = mockk<TaskService>()
    private val avstemmingsdatoer = listOf(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 2, 2))

    @Test
    fun `aktivering oppretter bare første kommende task før klokken 22`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns null
        every { taskService.opprett(LagKonsistensavstemmingsplanTask.TYPE, any(), any()) } returns TaskId(1)

        planleggingService("2027-01-07T20:59:59Z").aktiver()

        verifiserPlanlagtTask(LocalDateTime.of(2027, 1, 7, 22, 0))
        verify(exactly = 1) { taskService.opprett(LagKonsistensavstemmingsplanTask.TYPE, any(), any()) }
    }

    @Test
    fun `aktivering utelater kjøretidspunkter som er passert eller nådd`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns null
        every { taskService.opprett(LagKonsistensavstemmingsplanTask.TYPE, any(), any()) } returns TaskId(1)

        planleggingService("2027-01-07T21:00:00Z").aktiver()

        verifiserPlanlagtTask(LocalDateTime.of(2027, 2, 2, 22, 0))
    }

    @Test
    fun `allerede aktivert kjede oppretter ingen ny task`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns avstemmingsdatoer.first()

        planleggingService("2027-01-01T12:00:00Z").aktiver()

        verify { taskService wasNot Called }
    }

    @Test
    fun `fullføring velger første dato etter fullført dato fra gjeldende liste`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns LocalDate.of(2027, 1, 7)
        every { taskService.opprett(LagKonsistensavstemmingsplanTask.TYPE, any(), any()) } returns TaskId(1)

        planleggingService("2027-03-01T12:00:00Z").opprettNesteKjøring(LocalDate.of(2027, 1, 7))

        verifiserPlanlagtTask(LocalDateTime.of(2027, 2, 2, 22, 0))
    }

    @Test
    fun `fullføring oppretter ikke enda en task når neste dato allerede er aktivert`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns LocalDate.of(2027, 2, 2)

        planleggingService("2027-01-07T22:00:00Z").opprettNesteKjøring(LocalDate.of(2027, 1, 7))

        verify { taskService wasNot Called }
    }

    @Test
    fun `siste dato gir feil når neste kjøring ikke er planlagt`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns avstemmingsdatoer.last()

        assertThatThrownBy { planleggingService("2027-02-02T22:00:00Z").opprettNesteKjøring(avstemmingsdatoer.last()) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Ingen konsistensavstemmingsdato er definert etter 2027-02-02")

        verify { taskService wasNot Called }
    }

    @Test
    fun `utløpt datoliste avvises uten taskopprettelse`() {
        every { konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() } returns null

        assertThatThrownBy { planleggingService("2027-02-02T21:00:00Z").aktiver() }.isInstanceOf(Feil::class.java)

        verify { taskService wasNot Called }
    }

    private fun verifiserPlanlagtTask(avstemmingstidspunkt: LocalDateTime) {
        verify(exactly = 1) {
            taskService.opprett(
                type = LagKonsistensavstemmingsplanTask.TYPE,
                payload = match { it.avstemmingstidspunkt == avstemmingstidspunkt },
                triggerTid = avstemmingstidspunkt.atZone(OSLO_TIDSSONE).toInstant(),
            )
        }
    }

    private fun planleggingService(tidspunkt: String) =
        KonsistensavstemmingPlanleggingService(
            konsistensavstemmingPlanleggingRepository = konsistensavstemmingPlanleggingRepository,
            taskService = taskService,
            clock = Clock.fixed(Instant.parse(tidspunkt), OSLO_TIDSSONE),
            avstemmingsdatoer = avstemmingsdatoer,
        )
}
