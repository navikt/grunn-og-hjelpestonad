package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.MockKVerificationScope
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingService
import no.nav.grunn.og.hjelpestonad.beslutter.TotrinnskontrollService
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragIverksettingService
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultat
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.Oppdragsgrunnlag
import no.nav.grunn.og.hjelpestonad.oppdrag.lagUtbetalingsoppdrag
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
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

class IverksettOppdragTaskTest {
    private val vedtakService = mockk<VedtakService>()
    private val oppdragIverksettingService = mockk<OppdragIverksettingService>()
    private val totrinnskontrollService = mockk<TotrinnskontrollService>()
    private val årsakBehandlingService = mockk<ÅrsakBehandlingService> { every { erMigrering(any()) } returns false }
    private val task = IverksettOppdragTask(oppdragIverksettingService, vedtakService, totrinnskontrollService, årsakBehandlingService)

    @Test
    fun `migrering sender oppdraget med systemet som saksbehandler`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { årsakBehandlingService.erMigrering(behandlingId) } returns true
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, "VL") } returns
            Iverksettingsresultat.Sendt(oppdragResultat = oppdragResultat())

        task.utfor(kontekst)

        verify(exactly = 1) { oppdragIverksettingService.iverksett(behandlingId, "VL") }
        verify(exactly = 0) { totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(any()) }
        verify(exactly = 1) {
            kontekst.opprettNesteTask(
                type = HentOppdragStatusTask.TYPE,
                payload = IverksettingTaskData(behandlingId),
                triggerTid = forventerTrettiSekundersDelayTriggertid(),
            )
        }
    }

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
        verifiserIngenStatustask(kontekst)
        verifiserIngenJournalføringstask(kontekst)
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
                payload = IverksettingTaskData(behandlingId),
                triggerTid = forventerTrettiSekundersDelayTriggertid(),
            )
        }
        verifiserIngenJournalføringstask(kontekst)
    }

    private fun MockKVerificationScope.forventerTrettiSekundersDelayTriggertid(): Instant = match { klokke -> klokke > Clock.systemDefaultZone().instant().plusSeconds(29) }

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
                payload = IverksettingTaskData(behandlingId),
                triggerTid = forventerTrettiSekundersDelayTriggertid(),
            )
        }
        verifiserIngenJournalføringstask(kontekst)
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
                payload = IverksettingTaskData(behandlingId),
                triggerTid = forventerTrettiSekundersDelayTriggertid(),
            )
        }
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `vedtak som ikke endrer utbetaling sendes ikke til oppdrag og går rett til journalføring`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId, ResultatType.AVSLÅTT)
        task.utfor(kontekst)

        verify(exactly = 0) { oppdragIverksettingService.iverksett(any(), any()) }
        verifiserJournalføringstaskOpprettet(kontekst, behandlingId)
        verifiserIngenStatustask(kontekst)
    }

    private fun vedtak(
        behandlingId: UUID,
        resultatType: ResultatType = ResultatType.INNVILGET,
    ): Vedtak = Vedtak(behandlingId = behandlingId, resultatType = resultatType, saksbehandlerIdent = "Z123456", opprettetAv = "Z123456")

    @Test
    fun `ingenting å sende går rett til journalføring uten statustask`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns Iverksettingsresultat.IngentingÅSende

        task.utfor(kontekst)

        verifiserJournalføringstaskOpprettet(kontekst, behandlingId)
        verifiserIngenStatustask(kontekst)
    }

    @Test
    fun `oppdrag uten endring går rett til journalføring uten statustask`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId, "Z123456")
        every { oppdragIverksettingService.iverksett(behandlingId, "Z123456") } returns
            Iverksettingsresultat.IngenEndring(oppdragResultat = oppdragResultat(OppdragStatus.INGEN_ENDRING))
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)

        task.utfor(kontekst)

        verifiserJournalføringstaskOpprettet(kontekst, behandlingId)
        verifiserIngenStatustask(kontekst)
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
                payload = IverksettingTaskData(behandlingId),
                triggerTid = forventerTrettiSekundersDelayTriggertid(),
            )
        }
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `saksbehandler som sendte til beslutter sendes videre til iverksetting`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z654321"
        val kontekst = kontekst(behandlingId, saksbehandlerId)
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId)
        every { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) } returns Iverksettingsresultat.IngentingÅSende

        task.utfor(kontekst)

        verify(exactly = 1) { oppdragIverksettingService.iverksett(behandlingId, saksbehandlerId) }
    }

    /** Payloaden har bare behandlingId. Tasken henter saksbehandleren som sendte til beslutter fra totrinnskontrollen. */
    private fun kontekst(
        behandlingId: UUID,
        saksbehandlerSomSendteTilBeslutter: String,
    ): TaskKontekst<IverksettingTaskData> {
        every { totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId) } returns saksbehandlerSomSendteTilBeslutter
        return mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns IverksettingTaskData(behandlingId)
            every { this@mockk.task.type } returns IverksettOppdragTask.TYPE.navn
        }
    }

    private fun verifiserIngenStatustask(kontekst: TaskKontekst<IverksettingTaskData>) {
        verify(exactly = 0) { kontekst.opprettNesteTask(HentOppdragStatusTask.TYPE, any(), any(), any()) }
    }

    private fun verifiserJournalføringstaskOpprettet(
        kontekst: TaskKontekst<IverksettingTaskData>,
        behandlingId: UUID,
    ) {
        verify(exactly = 1) {
            kontekst.opprettNesteTask(JournalførVedtaksbrevTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
    }

    private fun verifiserIngenJournalføringstask(kontekst: TaskKontekst<IverksettingTaskData>) {
        verify(exactly = 0) { kontekst.opprettNesteTask(JournalførVedtaksbrevTask.TYPE, any(), any(), any()) }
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
