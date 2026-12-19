package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal class PersonhendelseServiceTest : SpringContextTest() {
    @Autowired
    private lateinit var personhendelseService: PersonhendelseService

    @Autowired
    private lateinit var personhendelseKafkaListener: PersonhendelseKafkaListener

    @Autowired
    private lateinit var registrerteTaskSteg: List<TaskStep<*>>

    @Autowired
    private lateinit var fagsakPersonRepository: FagsakPersonRepository

    @Autowired
    private lateinit var fagsakRepository: FagsakRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `spring registrerer ett steg for HåndterPersonhendelseTask`() {
        val registrerteNavn = registrerteTaskSteg.map { steg -> steg.type.navn }

        assertThat(registrerteNavn.filter { navn -> navn == HåndterPersonhendelseTask.TYPE.navn }).hasSize(1)
    }

    @Test
    fun `ukjent person gir ingen task og ingen rad i pdl_personhendelse`() {
        behandle()

        assertThat(hentHåndterPersonhendelseTasks()).isEmpty()
        assertThat(hentFagsakIderIPdlPersonhendelse()).isEmpty()
    }

    @Test
    fun `person uten fagsak gir ingen task og ingen rad i pdl_personhendelse`() {
        opprettFagsakPerson()

        behandle()

        assertThat(hentHåndterPersonhendelseTasks()).isEmpty()
        assertThat(hentFagsakIderIPdlPersonhendelse()).isEmpty()
    }

    @Test
    fun `personen finnes på en av personidentene i hendelsen`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)

        behandle(personidenter = setOf(AKTØR_ID, FNR))

        assertThat(hentHåndterPersonhendelseTasks()).containsExactly(forventetHåndterPersonhendelseTask(fagsakId = fagsak.id))
    }

    @Test
    fun `to fagsaker gir én task per fagsak`() {
        val fagsakPerson = opprettFagsakPerson()
        val grunnstønad = opprettFagsak(fagsakPerson, StønadType.GRUNNSTØNAD)
        val hjelpestønad = opprettFagsak(fagsakPerson, StønadType.HJELPESTØNAD)

        behandle()

        assertThat(hentHåndterPersonhendelseTasks())
            .containsExactlyInAnyOrder(
                forventetHåndterPersonhendelseTask(fagsakId = grunnstønad.id),
                forventetHåndterPersonhendelseTask(fagsakId = hjelpestønad.id),
            )
        assertThat(hentFagsakIderIPdlPersonhendelse()).containsExactlyInAnyOrder(grunnstønad.id, hjelpestønad.id)
    }

    @Test
    fun `samme hendelse behandlet to ganger gir én task per fagsak`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)

        behandle()
        behandle()

        assertThat(hentHåndterPersonhendelseTasks()).containsExactly(forventetHåndterPersonhendelseTask(fagsakId = fagsak.id))
        assertThat(hentFagsakIderIPdlPersonhendelse()).containsExactly(fagsak.id)
    }

    @Test
    fun `tasken venter én time før den kjører`() {
        opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)
        val førBehandling = Instant.now()

        behandle()

        val triggerTid = jdbcTemplate.queryForObject("SELECT trigger_tid FROM prosessering_task WHERE type = ?", Timestamp::class.java, HåndterPersonhendelseTask.TYPE.navn)!!.toInstant()
        assertThat(triggerTid).isBetween(førBehandling.plus(Duration.ofHours(1)), Instant.now().plus(Duration.ofHours(1)))
    }

    @Test
    fun `dødsfall lest av lytteren gir task med hendelseId, fagsak og personhendelsetype`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)

        personhendelseKafkaListener.lytt(
            personhendelseConsumerRecord(
                personhendelseRecord = personhendelseRecord(hendelseId = HENDELSE_ID, personidenter = listOf(FNR, AKTØR_ID)),
            ),
        )

        assertThat(hentHåndterPersonhendelseTasks()).containsExactly(forventetHåndterPersonhendelseTask(fagsakId = fagsak.id))
    }

    private fun behandle(personidenter: Set<String> = setOf(FNR)) {
        personhendelseService.behandlePersonhendelse(
            personhendelse =
                Personhendelse(
                    hendelseId = HENDELSE_ID,
                    personidenter = personidenter,
                    personhendelsetype = Personhendelsetype.DØDSFALL,
                ),
        )
    }

    private fun forventetHåndterPersonhendelseTask(fagsakId: UUID): HåndterPersonhendelseTaskData =
        HåndterPersonhendelseTaskData(
            hendelseId = HENDELSE_ID,
            fagsakId = fagsakId,
            personhendelsetype = Personhendelsetype.DØDSFALL,
        )

    private fun hentHåndterPersonhendelseTasks(): List<HåndterPersonhendelseTaskData> =
        jdbcTemplate
            .queryForList(
                "SELECT payload FROM prosessering_task WHERE type = ? ORDER BY id",
                String::class.java,
                HåndterPersonhendelseTask.TYPE.navn,
            ).requireNoNulls()
            .map { payload -> HåndterPersonhendelseTask.TYPE.deserialiser(payload) }

    private fun hentFagsakIderIPdlPersonhendelse(): List<UUID> =
        jdbcTemplate
            .queryForList("SELECT fagsak_id FROM pdl_personhendelse", UUID::class.java)
            .requireNoNulls()

    private fun opprettFagsakPerson(): FagsakPerson = fagsakPersonRepository.insert(FagsakPerson(identer = setOf(Personident(FNR))))

    private fun opprettFagsak(
        fagsakPerson: FagsakPerson,
        stønadstype: StønadType,
    ): Fagsak = fagsakRepository.insert(Fagsak(fagsakPersonId = fagsakPerson.id, stønadstype = stønadstype))

    private companion object {
        const val HENDELSE_ID = "a3f1c2d4-0000-4000-8000-000000000042"

        // Syntetiske identer.
        const val FNR = "01010199997"
        const val AKTØR_ID = "1000000000001"
    }
}
