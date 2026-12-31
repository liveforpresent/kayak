package kayak.bootstrap.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.AccessTarget
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.JavaMethod
import com.tngtech.archunit.core.domain.JavaModifier
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

private const val DOMAIN = "kayak.*.domain.."
private const val APPLICATION = "kayak.*.application.."
// 하위 패키지로 더 나누지 않으므로 뒤에 `..`을 붙이지 않는다(api/docs/CODE_CONVENTIONS.md 1장).
private const val USE_CASE = "kayak.*.application"
private const val USE_CASE_DTO = "kayak.*.application.dto"
private const val PORT = "kayak.*.application.port.."
private const val ADAPTER = "kayak.*.adapter.."
private const val PERSISTENCE = "kayak.*.adapter.persistence.."
private const val WEB_DTO = "kayak.*.adapter.web.dto.."
private const val SPRING_SECURITY = "org.springframework.security.."
private const val LIMITED_CONCURRENCY = "kayak.common.LimitedConcurrency"

private const val ENTITY = "jakarta.persistence.Entity"
private const val GENERATED_VALUE = "jakarta.persistence.GeneratedValue"
private const val REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController"
private const val SPRING_DATA_REPOSITORY = "org.springframework.data.repository.Repository"
private val TRANSACTIONAL = listOf(
    "org.springframework.transaction.annotation.Transactional",
    "jakarta.transaction.Transactional",
)

private val AGGREGATE_MODULES = listOf("booking", "place", "member")
private val AGGREGATE_ROOTS =
    setOf("kayak.booking.domain.Booking", "kayak.place.domain.Place", "kayak.member.domain.Member")

/** 다른 애그리거트에 공개하는 domain 타입. 원본은 api/docs/ARCHITECTURE.md 2장이다. */
private val SHARED_DOMAIN_TYPES = setOf(
    "kayak.member.domain.MemberId",
    "kayak.member.domain.Role",
    "kayak.member.domain.Actor",
    "kayak.place.domain.PlaceId",
    "kayak.place.domain.BookingTerms",
    "kayak.place.domain.OperatingHours",
)

/** 새 ID를 만드는 함수가 있는 파일. 이유는 docs/adr/0012_APPLICATION_GENERATED_ID.md에 있다. */
private const val UUID_GENERATOR = "kayak.common.GenerateUuidKt"
private val UUID_FUNCTIONS = mapOf(
    "kotlin.uuid.Uuid\$Companion" to setOf("random", "generateV4", "generateV7", "generateV7NonMonotonicAt"),
    "java.util.UUID" to setOf("randomUUID"),
)

private val USE_CASE_DATA_SUFFIXES = listOf("Command", "Query", "Result")
private val WEB_DATA_SUFFIXES = listOf("Request", "Response")

/** Spring Security를 참조할 수 있는 곳. 원본은 api/docs/ARCHITECTURE.md 2장이다. */
private val SECURITY_PACKAGES =
    arrayOf("kayak.member.adapter.security..", "kayak.member.adapter.startup..", "kayak.bootstrap.error..")

val domainDependsOnlyOnAllowedPackages: ArchRule =
    classes().that().resideInAPackage(DOMAIN)
        .should().onlyDependOnClassesThat()
        .resideInAnyPackage("java..", "kotlin..", "org.jetbrains.annotations..", DOMAIN, "kayak.common..")

val applicationDoesNotDependOnTechnology: ArchRule =
    noClasses().that().resideInAPackage(APPLICATION)
        .should().dependOnClassesThat(
            resideInAnyPackage(
                ADAPTER,
                "jakarta.persistence..",
                "org.hibernate..",
                "jakarta.servlet..",
                "tools.jackson..",
                "com.fasterxml.jackson..",
            )
                .or(
                    resideInAPackage("org.springframework..").and(
                        DescribedPredicate.not(
                            resideInAnyPackage(
                                "org.springframework.stereotype..",
                                "org.springframework.transaction.annotation..",
                            ),
                        ),
                    ),
                ),
        )

val persistenceIsSeparatedFromOtherAdapters: ArchRule =
    classes().that().resideInAPackage(ADAPTER).should(
        notDependOn("persistence와 나머지 adapter 사이의 참조") { origin, target ->
            target.isIn(ADAPTER) && origin.isIn(PERSISTENCE) != target.isIn(PERSISTENCE)
        },
    )

val otherAggregateInternalsAreHidden: ArchRule =
    classes().that(areInAggregateModules()).should(
        notDependOn("다른 애그리거트의 adapter나 application.port") { origin, target ->
            target.isInOtherAggregateThan(origin) && (target.isIn(ADAPTER) || target.isIn(PORT))
        },
    )

val otherAggregateDomainIsLimited: ArchRule =
    classes().that(areInAggregateModules()).should(
        notDependOn("다른 애그리거트의 공개하지 않은 domain 타입") { origin, target ->
            target.isInOtherAggregateThan(origin) && target.isIn(DOMAIN) &&
                target.outermost().name !in SHARED_DOMAIN_TYPES
        },
    )

val commonDoesNotDependOnTechnology: ArchRule =
    noClasses().that().resideInAPackage("kayak.common..")
        .should().dependOnClassesThat()
        .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "org.hibernate..")

val layersDependInward: ArchRule =
    classes().that().resideInAnyPackage(DOMAIN, APPLICATION, ADAPTER).should(
        notDependOn("바깥 계층") { origin, target ->
            val targetLayer = target.layer()
            targetLayer != null && targetLayer > origin.layer()!!
        },
    )

val entitiesAreNotDataClasses: ArchRule =
    classes().that().areAnnotatedWith(ENTITY).should(
        satisfy("data class가 아니다") { entity ->
            entity.methods.filter { it.isDataClassMethod() }.map { "${it.fullName}이 있다" }
        },
    )

val systemTimeIsReadOnlyInBootstrap: ArchRule =
    classes().that().resideOutsideOfPackage("kayak.bootstrap..").should(
        satisfy("시스템 시각을 읽지 않는다") { origin ->
            origin.accessesFromSelf
                .filter { it.target.readsSystemTime() }
                .map { it.description }
        },
    )

val portsAreNamedRepository: ArchRule =
    classes().that().resideInAPackage(PORT).and().areInterfaces()
        .should().haveSimpleNameEndingWith("Repository")

val portImplementationsArePersistenceAdapters: ArchRule =
    classes().that(
        describe("포트를 구현한다") { type ->
            !type.isInterface && type.allRawInterfaces.any { it.isIn(PORT) }
        },
    )
        .should().resideInAPackage(PERSISTENCE)
        .andShould().haveSimpleNameEndingWith("PersistenceAdapter")

val jpaTypesHaveJpaNames: ArchRule =
    classes().that(
        describe("JPA 엔티티나 Spring Data 인터페이스다") { it.isEntity() || it.isSpringDataRepository() },
    ).should(
        satisfy("JpaEntity나 JpaRepository로 끝난다") { type ->
            val suffix = if (type.isEntity()) "JpaEntity" else "JpaRepository"
            if (type.simpleName.endsWith(suffix)) emptyList() else listOf("${type.name}이 ${suffix}로 끝나지 않는다")
        },
    )

val controllersAreNamedController: ArchRule =
    classes().that().areAnnotatedWith(REST_CONTROLLER)
        .should().haveSimpleNameEndingWith("Controller")

val useCaseAndWebTypesAreInTheirPackage: ArchRule =
    classes().that(
        areInAggregateModules().and(
            describe("유스케이스나 웹의 타입이다") { type -> type.expectedPackageByName() != null },
        ),
    ).should(
        satisfy("이름에 맞는 패키지에 있다") { type ->
            val expected = type.expectedPackageByName()!!
            if (type.isIn(expected)) emptyList() else listOf("${type.name}이 ${expected}에 없다")
        },
    )

val vagueNamesAreNotUsed: ArchRule =
    noClasses().that().resideInAPackage("kayak..")
        .should().haveSimpleNameEndingWith("Impl")
        .orShould().haveSimpleNameEndingWith("Manager")
        .orShould().haveSimpleNameEndingWith("Helper")
        .orShould().haveSimpleNameEndingWith("Util")

val useCasesExposeOnlyExecute: ArchRule =
    classes().that().haveSimpleNameEndingWith("UseCase").should(
        satisfy("인터페이스가 아니고 공개 함수가 execute 하나다") { useCase ->
            // 상속받은 공개 함수도 센다.
            val functions = useCase.allMethods
                .filter { it.owner.name != "java.lang.Object" && it.isPublicInKotlin() }
                .distinctBy { method -> method.name to method.rawParameterTypes.map { it.name } }
                .map { it.name.withoutMangling() }
            buildList {
                if (useCase.isInterface) add("${useCase.name}은 인터페이스다")
                if (functions != listOf("execute")) add("${useCase.name}의 공개 함수: $functions")
            }
        },
    )

val useCasesDoNotDependOnEachOther: ArchRule =
    classes().that(
        describe("유스케이스이거나 그 안에 있다") { type -> type.outermost().simpleName.endsWith("UseCase") },
    ).should(
        notDependOn("다른 유스케이스") { origin, target ->
            target.outermost().simpleName.endsWith("UseCase") && target.outermost() != origin.outermost()
        },
    )

val transactionsStartOnlyInExecute: ArchRule =
    classes().that(areInAggregateModules()).should(
        satisfy("유스케이스의 execute에만 @Transactional을 붙인다") { type ->
            val onClass = if (TRANSACTIONAL.any { type.isMetaAnnotatedWith(it) || type.isAnnotatedWith(it) }) {
                listOf("${type.name}에 @Transactional이 있다")
            } else {
                emptyList()
            }
            val onMethods = type.methods
                .filter { method -> TRANSACTIONAL.any { method.isMetaAnnotatedWith(it) || method.isAnnotatedWith(it) } }
                .filterNot { type.simpleName.endsWith("UseCase") && it.name.withoutMangling() == "execute" }
                .map { "${it.fullName}에 @Transactional이 있다" }
            onClass + onMethods
        },
    )

val useCaseInputsAndOutputsAreDataClasses: ArchRule =
    classes().that(
        describe("Command, Query, Result로 끝난다") { type -> type.simpleName.endsWithAny(USE_CASE_DATA_SUFFIXES) },
    ).should(
        satisfy("data class다") { type ->
            if (type.methods.any { it.name.withoutMangling() == "component1" }) {
                emptyList()
            } else {
                listOf("${type.name}은 data class가 아니다")
            }
        },
    )

val resultsDoNotContainAggregates: ArchRule =
    classes().that(
        // Result 안에 선언한 항목 클래스도 함께 본다.
        describe("Result이거나 그 안에 있다") { type -> type.outermost().simpleName.endsWith("Result") },
    ).should(
        satisfy("필드에 애그리거트가 없다") { type ->
            type.fields
                .filter { field -> field.type.allInvolvedRawTypes.any { it.name in AGGREGATE_ROOTS } }
                .map { "${it.fullName}에 애그리거트가 있다" }
        },
    )

val controllersDoNotExposeUseCaseTypes: ArchRule =
    classes().that().areAnnotatedWith(REST_CONTROLLER).should(
        satisfy("private이 아닌 함수에 Command, Query, Result가 없다") { controller ->
            controller.methods.filter { JavaModifier.PRIVATE !in it.modifiers }.flatMap { method ->
                (method.parameterTypes + method.returnType)
                    .flatMap { it.allInvolvedRawTypes }
                    .filter { it.isIn("kayak..") && it.outermost().simpleName.endsWithAny(USE_CASE_DATA_SUFFIXES) }
                    .map { "${method.fullName}에 ${it.name}이 있다" }
            }
        },
    )

val domainHasNoPublicSetters: ArchRule =
    classes().that().resideInAPackage(DOMAIN).should(
        satisfy("공개 setter가 없다") { type ->
            type.methods
                .filter { it.isPublicInKotlin() && it.rawParameterTypes.size == 1 && SETTER.matches(it.name) }
                .map { "${it.fullName}은 공개 setter다" }
        },
    )

val domainDoesNotDependOnClock: ArchRule =
    noClasses().that().resideInAPackage(DOMAIN)
        .should().dependOnClassesThat(
            describe("java.time.Clock이나 kotlin.time.Clock이다") { it.name == "java.time.Clock" || it.isKotlinClock() },
        )

val controllersUseOnlyUseCases: ArchRule =
    classes().that(
        describe("컨트롤러이거나 그 안에 있다") { type -> type.outermost().isAnnotatedWith(REST_CONTROLLER) },
    ).should(
        notDependOn("유스케이스와 그 입출력이 아닌 application 클래스") { _, target ->
            target.isIn(APPLICATION) && !target.outermost().simpleName.endsWithAny(USE_CASE_DATA_SUFFIXES + "UseCase")
        },
    )

val dataClassesHaveTheirOwnFile: ArchRule =
    classes().that(
        areInAggregateModules().and(
            describe("요청, 응답이나 유스케이스 입출력의 최상위 클래스다") { type ->
                type.isTopLevelClass && type.simpleName.endsWithAny(USE_CASE_DATA_SUFFIXES + WEB_DATA_SUFFIXES)
            },
        ),
    ).should(
        satisfy("클래스 이름과 같은 파일에 있다") { type ->
            val file = type.source.flatMap { it.fileName }.orElse(null)
            if (file == "${type.simpleName}.kt") emptyList() else listOf("${type.name}이 ${file}에 있다")
        },
    )

val springSecurityIsLimited: ArchRule =
    noClasses().that().resideInAPackage("kayak..").and().resideOutsideOfPackages(*SECURITY_PACKAGES)
        .should().dependOnClassesThat().resideInAPackage(SPRING_SECURITY)

val idsAreNotGeneratedByDatabase: ArchRule =
    noClasses().that().resideInAPackage("kayak..")
        .should().dependOnClassesThat().haveFullyQualifiedName(GENERATED_VALUE)

val uuidsAreGeneratedOnlyInCommon: ArchRule =
    classes().that().resideInAPackage("kayak..").and().doNotHaveFullyQualifiedName(UUID_GENERATOR).should(
        satisfy("UUID를 직접 만들지 않는다") { origin ->
            origin.accessesFromSelf
                .filter { it.target.name in UUID_FUNCTIONS[it.target.owner.name].orEmpty() }
                .map { it.description }
        },
    )

val placeLockingUseCasesAreLimited: ArchRule =
    classes().that(
        describe("장소를 잠그는 유스케이스다") { type ->
            type.simpleName.endsWith("UseCase") && type.accessesFromSelf.any { it.target.locksPlace() }
        },
    ).should(
        satisfy("execute에 @LimitedConcurrency를 붙인다") { useCase ->
            useCase.methods
                .filter { it.isPublicInKotlin() && it.name.withoutMangling() == "execute" }
                .filterNot { it.isAnnotatedWith(LIMITED_CONCURRENCY) }
                .map { "${it.fullName}에 @LimitedConcurrency가 없다" }
        },
    )

private val SETTER = Regex("set[^a-z].*")

private fun JavaClass.isIn(packageIdentifier: String): Boolean = resideInAPackage(packageIdentifier).test(this)

private fun JavaClass.aggregateModule(): String? = AGGREGATE_MODULES.find { isIn("kayak.$it..") }

private fun JavaClass.isInOtherAggregateThan(origin: JavaClass): Boolean =
    aggregateModule().let { it != null && it != origin.aggregateModule() }

private fun JavaClass.layer(): Int? = listOf(DOMAIN, APPLICATION, ADAPTER).indexOfFirst { isIn(it) }.takeIf { it >= 0 }

private fun JavaClass.outermost(): JavaClass = generateSequence(this) { it.enclosingClass.orElse(null) }.last()

private fun JavaClass.isEntity(): Boolean = isAnnotatedWith(ENTITY)

private fun JavaClass.isSpringDataRepository(): Boolean = isInterface && isAssignableTo(SPRING_DATA_REPOSITORY)

private fun JavaClass.expectedPackageByName(): String? = when {
    simpleName.endsWith("UseCase") -> USE_CASE
    simpleName.endsWithAny(USE_CASE_DATA_SUFFIXES) -> USE_CASE_DTO
    simpleName.endsWithAny(WEB_DATA_SUFFIXES) -> WEB_DTO
    else -> null
}

private fun AccessTarget.locksPlace(): Boolean = when (owner.name) {
    "kayak.place.application.PlaceLockService" -> true
    "kayak.place.application.port.PlaceRepository" -> name.withoutMangling().startsWith("lock")
    else -> false
}

private fun AccessTarget.readsSystemTime(): Boolean = when {
    owner.name == "java.time.Clock" -> name.startsWith("system")
    owner.packageName == "java.time" -> name == "now" && parameterTypeNames().none { it == "java.time.Clock" }
    owner.name == "java.lang.System" -> name == "currentTimeMillis" || name == "nanoTime"
    owner.name == "java.util.Date" -> name == "<init>" && parameterTypeNames().isEmpty()
    else -> owner.isKotlinClock()
}

private fun AccessTarget.parameterTypeNames(): List<String> =
    (this as? CodeUnitAccessTarget)?.rawParameterTypes.orEmpty().map { it.name }

/** `kotlin.time.Clock`과 그 안의 `System`. 시각은 java.time으로 통일한다(docs/adr/0007_TIME_STORAGE.md). */
private fun JavaClass.isKotlinClock(): Boolean = outermost().name == "kotlin.time.Clock"

private fun JavaMethod.isDataClassMethod(): Boolean = name.withoutMangling() in setOf("copy", "component1")

/** Kotlin의 internal 함수는 바이트코드에서 공개지만 이름에 `$모듈`이 붙는다. */
private fun JavaMethod.isPublicInKotlin(): Boolean =
    JavaModifier.PUBLIC in modifiers && JavaModifier.SYNTHETIC !in modifiers && '$' !in name

/** 값 클래스를 쓰는 함수는 `execute-1a2b3c`처럼 이름 뒤에 해시가 붙는다. */
private fun String.withoutMangling(): String = substringBefore('$').substringBefore('-')

private fun String.endsWithAny(suffixes: List<String>): Boolean = suffixes.any { endsWith(it) }

private fun areInAggregateModules(): DescribedPredicate<JavaClass> =
    resideInAnyPackage(*AGGREGATE_MODULES.map { "kayak.$it.." }.toTypedArray())

private fun describe(description: String, test: (JavaClass) -> Boolean): DescribedPredicate<JavaClass> =
    DescribedPredicate.describe(description, test)

private fun notDependOn(description: String, forbidden: (JavaClass, JavaClass) -> Boolean): ArchCondition<JavaClass> =
    satisfy("다음을 참조하지 않는다: $description") { origin ->
        origin.directDependenciesFromSelf
            .filter { forbidden(origin, it.targetClass.baseComponentType) }
            .map { it.description }
    }

/** [violations]가 돌려준 설명마다 위반 하나로 기록한다. */
private fun satisfy(description: String, violations: (JavaClass) -> List<String>): ArchCondition<JavaClass> =
    object : ArchCondition<JavaClass>(description) {
        override fun check(item: JavaClass, events: ConditionEvents) {
            violations(item).forEach { events.add(SimpleConditionEvent.violated(item, it)) }
        }
    }
