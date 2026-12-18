package com.rcmiku.music.update

import android.content.Context
import android.content.pm.ApplicationInfo
import com.pavi2410.appupdater.GitHubUpdateSource
import com.pavi2410.appupdater.ReleaseInfo
import com.pavi2410.appupdater.UpdateSource
import com.pavi2410.appupdater.VersionComparator

private const val OWNER = "xu-bu"
private const val REPO = "JetMelo"
private const val TAG_PREFIX = "build-"

/** The app's GitHub repository, also opened by the "source code" setting. */
const val REPO_URL = "https://github.com/$OWNER/$REPO"

/**
 * Releases are tagged "build-N" (N = CI run number), which the library's version comparison cannot
 * read. Map the tag to "1.0.N", the same format as the app's versionName (see app/build.gradle.kts).
 */
private class BuildTagSource(private val delegate: UpdateSource) : UpdateSource {
    override suspend fun fetchReleases(): List<ReleaseInfo> =
        delegate.fetchReleases().mapNotNull { release ->
            val number = release.tagName.removePrefix(TAG_PREFIX).toIntOrNull()
                ?: return@mapNotNull null
            release.copy(version = "1.0.$number")
        }
}

/**
 * The newest GitHub release that is newer than this build, or null when there is none or the
 * check fails. The app does not download it: the update dialog opens the release page instead.
 */
suspend fun findNewerRelease(context: Context): ReleaseInfo? {
    val currentVersion = context.packageManager
        .getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    val github = GitHubUpdateSource(owner = OWNER, repo = REPO)
    return try {
        runCatching { BuildTagSource(github).fetchReleases() }.getOrNull()
            ?.filter { VersionComparator.compare(it.version, currentVersion) > 0 }
            ?.maxWithOrNull { a, b -> VersionComparator.compare(a.version, b.version) }
    } finally {
        github.close()
    }
}

/** GitHub page of one release, where its APK can be downloaded. */
fun ReleaseInfo.pageUrl(): String = "$REPO_URL/releases/tag/$tagName"

/** Local debug builds carry build number 0, so they would always report an update. */
fun Context.isDebuggableBuild(): Boolean =
    applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
