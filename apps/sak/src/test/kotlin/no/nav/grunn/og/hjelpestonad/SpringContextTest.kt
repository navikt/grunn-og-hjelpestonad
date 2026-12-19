package no.nav.grunn.og.hjelpestonad

import com.github.tomakehurst.wiremock.WireMockServer
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandling
import no.nav.grunn.og.hjelpestonad.brev.Brev
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultat
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelse
import no.nav.grunn.og.hjelpestonad.vedtak.Vedtak
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.data.jdbc.core.JdbcAggregateOperations
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor

@SpringBootTest(classes = [ApplicationLocalSetup::class], webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles(
    "integrasjonstest",
)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
open class SpringContextTest {
    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var jdbcAggregateOperations: JdbcAggregateOperations

    @AfterEach
    fun reset() {
        resetWiremockServers()
        resetDatabase()
    }

    private fun resetDatabase() {
        jdbcTemplate.update("DELETE FROM konsistensavstemming_batch")
        jdbcTemplate.update("DELETE FROM konsistensavstemming")
        jdbcAggregateOperations.deleteAll(OppdragResultat::class.java)
        jdbcTemplate.update("DELETE FROM simulering")
        jdbcAggregateOperations.deleteAll(TilkjentYtelse::class.java)
        jdbcAggregateOperations.deleteAll(Vedtak::class.java)
        jdbcAggregateOperations.deleteAll(ÅrsakBehandling::class.java)
        jdbcAggregateOperations.deleteAll(Brev::class.java)
        // Periodene peker til behandlingen de sist ble endret i, som kan være en annen enn sin egen.
        // De må slettes før behandlingene, ellers stopper fremmednøkkelen slettingen.
        PERIODETABELLER.forEach { jdbcTemplate.update("DELETE FROM $it") }
        jdbcAggregateOperations.deleteAll(Behandling::class.java)
        jdbcTemplate.update("DELETE FROM prosessering_task_hendelse")
        jdbcTemplate.update("DELETE FROM prosessering_task")
        jdbcTemplate.update("DELETE FROM inst2_hendelse")
        jdbcTemplate.update("DELETE FROM pdl_personhendelse")
        jdbcAggregateOperations.deleteAll(Fagsak::class.java)
        jdbcAggregateOperations.deleteAll(FagsakPerson::class.java)
    }

    private fun resetWiremockServers() {
        applicationContext.getBeansOfType(WireMockServer::class.java).values.forEach(WireMockServer::resetRequests)
    }

    private companion object {
        val PERIODETABELLER = listOf("vilkar_medlemskap", "vilkar_diagnose", "vilkar_ekstrautgifter", "trygdetid")
    }
}
