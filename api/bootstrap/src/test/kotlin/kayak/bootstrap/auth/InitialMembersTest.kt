package kayak.bootstrap.auth

import kayak.bootstrap.ApiClient
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestAccounts
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder

@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class InitialMembersTest(
    @LocalServerPort private val port: Int,
    // member 모듈의 internal 클래스라 이름으로 받는다.
    @Qualifier("initialMembers") private val initialMembers: SmartInitializingSingleton,
    private val passwordEncoder: PasswordEncoder,
    private val jdbc: JdbcClient,
) {
    @AfterEach
    fun restoreAccounts() {
        jdbc.sql("DELETE FROM member").update()
        initialMembers.afterSingletonsInstantiated()
    }

    @Test
    fun `BR-01 다시 시작하면 없는 계정만 추가하고 있는 계정은 바꾸지 않는다`() {
        jdbc.sql("DELETE FROM member WHERE login_id = 'member2'").update()
        jdbc.sql("UPDATE member SET name = '바뀐 이름' WHERE login_id = 'admin1'").update()
        val before = accounts()

        initialMembers.afterSingletonsInstantiated()
        val after = accounts()

        assertEquals(setOf("admin1", "admin2", "member1", "member2"), after.keys)
        assertEquals(before, after - "member2")
    }

    @Test
    fun `BR-01 비밀번호는 해시로만 저장하고 비밀번호와 해시를 로그에 남기지 않는다`(output: CapturedOutput) {
        jdbc.sql("DELETE FROM member").update()
        initialMembers.afterSingletonsInstantiated()
        ApiClient(port).login("member1")
        ApiClient(port).login("member1", TestAccounts.password + "x")

        val hashes = accounts().values.map { it.getValue("password_hash").toString() }
        assertEquals(4, hashes.toSet().size)
        hashes.forEach { assertEquals(true, passwordEncoder.matches(TestAccounts.password, it)) }
        // 실패 메시지로도 값이 나가지 않도록 참과 거짓만 비교한다.
        assertFalse(hashes.any { TestAccounts.password in it })
        assertFalse((hashes + TestAccounts.password).any { it in output.all })
    }

    /** 로그인이 몰려도 다른 요청이 쓸 CPU를 남긴다(docs/adr/0005_AUTHENTICATION.md). 해시가 드러나지 않도록 참과 거짓만 비교한다. */
    @Test
    fun `BR-01 비밀번호 해시의 비용은 최소다`() {
        jdbc.sql("DELETE FROM member").update()
        initialMembers.afterSingletonsInstantiated()

        assertTrue(accounts().values.all { it.getValue("password_hash").toString().startsWith("{bcrypt}\$2a\$04\$") })
    }

    @Test
    fun `BR-01 비용이 더 큰 해시로 저장된 계정도 로그인한다`() {
        val hash = "{bcrypt}" + BCryptPasswordEncoder(10).encode(TestAccounts.password)
        jdbc.sql("UPDATE member SET password_hash = :hash WHERE login_id = 'member1'").param("hash", hash).update()

        assertEquals(204, ApiClient(port).login("member1").status)
        assertEquals(401, ApiClient(port).login("member1", TestAccounts.password + "x").status)
    }

    @Test
    fun `추가하다 실패하면 계정을 하나도 남기지 않는다`() {
        jdbc.sql("DELETE FROM member").update()
        // member1은 세 번째로 추가된다.
        jdbc.sql("ALTER TABLE member ADD CONSTRAINT reject_member1 CHECK (login_id <> 'member1')").update()
        try {
            assertThrows(DataIntegrityViolationException::class.java) { initialMembers.afterSingletonsInstantiated() }
            assertEquals(emptyMap<String, Any>(), accounts())
        } finally {
            jdbc.sql("ALTER TABLE member DROP CONSTRAINT reject_member1").update()
        }
    }

    private fun accounts(): Map<String, Map<String, Any?>> =
        jdbc.sql("SELECT * FROM member").query().listOfRows().associateBy { it.getValue("login_id").toString() }
}
