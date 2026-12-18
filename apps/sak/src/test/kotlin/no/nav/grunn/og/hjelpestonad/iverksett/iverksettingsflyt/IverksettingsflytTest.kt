package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.time.Duration
import java.util.UUID
import kotlin.test.Test

class IverksettingsflytTest {
    @Test
    fun `iverksettingsflyten starter med å lage pdf`() {
        assertThat(hentFørsteIverksettingstask()).isEqualTo(LagPdfTask.TYPE)
    }

    @Test
    fun `etter pdf kommer iverksetting mot oppdrag`() {
        assertThat(hentNesteIverksettingstask(fullførtTasktype = LagPdfTask.TYPE.navn))
            .isEqualTo(NesteIverksettingstask(IverksettOppdragTask.TYPE))
    }

    @Test
    fun `sendt oppdrag venter 30 sekunder før statusen hentes`() {
        val iverksettingsresultat = Iverksettingsresultat.Sendt(oppdragResultat = mockk())

        assertThat(
            hentNesteIverksettingstask(
                fullførtTasktype = IverksettOppdragTask.TYPE.navn,
                iverksettingsresultat = iverksettingsresultat,
            ),
        ).isEqualTo(NesteIverksettingstask(HentOppdragStatusTask.TYPE, ventetid = Duration.ofSeconds(30)))
    }

    @Test
    fun `ingenting å sende går rett til journalføring`() {
        val iverksettingsresultat = Iverksettingsresultat.IngentingÅSende

        assertThat(
            hentNesteIverksettingstask(
                fullførtTasktype = IverksettOppdragTask.TYPE.navn,
                iverksettingsresultat = iverksettingsresultat,
            ),
        ).isEqualTo(NesteIverksettingstask(JournalførVedtaksbrevTask.TYPE))
    }

    @Test
    fun `kvittert oppdrag går videre til journalføring`() {
        assertThat(hentNesteIverksettingstask(fullførtTasktype = HentOppdragStatusTask.TYPE.navn))
            .isEqualTo(NesteIverksettingstask(JournalførVedtaksbrevTask.TYPE))
    }

    @Test
    fun `etter journalføring kommer distribusjon`() {
        assertThat(hentNesteIverksettingstask(fullførtTasktype = JournalførVedtaksbrevTask.TYPE.navn))
            .isEqualTo(NesteIverksettingstask(DistribuerVedtaksbrevTask.TYPE))
    }

    @Test
    fun `etter distribusjon ferdigstilles behandlingen`() {
        assertThat(hentNesteIverksettingstask(fullførtTasktype = DistribuerVedtaksbrevTask.TYPE.navn))
            .isEqualTo(NesteIverksettingstask(FerdigstillBehandlingTask.TYPE))
    }

    @Test
    fun `kvittert oppdrag for migrering hopper over vedtaksbrevet og ferdigstiller behandlingen`() {
        assertThat(hentNesteIverksettingstask(fullførtTasktype = HentOppdragStatusTask.TYPE.navn, erMigrering = true))
            .isEqualTo(NesteIverksettingstask(FerdigstillBehandlingTask.TYPE))
    }

    @Test
    fun `migrering uten oppdrag å sende er en systemfeil`() {
        assertThatThrownBy {
            hentNesteIverksettingstask(
                fullførtTasktype = IverksettOppdragTask.TYPE.navn,
                iverksettingsresultat = Iverksettingsresultat.IngentingÅSende,
                erMigrering = true,
            )
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Migrering fikk iverksettingsresultat=IngentingÅSende, men skal alltid sende oppdrag")
    }

    @Test
    fun `ukjent tasktype avvises uten å opprette neste task`() {
        val kontekst =
            mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
                every { task.type } returns "ukjentTask"
            }

        assertThatThrownBy { kontekst.opprettNesteIverksettingstask() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Tasktype=ukjentTask har ingen neste task i iverksettingsflyten")

        verify(exactly = 0) { kontekst.opprettNesteTask<Any>(any(), any(), any(), any()) }
    }

    @Test
    fun `manglende iverksettingsresultat avvises uten å opprette neste task`() {
        val kontekst =
            mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
                every { task.type } returns IverksettOppdragTask.TYPE.navn
            }

        assertThatThrownBy { kontekst.opprettNesteIverksettingstask() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Iverksettingsresultat mangler for tasktype=${IverksettOppdragTask.TYPE.navn}")

        verify(exactly = 0) { kontekst.opprettNesteTask<Any>(any(), any(), any(), any()) }
    }

    @Test
    fun `payload serialiseres med bare behandlingId`() {
        val behandlingId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")

        assertThat(LagPdfTask.TYPE.serialiser(IverksettingTaskData(behandlingId)))
            .isEqualTo("""{"behandlingId":"123e4567-e89b-12d3-a456-426614174000"}""")
    }
}
