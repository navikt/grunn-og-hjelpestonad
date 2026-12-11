package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.YearMonth

@Service
class Inst2KafkaHendelseService(
    private val fagsakPersonService: FagsakPersonService,
    private val fagsakService: FagsakService,
    private val inst2KafkaHendelseRepository: Inst2KafkaHendelseRepository,
    private val taskService: TaskService,
) {
    private val logger = LoggerFactory.getLogger(Inst2KafkaHendelseService::class.java)
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    /**
     * Legger én [HåndterInst2HendelseTask] i kø for hver fagsak som ikke har fått hendelsen før.
     * Duplikatkontrollen og køleggingen skjer i samme transaksjon.
     */
    @Transactional
    fun behandleKafkaHendelse(
        inst2KafkaHendelse: Inst2KafkaHendelse,
        publiseringsmåned: YearMonth,
    ) {
        // Antar at personident har alle identene personen har hatt. Se .scratch/inst2-hendelser/issues/01-lytt-paa-pdl-aktor-v2.md.
        val fagsakPerson = fagsakPersonService.finnPerson(inst2KafkaHendelse.norskident) ?: return

        StønadType.entries
            .mapNotNull { fagsakService.finnFagsak(fagsakPersonId = fagsakPerson.id, stønadstype = it) }
            .forEach { fagsak ->
                køleggHåndterInst2HendelseTaskHvisNyHendelseForFagsaken(
                    inst2KafkaHendelse = inst2KafkaHendelse,
                    fagsak = fagsak,
                    publiseringsmåned = publiseringsmåned,
                )
            }
    }

    private fun køleggHåndterInst2HendelseTaskHvisNyHendelseForFagsaken(
        inst2KafkaHendelse: Inst2KafkaHendelse,
        fagsak: Fagsak,
        publiseringsmåned: YearMonth,
    ) {
        val erNyHendelseForFagsaken = inst2KafkaHendelseRepository.lagreHvisNy(hendelseId = inst2KafkaHendelse.hendelseId, fagsakId = fagsak.id)
        if (!erNyHendelseForFagsaken) {
            secureLogger.info("Hendelsen er allerede behandlet for fagsaken: fagsakId={}, hendelseId={}", fagsak.id, inst2KafkaHendelse.hendelseId)
            return
        }

        val taskId =
            taskService.opprett(
                HåndterInst2HendelseTask.TYPE,
                HåndterInst2HendelseTaskData(
                    hendelseId = inst2KafkaHendelse.hendelseId,
                    fagsakId = fagsak.id,
                    publiseringsmåned = publiseringsmåned,
                ),
            )
        logger.info("La task for inst2 hendelse i kø: hendelseId={}, taskId={}", inst2KafkaHendelse.hendelseId, taskId)
    }
}
