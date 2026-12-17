package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskType

fun konsistensavstemmingsflyt(): List<TaskType<*>> =
    listOf(
        LagKonsistensavstemmingsplanTask.TYPE, // tom plan avvises før start-tasken opprettes
        StartKonsistensavstemmingTask.TYPE,
        ForberedKonsistensavstemmingBatchTask.TYPE, // én per batch. Batch uten data stopper med feil
        SendKonsistensavstemmingBatchTask.TYPE, // går videre bare fra batchen som fullføres sist
        AvsluttKonsistensavstemmingTask.TYPE, // oppretter neste kjøring fra gjeldende datoliste etter fullføring
    )

/**
 * [TaskType] har ikke payloadtypen ved kjøring. Typen til neste task kan derfor ikke kontrolleres her.
 * Testene av flyten kontrollerer at hver task oppretter neste task med riktig payload.
 */
@Suppress("UNCHECKED_CAST")
fun <Q : Any> TaskType<*>.nesteKonsistensavstemmingTask(): TaskType<Q> = konsistensavstemmingsflyt().zipWithNext().first { this.navn == it.first.navn }.second as TaskType<Q>
