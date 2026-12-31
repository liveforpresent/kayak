package kayak.common

/**
 * 동시에 실행하는 수를 제한할 함수. 이 애너테이션을 붙인 함수는 모두 한도 하나를 함께 쓴다.
 *
 * 장소를 잠그는 유스케이스의 `execute`에 붙인다(ARCH-29). 한도는 bootstrap이 적용하고, 이유는
 * docs/adr/0013_LIMITED_CONCURRENCY.md에 있다.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class LimitedConcurrency
