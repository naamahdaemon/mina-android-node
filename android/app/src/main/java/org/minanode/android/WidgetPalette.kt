package org.minanode.android

/** App-selected colors, resolved before RemoteViews are sent to the launcher. */
data class WidgetPalette(val dark: Boolean) {
    val text = if (dark) 0xFFF2EDF8.toInt() else 0xFF211D2B.toInt()
    val secondary = if (dark) 0xFFC8C1D5.toInt() else 0xFF62596E.toInt()
    val accent = if (dark) 0xFFBBAAFF.toInt() else 0xFF6045A5.toInt()
    val success = if (dark) 0xFF53D9BC.toInt() else 0xFF006B58.toInt()
    val matching = if (dark) 0xFF66CFCB.toInt() else 0xFF00777B.toInt()
    val warning = if (dark) 0xFFFFD75A.toInt() else 0xFF765700.toInt()
    val error = if (dark) 0xFFFFB4AB.toInt() else 0xFFA52424.toInt()
    val divider = if (dark) 0xFF393544.toInt() else 0xFFD8D0E3.toInt()
    val surface = if (dark) 0xFF1C1C29.toInt() else 0xFFF2EDF8.toInt()
    val orange = if (dark) 0xFFFFB86C.toInt() else 0xFF8A4B00.toInt()
    val red = if (dark) 0xFFFF7070.toInt() else 0xFFA52424.toInt()

    fun timer(urgency: SlotUrgency) = when (urgency) {
        SlotUrgency.NORMAL -> success
        SlotUrgency.SOON -> orange
        SlotUrgency.IMMINENT -> red
    }

    fun status(status: String) = when (status) {
        "Canonical" -> success
        "MatchingInChain" -> matching
        "Orphaned", "Discarded", "Missed" -> error
        else -> warning
    }

    fun fromLayout(color: Int) = when (color) {
        0xFFF2EDF8.toInt(), 0xFFDDD8E7.toInt() -> text
        0xFFBBAAFF.toInt(), 0xFFC9BBFF.toInt() -> accent
        0xFF53D9BC.toInt() -> success
        0xFF66CFCB.toInt() -> matching
        0xFFFFD75A.toInt() -> warning
        0xFFFFB4AB.toInt() -> error
        0xFF393544.toInt() -> divider
        else -> secondary
    }
}
