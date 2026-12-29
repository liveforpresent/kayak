package kayak.place.adapter.startup

import kayak.place.application.ImportPlacesUseCase
import kayak.place.application.dto.ImportPlacesCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Path

/**
 * 시작할 때 장소 JSON을 불러온다(BR-06, BR-07).
 * 웹 서버가 요청을 받기 전에 끝나야 하므로 ApplicationRunner를 쓰지 않는다. 실패하면 api가 시작되지 않는다.
 */
@Component
internal class PlaceImporter(
    private val importPlacesUseCase: ImportPlacesUseCase,
    @Value("\${places-file}") private val file: Path,
) : SmartInitializingSingleton {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun afterSingletonsInstantiated() {
        val content = PlaceFileReader.read(file)
        content.errors.forEach { log.error("장소를 불러오지 못했습니다. {}", it) }

        val result = importPlacesUseCase.execute(ImportPlacesCommand(content.places))
        result.rejections.forEach {
            log.error("장소를 불러오지 못했습니다. {}번째 장소(ID: {}): {}", it.position, it.id, it.reason)
        }
        check(result.storedCount > 0) { "저장된 장소가 하나도 없어 시작할 수 없습니다: $file" }
        log.info("장소를 불러왔습니다. 추가 {}개, 전체 {}개", result.addedIds.size, result.storedCount)
    }
}
