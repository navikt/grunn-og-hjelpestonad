package no.nav.grunn.og.hjelpestonad.behandling

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import java.util.UUID
import kotlin.test.Test

class FerdigstillBehandlingTaskTest {
    private val behandlingService = mockk<BehandlingService>(relaxed = true)
    private val ferdigstillBehandlingTask = FerdigstillBehandlingTask(behandlingService)

    @Test
    fun `setter behandlingen til FERDIGSTILT`() {
        val behandlingId = UUID.randomUUID()

        ferdigstillBehandlingTask.utfor(kontekst(behandlingId))

        verify(exactly = 1) { behandlingService.oppdaterBehandlingStatus(behandlingId, BehandlingStatus.FERDIGSTILT) }
    }

    @Test
    fun `payload serialiseres med behandlingId`() {
        val behandlingId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")

        assertThat(FerdigstillBehandlingTask.TYPE.serialiser(FerdigstillBehandlingTask.FerdigstillBehandlingTaskData(behandlingId)))
            .isEqualTo("""{"behandlingId":"123e4567-e89b-12d3-a456-426614174000"}""")
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<FerdigstillBehandlingTask.FerdigstillBehandlingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns FerdigstillBehandlingTask.FerdigstillBehandlingTaskData(behandlingId)
        }
}
