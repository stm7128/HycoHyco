package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.data.repository.loadSanitizedLocalCommentsFile
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackData
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * オフライン保存コメント読込・再生時のアカウント所有情報除去回帰テスト
 */
class OfflineCommentOwnershipTest {

    @Test
    fun `保存済みcomments_json読込時に旧アカウントのisMyPostとnicoruIdが除去される`() {
        val tempFile = File.createTempFile("offline_comments_", ".json")
        try {
            tempFile.writeText(
                """
                {
                  "meta": { "status": 200 },
                  "data": {
                    "threads": [
                      {
                        "id": "t1",
                        "fork": "main",
                        "commentCount": 1,
                        "comments": [
                          {
                            "id": "c_saved",
                            "no": 12,
                            "vposMs": 1500,
                            "body": "旧アカウント自コメ",
                            "commands": ["184"],
                            "userId": "userA",
                            "isPremium": true,
                            "score": 0,
                            "postedAt": "2026-12-01T00:00:00+09:00",
                            "nicoruCount": 3,
                            "nicoruId": "nic_a",
                            "isMyPost": true
                          }
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent(),
            )
            val comments = loadSanitizedLocalCommentsFile(tempFile.absolutePath)
            assertEquals(1, comments.size)
            val loaded = comments.single()
            assertEquals("c_saved", loaded.id)
            assertFalse(loaded.isMyComment)
            assertNull(loaded.nicoruId)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `オフライン弾幕生成時にも所有情報付きコメントがsanitizeされる`() = runBlocking {
        val offline = OfflinePlaybackData(
            videoId = "sm9",
            title = "テスト",
            durationMs = 60_000L,
            ownerName = "投稿者",
            videoFilePath = null,
            audioFilePath = null,
            masterPlaylistPath = null,
            comments = listOf(
                CommentItem(
                    id = "c1",
                    no = 1L,
                    vposMs = 500L,
                    body = "自コメ残存",
                    fork = CommentFork.MAIN,
                    isMyComment = true,
                    nicoruId = "nic_b",
                )
            ),
            isAudioOnly = false,
        )

        val renderItems = PlayerOfflinePlaybackHelper.buildOfflineDanmaku(offline, CommentNgConfig())
        assertEquals(1, renderItems.size)
        assertFalse(renderItems.single().comment.isMyComment)
        assertNull(renderItems.single().comment.nicoruId)
    }
}
