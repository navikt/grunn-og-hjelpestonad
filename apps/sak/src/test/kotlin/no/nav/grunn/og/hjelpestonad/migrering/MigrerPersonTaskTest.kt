package no.nav.grunn.og.hjelpestonad.migrering

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MigrerPersonTaskTest {
    @Test
    fun `tasken skriver og leser personident i JSON`() {
        val migrerPersonTaskData = MigrerPersonTaskData(personident = "12345678901")
        val lagretPayload = """{"personident":"12345678901"}"""

        assertThat(MigrerPersonTask.TYPE.serialiser(migrerPersonTaskData)).isEqualTo(lagretPayload)
        assertThat(MigrerPersonTask.TYPE.deserialiser(lagretPayload)).isEqualTo(migrerPersonTaskData)
    }
}
