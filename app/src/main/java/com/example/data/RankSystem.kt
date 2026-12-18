package com.example.data

import androidx.compose.runtime.Immutable

@Immutable
enum class RankTier(
  val tierNumber: Int,
  val displayName: String,
  val shortCode: String,
  val crestSubtitle: String,
) {
  BRONZE(1, "Bronze", "BRZ", "Forging Discipline"),
  SILVER(2, "Silver", "SLV", "Steady Momentum"),
  GOLD(3, "Gold", "GLD", "Iron Consistency"),
  PLATINUM(4, "Platinum", "PLT", "Relentless Focus"),
  DIAMOND(5, "Diamond", "DMD", "Unbreakable Will"),
  HEROIC(6, "Heroic", "HRC", "Master of Impulse"),
  MASTER(7, "Master", "MST", "Elite Commander"),
  GRANDMASTER(8, "Grandmaster", "GM", "Supreme Sovereign");

  companion object {
    fun fromTierNumber(tierNumber: Int): RankTier {
      return entries.firstOrNull { it.tierNumber == tierNumber }
        ?: if (tierNumber >= GRANDMASTER.tierNumber) GRANDMASTER else BRONZE
    }
  }
}

@Immutable
enum class RankDivision(
  val roman: String,
  val stepOrder: Int,
) {
  III("III", 0),
  II("II", 1),
  I("I", 2),
}

@Immutable
data class RankDivisionSpec(
  val globalIndex: Int,
  val tier: RankTier,
  val division: RankDivision,
  val floorPoints: Int,
) {
  val fullTitle: String
    get() = "${tier.displayName} ${division.roman}"
}

@Immutable
data class RankProgressInfo(
  val tier: RankTier,
  val division: RankDivision,
  val globalRankIndex: Int,
  val totalDivisionsCount: Int,
  val fullRankTitle: String,
  val nextRankTitle: String?,
  val totalXp: Int,
  val totalRankPoints: Int,
  val currentDivisionFloorPoints: Int,
  val nextDivisionThresholdPoints: Int,
  val pointsIntoCurrentDivision: Int,
  val pointsRequiredForNextDivision: Int,
  val pointsRemainingToNextRank: Int,
  val progressFraction: Float,
  val isMaxRank: Boolean,
)

@Immutable
data class XpDeltaNotice(
  val id: Long,
  val deltaXp: Int,
  val newTotalXp: Int,
  val rankTitle: String,
)

@Immutable
sealed interface RankTransitionEvent {
  val id: Long
  val previousRank: RankProgressInfo
  val newRank: RankProgressInfo
  val xpDelta: Int

  @Immutable
  data class RankUp(
    override val id: Long,
    override val previousRank: RankProgressInfo,
    override val newRank: RankProgressInfo,
    override val xpDelta: Int,
  ) : RankTransitionEvent

  @Immutable
  data class RankDown(
    override val id: Long,
    override val previousRank: RankProgressInfo,
    override val newRank: RankProgressInfo,
    override val xpDelta: Int,
  ) : RankTransitionEvent
}

object RankSystem {
  const val MIN_RANK_TIER = 1
  const val MAX_RANK_TIER = 8
  const val MAX_REWARD_RANK_TIER = 7

  val allDivisions: List<RankDivisionSpec> = buildDivisionSpecs()

  private fun buildDivisionSpecs(): List<RankDivisionSpec> {
    val stepRequirements =
      listOf(
        // Bronze: III -> II -> I -> Silver III
        50, 50, 75,
        // Silver: III -> II -> I -> Gold III
        75, 100, 100,
        // Gold: III -> II -> I -> Platinum III
        125, 150, 175,
        // Platinum: III -> II -> I -> Diamond III
        200, 225, 250,
        // Diamond: III -> II -> I -> Heroic III
        275, 300, 350,
        // Heroic: III -> II -> I -> Master III
        400, 450, 500,
        // Master: III -> II -> I -> Grandmaster III
        550, 600, 700,
        // Grandmaster: III -> II -> I (top)
        800, 1000, 0,
      )

    val specs = mutableListOf<RankDivisionSpec>()
    var runningFloor = 0
    var idx = 0
    for (tier in RankTier.entries) {
      for (division in RankDivision.entries) {
        specs +=
          RankDivisionSpec(
            globalIndex = idx,
            tier = tier,
            division = division,
            floorPoints = runningFloor,
          )
        runningFloor += stepRequirements[idx]
        idx += 1
      }
    }
    return specs
  }

  fun floorPointsForTier(tier: RankTier): Int {
    return allDivisions.first { it.tier == tier && it.division == RankDivision.III }.floorPoints
  }

  fun floorPointsForTierNumber(tierNumber: Int): Int {
    val clamped = tierNumber.coerceIn(MIN_RANK_TIER, MAX_RANK_TIER)
    return floorPointsForTier(RankTier.fromTierNumber(clamped))
  }

  fun rewardRankName(tierNumber: Int): String {
    return RankTier.fromTierNumber(tierNumber.coerceIn(MIN_RANK_TIER, MAX_RANK_TIER)).displayName
  }

  fun calculateRankTierNumberForXp(totalXp: Int): Int {
    return progressForXp(totalXp).tier.tierNumber
  }

  fun progressForXp(totalXp: Int): RankProgressInfo {
    val safePoints = totalXp.coerceAtLeast(0)
    var currentSpec = allDivisions.first()
    for (spec in allDivisions) {
      if (safePoints >= spec.floorPoints) {
        currentSpec = spec
      } else {
        break
      }
    }

    val isMax = currentSpec.globalIndex >= allDivisions.lastIndex
    if (isMax) {
      return RankProgressInfo(
        tier = currentSpec.tier,
        division = currentSpec.division,
        globalRankIndex = currentSpec.globalIndex,
        totalDivisionsCount = allDivisions.size,
        fullRankTitle = currentSpec.fullTitle,
        nextRankTitle = null,
        totalXp = safePoints,
        totalRankPoints = safePoints,
        currentDivisionFloorPoints = currentSpec.floorPoints,
        nextDivisionThresholdPoints = currentSpec.floorPoints,
        pointsIntoCurrentDivision = safePoints - currentSpec.floorPoints,
        pointsRequiredForNextDivision = 0,
        pointsRemainingToNextRank = 0,
        progressFraction = 1f,
        isMaxRank = true,
      )
    }

    val nextSpec = allDivisions[currentSpec.globalIndex + 1]
    val span = (nextSpec.floorPoints - currentSpec.floorPoints).coerceAtLeast(1)
    val intoDivision = (safePoints - currentSpec.floorPoints).coerceIn(0, span)
    val remaining = (nextSpec.floorPoints - safePoints).coerceAtLeast(0)
    val fraction = (intoDivision.toFloat() / span.toFloat()).coerceIn(0f, 1f)

    return RankProgressInfo(
      tier = currentSpec.tier,
      division = currentSpec.division,
      globalRankIndex = currentSpec.globalIndex,
      totalDivisionsCount = allDivisions.size,
      fullRankTitle = currentSpec.fullTitle,
      nextRankTitle = nextSpec.fullTitle,
      totalXp = safePoints,
      totalRankPoints = safePoints,
      currentDivisionFloorPoints = currentSpec.floorPoints,
      nextDivisionThresholdPoints = nextSpec.floorPoints,
      pointsIntoCurrentDivision = intoDivision,
      pointsRequiredForNextDivision = span,
      pointsRemainingToNextRank = remaining,
      progressFraction = fraction,
      isMaxRank = false,
    )
  }

  private data class MilestoneSeed(
    val requiredRankTier: Int,
    val title: String,
    val description: String,
    val category: String,
  )

  fun defaultMilestoneRewards(nowMillis: Long = System.currentTimeMillis()): List<RewardEntity> {
    val specs =
      listOf(
        MilestoneSeed(1, "Bronze Spark", "Begin at Bronze Rank and lock in your daily discipline", "General"),
        MilestoneSeed(2, "Guilt-Free Break", "30 minutes of music, rest, or relaxing guilt-free", "Break"),
        MilestoneSeed(3, "Favorite Snack or Drink", "Enjoy a special chai, coffee, or favorite treat", "Treat"),
        MilestoneSeed(4, "Movie / Show Time", "Watch one favorite movie or episode guilt-free", "Entertainment"),
        MilestoneSeed(5, "Hobby Power Hour", "Spend 1–2 hours on gaming, sports, or a creative hobby", "Entertainment"),
        MilestoneSeed(6, "Personal Gear Pick", "Grab a small book, accessory, or wishlist item", "Gear"),
        MilestoneSeed(7, "Master Rank Feast", "Celebrate reaching Master Rank with a favorite meal", "Treat"),
      )

    return specs.mapIndexed { index, spec ->
      RewardEntity(
        title = spec.title,
        description = spec.description,
        requiredLevel = spec.requiredRankTier,
        category = spec.category,
        isMilestone = true,
        isUnlocked = false,
        unlockedAt = null,
        customImagePath = null,
        hasBeenEdited = false,
        createdAt = nowMillis + index,
      )
    }
  }
}
