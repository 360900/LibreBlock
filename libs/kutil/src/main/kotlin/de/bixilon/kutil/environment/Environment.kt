package de.bixilon.kutil.environment

object Environment {

    fun isInCI(): Boolean {
        val env = System.getenv("GITHUB_ACTIONS") ?: System.getenv("GITLAB_CI") ?: System.getenv("TRAVIS") ?: System.getenv("CIRCLECI") ?: System.getenv("CI")
        return env != null
    }
}
