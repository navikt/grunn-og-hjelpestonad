package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import org.assertj.core.api.Assertions.assertThat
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
        assertThat(Iverksettingssteg.LagPdf.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(IverksettOppdragTask.TYPE))
    }

    @Test
    fun `sendt oppdrag venter 30 sekunder før statusen hentes`() {
        val iverksettingssteg = Iverksettingssteg.IverksettOppdrag(true)

        assertThat(iverksettingssteg.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(HentOppdragStatusTask.TYPE, ventetid = Duration.ofSeconds(30)))
    }

    @Test
    fun `ingenting å sende går rett til journalføring`() {
        val iverksettingssteg = Iverksettingssteg.IverksettOppdrag(false)

        assertThat(iverksettingssteg.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(JournalførVedtaksbrevTask.TYPE))
    }

    @Test
    fun `kvittert oppdrag går videre til journalføring`() {
        assertThat(Iverksettingssteg.HentOppdragStatus.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(JournalførVedtaksbrevTask.TYPE))
    }

    @Test
    fun `etter journalføring kommer distribusjon`() {
        assertThat(Iverksettingssteg.JournalførVedtaksbrev.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(DistribuerVedtaksbrevTask.TYPE))
    }

    @Test
    fun `etter distribusjon ferdigstilles behandlingen`() {
        assertThat(Iverksettingssteg.DistribuerVedtaksbrev.hentNesteIverksettingstask())
            .isEqualTo(NesteIverksettingstask(FerdigstillBehandlingTask.TYPE))
    }

    @Test
    fun `payload serialiseres med bare behandlingId`() {
        val behandlingId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")

        assertThat(LagPdfTask.TYPE.serialiser(IverksettingTaskData(behandlingId)))
            .isEqualTo("""{"behandlingId":"123e4567-e89b-12d3-a456-426614174000"}""")
    }
}
