package kayak.bootstrap

import jakarta.persistence.EntityManagerFactory
import org.hibernate.Hibernate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier
import java.util.UUID

@IntegrationTest
class JpaEntityTest(private val entityManagerFactory: EntityManagerFactory) {
    private val entities = entityManagerFactory.metamodel.entities.associate { it.name to it.javaType }

    @Test
    fun `INF-03 엔티티의 클래스와 속성은 final이 아니다`() {
        assertTrue(entities.isNotEmpty())
        val finals = entities.values.flatMap { type ->
            val methods = type.declaredMethods.filter { !it.isSynthetic && !Modifier.isStatic(it.modifiers) }
            listOf(type.name to type.modifiers) + methods.map { "${type.name}.${it.name}" to it.modifiers }
        }.filter { Modifier.isFinal(it.second) }.map { it.first }

        assertEquals(emptyList<String>(), finals)
    }

    @Test
    fun `INF-03 getReference는 조회하지 않고 프록시를 반환한다`() {
        entityManagerFactory.createEntityManager().use { entityManager ->
            // 없는 ID라서 조회했다면 예외가 난다.
            val missingIds = mapOf(
                "MemberJpaEntity" to UUID(0, 0),
                "PlaceJpaEntity" to "none",
                "PlaceHistoryJpaEntity" to UUID(0, 0),
                "BookingJpaEntity" to UUID(0, 0),
                "BookingHistoryJpaEntity" to UUID(0, 0),
            )
            assertEquals(entities.keys, missingIds.keys)
            for ((entity, id) in missingIds) {
                assertFalse(Hibernate.isInitialized(entityManager.getReference(entities.getValue(entity), id)), entity)
            }
        }
    }
}
