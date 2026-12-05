package com.finderx.app.data.tools

import java.util.Locale

data class FuzzyMatch(
    val score: Int,
    val matchedIndices: List<Int>
)

/**
 * Pure Kotlin fuzzy subsequence matcher with bonuses for prefix matches, word boundaries,
 * consecutive character streaks, and exact case matches. Contains zero Android framework
 * references so it runs directly on the JVM.
 */
object FuzzyMatcher {

    private const val BASE_CHAR_SCORE = 10
    private const val PREFIX_BONUS = 28
    private const val WORD_BOUNDARY_BONUS = 20
    private const val CONSECUTIVE_BASE_BONUS = 16
    private const val CONSECUTIVE_STREAK_STEP = 4
    private const val MAX_STREAK_STEP_COUNT = 6
    private const val EXACT_CASE_BONUS = 6
    private const val GAP_PENALTY_PER_CHAR = 1
    private const val MAX_GAP_PENALTY = 12
    private const val DP_MAX_QUERY_LEN = 48
    private const val DP_MAX_TARGET_LEN = 256

    fun match(query: String, target: String): FuzzyMatch? {
        val q = query.trim()
        if (q.isEmpty()) return FuzzyMatch(score = 0, matchedIndices = emptyList())
        if (target.isEmpty() || q.length > target.length) return null

        val qLower = q.lowercase(Locale.ROOT)
        val tLower = target.lowercase(Locale.ROOT)

        // Quick subsequence feasibility check before scoring
        if (!isSubsequence(qLower, tLower)) return null

        return if (q.length <= DP_MAX_QUERY_LEN && target.length <= DP_MAX_TARGET_LEN) {
            matchOptimal(q, qLower, target, tLower)
        } else {
            matchGreedy(q, qLower, target, tLower)
        }
    }

    private fun isSubsequence(qLower: String, tLower: String): Boolean {
        var qi = 0
        var ti = 0
        while (qi < qLower.length && ti < tLower.length) {
            if (qLower[qi] == tLower[ti]) qi++
            ti++
        }
        return qi == qLower.length
    }

    private fun isWordBoundary(target: String, index: Int): Boolean {
        if (index == 0) return true
        val prev = target[index - 1]
        val curr = target[index]
        if (prev == ' ' || prev == '/' || prev == '\\' || prev == '_' || prev == '-' || prev == '.') {
            return true
        }
        if (prev.isLowerCase() && curr.isUpperCase()) {
            return true
        }
        if (!prev.isDigit() && curr.isDigit()) {
            return true
        }
        return false
    }

    private fun charMatchBonus(qChar: Char, target: String, tIndex: Int): Int {
        var bonus = BASE_CHAR_SCORE
        if (tIndex == 0) {
            bonus += PREFIX_BONUS
        } else if (isWordBoundary(target, tIndex)) {
            bonus += WORD_BOUNDARY_BONUS
        }
        if (qChar.isLetter() && qChar == target[tIndex]) {
            bonus += EXACT_CASE_BONUS
        }
        return bonus
    }

    private fun transitionScore(prevIndex: Int, currIndex: Int, prevStreak: Int): Pair<Int, Int> {
        return if (currIndex == prevIndex + 1) {
            val nextStreak = prevStreak + 1
            val streakBonus = CONSECUTIVE_BASE_BONUS +
                (nextStreak.coerceAtMost(MAX_STREAK_STEP_COUNT) * CONSECUTIVE_STREAK_STEP)
            streakBonus to nextStreak
        } else {
            val gap = (currIndex - prevIndex - 1).coerceAtLeast(0)
            val penalty = (gap * GAP_PENALTY_PER_CHAR).coerceAtMost(MAX_GAP_PENALTY)
            -penalty to 0
        }
    }

    private fun lengthAdjustment(queryLen: Int, targetLen: Int): Int {
        val extra = (targetLen - queryLen).coerceAtLeast(0)
        return -(extra.coerceAtMost(60) / 3)
    }

    private fun matchOptimal(
        q: String,
        qLower: String,
        target: String,
        tLower: String
    ): FuzzyMatch? {
        val m = q.length
        val n = target.length
        val negInf = Int.MIN_VALUE / 4

        val dpScore = Array(m) { IntArray(n) { negInf } }
        val dpStreak = Array(m) { IntArray(n) { 0 } }
        val parent = Array(m) { IntArray(n) { -1 } }

        // First character row
        for (j in 0 until n) {
            if (qLower[0] == tLower[j]) {
                val leadPenalty = (j * GAP_PENALTY_PER_CHAR).coerceAtMost(MAX_GAP_PENALTY)
                dpScore[0][j] = charMatchBonus(q[0], target, j) - leadPenalty
                dpStreak[0][j] = 1
            }
        }

        // Subsequent characters
        for (i in 1 until m) {
            val qChar = q[i]
            val qCharLower = qLower[i]
            for (j in i until n) {
                if (qCharLower != tLower[j]) continue
                val base = charMatchBonus(qChar, target, j)
                var best = negInf
                var bestPrev = -1
                var bestStreak = 1

                for (p in (i - 1) until j) {
                    val prevVal = dpScore[i - 1][p]
                    if (prevVal <= negInf / 2) continue
                    val (delta, nextStreak) = transitionScore(p, j, dpStreak[i - 1][p])
                    val candidate = prevVal + base + delta
                    if (candidate > best) {
                        best = candidate
                        bestPrev = p
                        bestStreak = if (j == p + 1) nextStreak else 1
                    }
                }

                if (bestPrev != -1) {
                    dpScore[i][j] = best
                    dpStreak[i][j] = bestStreak
                    parent[i][j] = bestPrev
                }
            }
        }

        var bestEnd = -1
        var bestTotal = negInf
        for (j in (m - 1) until n) {
            if (dpScore[m - 1][j] > bestTotal) {
                bestTotal = dpScore[m - 1][j]
                bestEnd = j
            }
        }
        if (bestEnd == -1) return null

        val indices = IntArray(m)
        var curr = bestEnd
        for (i in (m - 1) downTo 0) {
            indices[i] = curr
            curr = parent[i][curr]
        }

        val finalScore = bestTotal + lengthAdjustment(m, n)
        return FuzzyMatch(score = finalScore, matchedIndices = indices.toList())
    }

    private fun matchGreedy(
        q: String,
        qLower: String,
        target: String,
        tLower: String
    ): FuzzyMatch? {
        val indices = ArrayList<Int>(q.length)
        var score = 0
        var streak = 0
        var prev = -1
        var ti = 0

        for (qi in q.indices) {
            val needed = qLower[qi]
            var found = -1
            while (ti < target.length) {
                if (tLower[ti] == needed) {
                    found = ti
                    ti++
                    break
                }
                ti++
            }
            if (found == -1) return null

            score += charMatchBonus(q[qi], target, found)
            if (prev >= 0) {
                val (delta, nextStreak) = transitionScore(prev, found, streak)
                score += delta
                streak = if (found == prev + 1) nextStreak else 1
            } else {
                val leadPenalty = (found * GAP_PENALTY_PER_CHAR).coerceAtMost(MAX_GAP_PENALTY)
                score -= leadPenalty
                streak = 1
            }
            prev = found
            indices.add(found)
        }

        return FuzzyMatch(
            score = score + lengthAdjustment(q.length, target.length),
            matchedIndices = indices
        )
    }
}
