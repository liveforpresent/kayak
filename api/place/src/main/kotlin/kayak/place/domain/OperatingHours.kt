package kayak.place.domain

/** 운영시간. 자정부터의 분이며 24:00은 1440이다(docs/adr/0007_TIME_STORAGE.md). */
data class OperatingHours(val openMinute: Int, val closeMinute: Int) {
    init {
        requireValidSetting(openMinute in 0..<closeMinute && closeMinute <= MINUTES_OF_DAY) {
            "운영시간의 종료는 시작보다 늦어야 합니다."
        }
    }

    /** `08:00` 형식의 시작. */
    val start: String get() = textOf(openMinute)

    /** `20:00` 형식의 종료. 하루의 끝은 `24:00`이다. */
    val end: String get() = textOf(closeMinute)

    companion object {
        private const val MINUTES_OF_DAY = 24 * 60
        private val TIME = Regex("([01][0-9]|2[0-3]):([0-5][0-9])")

        /** `08:00` 형식으로 읽는다. 하루의 끝은 `24:00`이고, 종료가 `00:00`이면 시작보다 빠른 시각으로 본다. */
        fun of(start: String, end: String): OperatingHours = OperatingHours(minuteOf(start), minuteOf(end))

        private fun textOf(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

        private fun minuteOf(time: String): Int {
            if (time == "24:00") return MINUTES_OF_DAY
            val match = TIME.matchEntire(time)
            requireValidSetting(match != null) { "운영시간은 00:00부터 24:00까지 HH:mm 형식이어야 합니다: $time" }
            val (hour, minute) = match!!.destructured
            return hour.toInt() * 60 + minute.toInt()
        }
    }
}
