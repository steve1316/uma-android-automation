/**
 * Defines icon components.
 *
 * These are images which are typically not clickable, however they DO have click functionality; it just isn't their primary purpose. This is why we classify them as Icons instead of Buttons.
 */

package com.steve1316.uma_android_automation.components

/**
 * Builds an icon component backed by the `components/icon/[name]` template.
 *
 * @param name Leaf filename under `components/icon/` identifying the template image.
 * @param region Screen region to constrain matching to. Defaults to the whole screen.
 * @param confidence Match-confidence override for this template. Defaults to 0.0 (use the global default).
 * @return A [ComponentInterface] wrapping the resolved template.
 */
private fun icon(name: String, region: IntArray = intArrayOf(0, 0, 0, 0), confidence: Double = 0.0): ComponentInterface =
    object : ComponentInterface {
        override val template = Template("components/icon/$name", region = region, confidence = confidence)
    }

val IconMoodGreat = icon("mood_great", Region.topHalf)
val IconMoodGood = icon("mood_good", Region.topHalf)
val IconMoodNormal = icon("mood_normal", Region.topHalf)
val IconMoodBad = icon("mood_bad", Region.topHalf)
val IconMoodAwful = icon("mood_awful", Region.topHalf)

/** The pink "!" badge the Main screen puts on an action button, such as Lessons when a purchase is affordable. */
val IconNotificationBadge = icon("notification_badge", Region.bottomHalf)
val IconTrainingHeaderSpeed = icon("training_header_speed", Region.topHalf)
val IconTrainingHeaderStamina = icon("training_header_stamina", Region.topHalf)
val IconTrainingHeaderPower = icon("training_header_power", Region.topHalf)
val IconTrainingHeaderGuts = icon("training_header_guts", Region.topHalf)
val IconTrainingHeaderWit = icon("training_header_wit", Region.topHalf)
val IconHorseshoe = icon("horseshoe")
val IconDoubleCircle = icon("double_circle")
val IconUnityCupRaceEndLogo = icon("unity_cup_race_end_logo", Region.topHalf)
val IconTazuna = icon("tazuna", Region.topHalf)
val IconGrandLiveGreatHype = icon("grandlive_great_hype", Region.topHalf)

/** Grandmasters "x2" double-fragment badge on an action's gem. It needs 0.9, since a wrong screen scores up to 0.83. */
val IconGrandmastersDouble = icon("grandmasters_x2", confidence = 0.9)
val IconRaceDayRibbon = icon("race_day_ribbon", Region.bottomHalf)
val IconRaceHistory1st = icon("race_history_1st")
val IconGoalRibbon = icon("goal_ribbon", Region.leftHalf)
val IconRaceListPredictionDoubleStar = icon("race_list_prediction_double_star", Region.rightHalf)
val IconRaceListMaidenPill = icon("race_list_maiden_pill", Region.bottomHalf)
val IconScrollListTopLeft = icon("scroll_list_top_left", Region.leftHalf)
val IconScrollListBottomRight = icon("scroll_list_bottom_right", Region.rightHalf)
val IconObtainedPill = icon("obtained_pill", Region.rightHalf)
val IconSkillTitleDoubleCircle = icon("skill_title_double_circle")
val IconSkillTitleCircle = icon("skill_title_circle")
val IconSkillTitleX = icon("skill_title_x")
val IconOneFreePerDayTooltip = icon("one_free_per_day_tooltip", Region.middle)
val IconEnergyBarLeftPart = icon("energy_bar_left_part", Region.topHalf)
val IconEnergyBarRightPart0 = icon("energy_bar_right_part_0", Region.topHalf)
val IconEnergyBarRightPart1 = icon("energy_bar_right_part_1", Region.topHalf)
val IconRaceNotEnoughFans = icon("race_not_enough_fans", Region.middle)
val IconStatBlockSpeed = icon("stat_block_speed")
val IconStatBlockStamina = icon("stat_block_stamina")
val IconStatBlockPower = icon("stat_block_power")
val IconStatBlockGuts = icon("stat_block_guts")
val IconStatBlockWit = icon("stat_block_wit")
val IconStatBlockTrainer = icon("stat_block_trainer")
val IconStatBlockGroup = icon("stat_block_group")
val IconStatSupportEtsukoOtonashi = icon("stat_support_etsuko_otonashi")
val IconStatSupportRikoKashimoto = icon("stat_support_riko_kashimoto")
val IconStatSupportYayoiAkikawa = icon("stat_support_yayoi_akikawa")
val IconStatSupportHappyMeek = icon("stat_support_happy_meek")
val IconStatSupportLightHello = icon("stat_support_light_hello")
val IconDuelGreat = icon("happy_meek_duel_great", Region.middle)
val IconDuelGood = icon("happy_meek_duel_good", Region.middle)
val IconDuelBad = icon("happy_meek_duel_bad", Region.middle)
val IconStatSkillHint = icon("stat_skill_hint", confidence = 0.9)
val IconRecreationDate = icon("recreation_date", Region.bottomHalf)
val IconRecreationDateOpen = icon("recreation_date_open", Region.middle)
val IconTrainingEventHorseshoe = icon("training_event_horseshoe", Region.leftHalf)
val IconEventTitleSpacer = icon("event_title_spacer")
val IconUnityCupSpiritExplosion = icon("unitycup_spirit_explosion", Region.topRightThird)
val IconUnityCupExtremeSpiritExplosion = icon("unitycup_extreme_spirit_explosion", Region.topRightThird)
val IconUnityCupSpiritTraining = icon("unitycup_spirit_training", Region.topRightThird)
val IconUnityCupTutorialHeader = icon("unitycup_tutorial_header", Region.topHalf)
val IconInfirmaryEventHeader = icon("infirmary_event_header", Region.topHalf)
val IconRaceAgendaEmpty = icon("race_agenda_empty", Region.topHalf)
val IconDialogScrollListTopLeft = icon("dialog_scroll_list_top_left", Region.leftHalf)
val IconDialogScrollListBottomRight = icon("dialog_scroll_list_bottom_right", Region.rightHalf)

// Career Setup
val IconCareerStartAffinityDoubleCircle = icon("career_start_affinity_double_circle", Region.topQuarter, confidence = 0.9)
val IconCareerStartAffinityCircle = icon("career_start_affinity_circle", Region.topQuarter, confidence = 0.9)
val IconCareerStartAffinityTriangle = icon("career_start_affinity_triangle", Region.topQuarter, confidence = 0.9)
val IconCareerStartAffinityNone = icon("career_start_affinity_none", Region.topQuarter, confidence = 0.9)
val IconCareerStartSupportSsr = icon("career_start_support_ssr", confidence = 0.85)

/** The 1/2 TP bottle among the event icons on Scenario Select, shown while the TP Cost Halved event runs. Its slot moves with the other events. */
val IconCareerStartTpCostHalved = icon("career_start_tp_cost_halved", Region.topHalf, confidence = 0.85)

/** Recover TP picker rows, matched by icon because the game hides depleted rows. */
val IconTpDrink = icon("tp_drink", Region.leftHalf)
val IconTpStarFruit = icon("tp_star_fruit", Region.leftHalf)
val IconTpCarats = icon("tp_carats", Region.leftHalf)

/** Support card type icons from the Borrow Card thumbnails, keyed by the type name used in settings. */
val IconCareerStartSupportTypes: Map<String, ComponentInterface> =
    listOf("Speed", "Stamina", "Power", "Guts", "Wit", "Friend", "Group").associateWith { icon("career_start_support_type_${it.lowercase()}", confidence = 0.85) }
