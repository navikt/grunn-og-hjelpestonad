package no.nav.grunn.og.hjelpestonad.config

import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.Transaksjon
import efterlatte.prosessering.postgres.JdbcTransaksjon
import efterlatte.prosessering.postgres.PostgresTaskRepository
import efterlatte.prosessering.spring.ProsesseringProperties
import no.nav.grunn.og.hjelpestonad.logging.gjeldendeTraceId
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.datasource.DataSourceUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

@Configuration
class ProsesseringConfig {
    /**
     * Erstatter bibliotekets standard-[TaskRepository], som er `@ConditionalOnMissingBean`.
     * Resten av bønnene kommer fra `ProsesseringAutoConfiguration` og bruker denne.
     */
    @Bean
    fun taskRepository(
        dataSource: DataSource,
        transactionManager: PlatformTransactionManager,
        properties: ProsesseringProperties,
        @Value("\${NAIS_APP_NAME:}") appnavn: String,
        @Value("\${GOOGLE_CLOUD_PROJECT:}") gcpProsjekt: String,
    ): TaskRepository =
        SpringTransaksjonTaskRepository(
            delegate = PostgresTaskRepository(dataSource = dataSource, skjema = properties.skjema),
            dataSource = dataSource,
            transactionTemplate = TransactionTemplate(transactionManager),
            teamLogsLenkebygger = TeamLogsLenkebygger(appnavn = appnavn, gcpProsjekt = gcpProsjekt),
        )
}

/**
 * Kjører hvert task-steg i en Spring-transaksjon i stedet for bibliotekets egen JDBC-transaksjon.
 *
 * Biblioteket åpner sin egen tilkobling i [TaskRepository.iEgenTransaksjon], og den ser ikke
 * Spring Data JDBC. Her henter vi tilkoblingen Spring har bundet til tråden, slik at det steget
 * skriver via repositoryene og `markerFullført` committes eller rulles tilbake samlet.
 *
 * Exceptions fra steget kan inneholde personopplysninger, for eksempel feilsvar fra dokarkiv.
 * Biblioteket logger exceptionen til vanlig logg og lagrer stacktrace i kjørehistorikken.
 * Vi logger den fullstendig til team logs og kaster videre en skjermet kopi, se
 * [TaskStegFeiletException.skjermetKopiAv]. Kopien lenker til team logs for trace-ID-en
 * som motoren har satt i MDC, den samme som loggmeldingen får.
 */
class SpringTransaksjonTaskRepository(
    private val delegate: TaskRepository,
    private val dataSource: DataSource,
    private val transactionTemplate: TransactionTemplate,
    private val teamLogsLenkebygger: TeamLogsLenkebygger,
) : TaskRepository by delegate {
    override fun <T> iEgenTransaksjon(block: (Transaksjon) -> T): T =
        try {
            @Suppress("UNCHECKED_CAST")
            transactionTemplate.execute {
                val connection = DataSourceUtils.getConnection(dataSource)
                try {
                    block(JdbcTransaksjon(connection))
                } finally {
                    DataSourceUtils.releaseConnection(connection, dataSource)
                }
            } as T
        } catch (e: Exception) {
            secureLogger.warn("Task-steg feilet", e)
            throw TaskStegFeiletException.skjermetKopiAv(
                opprinneligException = e,
                lenkeTilTeamLogs = teamLogsLenkebygger.lagLenkeMedTraceId(gjeldendeTraceId()),
            )
        }

    private companion object {
        private val secureLogger = LoggerFactory.getLogger("secureLogger")
    }
}

/**
 * Har bare klassenavnene i årsakskjeden og stackframes fra den opprinnelige exceptionen,
 * slik at kjørehistorikken viser hvor steget feilet. Meldinger, `cause` og suppressed-unntak
 * holdes utenfor fordi de kan inneholde personopplysninger.
 */
class TaskStegFeiletException private constructor(
    melding: String,
) : RuntimeException(melding) {
    companion object {
        private const val MAKS_ANTALL_I_ÅRSAKSKJEDEN = 10

        fun skjermetKopiAv(
            opprinneligException: Throwable,
            lenkeTilTeamLogs: String?,
        ): TaskStegFeiletException {
            val årsakskjede =
                generateSequence(opprinneligException) { it.cause }
                    .take(MAKS_ANTALL_I_ÅRSAKSKJEDEN)
                    .toList()
            val klassenavnIÅrsakskjeden =
                årsakskjede.joinToString(separator = " → ") { it.javaClass.name.substringAfterLast('.') }
            val henvisningTilTeamLogs = lenkeTilTeamLogs?.let { "Se team logs:\n$it" } ?: "Se team logs."
            return TaskStegFeiletException("Task-steg feilet: $klassenavnIÅrsakskjeden. $henvisningTilTeamLogs")
                .apply { stackTrace = opprinneligException.stackTrace }
        }
    }
}
