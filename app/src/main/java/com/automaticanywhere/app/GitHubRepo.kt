package com.automaticanywhere.app

data class GitHubRepo(
    val name: String,
    val htmlUrl: String,
    val description: String?,
    val updatedAt: String?,
    val language: String? = null,
    val stargazersCount: Int = 0
)
