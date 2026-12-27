package tachiyomi.data.release

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
) : ReleaseService {

    /**
     * Torii: the version comes from where GitHub's "latest release" page leads. Its API takes only 60 calls an hour for
     * each internet address, shared by everyone behind the same operator, and then answers 403.
     */
    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val page = "https://github.com/${arguments.repository}/releases"
        val releaseLink = withContext(Dispatchers.IO) {
            networkService.client
                .newCall(Request.Builder().url("$page/latest").head().build())
                .awaitSuccess()
                .use { it.request.url.toString() }
        }
        // Without a release published, the page doesn't lead to a version
        if ("/releases/tag/" !in releaseLink) return null
        val version = releaseLink.substringAfter("/releases/tag/")

        // Everything that changed since the version on this device, not only the newest release
        val sinceInstalled = runCatching { novidades(arguments, version) }.getOrNull()

        return Release(
            version = version,
            info = sinceInstalled.orEmpty(),
            releaseLink = releaseLink,
            downloadLink = "$page/download/$version/Torii.apk",
        )
    }

    private fun versionParts(v: String) = v.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }

    private fun newer(a: String, b: String): Boolean {
        val x = versionParts(a)
        val y = versionParts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** The sections of NOVIDADES.md newer than the installed version, up to [latest]. */
    private suspend fun novidades(arguments: GetApplicationRelease.Arguments, latest: String): String? {
        val text = withContext(Dispatchers.IO) {
            networkService.client
                .newCall(GET("https://raw.githubusercontent.com/${arguments.repository}/$latest/NOVIDADES.md"))
                .awaitSuccess()
                .body.string()
        }
        val sections = text.split(Regex("(?m)^## ")).drop(1).mapNotNull { block ->
            val version = block.lineSequence().first().trim()
            val body = block.substringAfter('\n').trim()
            if (newer(version, arguments.versionName) && !newer(version, latest) && body.isNotBlank()) {
                "**Versão $version**\n\n$body"
            } else {
                null
            }
        }
        return sections.takeIf { it.isNotEmpty() }?.joinToString("\n\n")
    }
}
