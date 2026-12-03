package no.nav.grunn.og.hjelpestonad.tilgangskontroll

import no.nav.grunn.og.hjelpestonad.beslutter.BeslutterController
import no.nav.grunn.og.hjelpestonad.security.Rolle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager
import org.springframework.security.util.SimpleMethodInvocation
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.bind.annotation.RestController
import java.lang.reflect.Method

/**
 * Sikrer at hvert REST-endepunkt er plassert: enten sjekker det tilgang til person via TilgangService,
 * eller det er bevisst unntatt. Et nytt endepunkt får testen til å feile til det er klassifisert.
 * Se ADR-0009.
 *
 * Registeret holder også oversikt over hvilke endepunkter rollene beslutter og lesetilgang slipper inn på.
 * Beslutter leser vilkår og trygdetid i totrinnskontrollen, men endrer dem ikke.
 * Lesetilgang leser det samme som beslutter, men gjør ingen av beslutterens handlinger.
 */
class EndepunktRegisterTest {
    @Test
    fun `alle endepunkter er klassifisert`() {
        val funnet = alleHandlere()

        val ikkeKlassifisert = funnet - (MED_PERSONSJEKK + UTEN_PERSONSJEKK)
        val finnesIkke = (MED_PERSONSJEKK + UTEN_PERSONSJEKK) - funnet

        assertTrue(
            ikkeKlassifisert.isEmpty(),
            "Nye endepunkter må kalle tilgangService.validerTilgangTil…() og legges i MED_PERSONSJEKK, " +
                "eller legges i UTEN_PERSONSJEKK med begrunnelse (se ADR-0009): $ikkeKlassifisert",
        )
        assertTrue(finnesIkke.isEmpty(), "Endepunkter i listene som ikke finnes lenger: $finnesIkke")
    }

    @Test
    fun `ingen endepunkter står i begge listene`() {
        assertEquals(emptySet<String>(), MED_PERSONSJEKK intersect UTEN_PERSONSJEKK)
    }

    @Test
    fun `beslutter tilbyr bare sending beslutning og status`() {
        val stier =
            BeslutterController::class.java.declaredMethods
                .mapNotNull { AnnotatedElementUtils.findMergedAnnotation(it, RequestMapping::class.java) }
                .flatMap { it.path.toList() }
                .toSet()

        assertEquals(
            setOf(
                "/send-til-beslutter/{behandlingId}",
                "/beslutt-vedtak/{behandlingId}",
                "/totrinnskontroll-status/{behandlingId}",
            ),
            stier,
        )
    }

    @Test
    fun `beslutter slipper bare inn på endepunktene i listen`() {
        assertEquals(
            BESLUTTER_SLIPPER_INN.sorted(),
            handlereRollenSlipperInnPå(Rolle.BESLUTTER).sorted(),
            "Endepunkter som åpnes for beslutter, må legges i BESLUTTER_SLIPPER_INN",
        )
    }

    @Test
    fun `lesetilgang slipper bare inn på endepunktene i listen`() {
        assertEquals(
            LESETILGANG_SLIPPER_INN.sorted(),
            handlereRollenSlipperInnPå(Rolle.LESETILGANG).sorted(),
            "Lesetilgang skal lese det samme som beslutter. Endepunkter som bare beslutter skal slippe inn på, " +
                "må legges i BESLUTTER_HANDLINGER",
        )
    }

    @ParameterizedTest
    @EnumSource(value = Rolle::class, names = ["BESLUTTER", "LESETILGANG"])
    fun `rollen kan lese vilkår og trygdetid, men ikke endre dem`(rolle: Rolle) {
        val handlereForVilkårOgTrygdetid =
            alleHandlermetoder().filterValues { handlermetode ->
                val stiForController =
                    AnnotatedElementUtils
                        .findMergedAnnotation(handlermetode.declaringClass, RequestMapping::class.java)
                        ?.path
                        .orEmpty()
                stiForController.any { it.startsWith(VILKÅR_STI) || it == TRYGDETID_STI }
            }

        assertTrue(handlereForVilkårOgTrygdetid.isNotEmpty(), "Fant ingen endepunkter for vilkår og trygdetid")
        handlereForVilkårOgTrygdetid.forEach { handler ->
            val handlernavn = handler.key
            val handlermetode = handler.value
            val erLesing =
                AnnotatedElementUtils
                    .findMergedAnnotation(handlermetode, RequestMapping::class.java)
                    ?.method
                    .orEmpty()
                    .contentEquals(arrayOf(RequestMethod.GET))

            assertEquals(true, rolleSlipperInn(Rolle.SAKSBEHANDLER, handlermetode), "Saksbehandler må slippe inn på $handlernavn")
            assertEquals(erLesing, rolleSlipperInn(rolle, handlermetode), "$rolle skal bare lese: $handlernavn")
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["dev", "local-mock"])
    fun `fordel oppgave finnes når dev eller local-mock er aktiv uten prod`(profil: String) {
        assertTrue(
            "FordelOppgaveController#fordelOppgave" in alleHandlermetoder(listOf(profil)).keys,
            "FordelOppgaveController skal være aktiv for profilen $profil",
        )
    }

    // Tom streng er ingen aktiv profil. Kombinasjonene med prod skal aldri slippe inn fordel oppgave.
    @ParameterizedTest
    @ValueSource(strings = ["", "ukjent", "prod", "dev,prod", "local-mock,prod", "ukjent,prod"])
    fun `fordel oppgave finnes ikke uten dev eller local-mock og aldri med prod`(aktiveProfiler: String) {
        val profiler = aktiveProfiler.split(",").filter(String::isNotBlank)

        assertFalse(
            "FordelOppgaveController#fordelOppgave" in alleHandlermetoder(profiler).keys,
            "FordelOppgaveController skal ikke være aktiv for profilene $profiler",
        )
    }

    private fun handlereRollenSlipperInnPå(rolle: Rolle): Set<String> =
        alleHandlermetoder()
            .filterValues { handlermetode -> rolleSlipperInn(rolle, handlermetode) == true }
            .keys

    // Samme vurdering som method security gjør i kjøring: @PreAuthorize på metoden overstyrer den på klassen.
    // Gir null når handleren ikke har @PreAuthorize.
    private fun rolleSlipperInn(
        rolle: Rolle,
        handlermetode: Method,
    ): Boolean? {
        val autentisering = TestingAuthenticationToken("test", null, rolle.authority())
        return PreAuthorizeAuthorizationManager()
            .authorize({ autentisering }, SimpleMethodInvocation(null, handlermetode))
            ?.isGranted
    }

    private fun alleHandlere(): Set<String> = alleHandlermetoder().keys

    private fun alleHandlermetoder(aktiveProfiler: List<String> = listOf("dev")): Map<String, Method> {
        // Skanneren tar hensyn til @Profile og @ConditionalOnProperty. "dev" tar med controllere som bare finnes i dev,
        // som UnleashController, og egenskapene slår på controllere som ellers er av.
        val miljø =
            StandardEnvironment().apply {
                setActiveProfiles(*aktiveProfiler.toTypedArray())
                propertySources.addFirst(MapPropertySource("endepunktregister", PÅSLÅTTE_CONTROLLERE))
            }
        val skanner = ClassPathScanningCandidateComponentProvider(false, miljø)
        skanner.addIncludeFilter(AnnotationTypeFilter(RestController::class.java))

        return skanner
            .findCandidateComponents("no.nav.grunn.og.hjelpestonad")
            .map { Class.forName(it.beanClassName) }
            .flatMap { klasse ->
                klasse.declaredMethods
                    .filter { AnnotatedElementUtils.hasAnnotation(it, RequestMapping::class.java) }
                    .map { handlermetode -> "${klasse.simpleName}#${handlermetode.name}" to handlermetode }
            }.toMap()
    }

    companion object {
        // Egenskaper som slår på controllere med @ConditionalOnProperty, slik at de også blir klassifisert.
        private val PÅSLÅTTE_CONTROLLERE: Map<String, Any> =
            mapOf(
                "oppdrag.iverksetting.testendepunkt-aktivert" to "true",
            )

        private val MED_PERSONSJEKK =
            setOf(
                "BehandlingController#opprettBehandling",
                "BehandlingController#henleggBehandling",
                "BehandlingController#hentBehandlinger",
                "BehandlingController#hentBehandling",
                "BeslutterController#sendTilBeslutter",
                "BeslutterController#besluttVedtak",
                "BeslutterController#hentTotrinnskontrollStatus",
                "BrevController#lagBrevTask",
                "BrevController#mellomlagreBrev",
                "BrevController#hentMellomlagretBrev",
                "BrevmottakerController#hentBrevmottakere",
                "BrevmottakerController#oppdaterBrevmottakere",
                "DevFyllUtBehandlingController#fyllUtBehandling",
                "EndringshistorikkController#hentEndringshistorikk",
                "FagsakController#opprettFagsak",
                "FagsakController#hentFagsak",
                "SøkController#søkPerson",
                "SøkController#søkPersonMedFagsakPersonId",
                "PdlFaktagrunnlagController#hentMedlemskapFaktagrunnlag",
                "PdlFaktagrunnlagController#hentFalskIdentitet",
                "PdlFaktagrunnlagController#innhentFaktagrunnlagFraPdl",
                "Inst2FaktagrunnlagController#hentInstitusjonsoppholdFaktagrunnlag",
                "Inst2FaktagrunnlagController#innhentFaktagrunnlagFraInst2",
                "InfotrygdController#hentStønaderForPerson",
                "InfotrygdController#hentGjeldendePerioderForPerson",
                "MigreringController#validerMigrering",
                "IverksettVedtaksbrevController#lagIverksettVedtaksbrevTask",
                "IverksettVedtaksbrevController#distribuerVedtaksbrev",
                "OppdragSimuleringController#simulerMotOppdrag",
                "OppdragSimuleringController#hentSimulering",
                "OppdragIverksettingController#iverksettMotOppdrag",
                "OppdragIverksettingController#hentOppdragStatus",
                "OppgaveController#hentAnsvarligSaksbehandler",
                "FordelOppgaveController#fordelOppgave",
                "PdlController#hentPerson",
                "SafController#hentJournalPostForBrukerId",
                "SafController#hentDokumentSomPdf",
                "InngangsvilkårStegController#fullførInngangsvilkår",
                "InngangsvilkårStegController#hentPerioderMedOppfylteInngangsvilkår",
                "TrygdetidController#hentTrygdetidPerioder",
                "SatsOgTrygdetidController#fullførSatsOgTrygdetid",
                "TrygdetidController#lagreTrygdetidPeriode",
                "TrygdetidController#slettTrygdetidPeriode",
                "VedtakController#hentVedtak",
                "VilkårDiagnoseController#hentDiagnosePerioder",
                "VilkårDiagnoseController#lagreDiagnosePeriode",
                "VilkårDiagnoseController#slettDiagnosePeriode",
                "VilkårEkstrautgifterController#hentEkstrautgifterPerioder",
                "VilkårEkstrautgifterController#lagreEkstrautgifterPeriode",
                "VilkårEkstrautgifterController#slettEkstrautgifterPeriode",
                "VilkårMedlemskapController#hentMedlemskapPerioder",
                "VilkårMedlemskapController#lagreMedlemskapPeriode",
                "VilkårMedlemskapController#slettMedlemskapPeriode",
                "ÅrsakBehandlingController#hentÅrsakBehandling",
                "ÅrsakBehandlingController#lagreÅrsakBehandling",
            )

        private const val VILKÅR_STI = "/api/behandling/{behandlingId}/vilkar/"
        private const val TRYGDETID_STI = "/api/behandling/{behandlingId}/trygdetid"

        // Handlere med @PreAuthorize som slipper inn en bruker som bare har rollen lesetilgang.
        // Handlere uten @PreAuthorize er ikke med, de har ikke rollekrav.
        private val LESETILGANG_SLIPPER_INN =
            setOf(
                "BehandlingController#hentBehandling",
                "BehandlingController#hentBehandlinger",
                "BeslutterController#hentTotrinnskontrollStatus",
                "BrevController#hentMellomlagretBrev",
                "EndringshistorikkController#hentEndringshistorikk",
                "FagsakController#hentFagsak",
                "InfotrygdController#hentStønaderForPerson",
                "InfotrygdController#hentGjeldendePerioderForPerson",
                "InngangsvilkårStegController#hentPerioderMedOppfylteInngangsvilkår",
                "Inst2FaktagrunnlagController#hentInstitusjonsoppholdFaktagrunnlag",
                "OppdragSimuleringController#hentSimulering",
                "OppgaveController#hentAnsvarligSaksbehandler",
                "PdlFaktagrunnlagController#hentMedlemskapFaktagrunnlag",
                "PdlFaktagrunnlagController#hentFalskIdentitet",
                "SafController#hentJournalPostForBrukerId",
                "SafController#hentDokumentSomPdf",
                "SøkController#søkPerson",
                "SøkController#søkPersonMedFagsakPersonId",
                "TrygdetidController#hentTrygdetidPerioder",
                "VilkårDiagnoseController#hentDiagnosePerioder",
                "VilkårEkstrautgifterController#hentEkstrautgifterPerioder",
                "VilkårMedlemskapController#hentMedlemskapPerioder",
                "ÅrsakBehandlingController#hentÅrsakBehandling",
            )

        // Beslutterens handlinger som endrer data, også utenfor totrinnskontrollen. Lesetilgang slipper ikke inn på dem.
        private val BESLUTTER_HANDLINGER =
            setOf(
                "BeslutterController#besluttVedtak",
                "BrevController#lagBrevTask",
                "FordelOppgaveController#fordelOppgave",
                "IverksettVedtaksbrevController#lagIverksettVedtaksbrevTask",
                "IverksettVedtaksbrevController#distribuerVedtaksbrev",
            )

        private val BESLUTTER_SLIPPER_INN = LESETILGANG_SLIPPER_INN + BESLUTTER_HANDLINGER

        // Prosessering har gruppekrav uten personsjekk (ADR-0009); øvrige peker ikke på en person.
        private val UTEN_PERSONSJEKK =
            setOf(
                "ProsesseringController#hentStatusoversikt",
                "ProsesseringController#hentTyper",
                "ProsesseringController#hentTasks",
                "ProsesseringController#hentTask",
                "ProsesseringController#hentLogg",
                "ProsesseringController#rekjor",
                "ProsesseringController#avbryt",
                "ProsesseringController#registrerAvvik",
                "DiagnosekodeController#søkDiagnosekoder",
                "UnleashController#hentFeatureToggles",
                "TestDbController#hentTestData",
            )
    }
}
