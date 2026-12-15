package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

class LagKonsistensavstemmingsplanTaskTest {
    private val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
    private val taskProdusent = mockk<TaskProdusent>(relaxed = true)
    private val lagKonsistensavstemmingsplanTaskData = LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), LocalDateTime.of(2027, 1, 7, 22, 0))

    @BeforeEach
    fun settOpp() {
        every { konsistensavstemmingService.erAvstemmingsplanOpprettet(any()) } returns false
    }

    @Test
    fun `manuell kjøring før avtalt tidspunkt avvises før uttrekk lagring eller nye tasker`() {
        assertThatThrownBy {
            kjørPlanTask("2027-01-07T20:59:59Z")
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Konsistensavstemming kan ikke starte før avtalt avstemmingstidspunkt")

        verify {
            konsistensavstemmingService wasNot Called
            taskProdusent wasNot Called
        }
    }

    @Test
    fun `kjøring på og etter avtalt tidspunkt bruker avtalt dato også ved forsinkelse`() {
        val konsistensavstemmingsplan =
            Konsistensavstemmingsplan(
                lagKonsistensavstemmingsplanTaskData.transaksjonId,
                lagKonsistensavstemmingsplanTaskData.avstemmingstidspunkt,
                mapOf(1 to listOf(UUID.randomUUID())),
            )
        every {
            konsistensavstemmingService.opprettAvstemmingsplan(lagKonsistensavstemmingsplanTaskData.transaksjonId, lagKonsistensavstemmingsplanTaskData.avstemmingstidspunkt)
        } returns konsistensavstemmingsplan

        kjørPlanTask("2027-01-07T21:00:00Z")
        kjørPlanTask("2027-01-09T12:00:00Z")

        verify(exactly = 2) {
            taskProdusent.opprett(any(), StartKonsistensavstemmingTask.TYPE, konsistensavstemmingsplan, any(), any())
        }
    }

    private fun kjørPlanTask(tidspunkt: String) {
        LagKonsistensavstemmingsplanTask(
            konsistensavstemmingService = konsistensavstemmingService,
            taskService = mockk(),
            clock = Clock.fixed(Instant.parse(tidspunkt), ZoneId.of("Europe/Oslo")),
        ).utfor(TaskKontekst(mockk(), lagKonsistensavstemmingsplanTaskData, mockk(), taskProdusent))
    }
}
