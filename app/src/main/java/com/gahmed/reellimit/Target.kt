package com.gahmed.reellimit

/** The apps Reel Limit watches. */
enum class Target(val label: String, val packages: List<String>) {
    INSTAGRAM("Instagram", listOf("com.instagram.android")),
    TIKTOK("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"));

    companion object {
        val allPackages: List<String> get() = entries.flatMap { it.packages }

        fun of(packageName: String?): Target? = entries.firstOrNull { packageName in it.packages }
    }
}
