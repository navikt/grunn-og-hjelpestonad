package no.nav.grunn.og.hjelpestonad.vilkår

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.ApplicationLocalSetup
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseController
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseService
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterController
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterService
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapController
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID

/**
 * Beslutter leser vilkårene i totrinnskontrollen, men kan ikke lagre eller slette dem. Lesetilgang leser det samme.
 * Kjører med ekte method security og sikkerhetsfilter. Hver 403 på lagring og sletting har en kontroll
 * der saksbehandler med samme csrf og body kommer forbi rollesjekken, slik at 403 bare kan komme fra rollen.
 */
@WebMvcTest(
    controllers = [
        VilkårMedlemskapController::class,
        VilkårDiagnoseController::class,
        VilkårEkstrautgifterController::class,
    ],
)
@ContextConfiguration(classes = [ApplicationLocalSetup::class])
@Import(VilkårBeslutterTilgangTest.MetodesikkerhetConfig::class)
@AutoConfigureMockMvc
@ActiveProfiles("integrasjonstest")
class VilkårBeslutterTilgangTest {
    @TestConfiguration
    @EnableMethodSecurity(prePostEnabled = true)
    open class MetodesikkerhetConfig

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockkBean(relaxed = true)
    private lateinit var tilgangService: TilgangService

    @MockkBean
    private lateinit var vilkårMedlemskapService: VilkårMedlemskapService

    @MockkBean
    private lateinit var vilkårDiagnoseService: VilkårDiagnoseService

    @MockkBean
    private lateinit var vilkårEkstrautgifterService: VilkårEkstrautgifterService

    private val behandlingId = UUID.randomUUID()
    private val vilkårPeriodeId = UUID.randomUUID()
    private val avslag = ManglerTilgangTilPersonFeil(avvisningskode = null)

    enum class VilkårEndepunkt(
        val sti: String,
        val gyldigRequestJson: String,
    ) {
        MEDLEMSKAP("medlemskap", """{"regelverk":"NASJONALE_REGLER","vurdering":"JA","begrunnelse":"Test"}"""),
        DIAGNOSE("diagnose", """{"kode":"L40","vurdering":"JA","begrunnelse":"Test"}"""),
        EKSTRAUTGIFTER("ekstrautgifter", """{"vurdering":"NEI","begrunnelse":"Test"}"""),
    }

    @BeforeEach
    fun stubbHentingAvPerioder() {
        every { vilkårMedlemskapService.hentPerioder(behandlingId) } returns emptyList()
        every { vilkårDiagnoseService.hentPerioder(behandlingId) } returns emptyList()
        every { vilkårEkstrautgifterService.hentPerioder(behandlingId) } returns emptyList()
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["BESLUTTER"])
    fun `beslutter med tilgang får hente vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        mockMvc.get(url(vilkårEndepunkt)).andExpect { status { isOk() } }

        verify(exactly = 1) { tilgangService.validerTilgangTilBehandling(behandlingId) }
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["LESETILGANG"])
    fun `lesetilgang med tilgang får hente vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        mockMvc.get(url(vilkårEndepunkt)).andExpect { status { isOk() } }

        verify(exactly = 1) { tilgangService.validerTilgangTilBehandling(behandlingId) }
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["BESLUTTER"])
    fun `personavslag gir 403 for beslutter og henter ikke vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        every { tilgangService.validerTilgangTilBehandling(behandlingId) } throws avslag

        mockMvc.get(url(vilkårEndepunkt)).andExpect { status { isForbidden() } }

        verifyIngenPerioderHentet()
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser
    fun `bruker uten rolle får ikke hente vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        mockMvc.get(url(vilkårEndepunkt)).andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilBehandling(any()) }
        verifyIngenPerioderHentet()
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["BESLUTTER", "LESETILGANG"])
    fun `beslutter og lesetilgang får ikke lagre vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        lagre(vilkårEndepunkt).andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilBehandling(any()) }
        verifyIngenEndringer()
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["BESLUTTER", "LESETILGANG"])
    fun `beslutter og lesetilgang får ikke slette vilkåret`(vilkårEndepunkt: VilkårEndepunkt) {
        slett(vilkårEndepunkt).andExpect { status { isForbidden() } }

        verify(exactly = 0) { tilgangService.validerTilgangTilBehandling(any()) }
        verifyIngenEndringer()
    }

    @ParameterizedTest
    @EnumSource(VilkårEndepunkt::class)
    @WithMockUser(roles = ["SAKSBEHANDLER"])
    fun `saksbehandler kommer forbi rollesjekken på lagring og sletting`(vilkårEndepunkt: VilkårEndepunkt) {
        every { tilgangService.validerTilgangTilBehandling(behandlingId) } throws avslag

        lagre(vilkårEndepunkt).andExpect { status { isForbidden() } }
        slett(vilkårEndepunkt).andExpect { status { isForbidden() } }

        verify(exactly = 2) { tilgangService.validerTilgangTilBehandling(behandlingId) }
        verifyIngenEndringer()
    }

    private fun url(vilkårEndepunkt: VilkårEndepunkt) = "/api/behandling/$behandlingId/vilkar/${vilkårEndepunkt.sti}"

    private fun lagre(vilkårEndepunkt: VilkårEndepunkt): ResultActionsDsl =
        mockMvc.post(url(vilkårEndepunkt)) {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = vilkårEndepunkt.gyldigRequestJson
        }

    private fun slett(vilkårEndepunkt: VilkårEndepunkt): ResultActionsDsl = mockMvc.delete("${url(vilkårEndepunkt)}/$vilkårPeriodeId") { with(csrf()) }

    private fun verifyIngenPerioderHentet() {
        verify(exactly = 0) { vilkårMedlemskapService.hentPerioder(any()) }
        verify(exactly = 0) { vilkårDiagnoseService.hentPerioder(any()) }
        verify(exactly = 0) { vilkårEkstrautgifterService.hentPerioder(any()) }
    }

    private fun verifyIngenEndringer() {
        verify(exactly = 0) { vilkårMedlemskapService.lagrePeriode(any(), any()) }
        verify(exactly = 0) { vilkårDiagnoseService.lagrePeriode(any(), any()) }
        verify(exactly = 0) { vilkårEkstrautgifterService.lagrePeriode(any(), any()) }
        verify(exactly = 0) { vilkårMedlemskapService.slettPeriode(any(), any()) }
        verify(exactly = 0) { vilkårDiagnoseService.slettPeriode(any(), any()) }
        verify(exactly = 0) { vilkårEkstrautgifterService.slettPeriode(any(), any()) }
    }
}
