package kayak.bootstrap.architecture

import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import org.junit.jupiter.api.Assertions.assertEquals

/**
 * 아직 검사할 클래스가 없는 규칙. 해당 패키지에 첫 클래스가 생기면 테스트가 실패하므로 여기서 번호를 지운다.
 * 새 규칙을 만들었는데 대상이 없을 때만 번호를 추가한다.
 */
private val RULES_WITHOUT_TARGET = emptySet<String>()

/** 아직 클래스가 없는 모듈. 첫 클래스가 생기면 지운다. */
private val MODULES_WITHOUT_CLASS = emptySet<String>()

/** 규칙의 내용과 일부러 위반하는 방법은 api/docs/TEST_PLAN.md의 "아키텍처 검사"에 있다. */
@AnalyzeClasses(packages = ["kayak"], importOptions = [ImportOption.DoNotIncludeTests::class])
class ArchitectureTest {
    @ArchTest
    fun `모듈마다 클래스를 읽는다`(classes: JavaClasses) {
        val empty = listOf("common", "member", "place", "booking", "bootstrap")
            .filter { module -> classes.none { it.isIn("kayak.$module..") } }
            .toSet()
        assertEquals(MODULES_WITHOUT_CLASS, empty) { "클래스가 생긴 모듈은 MODULES_WITHOUT_CLASS에서 지운다." }
    }

    @ArchTest
    fun `ARCH-01 domain은 허용한 패키지만 참조한다`(classes: JavaClasses) =
        verify("ARCH-01", domainDependsOnlyOnAllowedPackages, classes)

    @ArchTest
    fun `ARCH-02 application은 adapter와 외부 기술을 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-02", applicationDoesNotDependOnTechnology, classes)

    @ArchTest
    fun `ARCH-03 persistence와 나머지 adapter는 서로 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-03", persistenceIsSeparatedFromOtherAdapters, classes)

    @ArchTest
    fun `ARCH-04 다른 애그리거트의 adapter와 port를 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-04", otherAggregateInternalsAreHidden, classes)

    @ArchTest
    fun `ARCH-05 다른 애그리거트의 domain은 허용한 타입만 참조한다`(classes: JavaClasses) =
        verify("ARCH-05", otherAggregateDomainIsLimited, classes)

    @ArchTest
    fun `ARCH-06 common은 Spring과 JPA를 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-06", commonDoesNotDependOnTechnology, classes)

    @ArchTest
    fun `ARCH-07 계층의 의존 방향을 지킨다`(classes: JavaClasses) =
        verify("ARCH-07", layersDependInward, classes)

    @ArchTest
    fun `ARCH-08 JPA 엔티티는 data class가 아니다`(classes: JavaClasses) =
        verify("ARCH-08", entitiesAreNotDataClasses, classes)

    @ArchTest
    fun `ARCH-09 bootstrap 밖에서 시스템 시각을 읽지 않는다`(classes: JavaClasses) =
        verify("ARCH-09", systemTimeIsReadOnlyInBootstrap, classes)

    @ArchTest
    fun `ARCH-10 포트의 이름은 Repository로 끝난다`(classes: JavaClasses) =
        verify("ARCH-10", portsAreNamedRepository, classes)

    @ArchTest
    fun `ARCH-11 포트 구현체의 위치와 이름을 지킨다`(classes: JavaClasses) =
        verify("ARCH-11", portImplementationsArePersistenceAdapters, classes)

    @ArchTest
    fun `ARCH-12 JPA 엔티티와 Spring Data 인터페이스의 이름을 지킨다`(classes: JavaClasses) =
        verify("ARCH-12", jpaTypesHaveJpaNames, classes)

    @ArchTest
    fun `ARCH-13 컨트롤러의 이름은 Controller로 끝난다`(classes: JavaClasses) =
        verify("ARCH-13", controllersAreNamedController, classes)

    @ArchTest
    fun `ARCH-14 유스케이스와 웹 타입의 위치를 지킨다`(classes: JavaClasses) =
        verify("ARCH-14", useCaseAndWebTypesAreInTheirPackage, classes)

    @ArchTest
    fun `ARCH-15 역할이 드러나지 않는 이름을 쓰지 않는다`(classes: JavaClasses) =
        verify("ARCH-15", vagueNamesAreNotUsed, classes)

    @ArchTest
    fun `ARCH-16 유스케이스의 공개 함수는 execute 하나다`(classes: JavaClasses) =
        verify("ARCH-16", useCasesExposeOnlyExecute, classes)

    @ArchTest
    fun `ARCH-17 유스케이스는 다른 유스케이스를 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-17", useCasesDoNotDependOnEachOther, classes)

    @ArchTest
    fun `ARCH-18 트랜잭션은 유스케이스의 execute에서만 시작한다`(classes: JavaClasses) =
        verify("ARCH-18", transactionsStartOnlyInExecute, classes)

    @ArchTest
    fun `ARCH-19 Command와 Query와 Result는 data class다`(classes: JavaClasses) =
        verify("ARCH-19", useCaseInputsAndOutputsAreDataClasses, classes)

    @ArchTest
    fun `ARCH-20 Result에 애그리거트를 담지 않는다`(classes: JavaClasses) =
        verify("ARCH-20", resultsDoNotContainAggregates, classes)

    @ArchTest
    fun `ARCH-21 컨트롤러 함수에 유스케이스의 입출력 타입이 드러나지 않는다`(classes: JavaClasses) =
        verify("ARCH-21", controllersDoNotExposeUseCaseTypes, classes)

    @ArchTest
    fun `ARCH-22 domain에 공개 setter가 없다`(classes: JavaClasses) =
        verify("ARCH-22", domainHasNoPublicSetters, classes)

    @ArchTest
    fun `ARCH-23 domain은 Clock을 참조하지 않는다`(classes: JavaClasses) =
        verify("ARCH-23", domainDoesNotDependOnClock, classes)

    @ArchTest
    fun `ARCH-24 컨트롤러는 application에서 유스케이스와 그 입출력만 참조한다`(classes: JavaClasses) =
        verify("ARCH-24", controllersUseOnlyUseCases, classes)

    @ArchTest
    fun `ARCH-25 요청과 응답과 유스케이스 입출력은 이름이 같은 파일에 하나씩 있다`(classes: JavaClasses) =
        verify("ARCH-25", dataClassesHaveTheirOwnFile, classes)

    @ArchTest
    fun `ARCH-26 Spring Security는 허용한 패키지에서만 참조한다`(classes: JavaClasses) =
        verify("ARCH-26", springSecurityIsLimited, classes)

    @ArchTest
    fun `ARCH-27 DB가 ID를 만들게 하지 않는다`(classes: JavaClasses) =
        verify("ARCH-27", idsAreNotGeneratedByDatabase, classes)

    @ArchTest
    fun `ARCH-28 UUID는 common의 생성 함수에서만 만든다`(classes: JavaClasses) =
        verify("ARCH-28", uuidsAreGeneratedOnlyInCommon, classes)

    @ArchTest
    fun `ARCH-29 장소를 잠그는 유스케이스는 동시 처리 수를 제한한다`(classes: JavaClasses) =
        verify("ARCH-29", placeLockingUseCasesAreLimited, classes)

    private fun verify(id: String, rule: ArchRule, classes: JavaClasses) {
        if (id !in RULES_WITHOUT_TARGET) {
            rule.check(classes)
            return
        }
        // ArchUnit은 검사할 대상이 없으면 위반을 돌려주지 않고 AssertionError를 던진다.
        val hasTarget = try {
            rule.evaluate(classes)
            true
        } catch (error: AssertionError) {
            if ("failed to check any classes" !in error.message.orEmpty()) throw error
            false
        }
        if (hasTarget) throw AssertionError("$id: 검사할 클래스가 생겼다. RULES_WITHOUT_TARGET에서 지운다.")
    }
}

private fun JavaClass.isIn(packageIdentifier: String): Boolean =
    JavaClass.Predicates.resideInAPackage(packageIdentifier).test(this)
