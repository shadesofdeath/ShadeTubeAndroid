package com.app.shadetube.core

import com.app.shadetube.BuildConfig

/**
 * The GitHub repository this build belongs to: the in-app updater, the About link and the User-Agent sent to other
 * services all come from here. Set it with the `shadetube.githubRepo` Gradle property (see app/build.gradle.kts).
 */
object AppRepo {
    /** "owner/name". */
    const val SLUG = BuildConfig.GITHUB_REPO
    const val URL = "https://github.com/$SLUG"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$SLUG/releases/latest"

    /** "ShadeTube/<version> (+https://github.com/<owner>/<name>)"; without a version: "ShadeTube (+...)". */
    fun userAgent(version: String? = BuildConfig.VERSION_NAME): String =
        if (version.isNullOrEmpty()) "ShadeTube (+$URL)" else "ShadeTube/$version (+$URL)"
}
