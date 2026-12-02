package no.nav.grunn.og.hjelpestonad.brev

import EnhetResponse
import SaksbehandlerResponse
import efterlatte.prosessering.spring.TaskService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStegService
import no.nav.grunn.og.hjelpestonad.brev.domain.BrevRequest
import no.nav.grunn.og.hjelpestonad.brev.domain.BrevmalDto
import no.nav.grunn.og.hjelpestonad.brev.domain.InformasjonOmBrukerDto
import no.nav.grunn.og.hjelpestonad.brev.domain.TekstbolkDto
import no.nav.grunn.og.hjelpestonad.felles.sikkerhet.SikkerhetContext
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.IkkeAnsvarligSaksbehandlerFeil
import no.nav.grunn.og.hjelpestonad.oppgave.AnsvarligSaksbehandlerService
import no.nav.grunn.og.hjelpestonad.saksbehandler.EntraProxyClient
import no.nav.grunn.og.hjelpestonad.task.LagPdfOgStartIverksettingTask
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.springframework.data.repository.findByIdOrNull
import java.util.UUID
import kotlin.test.Test

class BrevServiceTest {
    private val brevRepository = mockk<BrevRepository>(relaxed = true)
    private val behandlingStegService = mockk<BehandlingStegService>(relaxed = true)
    private val entraProxyClient = mockk<EntraProxyClient>()
    private val ansvarligSaksbehandlerService = mockk<AnsvarligSaksbehandlerService>(relaxed = true)
    private val taskService = mockk<TaskService>(relaxed = true)
    private val brevService =
        BrevService(brevRepository, behandlingStegService, entraProxyClient, ansvarligSaksbehandlerService, taskService)

    @Test
    fun `mellomlagreBrev insert når brev ikke finnes`() {
        val behandlingId = UUID.randomUUID()
        val brevRequest = gyldigBrevRequest()

        every { brevRepository.existsById(behandlingId) } returns false
        coEvery { brevRepository.insert(any()) } answers {
            firstArg<Brev>()
        }

        brevService.mellomlagreBrev(behandlingId, brevRequest)

        verify(exactly = 1) {
            brevRepository.insert(
                match {
                    it.behandlingId == behandlingId &&
                        it.brevJson == brevRequest
                },
            )
        }

        verify(exactly = 0) {
            brevRepository.update(any())
        }
    }

    @Test
    fun `mellomlagreBrev update når brev finnes`() {
        val behandlingId = UUID.randomUUID()
        val brevRequest = gyldigBrevRequest()

        every { brevRepository.existsById(behandlingId) } returns true
        coEvery { brevRepository.update(any()) } answers {
            firstArg<Brev>()
        }

        brevService.mellomlagreBrev(behandlingId, brevRequest)

        verify(exactly = 1) {
            brevRepository.update(
                match {
                    it.behandlingId == behandlingId &&
                        it.brevJson == brevRequest
                },
            )
        }

        verify(exactly = 0) {
            brevRepository.insert(any())
        }
    }

    @Test
    fun `hentBrev returnerer brev når det finnes`() {
        val behandlingId = UUID.randomUUID()
        val brev = Brev(behandlingId = behandlingId, brevJson = gyldigBrevRequest())

        every { brevRepository.findByIdOrNull(behandlingId) } returns brev
        val result = brevService.hentBrev(behandlingId)

        assertThat(result).isEqualTo(brev)
    }

    @Test
    fun `mellomlagreBrev kaster feil når behandling ikke er redigerbar`() {
        val behandlingId = UUID.randomUUID()
        val brevRequest = gyldigBrevRequest()

        every { behandlingStegService.validerKanEndreSteg(behandlingId, BehandlingSteg.VEDTAK_OG_BREV) } throws Feil("Behandlingen er ikke redigerbar. Status: FATTER_VEDTAK")

        assertThatThrownBy { brevService.mellomlagreBrev(behandlingId, brevRequest) }
            .isInstanceOf(Feil::class.java)
            .hasMessageContaining("Behandlingen er ikke redigerbar")
    }

    @Test
    fun `mellomlagreBrev kaster ManglerTilgang når bruker ikke er ansvarlig saksbehandler`() {
        val behandlingId = UUID.randomUUID()
        val brevRequest = gyldigBrevRequest()

        every { ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId) } throws
            IkkeAnsvarligSaksbehandlerFeil("Innlogget saksbehandler er ikke ansvarlig saksbehandler for behandling $behandlingId")

        assertThatThrownBy { brevService.mellomlagreBrev(behandlingId, brevRequest) }
            .isInstanceOf(IkkeAnsvarligSaksbehandlerFeil::class.java)
            .hasMessageContaining("ikke ansvarlig saksbehandler")
    }

    @Test
    fun `hentBrev returnerer null når brev ikke finnes`() {
        val behandlingId = UUID.randomUUID()

        every { brevRepository.findByIdOrNull(behandlingId) } returns null
        val result = brevService.hentBrev(behandlingId)

        assertThat(result).isNull()
    }

    @Test
    fun `oppdaterBeslutterForBrev lagrer beslutter og oppretter brev-task`() {
        mockkObject(SikkerhetContext)
        every { SikkerhetContext.hentSaksbehandler() } returns "Z999999"
        val behandlingId = UUID.randomUUID()
        every { entraProxyClient.hentSaksbehandlerInfo(any()) } returns saksbehandlerResponse()
        every { brevRepository.findByIdOrNull(behandlingId) } returns Brev(behandlingId = behandlingId, brevJson = gyldigBrevRequest())
        every { brevRepository.update(any()) } answers { firstArg<Brev>() }

        brevService.oppdaterLagBeslutterPdfOgStartIverksetttingsTaskflyt(behandlingId)

        verify(exactly = 1) { brevRepository.update(match { it.beslutter == "Fornavn Etternavn" && it.beslutterEnhetnummer == "4415" }) }
        verify(exactly = 1) {
            taskService.opprett(LagPdfOgStartIverksettingTask.TYPE, match<LagPdfOgStartIverksettingTask.LagBrevPdfTaskData> { it.behandlingId == behandlingId })
        }

        unmockkObject(SikkerhetContext)
    }

    @Test
    fun `oppdaterBeslutterForBrev oppretter ikke task når brev mangler`() {
        val behandlingId = UUID.randomUUID()
        every { entraProxyClient.hentSaksbehandlerInfo(any()) } returns saksbehandlerResponse()
        every { brevRepository.findByIdOrNull(behandlingId) } returns null

        assertThatThrownBy { brevService.oppdaterLagBeslutterPdfOgStartIverksetttingsTaskflyt(behandlingId) }
            .isInstanceOf(IllegalStateException::class.java)

        verify(exactly = 0) { taskService.opprett<Any>(any(), any(), any(), any()) }
    }

    private fun saksbehandlerResponse() =
        SaksbehandlerResponse(
            navIdent = "Z999999",
            visningNavn = "Fornavn Etternavn",
            fornavn = "Fornavn",
            etternavn = "Etternavn",
            tIdent = "Z999999",
            epost = "fornavn.etternavn@nav.no",
            enhet = EnhetResponse(enhetnummer = "4415", navn = "Nav Molde"),
        )

    private fun gyldigBrevRequest() =
        BrevRequest(
            brevmal =
                BrevmalDto(
                    tittel = "Tittel",
                    informasjonOmBruker =
                        InformasjonOmBrukerDto(
                            navn = "Navn",
                            fnr = "12345678910",
                        ),
                    fastTekstAvslutning =
                        listOf(
                            TekstbolkDto(
                                underoverskrift = "Avslutning",
                                innhold = "Innhold",
                            ),
                        ),
                ),
            fritekstbolker =
                listOf(
                    TekstbolkDto(
                        underoverskrift = "Fritekst",
                        innhold = "Mer innhold",
                    ),
                ),
        )
}
