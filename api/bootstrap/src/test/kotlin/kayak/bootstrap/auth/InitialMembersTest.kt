package kayak.bootstrap.auth

import kayak.bootstrap.ApiClient
import kayak.bootstrap.IntegrationTest
import kayak.bootstrap.TestAccounts
import kayak.member.application.MemberService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.transaction.support.TransactionTemplate

@IntegrationTest
@ExtendWith(OutputCaptureExtension::class)
class InitialMembersTest(
    @LocalServerPort private val port: Int,
    private val initialMembers: InitialMembers,
    private val members: MemberService,
    private val passwordEncoder: PasswordEncoder,
    private val transaction: TransactionTemplate,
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

    @Test
    fun `추가하다 실패하면 계정을 하나도 남기지 않는다`() {
        jdbc.sql("DELETE FROM member").update()
        var count = 0
        val failing = object : PasswordEncoder by passwordEncoder {
            override fun encode(rawPassword: CharSequence?): String? =
                if (++count == 3) error("실패") else passwordEncoder.encode(rawPassword)
        }

        assertThrows(IllegalStateException::class.java) {
            InitialMembers(members, failing, transaction, TestAccounts.password).afterSingletonsInstantiated()
        }
        assertEquals(emptyMap<String, Any>(), accounts())
    }

    @Test
    fun `비밀번호가 없으면 시작하지 않는다`() {
        assertThrows(IllegalStateException::class.java) {
            InitialMembers(members, passwordEncoder, transaction, "").afterSingletonsInstantiated()
        }
    }

    private fun accounts(): Map<String, Map<String, Any?>> =
        jdbc.sql("SELECT * FROM member").query().listOfRows().associateBy { it.getValue("login_id").toString() }
}
