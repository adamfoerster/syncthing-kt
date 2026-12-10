package com.adamfoerster.meshsync.desktop.update

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.adamfoerster.meshsync.desktop.HostOs
import kotlin.test.Test

class UpdateCheckerTest {
    private val file = """
        android=1.20.0
        windows=1.21.0
        macos=1.15.1
    """.trimIndent()

    private fun checker(text: String?, os: HostOs, current: String) = UpdateChecker({ text }, os, current)

    @Test
    fun `parses one version per platform`() {
        assertThat(UpdateChecker.parse("# comment\n\nandroid=1.20.0\r\n Windows = 1.21.0 \nbroken\nmacos=\n"))
            .isEqualTo(mapOf("android" to "1.20.0", "windows" to "1.21.0"))
    }

    @Test
    fun `reports the newer version for this OS`() {
        assertThat(checker(file, HostOs.Windows, "1.20.0").check()).isEqualTo("1.21.0")
    }

    @Test
    fun `each OS reads its own line`() {
        // macOS is still on 1.15.1 in the file: a 1.20.0 Mac build is not told to "update" to it.
        assertThat(checker(file, HostOs.MacOs, "1.20.0").check()).isNull()
        assertThat(checker(file, HostOs.MacOs, "1.15.0").check()).isEqualTo("1.15.1")
    }

    @Test
    fun `same or older published version is not an update`() {
        assertThat(checker(file, HostOs.Windows, "1.21.0").check()).isNull()
        assertThat(checker(file, HostOs.Windows, "1.22.0").check()).isNull()
    }

    @Test
    fun `compares numerically, not as text`() {
        assertThat(UpdateChecker.newerVersion("windows=1.10.0", HostOs.Windows, "1.9.3")).isEqualTo("1.10.0")
        assertThat(UpdateChecker.newerVersion("windows=1.9.3", HostOs.Windows, "1.10.0")).isNull()
        assertThat(UpdateChecker.newerVersion("windows=2", HostOs.Windows, "1.99.99")).isEqualTo("2")
    }

    @Test
    fun `nothing to report when the answer is missing or unusable`() {
        assertThat(checker(null, HostOs.Windows, "1.20.0").check()).isNull()
        assertThat(checker("android=9.0.0", HostOs.Windows, "1.20.0").check()).isNull()
        assertThat(checker("windows=latest", HostOs.Windows, "1.20.0").check()).isNull()
        assertThat(checker("<html>404</html>", HostOs.Windows, "1.20.0").check()).isNull()
        assertThat(checker(file, HostOs.Other, "1.0.0").check()).isNull()
    }

    @Test
    fun `development runs without a version never check`() {
        var fetched = false
        val checker = UpdateChecker({ fetched = true; file }, HostOs.Windows, "")
        assertThat(checker.check()).isNull()
        assertThat(fetched).isEqualTo(false)
    }

    @Test
    fun `version parts ignore prefix and suffix`() {
        assertThat(UpdateChecker.versionParts("v1.2.3-beta+5")).isEqualTo(listOf(1, 2, 3))
        assertThat(UpdateChecker.versionParts("1.2")).isEqualTo(listOf(1, 2, 0))
        assertThat(UpdateChecker.versionParts("1.2.3.4")).isNull()
        assertThat(UpdateChecker.versionParts("")).isNull()
    }
}
