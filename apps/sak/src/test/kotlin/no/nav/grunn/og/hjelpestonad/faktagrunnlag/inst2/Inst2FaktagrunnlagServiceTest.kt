package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingRepository
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.IkkeAnsvarligSaksbehandlerFeil
import no.nav.grunn.og.hjelpestonad.inst2.Inst2Client
import no.nav.grunn.og.hjelpestonad.inst2.Institusjonsopphold
import no.nav.grunn.og.hjelpestonad.oppgave.AnsvarligSaksbehandlerService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.time.LocalDateTime

class Inst2FaktagrunnlagServiceTest(
    private val behandlingRepository: BehandlingRepository,
    private val behandlingService: BehandlingService,
    private val fagsakRepository: FagsakRepository,
    private val fagsakPersonRepository: FagsakPersonRepository,
    private val fagsakService: FagsakService,
    private val dbService: Inst2FaktagrunnlagDbService,
) : SpringContextTest() {
    private val inst2Client = mockk<Inst2Client>()
    private val ansvarligSaksbehandlerService = mockk<AnsvarligSaksbehandlerService>(relaxed = true)
    private val ident = (10_000_000_000L..99_999_999_999L).random().toString()

    private val service =
        Inst2FaktagrunnlagService(
            inst2Client = inst2Client,
            behandlingService = behandlingService,
            ansvarligSaksbehandlerService = ansvarligSaksbehandlerService,
            fagsakService = fagsakService,
            inst2FaktagrunnlagDbService = dbService,
        )

    @Test
    fun `lagrer institusjonsoppholdene for den aktive identen i fagsaken når behandlingen er opprettet`() {
        val behandling = opprettBehandling()
        every { inst2Client.hentInstitusjonsopphold(ident) } returns listOf(helseinstitusjon, fengsel)

        service.innhentFaktagrunnlagFraInst2(behandling)

        val lagretFaktagrunnlag = service.hent(behandling.id)!!
        assertThat(lagretFaktagrunnlag.institusjonsopphold.map { it.oppholdId }).containsExactlyInAnyOrder(1001L, 1002L)
        val lagretFengselsopphold = lagretFaktagrunnlag.institusjonsopphold.single { it.oppholdId == 1002L }
        assertThat(lagretFengselsopphold.institusjonstype).isEqualTo("FO")
        assertThat(lagretFengselsopphold.kategori).isEqualTo("S")
        assertThat(lagretFengselsopphold.varighet).isEqualTo("K")
        assertThat(lagretFengselsopphold.startdato).isEqualTo(LocalDate.of(2023, 1, 10))
        assertThat(lagretFengselsopphold.faktiskSluttdato).isEqualTo(LocalDate.of(2023, 6, 30))
        assertThat(lagretFengselsopphold.forventetSluttdato).isEqualTo(LocalDate.of(2023, 7, 15))
        assertThat(lagretFengselsopphold.forventetGjenopptagelsesdato).isEqualTo(LocalDate.of(2023, 5, 1))
        assertThat(lagretFengselsopphold.tilleggsinformasjon).isEqualTo("Straffavbrudd")
        assertThat(lagretFengselsopphold.kilde).isEqualTo("KDI")
        assertThat(lagretFengselsopphold.endringstidspunkt).isEqualTo(LocalDateTime.of(2023, 6, 30, 8, 0, 0, 123_456_000))
    }

    @Test
    fun `ingen opphold skilles fra ikke hentet`() {
        val behandling = opprettBehandling()
        assertThat(service.hent(behandling.id)).isNull()

        every { inst2Client.hentInstitusjonsopphold(ident) } returns emptyList()
        service.innhentFaktagrunnlagFraInst2(behandling)

        val lagretFaktagrunnlag = service.hent(behandling.id)!!
        assertThat(lagretFaktagrunnlag.institusjonsopphold).isEmpty()
    }

    @Test
    fun `feil fra inst2 kastes videre og lagrer ingenting, så tasken prøver igjen`() {
        val behandling = opprettBehandling()
        every { inst2Client.hentInstitusjonsopphold(ident) } throws Feil("Henting av institusjonsopphold feilet", HttpStatus.BAD_GATEWAY)

        assertThatThrownBy { service.innhentFaktagrunnlagFraInst2(behandling) }.isInstanceOf(Feil::class.java)

        assertThat(service.hent(behandling.id)).isNull()
    }

    @Test
    fun `henting på nytt erstatter det som er lagret for behandlingen, men ikke for andre behandlinger`() {
        val behandling = opprettBehandling()
        val annenBehandling = opprettBehandling()
        every { inst2Client.hentInstitusjonsopphold(ident) } returns listOf(helseinstitusjon, fengsel)
        service.innhentFaktagrunnlagFraInst2(behandling)
        service.innhentFaktagrunnlagFraInst2(annenBehandling)

        every { inst2Client.hentInstitusjonsopphold(ident) } returns listOf(helseinstitusjon)
        val nyttFaktagrunnlag = service.innhentFaktagrunnlagFraInst2(behandling.id)

        assertThat(nyttFaktagrunnlag.institusjonsopphold.map { it.oppholdId }).containsExactly(1001L)
        assertThat(service.hent(behandling.id)!!.institusjonsopphold.map { it.oppholdId }).containsExactly(1001L)
        assertThat(service.hent(annenBehandling.id)!!.institusjonsopphold).hasSize(2)
    }

    @Test
    fun `feil fra inst2 ved henting på nytt går til saksbehandler og beholder det som er lagret`() {
        val behandling = opprettBehandling()
        every { inst2Client.hentInstitusjonsopphold(ident) } returns listOf(helseinstitusjon, fengsel)
        service.innhentFaktagrunnlagFraInst2(behandling)

        every { inst2Client.hentInstitusjonsopphold(ident) } throws Feil("Henting av institusjonsopphold feilet", HttpStatus.BAD_GATEWAY)

        assertThatThrownBy { service.innhentFaktagrunnlagFraInst2(behandling.id) }.isInstanceOf(Feil::class.java)
        assertThat(service.hent(behandling.id)!!.institusjonsopphold).hasSize(2)
    }

    @Test
    fun `henting på nytt avvises før inst2 kalles når behandlingen ikke kan redigeres`() {
        val behandlingId = opprettBehandling(BehandlingStatus.FATTER_VEDTAK).id

        assertThatThrownBy { service.innhentFaktagrunnlagFraInst2(behandlingId) }.isInstanceOf(Feil::class.java)

        verify(exactly = 0) { inst2Client.hentInstitusjonsopphold(any()) }
    }

    @Test
    fun `henting på nytt avvises før inst2 kalles når saksbehandler ikke er ansvarlig`() {
        val behandlingId = opprettBehandling().id
        every { ansvarligSaksbehandlerService.validerErAnsvarligSaksbehandler(behandlingId) } throws IkkeAnsvarligSaksbehandlerFeil("Ikke ansvarlig")

        assertThatThrownBy { service.innhentFaktagrunnlagFraInst2(behandlingId) }.isInstanceOf(IkkeAnsvarligSaksbehandlerFeil::class.java)

        verify(exactly = 0) { inst2Client.hentInstitusjonsopphold(any()) }
    }

    // Syntetiske data: ingen ekte institusjonsopphold.
    private val helseinstitusjon =
        Institusjonsopphold(
            oppholdId = 1001,
            institusjonstype = "HS",
            kategori = "H",
            varighet = "L",
            startdato = LocalDate.of(2025, 3, 1),
            faktiskSluttdato = null,
            forventetSluttdato = LocalDate.of(2026, 12, 31),
            forventetGjenopptagelsesdato = null,
            tilleggsinformasjon = null,
            kilde = "INNRAPPORTERING",
            endringstidspunkt = LocalDateTime.of(2025, 3, 2, 10, 15, 30),
        )

    private val fengsel =
        Institusjonsopphold(
            oppholdId = 1002,
            institusjonstype = "FO",
            kategori = "S",
            varighet = "K",
            startdato = LocalDate.of(2023, 1, 10),
            faktiskSluttdato = LocalDate.of(2023, 6, 30),
            forventetSluttdato = LocalDate.of(2023, 7, 15),
            forventetGjenopptagelsesdato = LocalDate.of(2023, 5, 1),
            tilleggsinformasjon = "Straffavbrudd",
            kilde = "KDI",
            endringstidspunkt = LocalDateTime.of(2023, 6, 30, 8, 0, 0, 123_456_000),
        )

    private fun opprettBehandling(status: BehandlingStatus = BehandlingStatus.UTREDES): Behandling = behandlingRepository.insert(Behandling(fagsakId = opprettFagsak().id, status = status, resultat = BehandlingResultat.IKKE_SATT))

    private fun opprettFagsak(): Fagsak {
        val fagsakPerson =
            fagsakPersonRepository.findByIdent(setOf(ident))
                ?: fagsakPersonRepository.insert(FagsakPerson(identer = setOf(Personident(ident))))
        return fagsakRepository.findByFagsakPersonIdAndStønadstype(fagsakPerson.id, StønadType.GRUNNSTØNAD)
            ?: fagsakRepository.insert(Fagsak(fagsakPersonId = fagsakPerson.id, stønadstype = StønadType.GRUNNSTØNAD))
    }
}
