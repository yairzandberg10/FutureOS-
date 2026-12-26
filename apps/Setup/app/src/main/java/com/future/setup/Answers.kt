package com.future.setup

import android.content.Context
import com.future.sharednav.theme.ThemeClient

/** Where the answers of the setup go. */
interface Answers {
    fun step(): Int
    fun setStep(step: Int)
    fun name(): String
    fun setName(name: String)
    fun setLanguage(tag: String)
    /** The old phone brought its look along, so that question starts from it. */
    fun lookMoved(): Boolean
    fun setLookMoved(moved: Boolean)
    fun setDark(dark: Boolean)
    fun size(): Float
    fun setSize(size: Float)
    fun finish()
}

/** A new phone: every answer is kept, and the phone changes with it. */
class Kept(private val context: Context) : Answers {
    override fun step() = SetupState.step(context)
    override fun setStep(step: Int) = SetupState.setStep(context, step)
    override fun name() = SetupState.name(context)
    override fun setName(name: String) = SetupState.setName(context, name)
    override fun setLanguage(tag: String) { SetupState.setLanguage(tag) }
    override fun lookMoved() = SetupState.lookMoved(context)
    override fun setLookMoved(moved: Boolean) = SetupState.setLookMoved(context, moved)
    override fun setDark(dark: Boolean) { ThemeClient.setDarkMode(context, dark) }
    override fun size() = ThemeClient.getTheme(context).fontSizeMultiplier
    override fun setSize(size: Float) { ThemeClient.setFontSizeMultiplier(context, size) }
    override fun finish() = SetupState.finish(context)
}

/**
 * A phone that is already someone's: the same screens from hello to the home screen, as often as they like.
 * The answers live here and nowhere else, so nothing on the phone changes. Only a real transfer adds to it.
 */
class Tried(private val context: Context, private val onLanguage: (String) -> Unit) : Answers {
    @Volatile private var step = 0
    @Volatile private var name = ""
    @Volatile private var moved = false
    @Volatile private var size: Float? = null

    override fun step() = step
    override fun setStep(step: Int) { this.step = step }
    override fun name() = name
    override fun setName(name: String) { this.name = name }
    override fun setLanguage(tag: String) = onLanguage(tag)
    override fun lookMoved() = moved
    override fun setLookMoved(moved: Boolean) { this.moved = moved }
    override fun setDark(dark: Boolean) = Unit
    override fun size() = size ?: ThemeClient.getTheme(context).fontSizeMultiplier
    override fun setSize(size: Float) { this.size = size }
    override fun finish() = Unit
}
