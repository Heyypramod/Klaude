package com.klaude.widget

/** Which widget layout fits a placed size, in dp (portrait width × height, as the launcher reports it). */
enum class WidgetShape {
    SQUARE, WIDE, LARGE;

    companion object {
        /**
         * Narrow widgets get the square layout. The large layout (picture on top, text below) needs room for
         * both: a 4×2 cell on a phone launcher can be up to about 240 dp tall (224 dp on a Pixel-size
         * screen), which left the picture a thin strip, so the large layout starts at [LARGE_MIN_HEIGHT].
         */
        fun of(widthDp: Int, heightDp: Int): WidgetShape = when {
            widthDp <= 175 -> SQUARE
            heightDp >= LARGE_MIN_HEIGHT -> LARGE
            else -> WIDE
        }

        const val LARGE_MIN_HEIGHT = 260
    }
}
