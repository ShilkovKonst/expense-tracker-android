package com.spendobserver.domain.text

/*
 * Limits on stored text, the same in the input fields and in an imported file.
 * Android reads a table row through a window of about 2 MB and crashes on a longer
 * one, so a single huge text would make its tracker, or the tracker list,
 * impossible to open. These stay far below that, and above anything really typed.
 */

/** The longest name of a tracker or a tag, in chars. */
const val MAX_NAME_LENGTH = 100

/** The longest description of a record, in chars. */
const val MAX_DESCRIPTION_LENGTH = 2_000

/** The first [maxLength] chars, one less where that would cut an emoji (a surrogate pair) in half. */
fun String.takeWholeChars(maxLength: Int): String {
    val cut = take(maxLength)
    return if (cut.length < length && cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
}

/**
 * What a field limited to [maxLength] holds after an edit from [old] to [new]. An
 * insertion into a full field changes nothing, rather than pushing the end of the
 * text out; a paste into a field with room left is cut to fit. A text that was over
 * the limit already (stored by an older version) can still be shortened.
 */
fun limitedEdit(old: String, new: String, maxLength: Int): String = when {
    new.length <= maxLength || new.length < old.length -> new
    old.length >= maxLength -> old
    else -> new.takeWholeChars(maxLength)
}
