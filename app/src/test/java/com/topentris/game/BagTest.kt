package com.topentris.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class BagTest {
    @Test
    fun sevenBagDealsEachPieceOncePerBag() {
        val first = Random(1)
        val second = Random(1)
        val bags = BagRandomizer { first.nextInt(it) }
        val again = BagRandomizer { second.nextInt(it) }
        val dealt = List(14) { bags.next() }
        assertEquals(dealt, List(14) { again.next() })
        assertEquals(Piece.playable.toSet(), dealt.take(7).toSet())
        assertEquals(Piece.playable.toSet(), dealt.drop(7).take(7).toSet())
    }

    @Test
    fun sevenPlusXDealsOneOfEachExtraAcrossTheFirstFourBags() {
        val random = Random(1)
        val randomizer = BagRandomizer.sevenPlusX { random.nextInt(it) }
        val sizes = listOf(10, 9, 8, 8, 7, 7)
        val bags = sizes.map { size -> List(size) { randomizer.next() } }
        val playable = Piece.playable.toSet()

        for (bag in bags) assertEquals(playable, bag.toSet())
        assertEquals(Piece.playable.associateWith { 5 }, bags.take(4).flatten().groupingBy { it }.eachCount())
    }

    @Test
    fun rerollDrawsAgainWhenThePieceRepeats() {
        val rolls = ArrayDeque(listOf(0, 0, 2))
        val randomizer = RerollRandomizer { rolls.removeFirst() }
        assertEquals(Piece.I, randomizer.next())
        assertEquals(Piece.T, randomizer.next())
    }
}
