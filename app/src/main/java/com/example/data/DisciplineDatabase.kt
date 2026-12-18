package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    HabitEntity::class,
    ActivityLogEntity::class,
    DayHistoryEntity::class,
    DisciplineStatusEntity::class,
    RewardEntity::class,
    ChatSessionEntity::class,
    ChatMessageEntity::class,
  ],
  version = 10,
  exportSchema = false,
)
abstract class DisciplineDatabase : RoomDatabase() {
  abstract fun disciplineDao(): DisciplineDao

  companion object {
    @Volatile private var INSTANCE: DisciplineDatabase? = null

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE activity_logs ADD COLUMN historyDayId INTEGER")
          db.execSQL("ALTER TABLE day_history ADD COLUMN dateKey TEXT NOT NULL DEFAULT ''")
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN totalBonusXp INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN lastBonusStreakAwarded INTEGER NOT NULL DEFAULT 0"
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS chat_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL)"
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS chat_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
          )
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS chat_messages_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId INTEGER NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL, FOREIGN KEY(sessionId) REFERENCES chat_sessions(id) ON DELETE CASCADE)"
          )

          var hasLegacyMessages = false
          var minTimestamp = System.currentTimeMillis()
          var maxTimestamp = minTimestamp
          db.query("SELECT COUNT(*), MIN(timestamp), MAX(timestamp) FROM chat_messages").use { cursor ->
            if (cursor.moveToFirst()) {
              val count = cursor.getLong(0)
              if (count > 0L) {
                hasLegacyMessages = true
                minTimestamp = cursor.getLong(1)
                maxTimestamp = cursor.getLong(2)
              }
            }
          }

          if (hasLegacyMessages) {
            var sessionTitle = "Previous Coaching Chat"
            db.query("SELECT text FROM chat_messages WHERE role = 'user' ORDER BY timestamp ASC, id ASC LIMIT 1").use { cursor ->
              if (cursor.moveToFirst()) {
                val firstText = cursor.getString(0).trim().replace(Regex("\\s+"), " ")
                if (firstText.isNotEmpty()) {
                  sessionTitle =
                    if (firstText.length <= 36) firstText else firstText.take(35).trimEnd() + "…"
                }
              }
            }
            db.execSQL(
              "INSERT INTO chat_sessions (id, title, createdAt, updatedAt) VALUES (1, ?, ?, ?)",
              arrayOf<Any>(sessionTitle, minTimestamp, maxTimestamp),
            )
            db.execSQL(
              "INSERT INTO chat_messages_new (id, sessionId, role, text, timestamp) SELECT id, 1, role, text, timestamp FROM chat_messages"
            )
          }

          db.execSQL("DROP TABLE chat_messages")
          db.execSQL("ALTER TABLE chat_messages_new RENAME TO chat_messages")
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_chat_messages_sessionId ON chat_messages (sessionId)"
          )
        }
      }

    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN totalXp INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN currentLevel INTEGER NOT NULL DEFAULT 1"
          )
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN lastEvaluatedDateKey TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE discipline_status ADD COLUMN hasCompletedOnboarding INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rewards (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              title TEXT NOT NULL,
              description TEXT NOT NULL DEFAULT '',
              requiredLevel INTEGER NOT NULL,
              isMilestone INTEGER NOT NULL DEFAULT 0,
              isUnlocked INTEGER NOT NULL DEFAULT 0,
              unlockedAt INTEGER,
              createdAt INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
          )

          // Preserve existing users seamlessly without resetting or re-showing onboarding.
          var isExistingUser = false
          db.query(
            """
            SELECT (
              (SELECT COUNT(*) FROM day_history) > 0 OR
              (SELECT COUNT(*) FROM activity_logs) > 0 OR
              (SELECT COUNT(*) FROM habits) > 0 OR
              EXISTS(SELECT 1 FROM discipline_status WHERE hasSeeded = 1)
            )
            """.trimIndent()
          ).use { cursor ->
            if (cursor.moveToFirst()) {
              isExistingUser = cursor.getInt(0) == 1
            }
          }
          if (isExistingUser) {
            db.execSQL("UPDATE discipline_status SET hasCompletedOnboarding = 1")
          }
        }
      }

    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE rewards ADD COLUMN category TEXT NOT NULL DEFAULT 'General'")
          db.execSQL("ALTER TABLE rewards ADD COLUMN isCompleted INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE rewards ADD COLUMN completedAt INTEGER")
        }
      }

    val MIGRATION_7_8 =
      object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE rewards ADD COLUMN customImagePath TEXT")
          db.execSQL("ALTER TABLE rewards ADD COLUMN hasBeenEdited INTEGER NOT NULL DEFAULT 0")

          var currentLevel = LevelSystem.MIN_LEVEL
          db.query("SELECT currentLevel FROM discipline_status WHERE id = 1").use { cursor ->
            if (cursor.moveToFirst()) {
              currentLevel = cursor.getInt(0).coerceIn(LevelSystem.MIN_LEVEL, LevelSystem.MAX_LEVEL)
            }
          }

          db.execSQL("DELETE FROM rewards WHERE isMilestone = 1")
          val now = System.currentTimeMillis()
          LevelSystem.defaultMilestoneRewards(now).forEach { reward ->
            val unlocked = currentLevel >= reward.requiredLevel
            if (unlocked) {
              db.execSQL(
                "INSERT INTO rewards (title, description, requiredLevel, category, isMilestone, isUnlocked, unlockedAt, isCompleted, completedAt, customImagePath, hasBeenEdited, createdAt) VALUES (?, ?, ?, ?, 1, 1, ?, 0, NULL, NULL, 0, ?)",
                arrayOf<Any>(
                  reward.title,
                  reward.description,
                  reward.requiredLevel,
                  reward.category,
                  now,
                  reward.createdAt,
                ),
              )
            } else {
              db.execSQL(
                "INSERT INTO rewards (title, description, requiredLevel, category, isMilestone, isUnlocked, unlockedAt, isCompleted, completedAt, customImagePath, hasBeenEdited, createdAt) VALUES (?, ?, ?, ?, 1, 0, NULL, 0, NULL, NULL, 0, ?)",
                arrayOf<Any>(
                  reward.title,
                  reward.description,
                  reward.requiredLevel,
                  reward.category,
                  reward.createdAt,
                ),
              )
            }
          }
        }
      }

    val MIGRATION_8_9 =
      object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE habits ADD COLUMN lastCompletedDateKey TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL("ALTER TABLE activity_logs ADD COLUMN habitId INTEGER")

          val todayKey = DisciplineRepository.formatDateKey(System.currentTimeMillis())
          val completedTitlesToday = mutableSetOf<String>()
          db.query("SELECT habitTitle, loggedAt FROM activity_logs WHERE historyDayId IS NULL").use { cursor ->
            while (cursor.moveToNext()) {
              val title = cursor.getString(0)
              val loggedAt = cursor.getLong(1)
              if (DisciplineRepository.formatDateKey(loggedAt) == todayKey) {
                completedTitlesToday.add(title)
              }
            }
          }
          completedTitlesToday.forEach { title ->
            db.execSQL(
              "UPDATE habits SET lastCompletedDateKey = ? WHERE title = ?",
              arrayOf<Any>(todayKey, title),
            )
          }
        }
      }

    val MIGRATION_9_10 =
      object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
          var savedXp = 0
          db.query("SELECT totalXp FROM discipline_status WHERE id = 1").use { cursor ->
            if (cursor.moveToFirst()) {
              savedXp = cursor.getInt(0).coerceAtLeast(0)
            }
          }
          val rankTierNumber = RankSystem.calculateRankTierNumberForXp(savedXp)
          db.execSQL(
            "UPDATE discipline_status SET currentLevel = ? WHERE id = 1",
            arrayOf<Any>(rankTierNumber),
          )
          db.execSQL(
            "UPDATE rewards SET title = 'Bronze Spark', description = 'Begin at Bronze Rank and lock in your daily discipline' WHERE isMilestone = 1 AND requiredLevel = 1 AND hasBeenEdited = 0"
          )
          db.execSQL(
            "UPDATE rewards SET title = 'Master Rank Feast', description = 'Celebrate reaching Master Rank with a favorite meal' WHERE isMilestone = 1 AND requiredLevel = 7 AND hasBeenEdited = 0"
          )
        }
      }

    fun getInstance(context: Context): DisciplineDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                DisciplineDatabase::class.java,
                "ironwill_discipline.db",
              )
              .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
