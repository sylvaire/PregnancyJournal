package cn.yunji.journal

import cn.yunji.journal.core.network.GitHubUpdates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubUpdatesTest {
    private val file = "PregnancyJournal-v0.30.0-app-release.apk"
    private val download = "${GitHubUpdates.releasesPage}/download/v0.30.0/$file"

    @Test fun offersOnlyNewerStableRelease() {
        assertEquals(GitHubUpdates.Update("0.30.0", download), check("0.9.0"))
        assertNull(check("0.30.0"))
        assertNull(check("1.0.0"))
        assertNull(check("0.29.0", prerelease = true))
    }

    @Test fun missingOrUnexpectedAssetHasNoDownload() {
        assertEquals(GitHubUpdates.Update("0.30.0", null), check("0.29.0", assets = "[]"))
        assertNull(check("0.29.0", assets = asset(url = "https://example.com/$file"))?.downloadUrl)
        assertNull(check("0.29.0", assets = asset(name = file.replace(".apk", "-unsigned.apk")))?.downloadUrl)
    }

    private fun check(current: String, assets: String = asset(), prerelease: Boolean = false) =
        GitHubUpdates.parseRelease(
            """{"tag_name":"v0.30.0","prerelease":$prerelease,"assets":$assets}""",
            current,
        )

    private fun asset(url: String = download, name: String = file): String =
        """[{"name":"$name","state":"uploaded","size":123,"browser_download_url":"$url"}]"""
}
