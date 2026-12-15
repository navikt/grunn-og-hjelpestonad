package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.YearMonth
import java.util.UUID

internal class Inst2KafkaHendelseServiceTest : SpringContextTest() {
    @Autowired
    private lateinit var inst2KafkaHendelseService: Inst2KafkaHendelseService

    @Autowired
    private lateinit var fagsakPersonRepository: FagsakPersonRepository

    @Autowired
    private lateinit var fagsakRepository: FagsakRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `ukjent person gir ingen task og ingen rad i inst2_hendelse`() {
        behandle()

        assertThat(hentHåndterInst2HendelseTasks()).isEmpty()
        assertThat(hentFagsakIderIInst2Hendelse()).isEmpty()
    }

    @Test
    fun `person uten fagsak gir ingen task og ingen rad i inst2_hendelse`() {
        opprettFagsakPerson()

        behandle()

        assertThat(hentHåndterInst2HendelseTasks()).isEmpty()
        assertThat(hentFagsakIderIInst2Hendelse()).isEmpty()
    }

    @Test
    fun `én fagsak uten behandling gir én task med hendelseId, fagsakId og publiseringsmåned`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)

        behandle()

        assertThat(hentHåndterInst2HendelseTasks()).containsExactly(forventetHåndterInst2HendelseTask(fagsakId = fagsak.id))
        assertThat(hentFagsakIderIInst2Hendelse()).containsExactly(fagsak.id)
    }

    @Test
    fun `to fagsaker uten behandling gir én task per fagsak`() {
        val fagsakPerson = opprettFagsakPerson()
        val grunnstønad = opprettFagsak(fagsakPerson, StønadType.GRUNNSTØNAD)
        val hjelpestønad = opprettFagsak(fagsakPerson, StønadType.HJELPESTØNAD)

        behandle()

        assertThat(hentHåndterInst2HendelseTasks())
            .containsExactlyInAnyOrder(
                forventetHåndterInst2HendelseTask(fagsakId = grunnstønad.id),
                forventetHåndterInst2HendelseTask(fagsakId = hjelpestønad.id),
            )
        assertThat(hentFagsakIderIInst2Hendelse()).containsExactlyInAnyOrder(grunnstønad.id, hjelpestønad.id)
    }

    @Test
    fun `samme hendelse behandlet to ganger gir én task per fagsak`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)

        behandle()
        behandle()

        assertThat(hentHåndterInst2HendelseTasks()).containsExactly(forventetHåndterInst2HendelseTask(fagsakId = fagsak.id))
        assertThat(hentFagsakIderIInst2Hendelse()).containsExactly(fagsak.id)
    }

    @Test
    fun `feil ved kølegging ruller tilbake dedup-raden, og ny kjøring etter at konflikten er fjernet gir task`() {
        val fagsak = opprettFagsak(opprettFagsakPerson(), StønadType.GRUNNSTØNAD)
        val konfliktendeTask = forventetHåndterInst2HendelseTask(fagsakId = fagsak.id)
        forhåndsopprettIdentiskTask(konfliktendeTask)

        assertThatThrownBy { behandle() }.isInstanceOf(DuplicateKeyException::class.java)
        assertThat(hentFagsakIderIInst2Hendelse()).isEmpty()

        fjernIdentiskTask(konfliktendeTask)
        behandle()

        assertThat(hentHåndterInst2HendelseTasks()).containsExactly(konfliktendeTask)
        assertThat(hentFagsakIderIInst2Hendelse()).containsExactly(fagsak.id)
    }

    private fun behandle() {
        inst2KafkaHendelseService.behandleKafkaHendelse(
            inst2KafkaHendelse = Inst2KafkaHendelse(hendelseId = HENDELSE_ID, norskident = IDENT),
            publiseringsmåned = PUBLISERINGSMÅNED,
        )
    }

    private fun forventetHåndterInst2HendelseTask(fagsakId: UUID): HåndterInst2HendelseTaskData =
        HåndterInst2HendelseTaskData(
            hendelseId = HENDELSE_ID,
            fagsakId = fagsakId,
            publiseringsmåned = PUBLISERINGSMÅNED,
        )

    private fun hentHåndterInst2HendelseTasks(): List<HåndterInst2HendelseTaskData> =
        jdbcTemplate
            .queryForList(
                "SELECT payload FROM prosessering_task WHERE type = ? ORDER BY id",
                String::class.java,
                HåndterInst2HendelseTask.TYPE.navn,
            ).requireNoNulls()
            .map { payload -> HåndterInst2HendelseTask.TYPE.deserialiser(payload) }

    // Samme type og payload som køleggingen lager, så UNIQUE (type, payload) gir en konflikt.
    private fun forhåndsopprettIdentiskTask(data: HåndterInst2HendelseTaskData) {
        jdbcTemplate.update(
            "INSERT INTO prosessering_task (type, payload) VALUES (?, ?)",
            HåndterInst2HendelseTask.TYPE.navn,
            HåndterInst2HendelseTask.TYPE.serialiser(data),
        )
    }

    private fun fjernIdentiskTask(data: HåndterInst2HendelseTaskData) {
        jdbcTemplate.update(
            "DELETE FROM prosessering_task WHERE type = ? AND payload = ?",
            HåndterInst2HendelseTask.TYPE.navn,
            HåndterInst2HendelseTask.TYPE.serialiser(data),
        )
    }

    private fun hentFagsakIderIInst2Hendelse(): List<UUID> =
        jdbcTemplate
            .queryForList("SELECT fagsak_id FROM inst2_hendelse", UUID::class.java)
            .requireNoNulls()

    private fun opprettFagsakPerson(): FagsakPerson = fagsakPersonRepository.insert(FagsakPerson(identer = setOf(Personident(IDENT))))

    private fun opprettFagsak(
        fagsakPerson: FagsakPerson,
        stønadstype: StønadType,
    ): Fagsak = fagsakRepository.insert(Fagsak(fagsakPersonId = fagsakPerson.id, stønadstype = stønadstype))

    private companion object {
        const val HENDELSE_ID = 42L

        // Syntetisk fnr.
        const val IDENT = "01010199997"
        val PUBLISERINGSMÅNED: YearMonth = YearMonth.of(2026, 2)
    }
}
