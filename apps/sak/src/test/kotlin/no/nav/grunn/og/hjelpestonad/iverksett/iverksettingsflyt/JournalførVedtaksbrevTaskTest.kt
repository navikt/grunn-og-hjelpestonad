package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.iverksett.brev.DokarkivClient
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalføringService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalpostForBehandling
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalpostForBehandlingService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.ArkiverDokumentResponse
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.AvsenderMottaker
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.AvsenderMottakerIdType
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.DokumentInfoResponse
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.JournalpostRequest
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.JournalpostType
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import java.util.UUID
import kotlin.test.Test

class JournalførVedtaksbrevTaskTest {
    private val dokarkivClient = mockk<DokarkivClient>()
    private val journalføringService = mockk<JournalføringService>()
    private val journalpostForBehandlingService = mockk<JournalpostForBehandlingService>()
    private val unleashService = mockk<UnleashService>()
    private val journalførVedtaksbrevTask =
        JournalførVedtaksbrevTask(
            dokarkivClient = dokarkivClient,
            journalføringService = journalføringService,
            journalpostForBehandlingService = journalpostForBehandlingService,
            unleashService = unleashService,
        )

    @BeforeEach
    fun setup() {
        every { unleashService.erAktivert(any()) } returns true
    }

    @Test
    fun `doTask skal journalføre vedtaksbrev for én mottaker`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        val journalpostRequest = lagJournalpostRequest(behandlingId, 0)

        every { journalføringService.lagJournalføringRequester(behandlingId) } returns listOf(journalpostRequest)
        every { dokarkivClient.arkiverDokument(journalpostRequest, true) } returns lagArkiverDokumentResponse("123456")
        every { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123456") } returns
            JournalpostForBehandling(behandlingId = behandlingId, journalpostId = "123456")

        journalførVedtaksbrevTask.utfor(kontekst)

        verify(exactly = 1) { journalføringService.lagJournalføringRequester(behandlingId) }
        verify(exactly = 1) { dokarkivClient.arkiverDokument(journalpostRequest, true) }
        verify(exactly = 1) { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123456") }
        verifiserDistribusjonstaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `hopper over journalføring men starter distribusjon når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        every { unleashService.erAktivert(FeatureToggle.JOURNALFØR) } returns false

        journalførVedtaksbrevTask.utfor(kontekst)

        verify(exactly = 0) { journalføringService.lagJournalføringRequester(any()) }
        verify(exactly = 0) { dokarkivClient.arkiverDokument(any(), any()) }
        verifiserDistribusjonstaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `starter ikke distribusjon når journalføring feiler`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        val journalpostRequest = lagJournalpostRequest(behandlingId, 0)
        val journalføringFeil = IllegalStateException("Journalføring feilet")
        every { journalføringService.lagJournalføringRequester(behandlingId) } returns listOf(journalpostRequest)
        every { dokarkivClient.arkiverDokument(journalpostRequest, true) } throws journalføringFeil

        assertThatThrownBy {
            journalførVedtaksbrevTask.utfor(kontekst)
        }.isSameAs(journalføringFeil)

        verify(exactly = 0) { kontekst.opprettNesteTask(DistribuerVedtaksbrevTask.TYPE, any(), any(), any()) }
    }

    @Test
    fun `doTask skal journalføre vedtaksbrev for flere mottakere`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        val request1 = lagJournalpostRequest(behandlingId, 0)
        val request2 = lagJournalpostRequest(behandlingId, 1)

        every { journalføringService.lagJournalføringRequester(behandlingId) } returns listOf(request1, request2)
        every { dokarkivClient.arkiverDokument(request1, true) } returns lagArkiverDokumentResponse("123456")
        every { dokarkivClient.arkiverDokument(request2, true) } returns lagArkiverDokumentResponse("123457")
        every { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123456") } returns
            JournalpostForBehandling(behandlingId = behandlingId, journalpostId = "123456")
        every { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123457") } returns
            JournalpostForBehandling(behandlingId = behandlingId, journalpostId = "123457")

        journalførVedtaksbrevTask.utfor(kontekst)

        verify(exactly = 1) { journalføringService.lagJournalføringRequester(behandlingId) }
        verify(exactly = 1) { dokarkivClient.arkiverDokument(request1, true) }
        verify(exactly = 1) { dokarkivClient.arkiverDokument(request2, true) }
        verify(exactly = 1) { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123456") }
        verify(exactly = 1) { journalpostForBehandlingService.lagreJournalpostId(behandlingId, "123457") }
    }

    @Test
    fun `payload serialiseres med behandlingId`() {
        val behandlingId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
        val payload = IverksettingTaskData(behandlingId)

        assertThat(JournalførVedtaksbrevTask.TYPE.serialiser(payload))
            .isEqualTo("""{"behandlingId":"123e4567-e89b-12d3-a456-426614174000"}""")
    }

    @Test
    fun `TYPE konstant skal være korrekt`() {
        assertThat(JournalførVedtaksbrevTask.TYPE.navn).isEqualTo("journalførVedtaksbrev")
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns IverksettingTaskData(behandlingId)
            every { this@mockk.task.type } returns JournalførVedtaksbrevTask.TYPE.navn
        }

    private fun verifiserDistribusjonstaskOpprettet(
        kontekst: TaskKontekst<IverksettingTaskData>,
        behandlingId: UUID,
    ) {
        verify(exactly = 1) {
            kontekst.opprettNesteTask(DistribuerVedtaksbrevTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
    }

    private fun lagJournalpostRequest(
        behandlingId: UUID,
        mottakerIndeks: Int,
    ) = JournalpostRequest(
        journalpostType = JournalpostType.UTGAAENDE,
        avsenderMottaker =
            AvsenderMottaker(
                id = "12345678901",
                idType = AvsenderMottakerIdType.FNR,
                navn = "Test Person",
            ),
        tema = "EYO",
        tittel = "Vedtak om innvilget stønad til barnetilsyn",
        eksternReferanseId = "$behandlingId-vedtaksbrev-mottaker$mottakerIndeks",
    )

    private fun lagArkiverDokumentResponse(journalpostId: String) =
        ArkiverDokumentResponse(
            dokumenter = listOf(DokumentInfoResponse(dokumentInfoId = "123")),
            journalpostId = journalpostId,
            journalpostferdigstilt = true,
        )
}
