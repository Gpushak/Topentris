package com.topentris.game

fun interface Randomizer {
    fun next(): Piece
}

class BagRandomizer private constructor(
    pending: List<Piece>,
    remainingExtras: List<Piece>?,
    private val nextInt: (Int) -> Int,
) : Randomizer {
    constructor(pending: List<Piece> = emptyList(), nextInt: (Int) -> Int) :
        this(pending, emptyList(), nextInt)

    private val bag = ArrayDeque(pending)
    private val extras = ArrayDeque(remainingExtras ?: Piece.playable.toMutableList().apply { shuffle() })

    override fun next(): Piece {
        if (bag.isEmpty()) refill()
        return bag.removeFirst()
    }

    fun pending(): List<Piece> = bag.toList()

    internal fun pendingExtras(): List<Piece> = extras.toList()

    private fun refill() {
        val items = Piece.playable.toMutableList()
        // One extra bag is split across the first four bags: 3, 2, 1, 1.
        val extraCount = when (extras.size) {
            7 -> 3
            4 -> 2
            2, 1 -> 1
            else -> 0
        }
        repeat(extraCount) { items.add(extras.removeFirst()) }
        items.shuffle()
        bag.addAll(items)
    }

    private fun MutableList<Piece>.shuffle() {
        for (i in lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val swapped = this[i]
            this[i] = this[j]
            this[j] = swapped
        }
    }

    companion object {
        internal fun sevenPlusX(
            pending: List<Piece> = emptyList(),
            remainingExtras: List<Piece>? = null,
            nextInt: (Int) -> Int,
        ): BagRandomizer = BagRandomizer(pending, remainingExtras, nextInt)
    }
}

/** NES-style: one reroll when the draw matches the previous piece. The second draw is kept. */
class RerollRandomizer(
    startPrevious: Piece? = null,
    private val nextInt: (Int) -> Int,
) : Randomizer {
    private var previous: Piece? = startPrevious

    fun previousPiece(): Piece? = previous

    override fun next(): Piece {
        val pieces = Piece.playable
        var pick = pieces[nextInt(pieces.size)]
        if (pick == previous) pick = pieces[nextInt(pieces.size)]
        previous = pick
        return pick
    }
}

class UniformRandomizer(private val nextInt: (Int) -> Int) : Randomizer {
    override fun next(): Piece = Piece.playable[nextInt(Piece.playable.size)]
}
