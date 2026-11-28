package com.alpharays.mobiledebugconsole.internal

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.alpharays.mobiledebugconsole.ui.InWindowOverlay
import java.util.WeakHashMap

/** Adds a [ComposeView] on top of every Activity's content. UI state lives in the store, so it follows across Activities. */
internal class OverlayInstaller(
    private val application: Application,
    private val store: DebugConsoleStore,
) : Application.ActivityLifecycleCallbacks {

    private class Attached(
        val content: ViewGroup,
        val view: ComposeView,
        val layoutListener: ViewTreeObserver.OnGlobalLayoutListener,
        val fallbackOwner: FallbackOwner?,
    )

    private val attached = WeakHashMap<Activity, Attached>()

    fun install() {
        application.registerActivityLifecycleCallbacks(this)
    }

    fun uninstall() {
        application.unregisterActivityLifecycleCallbacks(this)
        attached.keys.toList().forEach(::detach)
    }

    // Attach on start, not create: setContentView() in onCreate would wipe a view added earlier.
    override fun onActivityStarted(activity: Activity) = attach(activity)

    override fun onActivityResumed(activity: Activity) = attach(activity)

    override fun onActivityDestroyed(activity: Activity) = detach(activity)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    private fun attach(activity: Activity) {
        if (activity.isFinishing) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        attached[activity]?.let { existing ->
            if (existing.view.parent === content) {
                keepOnTop(existing)
                return
            }
            detach(activity)
        }

        val view = ComposeView(activity).apply {
            tag = VIEW_TAG
            isClickable = false
            isFocusable = false
        }
        val fallbackOwner = if (content.findViewTreeLifecycleOwner() == null) FallbackOwner() else null
        fallbackOwner?.let {
            view.setViewTreeLifecycleOwner(it)
            view.setViewTreeSavedStateRegistryOwner(it)
        }
        view.setContent { InWindowOverlay(store) }

        lateinit var entry: Attached
        val listener = ViewTreeObserver.OnGlobalLayoutListener { keepOnTop(entry) }
        entry = Attached(content, view, listener, fallbackOwner)
        content.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        content.viewTreeObserver.addOnGlobalLayoutListener(listener)
        attached[activity] = entry
    }

    private fun keepOnTop(entry: Attached) {
        val content = entry.content
        when {
            entry.view.parent == null -> content.addView(
                entry.view,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            content.indexOfChild(entry.view) != content.childCount - 1 -> entry.view.bringToFront()
        }
    }

    private fun detach(activity: Activity) {
        val entry = attached.remove(activity) ?: return
        if (entry.content.viewTreeObserver.isAlive) {
            entry.content.viewTreeObserver.removeOnGlobalLayoutListener(entry.layoutListener)
        }
        entry.view.disposeComposition()
        (entry.view.parent as? ViewGroup)?.removeView(entry.view)
        entry.fallbackOwner?.destroy()
    }

    /** Plain `android.app.Activity` has no view-tree owners, which ComposeView requires. */
    private class FallbackOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)

        init {
            controller.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        const val VIEW_TAG = "com.alpharays.mobiledebugconsole.overlay"
    }
}

