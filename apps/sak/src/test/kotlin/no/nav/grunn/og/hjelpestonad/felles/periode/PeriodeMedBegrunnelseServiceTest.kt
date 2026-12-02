package no.nav.grunn.og.hjelpestonad.felles.periode

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStegService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringType
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.felles.sporbar.Sporbar
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.IkkeAnsvarligSaksbehandlerFeil
import no.nav.grunn.og.hjelpestonad.oppgave.AnsvarligSaksbehandlerService
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseService
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.util.Optional
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * Detaljene i endringshistorikken bygges av fellesdelen, så en periode uten vurdering, slik
 * trygdetid blir i ticket 08, får bare type og periode. Vilkårene dekkes av testene for
 * medlemskap og diagnose. Kopiering av perioder uten vurdering testes også her, fordi de
 * kopieres alltid.
 */
class PeriodeMedBegrunnelseServiceTest {
    private val repository = mockk<PeriodeMedBegrunnelseRepository<TestPeriode>>(relaxed = true)
    private val endringshistorikkService = mockk<EndringshistorikkService>(relaxed = true)
    private val behandlingService = mockk<BehandlingService>(relaxed = true)
    private val behandlingStegService = BehandlingStegService(behandlingService)
    private val ansvarligSaksbehandlerService = mockk<AnsvarligSaksbehandlerService>(relaxed = true)
    private val tilkjentYtelseService = mockk<TilkjentYtelseService>(relaxed = true)
    private val service = lagService(BehandlingSteg.INNGANGSVILKÅR)

    private val behandlingId = UUID.randomUUID()

    @Test
    fun `lagring og sletting av en periode fjerner beregningen for behandlingen`() {
        val periode = service.lagrePeriode(behandlingId, TestPeriodeRequest())
        every { repository.findById(periode.id) } returns Optional.of(periode)
        service.slettPeriode(behandlingId, periode.id)
        verify(exactly = 2) { tilkjentYtelseService.slettTilkjentYtelseHvisFinnes(behandlingId) }
    }

    init {
        every { repository.findByBehandlingId(any()) } returns emptyList()
        every { repository.insertAll(any()) } answers { firstArg() }
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.INNGANGSVILKÅR)
    }

    @Test
    fun `lagring fører behandlingen tilbake til periodens steg når den står senere`() {
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.VEDTAK_OG_BREV)

        lagService(BehandlingSteg.SATS_OG_TRYGDETID).lagrePeriode(behandlingId, TestPeriodeRequest())

        verify(exactly = 1) { behandlingService.oppdater(match { it.gjeldendeSteg == BehandlingSteg.SATS_OG_TRYGDETID }) }
    }

    @Test
    fun `sletting fører behandlingen tilbake til periodens steg når den står senere`() {
        val periode = TestPeriode(behandlingId = behandlingId, begrunnelse = "Test", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findById(periode.id) } returns Optional.of(periode)
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.VEDTAK_OG_BREV)

        lagService(BehandlingSteg.SATS_OG_TRYGDETID).slettPeriode(behandlingId, periode.id)

        verify(exactly = 1) { behandlingService.oppdater(match { it.gjeldendeSteg == BehandlingSteg.SATS_OG_TRYGDETID }) }
    }

    @Test
    fun `lagring endrer ikke steget når behandlingen står på samme steg`() {
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.SATS_OG_TRYGDETID)

        lagService(BehandlingSteg.SATS_OG_TRYGDETID).lagrePeriode(behandlingId, TestPeriodeRequest())

        verify(exactly = 0) { behandlingService.oppdater(any()) }
    }

    @Test
    fun `sletting endrer ikke steget når behandlingen står på samme steg`() {
        val periode = TestPeriode(behandlingId = behandlingId, begrunnelse = "Test", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findById(periode.id) } returns Optional.of(periode)
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.SATS_OG_TRYGDETID)

        lagService(BehandlingSteg.SATS_OG_TRYGDETID).slettPeriode(behandlingId, periode.id)

        verify(exactly = 0) { behandlingService.oppdater(any()) }
    }

    @Test
    fun `lagring avvises når behandlingen ikke er redigerbar, og ingenting lagres`() {
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns
            behandling(BehandlingSteg.INNGANGSVILKÅR, status = BehandlingStatus.FATTER_VEDTAK)

        val feil = assertFailsWith<Feil> { service.lagrePeriode(behandlingId, TestPeriodeRequest()) }

        assertThat(feil.melding).isEqualTo("Behandlingen er ikke redigerbar. Status: FATTER_VEDTAK")
        assertThat(feil.httpStatus).isEqualTo(HttpStatus.BAD_REQUEST)
        verify(exactly = 0) { repository.deleteByBehandlingId(any()) }
        verify(exactly = 0) { repository.insertAll(any()) }
        verify(exactly = 0) { tilkjentYtelseService.slettTilkjentYtelseHvisFinnes(any()) }
        verify(exactly = 0) { behandlingService.oppdater(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    @Test
    fun `sletting avvises når behandlingen ikke er redigerbar, og ingenting slettes`() {
        val periode = TestPeriode(behandlingId = behandlingId, begrunnelse = "Test", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findById(periode.id) } returns Optional.of(periode)
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns
            behandling(BehandlingSteg.INNGANGSVILKÅR, status = BehandlingStatus.FATTER_VEDTAK)

        val feil = assertFailsWith<Feil> { service.slettPeriode(behandlingId, periode.id) }

        assertThat(feil.melding).isEqualTo("Behandlingen er ikke redigerbar. Status: FATTER_VEDTAK")
        assertThat(feil.httpStatus).isEqualTo(HttpStatus.BAD_REQUEST)
        verify(exactly = 0) { repository.deleteById(any()) }
        verify(exactly = 0) { tilkjentYtelseService.slettTilkjentYtelseHvisFinnes(any()) }
        verify(exactly = 0) { behandlingService.oppdater(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    @Test
    fun `lagring avvises når periodens steg ikke er nådd, og ingenting lagres`() {
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.INNGANGSVILKÅR)

        val feil = assertFailsWith<Feil> { lagService(BehandlingSteg.SATS_OG_TRYGDETID).lagrePeriode(behandlingId, TestPeriodeRequest()) }

        assertThat(feil.melding).isEqualTo("Fullfør «Inngangsvilkår» før du går videre.")
        assertThat(feil.httpStatus).isEqualTo(HttpStatus.BAD_REQUEST)
        verify(exactly = 0) { repository.deleteByBehandlingId(any()) }
        verify(exactly = 0) { repository.insertAll(any()) }
        verify(exactly = 0) { tilkjentYtelseService.slettTilkjentYtelseHvisFinnes(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    @Test
    fun `sletting avvises når periodens steg ikke er nådd, og ingenting slettes`() {
        val periode = TestPeriode(behandlingId = behandlingId, begrunnelse = "Test", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findById(periode.id) } returns Optional.of(periode)
        every { behandlingService.hentBehandlingEllerKast(behandlingId) } returns behandling(BehandlingSteg.INNGANGSVILKÅR)

        val feil = assertFailsWith<Feil> { lagService(BehandlingSteg.SATS_OG_TRYGDETID).slettPeriode(behandlingId, periode.id) }

        assertThat(feil.melding).isEqualTo("Fullfør «Inngangsvilkår» før du går videre.")
        assertThat(feil.httpStatus).isEqualTo(HttpStatus.BAD_REQUEST)
        verify(exactly = 0) { repository.deleteById(any()) }
        verify(exactly = 0) { tilkjentYtelseService.slettTilkjentYtelseHvisFinnes(any()) }
        verify(exactly = 0) { behandlingService.oppdater(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    private fun lagService(steg: BehandlingSteg) =
        TestPeriodeService(
            repository,
            behandlingService,
            behandlingStegService,
            endringshistorikkService,
            ansvarligSaksbehandlerService,
            tilkjentYtelseService,
            steg,
        )

    private fun behandling(
        gjeldendeSteg: BehandlingSteg,
        status: BehandlingStatus = BehandlingStatus.UTREDES,
    ) = Behandling(
        // Samme id som behandlingId, så steget leses og skrives på behandlingen testen stubber.
        id = behandlingId,
        fagsakId = UUID.randomUUID(),
        status = status,
        resultat = BehandlingResultat.IKKE_SATT,
        gjeldendeSteg = gjeldendeSteg,
    )

    @Test
    fun `detaljene for en periode uten vurdering har bare type og periode`() {
        val detaljer = slot<String>()
        every { endringshistorikkService.registrerEndring(any(), any(), capture(detaljer)) } returns Unit

        service.lagrePeriode(
            behandlingId,
            TestPeriodeRequest(fraOgMedDato = LocalDate.of(2025, 1, 1), tilOgMedDato = LocalDate.of(2025, 6, 30)),
        )

        assertThat(detaljer.captured).isEqualTo("TESTPERIODE, Periode: 01.01.2025 – 30.06.2025")
        assertThat(detaljer.captured).doesNotContain(HEMMELIG_BEGRUNNELSE)
    }

    @Test
    fun `servicen skriver endringstypene den er konfigurert med`() {
        val lagret = service.lagrePeriode(behandlingId, TestPeriodeRequest())
        every { repository.findById(lagret.id) } returns Optional.of(lagret)

        service.lagrePeriode(behandlingId, TestPeriodeRequest(id = lagret.id))
        service.slettPeriode(behandlingId, lagret.id)

        verify { endringshistorikkService.registrerEndring(behandlingId, OPPRETTET, any()) }
        verify { endringshistorikkService.registrerEndring(behandlingId, OPPDATERT, any()) }
        verify { endringshistorikkService.registrerEndring(behandlingId, SLETTET, any()) }
    }

    @Test
    fun `periode uten vurdering kopieres alltid`() {
        val nyBehandlingId = UUID.fromString("00000000-0000-0000-0000-000000000002")
        every { repository.findByBehandlingId(behandlingId) } returns
            listOf(
                TestPeriode(
                    behandlingId = behandlingId,
                    begrunnelse = "Trygdetid 2020",
                    fraOgMedDato = LocalDate.of(2020, 1, 1),
                    tilOgMedDato = LocalDate.of(2020, 12, 31),
                ),
                TestPeriode(
                    behandlingId = behandlingId,
                    begrunnelse = "Trygdetid 2021",
                    fraOgMedDato = LocalDate.of(2021, 1, 1),
                    tilOgMedDato = LocalDate.of(2021, 12, 31),
                ),
            )

        val kopier = service.kopierPerioder(fraBehandlingId = behandlingId, tilBehandlingId = nyBehandlingId)

        assertThat(kopier).hasSize(2)
        assertThat(kopier.map { it.behandlingId }).containsOnly(nyBehandlingId)
    }

    @Test
    fun `endret arvet periode er sist endret i gjeldende behandling`() {
        val arvet = TestPeriode(behandlingId = behandlingId, sistEndretIBehandlingId = FORRIGE_BEHANDLING_ID, begrunnelse = "Arvet", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findById(arvet.id) } returns Optional.of(arvet)
        every { repository.findByBehandlingId(behandlingId) } returns listOf(arvet)
        val lagredePerioder = slot<List<TestPeriode>>()
        every { repository.insertAll(capture(lagredePerioder)) } answers { firstArg() }

        val endretPeriode = service.lagrePeriode(behandlingId, TestPeriodeRequest(id = arvet.id, begrunnelse = "Vurdert på nytt"))

        assertThat(endretPeriode.sistEndretIBehandlingId).isEqualTo(behandlingId)
        assertThat(lagredePerioder.captured.single().sistEndretIBehandlingId).isEqualTo(behandlingId)
    }

    @Test
    fun `ny periode er sist endret i gjeldende behandling`() {
        val nyPeriode = service.lagrePeriode(behandlingId, TestPeriodeRequest())

        assertThat(nyPeriode.sistEndretIBehandlingId).isEqualTo(behandlingId)
    }

    @Test
    fun `arvet periode som ikke blir berørt når en annen periode lagres, beholder behandlingen den sist ble endret i`() {
        val arvet =
            TestPeriode(
                behandlingId = behandlingId,
                sistEndretIBehandlingId = FORRIGE_BEHANDLING_ID,
                begrunnelse = "Arvet",
                fraOgMedDato = LocalDate.of(2024, 1, 1),
                tilOgMedDato = LocalDate.of(2024, 12, 31),
            )
        every { repository.findByBehandlingId(behandlingId) } returns listOf(arvet)
        val lagredePerioder = slot<List<TestPeriode>>()
        every { repository.insertAll(capture(lagredePerioder)) } answers { firstArg() }

        service.lagrePeriode(behandlingId, TestPeriodeRequest(fraOgMedDato = LocalDate.of(2025, 1, 1)))

        assertThat(lagredePerioder.captured.single { it.id == arvet.id }.sistEndretIBehandlingId).isEqualTo(FORRIGE_BEHANDLING_ID)
    }

    @Test
    fun `kopi av en kopi peker til behandlingen perioden sist ble endret i`() {
        val førsteRevurderingId = UUID.randomUUID()
        val andreRevurderingId = UUID.randomUUID()
        val vurdert = TestPeriode(behandlingId = behandlingId, begrunnelse = "Vurdert", fraOgMedDato = null, tilOgMedDato = null)
        every { repository.findByBehandlingId(behandlingId) } returns listOf(vurdert)

        val førsteKopi = service.kopierPerioder(fraBehandlingId = behandlingId, tilBehandlingId = førsteRevurderingId).single()
        every { repository.findByBehandlingId(førsteRevurderingId) } returns listOf(førsteKopi)
        val andreKopi = service.kopierPerioder(fraBehandlingId = førsteRevurderingId, tilBehandlingId = andreRevurderingId).single()

        assertThat(førsteKopi.behandlingId).isEqualTo(førsteRevurderingId)
        assertThat(førsteKopi.sistEndretIBehandlingId).isEqualTo(behandlingId)
        assertThat(andreKopi.behandlingId).isEqualTo(andreRevurderingId)
        assertThat(andreKopi.sistEndretIBehandlingId).isEqualTo(behandlingId)
    }

    @Test
    fun `for lang begrunnelse avvises uten lagring eller historikk`() {
        assertFailsWith<UgyldigInput> {
            service.lagrePeriode(behandlingId, TestPeriodeRequest(begrunnelse = "a".repeat(2001)))
        }

        verify(exactly = 0) { repository.deleteByBehandlingId(any()) }
        verify(exactly = 0) { repository.insertAll(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    @Test
    fun `tilgang sjekkes før lengden på begrunnelsen`() {
        every { ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId) } throws
            IkkeAnsvarligSaksbehandlerFeil("Ikke ansvarlig saksbehandler")

        assertFailsWith<IkkeAnsvarligSaksbehandlerFeil> {
            service.lagrePeriode(behandlingId, TestPeriodeRequest(begrunnelse = "a".repeat(2001)))
        }

        verify(exactly = 0) { repository.insertAll(any()) }
        verify(exactly = 0) { endringshistorikkService.registrerEndring(any(), any(), any()) }
    }

    @Test
    fun `tom begrunnelse og begrunnelse med 2000 tegn kan lagres`() {
        for (begrunnelse in listOf("", "a".repeat(2000))) {
            val lagret = service.lagrePeriode(behandlingId, TestPeriodeRequest(begrunnelse = begrunnelse))

            assertThat(lagret.begrunnelse).isEqualTo(begrunnelse)
        }
    }

    private enum class TestType { TESTPERIODE }

    data class TestPeriode(
        override val id: UUID = UUID.randomUUID(),
        override val behandlingId: UUID,
        override val sistEndretIBehandlingId: UUID = behandlingId,
        override val begrunnelse: String,
        override val fraOgMedDato: LocalDate?,
        override val tilOgMedDato: LocalDate?,
        override val sporbar: Sporbar = Sporbar(),
    ) : PeriodeMedBegrunnelse<TestPeriode> {
        override fun kopierTilBehandling(behandlingId: UUID) = copy(id = UUID.randomUUID(), behandlingId = behandlingId, sporbar = Sporbar())

        override fun medSistEndretIBehandling(behandlingId: UUID) = copy(sistEndretIBehandlingId = behandlingId)

        override fun kopierMedTidsrom(
            id: UUID,
            fraOgMedDato: LocalDate?,
            tilOgMedDato: LocalDate?,
        ) = copy(id = id, fraOgMedDato = fraOgMedDato, tilOgMedDato = tilOgMedDato)
    }

    data class TestPeriodeRequest(
        override val id: UUID? = null,
        override val begrunnelse: String = HEMMELIG_BEGRUNNELSE,
        override val fraOgMedDato: LocalDate? = null,
        override val tilOgMedDato: LocalDate? = null,
    ) : PeriodeMedBegrunnelseRequest

    private class TestPeriodeService(
        repository: PeriodeMedBegrunnelseRepository<TestPeriode>,
        behandlingService: BehandlingService,
        behandlingStegService: BehandlingStegService,
        endringshistorikkService: EndringshistorikkService,
        ansvarligSaksbehandlerService: AnsvarligSaksbehandlerService,
        tilkjentYtelseService: TilkjentYtelseService,
        override val steg: BehandlingSteg,
    ) : PeriodeMedBegrunnelseService<TestPeriode, TestPeriodeRequest>(
            repository,
            behandlingService,
            behandlingStegService,
            endringshistorikkService,
            ansvarligSaksbehandlerService,
            Endringstyper(opprettet = OPPRETTET, oppdatert = OPPDATERT, slettet = SLETTET),
            tilkjentYtelseService,
        ) {
        override val periodebeskrivelse = "testperiode"

        override fun endringsdetalj(periode: TestPeriode) = TestType.TESTPERIODE.name

        override fun nyPeriode(
            behandlingId: UUID,
            request: TestPeriodeRequest,
        ) = TestPeriode(
            behandlingId = behandlingId,
            begrunnelse = request.begrunnelse,
            fraOgMedDato = request.fraOgMedDato,
            tilOgMedDato = request.tilOgMedDato,
        )

        override fun TestPeriode.oppdaterMed(request: TestPeriodeRequest) = copy(begrunnelse = request.begrunnelse, fraOgMedDato = request.fraOgMedDato, tilOgMedDato = request.tilOgMedDato)
    }

    private companion object {
        const val HEMMELIG_BEGRUNNELSE = "Diabetes type 1"

        val FORRIGE_BEHANDLING_ID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")

        // Andre typer enn VILKÅR_VURDERING_*, slik at testen viser at servicen ikke har dem hardkodet.
        val OPPRETTET = EndringType.SENDT_TIL_BESLUTTER
        val OPPDATERT = EndringType.ÅRSAK_OPPDATERT
        val SLETTET = EndringType.VILKÅR_VURDERING_FULLFØRT
    }
}
