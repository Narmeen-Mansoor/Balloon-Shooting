package com.example.data

import kotlinx.coroutines.flow.Flow

class GameRepository(private val highScoreDao: HighScoreDao) {
    val topScores: Flow<List<HighScore>> = highScoreDao.getTopScores(10)

    suspend fun saveScore(score: Int, levelReached: Int, playerName: String) {
        val scoreEntry = HighScore(
            score = score,
            levelReached = levelReached,
            playerName = playerName
        )
        highScoreDao.insertHighScore(scoreEntry)
    }

    suspend fun clearScores() {
        highScoreDao.clearAllScores()
    }
}
