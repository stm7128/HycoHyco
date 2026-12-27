package com.github.stm7128.hycohyco.domain.model

/**
 * ニコニココメントのコマンド文字列解析結果
 */
data class ParsedCommentCommands(
    val position: CommentPosition = CommentPosition.NAKA,
    val size: CommentSize = CommentSize.MEDIUM,
    val colorInt: Int = 0xFFFFFFFF.toInt(),
    val font: CommentFont = CommentFont.DEFONT,
    val isTranslucent: Boolean = false,
    val is184: Boolean = false,
    val isFull: Boolean = false,
    val isEnder: Boolean = false,
    val isInvisible: Boolean = false,
    val customDurationMs: Long? = null
)

/**
 * ニコニコ動画のコメントコマンドパーサー
 */
object CommentCommandParser {

    /** `@秒数` コマンドの下限表示時間 (ミリ秒) */
    private const val MIN_CUSTOM_DURATION_MS = 100L

    /** `@秒数` コマンドの上限表示時間 (ミリ秒) */
    private const val MAX_CUSTOM_DURATION_MS = 60_000L

    /** 秒からミリ秒への換算係数 */
    private const val MS_PER_SECOND = 1000.0

    // ニコニコ公式カラーテーブル
    private val COLOR_MAP = mapOf(
        // 標準カラー
        "white" to 0xFFFFFFFF.toInt(),
        "red" to 0xFFFF0000.toInt(),
        "pink" to 0xFFFF8080.toInt(),
        "orange" to 0xFFFFC000.toInt(),
        "yellow" to 0xFFFFFF00.toInt(),
        "green" to 0xFF00FF00.toInt(),
        "cyan" to 0xFF00FFFF.toInt(),
        "blue" to 0xFF0000FF.toInt(),
        "purple" to 0xFFC000FF.toInt(),
        "black" to 0xFF000000.toInt(),

        // プレミアムカラー
        "white2" to 0xFFCCCC99.toInt(),
        "niconicowhite" to 0xFFCCCC99.toInt(),
        "red2" to 0xFFCC0033.toInt(),
        "truered" to 0xFFCC0033.toInt(),
        "pink2" to 0xFFFF33CC.toInt(),
        "orange2" to 0xFFFF6600.toInt(),
        "passionorange" to 0xFFFF6600.toInt(),
        "yellow2" to 0xFF999900.toInt(),
        "madyellow" to 0xFF999900.toInt(),
        "green2" to 0xFF00CC66.toInt(),
        "elementalgreen" to 0xFF00CC66.toInt(),
        "cyan2" to 0xFF00CCCC.toInt(),
        "blue2" to 0xFF3399FF.toInt(),
        "marineblue" to 0xFF3399FF.toInt(),
        "purple2" to 0xFF6633CC.toInt(),
        "nobleviolet" to 0xFF6633CC.toInt(),
        "black2" to 0xFF666666.toInt()
    )

    /**
     * コマンド文字列リストを解析してプロパティ群を抽出する
     *
     * @param commands コマンドリスト (例: ["184", "shita", "red", "big"])
     * @return [ParsedCommentCommands]
     */
    fun parse(commands: List<String>): ParsedCommentCommands {
        // 公式 nvpc_next の it(e) 準拠: 位置・サイズ・フォント・色・@秒数はいずれも先勝ち（||=）
        var position: CommentPosition? = null
        var size: CommentSize? = null
        var colorInt: Int? = null
        var font: CommentFont? = null
        var isTranslucent = false
        var is184 = false
        var isFull = false
        var isEnder = false
        var isInvisible = false
        var customDurationMs: Long? = null

        for (cmd in commands) {
            val lower = cmd.trim().lowercase()

            when (lower) {
                // 位置（先勝ち）
                "ue" -> if (position == null) position = CommentPosition.UE
                "shita" -> if (position == null) position = CommentPosition.SHITA
                "naka" -> if (position == null) position = CommentPosition.NAKA

                // サイズ（先勝ち）
                "big" -> if (size == null) size = CommentSize.BIG
                "small" -> if (size == null) size = CommentSize.SMALL
                "medium" -> if (size == null) size = CommentSize.MEDIUM

                // フォント（先勝ち）
                "mincho" -> if (font == null) font = CommentFont.MINCHO
                "gothic" -> if (font == null) font = CommentFont.GOTHIC
                "defont" -> if (font == null) font = CommentFont.DEFONT

                // 透過
                "_live", "translucent" -> isTranslucent = true

                // 184
                "184" -> is184 = true

                // 互換表示制御フラグ
                "full" -> isFull = true
                "ender" -> isEnder = true
                "invisible" -> isInvisible = true

                // カラー解析 (プリセットまたは #HEX) および @秒数（いずれも先勝ち）
                else -> {
                    val presetColor = COLOR_MAP[lower]
                    if (presetColor != null) {
                        if (colorInt == null) colorInt = presetColor
                    } else if (lower.startsWith("@")) {
                        if (customDurationMs == null) {
                            parseDurationMs(lower)?.let { customDurationMs = it }
                        }
                    } else if (lower.startsWith("#")) {
                        if (colorInt == null) {
                            parseHexColor(lower)?.let { colorInt = it }
                        }
                    }
                }
            }
        }

        return ParsedCommentCommands(
            position = position ?: CommentPosition.NAKA,
            size = size ?: CommentSize.MEDIUM,
            colorInt = colorInt ?: 0xFFFFFFFF.toInt(),
            font = font ?: CommentFont.DEFONT,
            isTranslucent = isTranslucent,
            is184 = is184,
            isFull = isFull,
            isEnder = isEnder,
            isInvisible = isInvisible,
            customDurationMs = customDurationMs
        )
    }

    /**
     * `@秒数` コマンドをミリ秒へ変換する（有限な正の数値のみ有効、100ms〜60000ms へクランプ）
     */
    private fun parseDurationMs(command: String): Long? {
        val secondsText = command.removePrefix("@")
        if (secondsText.isEmpty()) return null
        val seconds = secondsText.toDoubleOrNull() ?: return null
        if (!seconds.isFinite() || seconds <= 0.0) return null
        val rawMs = seconds * MS_PER_SECOND
        if (!rawMs.isFinite()) return MAX_CUSTOM_DURATION_MS
        return kotlin.math.round(rawMs)
            .toLong()
            .coerceIn(MIN_CUSTOM_DURATION_MS, MAX_CUSTOM_DURATION_MS)
    }

    /**
     * "#RRGGBB", "#RGB", または "#AARRGGBB" 形式のカラーコードを ARGB Int に変換する。
     * 不正な形式・符号付き HEX は null を返す。
     */
    private fun parseHexColor(hex: String): Int? {
        val clean = hex.removePrefix("#")
        if (clean.isEmpty() || !clean.all { it in '0'..'9' || it in 'a'..'f' }) return null
        return when (clean.length) {
            3 -> {
                // #RGB -> #RRGGBB (不透明)
                val r = clean[0].toString().repeat(2).toInt(16)
                val g = clean[1].toString().repeat(2).toInt(16)
                val b = clean[2].toString().repeat(2).toInt(16)
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            6 -> {
                // #RRGGBB (不透明)
                val rgb = clean.toInt(16)
                (0xFF shl 24) or rgb
            }
            8 -> {
                // #AARRGGBB
                clean.toLong(16).toInt()
            }
            else -> null
        }
    }
}
