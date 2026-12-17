package pro.devapp.walkietalkiek.protocol

/**
 * The built-in avatars are drawn by the app; phones only exchange the number (see PROFILE).
 * A phone that has not chosen one gets a stable one from its identity key, so everybody
 * already looks different and both sides agree without any setup.
 */
object Avatars {
    const val COUNT = 13

    /**
     * The avatars a phone can be given by default. Later ones are choose-only, so adding avatars never
     * changes how existing contacts look to phones that have not picked one.
     */
    const val DEFAULT_POOL = 12

    fun isValid(id: Int) = id in 0 until COUNT

    /** Deterministic default for the identity key given as hex. */
    fun forKey(keyHex: String): Int = (keyHex.take(8).toLongOrNull(16) ?: 0L).mod(DEFAULT_POOL.toLong()).toInt()
}
