package kayak.bootstrap

import org.hibernate.cfg.JdbcSettings
import org.hibernate.resource.jdbc.spi.StatementInspector
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import java.util.concurrent.CopyOnWriteArrayList

/** Hibernate가 실행한 SQL을 순서대로 기록한다. */
class SqlRecorder : StatementInspector {
    private val statements = CopyOnWriteArrayList<String>()

    /** [action]을 실행하는 동안의 SQL. */
    fun record(action: () -> Unit): List<String> {
        statements.clear()
        action()
        return statements.toList()
    }

    override fun inspect(sql: String): String {
        statements += sql
        return sql
    }
}

@TestConfiguration(proxyBeanMethods = false)
class SqlRecorderConfiguration {
    @Bean
    fun sqlRecorder() = SqlRecorder()

    @Bean
    fun sqlRecorderCustomizer(recorder: SqlRecorder) =
        HibernatePropertiesCustomizer { it[JdbcSettings.STATEMENT_INSPECTOR] = recorder }
}
