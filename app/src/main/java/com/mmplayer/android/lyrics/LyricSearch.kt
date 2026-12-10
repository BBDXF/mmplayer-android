package com.mmplayer.android.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Host-driven lyric lookup: for each keyword, query every ranked lyrics plugin in parallel, score all candidates
 * together with [LyricMatcher], then fetch lyrics best-first (falling back to the next candidate if one has none).
 */
object LyricSearch {
    /** How many accepted candidates to try fetching before giving up (instrumentals / taken-down lyrics). */
    const val MAX_FETCH = 3

    data class Outcome(val text: String?, val lines: List<LrcLine>, val chosen: ScoredCandidate?, val failed: Boolean)

    suspend fun find(
        target: LyricTarget,
        pluginIds: List<String>,
        search: suspend (pluginId: String, keyword: String) -> List<LyricCandidate>,
        fetch: suspend (LyricCandidate) -> String?,
    ): Outcome = coroutineScope {
        var failed = false
        for (keyword in LyricMatcher.keywords(target)) {
            val results = pluginIds.map { id ->
                async {
                    try { Result.success(search(id, keyword)) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Result.failure(e) }
                }
            }.awaitAll()
            if (results.any { it.isFailure }) failed = true
            val accepted = LyricMatcher.accepted(LyricMatcher.rank(target, results.flatMap { it.getOrDefault(emptyList()) }, pluginIds))
            if (accepted.isEmpty()) continue
            for (choice in accepted.take(MAX_FETCH)) {
                try {
                    val text = fetch(choice.candidate) ?: continue
                    val lines = LrcParser.parse(text)
                    if (lines.isNotEmpty()) return@coroutineScope Outcome(text, lines, choice, failed)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
            }
            // The right song was found but has no usable lyrics; other keywords would only find the same song.
            break
        }
        Outcome(null, emptyList(), null, failed)
    }
}
