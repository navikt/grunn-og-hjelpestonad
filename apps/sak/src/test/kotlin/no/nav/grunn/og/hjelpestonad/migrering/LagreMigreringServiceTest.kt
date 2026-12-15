package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.SpringContextTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LagreMigreringServiceTest : SpringContextTest() {
    @Autowired private lateinit var lagreMigreringService: LagreMigreringService

    @Autowired private lateinit var migreringRepository: MigreringRepository

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @AfterEach
    fun slettMigreringer() {
        jdbcTemplate.update("DELETE FROM migrering")
    }

    @Test
    fun `avvist migrering lagres med alle blokkeringer uten task`() {
        val personident = "12345678901"
        val blokkeringer = setOf(MigreringBlokkering.DØD, MigreringBlokkering.INGEN_GRUNNSTØNAD)

        val opprettMigreringResultat = lagreMigreringService.lagreOgOpprettTaskVedOppstart(personident, blokkeringer, "Z123456")

        assertThat(opprettMigreringResultat.opprettet).isFalse()
        assertThat(opprettMigreringResultat.migrering.status).isEqualTo(MigreringStatus.AVVIST)
        assertThat(opprettMigreringResultat.migrering.blokkeringer).containsExactlyInAnyOrderElementsOf(blokkeringer)
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM migrering", Int::class.java)).isEqualTo(1)
        assertThat(jdbcTemplate.queryForObject("SELECT blokkeringer::text FROM migrering", String::class.java))
            .contains("DØD", "INGEN_GRUNNSTØNAD")
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM prosessering_task WHERE type = 'MigrerPersonTask'", Int::class.java)).isZero()
    }

    @Test
    fun `startet migrering lagres sammen med en task og returneres på nytt kall`() {
        val personident = "12345678901"

        val førsteResultat = lagreMigreringService.lagreOgOpprettTaskVedOppstart(personident, emptySet(), "Z123456")
        val andreResultat = lagreMigreringService.lagreOgOpprettTaskVedOppstart(personident, emptySet(), "Z123456")

        assertThat(førsteResultat.opprettet).isTrue()
        assertThat(andreResultat.opprettet).isFalse()
        assertThat(andreResultat.migrering).isEqualTo(førsteResultat.migrering)
        assertThat(migreringRepository.finnStartet(personident)).isEqualTo(førsteResultat.migrering)
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM prosessering_task WHERE type = 'MigrerPersonTask'", Int::class.java)).isEqualTo(1)
    }

    @Test
    fun `to samtidige kall oppretter en startet migrering og en task`() {
        val personident = "12345678901"
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val resultater =
                (1..2).map {
                    executor.submit<OpprettMigreringResultat> {
                        start.await()
                        lagreMigreringService.lagreOgOpprettTaskVedOppstart(personident, emptySet(), "Z123456")
                    }
                }
            start.countDown()

            val migreringsresultater = resultater.map { it.get(30, TimeUnit.SECONDS) }
            assertThat(migreringsresultater.count { it.opprettet }).isEqualTo(1)
            assertThat(migreringsresultater.map { it.migrering.id }.toSet()).hasSize(1)
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM prosessering_task WHERE type = 'MigrerPersonTask'", Int::class.java)).isEqualTo(1)
        } finally {
            executor.shutdownNow()
        }
    }
}
