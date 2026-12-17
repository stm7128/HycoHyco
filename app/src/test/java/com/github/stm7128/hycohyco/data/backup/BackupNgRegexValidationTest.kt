package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.util.MAX_NG_REGEX_LENGTH
import com.github.stm7128.hycohyco.domain.util.compileSafeNgRegex

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupNgRegexValidationTest {
    @Test
    fun `通常の文字列と文字クラスと安全なグループを受け入れる`() {
        listOf(
            "荒らし",
            "^(?:広告|宣伝)$",
            "^[a-z0-9]{1,16}$",
            "(?i:spam)[!?]+",
            """\p{L}{2}[0-9]?""",
            """\Q(a+)+\E""",
            """[(+)*?]+""",
            """\(a\+\)\+""",
            "a".repeat(MAX_NG_REGEX_LENGTH),
        ).forEach { assertNotNull(it, compileSafeNgRegex(it)) }
    }

    @Test
    fun `不正な構文と過度な反復を含む正規表現を除外する`() {
        listOf(
            "(",
            "[abc",
            "(a+)+",
            "((a{1,3})){2}",
            "(a|b)+",
            "(a|ab)*",
            "(a?)+",
            "(?i:(a+))+",
            "(a{2,})?",
            "a+a+",
            "a{0,15}a{0,15}",
            "a{201}",
            """(a)\1""",
            """(?<a>a)\k<a>""",
            """\c[(a+)+]""",
            "(?x)a",
            "a".repeat(MAX_NG_REGEX_LENGTH + 1),
        ).forEach { assertNull(it, compileSafeNgRegex(it)) }
    }
}
