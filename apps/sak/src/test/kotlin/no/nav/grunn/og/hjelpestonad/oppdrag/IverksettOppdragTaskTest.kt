package no.nav.grunn.og.hjelpestonad.oppdrag

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.spring.TaskService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalførVedtaksbrevTask
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalførVedtaksbrevTask.JournalførVedtaksbrevTaskData
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import no.nav.grunn.og.hjelpestonad.vedtak.ResultatType
import no.nav.grunn.og.hjelpestonad.vedtak.Vedtak
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

class IverksettOppdragTaskTest {
    private val vedtakService = mockk<VedtakService>()
    private val oppdragIverksettingService = mockk<OppdragIverksettingService>()
    private val klokke = Clock.fixed(Instant.parse("2026-11-13T20:00:00Z"), ZoneOffset.UTC)
    private val taskService = mockk<TaskService>(relaxed = true)
    private val task = IverksettOppdragTask(oppdragIverksettingService, klokke, taskService, vedtakService)

    @Test
    fun `feil ved sending prøves igjen etter 15 minutter uten å opprette statustask`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        val sendingFeilet = IllegalStateException("Sending feilet")
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } throws sendingFeilet
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        assertThatThrownBy { task.utfor(kontekst) }.isSameAs(sendingFeilet)

        assertThat(task.retry.maxAntallFeil).isEqualTo(3)
        assertThat(task.retry.backoff(1)).isEqualTo(15.minutes)
        assertThat(task.retry.backoff(2)).isEqualTo(15.minutes)
        verifiserIngenNesteTask(kontekst)
        verifiserIngenJournalføringstask()
    }

    @Test
    fun `sendt oppdrag oppretter status-task etter 30 sekunder også utenfor åpningstid`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns
            Iverksettingsresultat.Sendt(oppdragResultat = oppdragResultat())
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        task.utfor(kontekst)

        verify(exactly = 1) {
            kontekst.opprettNesteTask(
                type = HentOppdragStatusTask.TYPE,
                payload = HentOppdragStatusTask.HentOppdragStatusTaskData(behandlingId),
                triggerTid = klokke.instant().plusSeconds(30),
            )
        }
        verifiserIngenJournalføringstask()
    }

    @Test
    fun `allerede iverksatt oppdrag på kø oppretter status-task, fordi testendepunktet ikke oppretter en`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns
            Iverksettingsresultat.AlleredeIverksatt(oppdragResultat = oppdragResultat(OppdragStatus.LAGT_PÅ_KØ))

        task.utfor(kontekst)

        verify(exactly = 1) {
            kontekst.opprettNesteTask(
                type = HentOppdragStatusTask.TYPE,
                payload = HentOppdragStatusTask.HentOppdragStatusTaskData(behandlingId),
                triggerTid = klokke.instant().plusSeconds(30),
            )
        }
        verifiserIngenJournalføringstask()
    }

    @Test
    fun `allerede kvittert OK overlater ferdigstilling til statustasken`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns
            Iverksettingsresultat.AlleredeIverksatt(oppdragResultat = oppdragResultat(OppdragStatus.KVITTERT_OK))
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        task.utfor(kontekst)

        verify(exactly = 1) {
            kontekst.opprettNesteTask(
                type = HentOppdragStatusTask.TYPE,
                payload = HentOppdragStatusTask.HentOppdragStatusTaskData(behandlingId),
                triggerTid = klokke.instant().plusSeconds(30),
            )
        }
        verifiserIngenJournalføringstask()
    }

    @Test
    fun `vedtak som ikke endrer utbetaling sendes ikke til oppdrag og går rett til journalføring`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId, ResultatType.AVSLÅTT)
        task.utfor(kontekst)

        verify(exactly = 0) { oppdragIverksettingService.iverksett(any(), any()) }
        verifiserJournalføringstaskOpprettet(behandlingId)
        verifiserIngenNesteTask(kontekst)
    }

    private fun vedtak(
        behandlingId: UUID,
        resultatType: ResultatType = ResultatType.INNVILGET,
    ): Vedtak = Vedtak(behandlingId = behandlingId, resultatType = resultatType, saksbehandlerIdent = "Z123456", opprettetAv = "Z123456")

    @Test
    fun `ingenting å sende oppretter ikke statustask`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns Iverksettingsresultat.IngentingÅSende

        task.utfor(kontekst)

        verifiserIngenNesteTask(kontekst)
    }

    @Test
    fun `oppdrag uten endring oppretter ikke statustask`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { oppdragIverksettingService.iverksett(behandlingId, "Z123456") } returns
            Iverksettingsresultat.IngenEndring(oppdragResultat = oppdragResultat(OppdragStatus.INGEN_ENDRING))
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        task.utfor(kontekst)

        verifiserIngenNesteTask(kontekst)
    }

    @Test
    fun `allerede iverksatt oppdrag overlater feilkvittering til statustasken`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { oppdragIverksettingService.iverksett(behandlingId, "Z123456") } returns
            Iverksettingsresultat.AlleredeIverksatt(oppdragResultat("KVITTERT_FUNKSJONELL_FEIL"))
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        task.utfor(kontekst)

        verify(exactly = 1) {
            kontekst.opprettNesteTask(
                type = HentOppdragStatusTask.TYPE,
                payload = HentOppdragStatusTask.HentOppdragStatusTaskData(behandlingId),
                triggerTid = klokke.instant().plusSeconds(30),
            )
        }
        verifiserIngenJournalføringstask()
    }

    @Test
    fun `payloadens saksbehandlerId sendes videre til iverksetting`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z654321"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns Iverksettingsresultat.IngentingÅSende

        task.utfor(kontekst)

        verify(exactly = 1) { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) }
    }

    private fun kontekst(
        behandlingId: UUID,
        saksbehandlerId: String,
    ) = mockk<TaskKontekst<IverksettOppdragTask.IverksettOppdragTaskData>>(relaxed = true) {
        every { this@mockk.payload } returns IverksettOppdragTask.IverksettOppdragTaskData(behandlingId, saksbehandlerId)
    }

    private fun verifiserIngenNesteTask(kontekst: TaskKontekst<IverksettOppdragTask.IverksettOppdragTaskData>) {
        verify(exactly = 0) {
            kontekst.opprettNesteTask<HentOppdragStatusTask.HentOppdragStatusTaskData>(any(), any(), any())
        }
    }

    private fun verifiserJournalføringstaskOpprettet(behandlingId: UUID) {
        verify(exactly = 1) {
            taskService.opprett(
                JournalførVedtaksbrevTask.TYPE,
                JournalførVedtaksbrevTaskData(behandlingId),
            )
        }
    }

    private fun verifiserIngenJournalføringstask() {
        verify(exactly = 0) {
            taskService.opprett(JournalførVedtaksbrevTask.TYPE, any(), any(), any())
        }
    }

    private fun oppdragResultat(status: String = OppdragStatus.OPPRETTET): OppdragResultat {
        val behandlingId = UUID.randomUUID()
        val utbetalingsoppdrag =
            lagUtbetalingsoppdrag(
                Oppdragsgrunnlag(
                    behandlingId = behandlingId,
                    eksternBehandlingId = 1L,
                    eksternFagsakId = 2L,
                    personIdent = "12345678910",
                    saksbehandlerId = "Z123456",
                    vedtaksdato = LocalDate.of(2026, 11, 1),
                    andelerTilkjentYtelse =
                        listOf(
                            AndelTilkjentYtelse(
                                beløp = 1000.toBigDecimal(),
                                fom = LocalDate.of(2026, 11, 1),
                                tom = LocalDate.of(2026, 11, 30),
                                kildeBehandlingId = behandlingId,
                            ),
                        ),
                ),
            ).utbetalingsoppdrag
        return OppdragResultat(
            behandlingId = behandlingId,
            fagsakId = UUID.randomUUID(),
            utbetalingsoppdrag = utbetalingsoppdrag,
            status = status,
            andeler = emptySet(),
        )
    }
}
