package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.Training

/**
 * Grandmasters-specific Training subclass. The standard facility buttons match this scenario's Training screen, so only the
 * Insight Fragment reading and steering is added on top of the base scoring.
 *
 * @property game The [Game] instance for interacting with the game state.
 * @property campaign The [Campaign] instance for accessing campaign state.
 */
class GrandmastersTraining(game: Game, campaign: Campaign) : Training(game, campaign)
