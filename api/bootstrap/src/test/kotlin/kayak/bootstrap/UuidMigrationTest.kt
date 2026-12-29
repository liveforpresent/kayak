package kayak.bootstrap

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer

/** 데이터가 있는 DB에 V6(ID를 UUID로 변경)을 적용한다. 다른 테스트와 겹치지 않게 데이터베이스를 따로 만든다. */
@IntegrationTest
class UuidMigrationTest(private val postgres: PostgreSQLContainer, private val mainJdbc: JdbcClient) {
    private val dataSource = DriverManagerDataSource(
        postgres.jdbcUrl.replace("/${postgres.databaseName}", "/$DATABASE"),
        postgres.username,
        postgres.password,
    )
    private val jdbc = JdbcClient.create(dataSource)

    @BeforeEach
    fun migrateToV5WithData() {
        mainJdbc.sql("CREATE DATABASE $DATABASE").update()
        migrateTo("5")
        // 저장한 순서와 ID 순서를 다르게 해 ID순으로 바꾸는지 확인한다.
        jdbc.sql(
            """
            INSERT INTO member (id, login_id, name, role, password_hash)
            VALUES (3, 'c', '다', 'MEMBER', 'x'), (1, 'a', '가', 'ADMIN', 'x'), (2, 'b', '나', 'MEMBER', 'x')
            """,
        ).update()
        jdbc.sql(
            """
            INSERT INTO place (id, name, building, floor, capacity, amenities, requires_approval, status, version)
            VALUES ('P-1', '장소1', '본관', 1, 10, '{}', false, 'ACTIVE', 0), ('P-2', '장소2', '본관', 1, 10, '{}', false, 'ACTIVE', 0)
            """,
        ).update()
        insertBooking("12", "P-1", "2", "10:00", "11:00", "CONFIRMED")
        insertBooking("10", "P-1", "3", "11:00", "12:00", "PENDING")
        insertBooking("2", "P-2", "1", "10:00", "11:00", "CANCELLED")
        insertBooking("11", "P-2", "1", "10:00", "11:00", "EXPIRED")
        jdbc.sql(
            """
            INSERT INTO booking_history (booking_id, actor_id, action, reason, before, after, occurred_at)
            VALUES (11, NULL, 'EXPIRE', NULL, '{"status": "PENDING"}', '{"status": "EXPIRED"}', '2027-01-05T10:00+09:00'),
                   (2, 1, 'CANCEL', '첫 번째', '{}', '{}', '2027-01-04T10:00+09:00'),
                   (2, 2, 'CANCEL', '두 번째', '{}', '{}', '2027-01-04T10:00+09:00')
            """,
        ).update()
    }

    @AfterEach
    fun dropDatabase() {
        mainJdbc.sql("DROP DATABASE $DATABASE WITH (FORCE)").update()
    }

    @Test
    fun `행과 참조 관계와 생성 순서가 그대로다`() {
        val before = listOf(MEMBERS, BOOKINGS, HISTORIES).map { rows(it) }
        assertEquals(listOf(3, 4, 3), before.map { it.size })

        migrateTo("6")

        assertEquals(before, listOf(MEMBERS, BOOKINGS, HISTORIES).map { rows(it) })
    }

    @Test
    fun `ID와 이를 참조하는 컬럼만 uuid가 되고 제약과 인덱스는 그대로다`() {
        val definitions = listOf(CONSTRAINTS, INDEXES).map { rows(it) }
        val columns = rows(COLUMNS)
        val ids = setOf(
            "member.id", "booking.id", "booking.booker_id",
            "booking_history.id", "booking_history.booking_id", "booking_history.actor_id",
        )
        assertTrue(definitions.all { it.isNotEmpty() })

        migrateTo("6")

        assertEquals(definitions, listOf(CONSTRAINTS, INDEXES).map { rows(it) })
        assertEquals(columns.map { if (it["name"] in ids) it + ("type" to "uuid") else it }, rows(COLUMNS))
        // 시퀀스, IDENTITY, 기본값으로 ID를 만들지 않는다.
        assertEquals(emptyList<Any>(), rows("SELECT relname FROM pg_class WHERE relkind = 'S'"))
        assertEquals(
            emptyList<Any>(),
            rows(
                """
                SELECT table_name, column_name FROM information_schema.columns
                WHERE table_name IN ('member', 'booking', 'booking_history')
                  AND (column_default IS NOT NULL OR is_identity = 'YES')
                """,
            ),
        )
    }

    @Test
    fun `BR-12 BR-21 바꾼 뒤에도 장소와 예약자의 겹침을 DB가 막는다`() {
        migrateTo("6")
        val (a, b, c) = rows("SELECT id::text AS id FROM member ORDER BY login_id").map { it["id"].toString() }

        // 12번: 장소 P-1, 예약자 b, 10:00~11:00 확정
        assertViolates("ex_booking_place") { insertBooking(NEW_ID, "P-1", a, "10:30", "11:00", "PENDING") }
        assertViolates("ex_booking_booker") { insertBooking(NEW_ID, "P-2", b, "10:30", "11:30", "CONFIRMED") }
        // 맞닿은 시간과 시간대를 차지하지 않는 상태는 겹침이 아니다.
        insertBooking(NEW_ID, "P-2", b, "11:00", "12:00", "CONFIRMED")
        insertBooking(OTHER_NEW_ID, "P-1", c, "10:00", "11:00", "CANCELLED")
    }

    @Test
    fun `바꾼 뒤에도 없는 계정과 예약을 참조하지 못한다`() {
        migrateTo("6")

        assertViolates("fk_booking_booker") { insertBooking(NEW_ID, "P-2", NEW_ID, "15:00", "16:00", "CONFIRMED") }
        assertViolates("fk_booking_booker") { jdbc.sql("DELETE FROM member WHERE login_id = 'c'").update() }
        assertViolates("fk_booking_history_booking") {
            jdbc.sql("UPDATE booking_history SET booking_id = '$NEW_ID'").update()
        }
        assertViolates("fk_booking_history_actor") {
            jdbc.sql("UPDATE booking_history SET actor_id = '$NEW_ID'").update()
        }
    }

    private fun migrateTo(version: String) {
        Flyway.configure().dataSource(dataSource).target(version).load().migrate()
    }

    private fun insertBooking(id: String, placeId: String, bookerId: String, start: String, end: String, status: String) {
        jdbc.sql(
            """
            INSERT INTO booking (id, place_id, booker_id, start_at, end_at, original_end_at, title, purpose,
                                 attendee_count, status, created_at, version)
            VALUES ('$id', '$placeId', '$bookerId', '2027-01-05T$start+09:00', '2027-01-05T$end+09:00',
                    '2027-01-05T$end+09:00', '예약 $id', '목적', 3, '$status', '2027-01-04T09:00+09:00', 4)
            """,
        ).update()
    }

    private fun rows(sql: String): List<Map<String, Any?>> = jdbc.sql(sql).query().listOfRows()

    private fun assertViolates(constraint: String, action: () -> Unit) {
        val exception = assertThrows(DataIntegrityViolationException::class.java) { action() }
        assertTrue("\"$constraint\"" in exception.message.orEmpty()) { exception.message }
    }

    private companion object {
        const val DATABASE = "uuid_migration"
        const val NEW_ID = "00000000-0000-7000-8000-000000000001"
        const val OTHER_NEW_ID = "00000000-0000-7000-8000-000000000002"

        // ID 대신 가리키는 행의 내용을 ID순으로 읽는다. 바꾸기 전후가 같으면 참조 관계와 순서가 유지된 것이다.
        const val MEMBERS = "SELECT login_id, name, role, password_hash FROM member ORDER BY id"
        const val BOOKINGS = """
            SELECT b.title, m.login_id, b.place_id, b.start_at::text, b.end_at::text, b.original_end_at::text, b.purpose,
                   b.attendee_count, b.status, b.created_at::text, b.version
            FROM booking b JOIN member m ON m.id = b.booker_id ORDER BY b.id
        """
        const val HISTORIES = """
            SELECT b.title, m.login_id, h.action, h.reason, h.before::text, h.after::text, h.occurred_at::text
            FROM booking_history h JOIN booking b ON b.id = h.booking_id LEFT JOIN member m ON m.id = h.actor_id
            ORDER BY h.id
        """
        const val CONSTRAINTS = """
            SELECT conrelid::regclass::text AS table_name, conname, pg_get_constraintdef(oid) AS definition
            FROM pg_constraint WHERE connamespace = 'public'::regnamespace ORDER BY 1, 2
        """
        const val INDEXES = "SELECT indexname, indexdef FROM pg_indexes WHERE schemaname = 'public' ORDER BY 1"
        const val COLUMNS = """
            SELECT table_name || '.' || column_name AS name, data_type AS type, is_nullable, ordinal_position
            FROM information_schema.columns
            WHERE table_name IN ('member', 'place', 'booking', 'booking_history') ORDER BY table_name, ordinal_position
        """
    }
}
