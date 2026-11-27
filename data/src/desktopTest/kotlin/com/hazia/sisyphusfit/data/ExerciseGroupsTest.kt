package com.hazia.sisyphusfit.data

import com.hazia.sisyphusfit.core.Module
import kotlin.test.Test
import kotlin.test.assertEquals

/** SPEC:R99: More groups exercises by module in Start's order, then Other, then Archived; latest used first. */
class ExerciseGroupsTest {
    private fun ex(name: String, vararg modules: Module, used: Long? = null, archived: Boolean = false) =
        ListedExercise(Exercise(name, name, ExerciseKind.DYNAMIC, false, false, modules.toSet(), archived = archived), used)

    private fun List<ExerciseGroup>.shape() = map { g -> g.key to g.exercises.map { it.exercise.name } }

    @Test fun groupsFollowStartsOrder() {
        val got = moreGroups(listOf(ex("Run", Module.STAMINA), ex("Squat", Module.STRENGTH), ex("Walk", Module.DAILY_MOVEMENT)))
        assertEquals(
            listOf(GroupKey.Of(Module.DAILY_MOVEMENT), GroupKey.Of(Module.STRENGTH), GroupKey.Of(Module.STAMINA)),
            got.map { it.key },
        )
    }

    // Provisional (plan Question 3): listed under each module it carries.
    @Test fun anExerciseWithTwoModulesIsInBoth() {
        val got = moreGroups(listOf(ex("Turkish get-up", Module.STRENGTH, Module.MOBILITY_BALANCE)))
        assertEquals(
            listOf(GroupKey.Of(Module.STRENGTH) to listOf("Turkish get-up"), GroupKey.Of(Module.MOBILITY_BALANCE) to listOf("Turkish get-up")),
            got.shape(),
        )
    }

    @Test fun noModuleGoesToOther() {
        assertEquals(listOf(GroupKey.Other to listOf("Farmer carry")), moreGroups(listOf(ex("Farmer carry"))).shape())
    }

    @Test fun archivedGoLastWhateverTheirModules() {
        val got = moreGroups(listOf(ex("Dip", Module.STRENGTH, archived = true), ex("Carry"), ex("Squat", Module.STRENGTH)))
        assertEquals(
            listOf(GroupKey.Of(Module.STRENGTH) to listOf("Squat"), GroupKey.Other to listOf("Carry"), GroupKey.Archived to listOf("Dip")),
            got.shape(),
        )
    }

    // SPEC:R99, SPEC:R100: latest used first; never used after, A-Z with case ignored.
    @Test fun latestUsedFirstThenNeverUsedAToZ() {
        val got = moreGroups(
            listOf(
                ex("Lunge", Module.STRENGTH),
                ex("Bench", Module.STRENGTH, used = 12),
                ex("calf raise", Module.STRENGTH),
                ex("Squat", Module.STRENGTH, used = 20),
            ),
        )
        assertEquals(listOf("Squat", "Bench", "calf raise", "Lunge"), got.single().exercises.map { it.exercise.name })
    }

    @Test fun emptyGroupsAreLeftOut() {
        assertEquals(emptyList(), moreGroups(emptyList()))
        assertEquals(listOf(GroupKey.Archived), moreGroups(listOf(ex("Dip", archived = true))).map { it.key })
    }
}
