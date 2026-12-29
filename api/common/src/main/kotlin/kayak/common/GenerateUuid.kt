package kayak.common

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 새 ID로 쓸 UUIDv7. 운영 코드에서 UUID를 만드는 곳은 여기뿐이다(docs/adr/0012_APPLICATION_GENERATED_ID.md).
 *
 * `Uuid.generateV7()`은 Kotlin 2.4.21에서 실험 기능이다. 사용 동의를 이 파일에만 두어, 바뀌면 여기만 고친다.
 */
@OptIn(ExperimentalUuidApi::class)
fun generateUuid(): Uuid = Uuid.generateV7()
