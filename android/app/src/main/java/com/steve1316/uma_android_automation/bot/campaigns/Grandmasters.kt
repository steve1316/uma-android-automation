package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonGrandmastersRecreation
import com.steve1316.uma_android_automation.components.ButtonRaceDayMini
import com.steve1316.uma_android_automation.components.ButtonRaces
import com.steve1316.uma_android_automation.components.ButtonRacesMini
import com.steve1316.uma_android_automation.components.ComponentInterface

/**
 * Handles the Grandmasters (Legacies Immortal) scenario: Insight Fragments, the Insight Tree and its Divine Wisdom, the three
 * year-end races, and the five-turn final phase that ends in the Grandmasters race.
 *
 * @property game The [Game] instance for interacting with the game state.
 */
class Grandmasters(game: Game) : Campaign(game) {
    override val training: GrandmastersTraining = GrandmastersTraining(game, this)

    // The bottom row has four buttons (the Insight Tree is added), so Recreation and Races render smaller than the standard templates.
    override val recreationButton: ComponentInterface = ButtonGrandmastersRecreation

    // Summer camp merges Rest and Recreation into one button, which leaves room for the full-size Races button.
    override val racesButton: ComponentInterface
        get() = if (date.isSummer()) ButtonRaces else ButtonRacesMini

    // The race-day bottom row is Skills / Race / Tree, so the Race button is smaller than the standard race-day template.
    override val raceDayButton: ComponentInterface = ButtonRaceDayMini

    // There is no URA Finale. Turns 73-77 are ordinary training turns and turn 78 is the Grandmasters race.
    override val hasUraFinale: Boolean = false

    // The SWBC is the turn-72 career race, so Stop Before Finals waits until it is played.
    override val finalsStopDay: Int = 73

    override val preFinalsDay: Int = 78

    override val lastTrainingTurn: Int = 77

    override val finalPhaseTurns: Int = 6

    override val finalPhaseLabel: String = "Final"
}
