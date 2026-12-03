package no.nav.grunn.og.hjelpestonad.behandling

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskType
import efterlatte.prosessering.spring.TaskService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.oppretteBehandling.OpprettBehandlingService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2.HentInstitusjonsoppholdFraInst2Task
import no.nav.grunn.og.hjelpestonad.faktagrunnlag.pdl.PdlFaktagrunnlagService
import no.nav.grunn.og.hjelpestonad.felles.sikkerhet.SikkerhetContext
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.task.SendStartBehandlingTilInfotrygdFeedTask
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidService
import no.nav.grunn.og.hjelpestonad.vilkår.KopierVilkårService
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class OpprettBehandlingServiceTest {
    private val behandlingRepository = mockk<BehandlingRepository>(relaxed = true)
    private val pdlFaktagrunnlagService = mockk<PdlFaktagrunnlagService>(relaxed = true)
    private val taskService = mockk<TaskService>(relaxed = true)
    private val kopierVilkårService = mockk<KopierVilkårService>(relaxed = true)
    private val trygdetidService = mockk<TrygdetidService>(relaxed = true)
    private val opprettBehandlingService =
        OpprettBehandlingService(
            behandlingService = BehandlingService(behandlingRepository),
            lagBehandleSakOppgaveTask = mockk<LagBehandleSakOppgaveTask>(relaxed = true),
            endringshistorikkService = mockk<EndringshistorikkService>(relaxed = true),
            pdlFaktagrunnlagService = pdlFaktagrunnlagService,
            taskService = taskService,
            kopierVilkårService = kopierVilkårService,
            trygdetidService = trygdetidService,
        )

    @BeforeEach
    fun setUp() {
        mockkObject(SikkerhetContext)
        every { SikkerhetContext.hentSaksbehandler() } returns "Z123456"
        every { behandlingRepository.insert(any()) } answers { firstArg() }
        every { behandlingRepository.finnSisteIverksatteBehandling(any()) } returns null
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(SikkerhetContext)
    }

    @Test
    fun `opprettBehandling oppretter behandling med status UTREDES og resultat IKKE_SATT`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false

        val fagsakId = UUID.randomUUID()
        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = fagsakId)

        assertEquals(fagsakId, behandling.fagsakId)
        assertEquals(BehandlingStatus.UTREDES, behandling.status)
        assertEquals(BehandlingResultat.IKKE_SATT, behandling.resultat)
    }

    @Test
    fun `opprettBehandling innhenter faktagrunnlag fra PDL`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false

        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        verify { pdlFaktagrunnlagService.innhentFaktagrunnlagFraPdl(behandling) }
    }

    @Test
    fun `opprettBehandling sender startbehandling til Infotrygd for første behandling`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false
        val typer = mutableListOf<TaskType<UUID>>()
        val payloads = mutableListOf<UUID>()
        every { taskService.opprett(capture(typer), capture(payloads), any(), any()) } returns TaskId(1)

        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        val startbehandlingIndeks = typer.indexOfFirst { it.navn == SendStartBehandlingTilInfotrygdFeedTask.TYPE.navn }
        assertEquals(behandling.id, payloads[startbehandlingIndeks])
    }

    @Test
    fun `opprettBehandling ikke sender startbehandling for senere behandlinger`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false
        val forrigeBehandling = mockk<Behandling>()
        every { forrigeBehandling.id } returns UUID.randomUUID()
        every { behandlingRepository.finnSisteIverksatteBehandling(any()) } returns forrigeBehandling
        val typer = mutableListOf<TaskType<UUID>>()
        every { taskService.opprett(capture(typer), any<UUID>(), any(), any()) } returns TaskId(1)

        opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        assertEquals(listOf(HentInstitusjonsoppholdFraInst2Task.TYPE.navn), typer.map { it.navn })
    }

    @Test
    fun `opprettBehandling oppretter task som henter institusjonsopphold, også for senere behandlinger`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false
        val forrigeBehandling = mockk<Behandling>()
        every { forrigeBehandling.id } returns UUID.randomUUID()
        every { behandlingRepository.finnSisteIverksatteBehandling(any()) } returns forrigeBehandling

        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        verify(exactly = 1) { taskService.opprett(HentInstitusjonsoppholdFraInst2Task.TYPE, behandling.id, any(), any()) }
    }

    @Test
    fun `revurdering kopierer vilkårene fra forrige iverksatte behandling`() {
        // Arrange
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false
        val forrigeBehandlingId = UUID.randomUUID()
        val forrigeBehandling = mockk<Behandling>()
        every { forrigeBehandling.id } returns forrigeBehandlingId
        every { behandlingRepository.finnSisteIverksatteBehandling(any()) } returns forrigeBehandling

        // Act
        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        // Assert
        verify(exactly = 1) {
            kopierVilkårService.kopierFraForrigeBehandling(forrigeBehandlingId = forrigeBehandlingId, behandlingId = behandling.id)
        }
    }

    @Test
    fun `første behandling kopierer ingen vilkår`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false

        opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        verify(exactly = 0) { kopierVilkårService.kopierFraForrigeBehandling(any(), any()) }
    }

    @Test
    fun `revurdering kopierer trygdetid fra siste iverksatte behandling for samme fagsak`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false
        val fagsakId = UUID.randomUUID()
        val forrigeBehandlingId = UUID.randomUUID()
        val forrigeBehandling = mockk<Behandling>()
        every { forrigeBehandling.id } returns forrigeBehandlingId
        every { behandlingRepository.finnSisteIverksatteBehandling(fagsakId) } returns forrigeBehandling

        val behandling = opprettBehandlingService.opprettBehandling(fagsakId = fagsakId)

        verify(exactly = 1) { behandlingRepository.finnSisteIverksatteBehandling(fagsakId) }
        verify(exactly = 1) {
            trygdetidService.kopierPerioder(fraBehandlingId = forrigeBehandlingId, tilBehandlingId = behandling.id)
        }
    }

    @Test
    fun `første behandling kopierer ingen trygdetid`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns false

        opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID())

        verify(exactly = 0) { trygdetidService.kopierPerioder(any(), any()) }
    }

    @Test
    fun `opprettBehandling kaster feil når fagsaken har en åpen behandling`() {
        every { behandlingRepository.existsByFagsakIdAndStatusIsNot(any(), any()) } returns true

        assertThatThrownBy { opprettBehandlingService.opprettBehandling(fagsakId = UUID.randomUUID()) }
            .isInstanceOf(Feil::class.java)
            .hasMessageContaining("Finnes åpen behandling")

        verify(exactly = 0) { behandlingRepository.insert(any()) }
    }
}
