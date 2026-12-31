package io.github.sg303.lifehub.core

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** The app's strings for code that only needs text, so it can be tested without a device. */
interface Texts {
    fun text(@StringRes id: Int, vararg args: Any): String

    /** The plural form for [count], with [count] filled in. */
    fun quantity(@PluralsRes id: Int, count: Int): String
}

/** Strings in the language Android currently uses for this app. */
fun Context.texts(): Texts = object : Texts {
    override fun text(id: Int, vararg args: Any): String = if (args.isEmpty()) getString(id) else getString(id, *args)

    override fun quantity(id: Int, count: Int): String = resources.getQuantityString(id, count, count)
}
