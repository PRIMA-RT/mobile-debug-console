package com.alpharays.mobiledebugconsole.internal

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.alpharays.mobiledebugconsole.ui.BubbleMargin
import com.alpharays.mobiledebugconsole.ui.BubbleSize
import com.alpharays.mobiledebugconsole.ui.OverlayWindowHost
import com.alpharays.mobiledebugconsole.ui.ResizeHandleHeight
import com.alpharays.mobiledebugconsole.ui.WindowSizedOverlay
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSValue
import platform.UIKit.CGRectValue
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceOrientationDidChangeNotification
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateCancelled
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIGestureRecognizerStateEnded
import platform.UIKit.UIGestureRecognizerStateFailed
import platform.UIKit.UIKeyboardFrameEndUserInfoKey
import platform.UIKit.UIKeyboardWillChangeFrameNotification
import platform.UIKit.UIKeyboardWillHideNotification
import platform.UIKit.UIPanGestureRecognizer
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UISceneDidActivateNotification
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowLevelAlert
import platform.UIKit.UIWindowLevelNormal
import platform.UIKit.UIWindowScene
import platform.UIKit.endEditing
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import platform.objc.sel_registerName

/** Only becomes key while the search field is focused, so host code reading the key window never gets the overlay. */
@OptIn(ExperimentalForeignApi::class)
internal class OverlayWindow(scene: UIWindowScene) : UIWindow(windowScene = scene) {
    var allowKey = false

    override fun canBecomeKeyWindow(): Boolean = allowKey
}

@OptIn(BetaInteropApi::class)
internal class PanTarget(private val onPan: (UIPanGestureRecognizer) -> Unit) : NSObject() {
    @ObjCAction
    fun pan(recognizer: UIPanGestureRecognizer) = onPan(recognizer)
}

// The window frame always matches the visible content (bubble or panel), so touches elsewhere reach
// the app without hit-test passthrough tricks.
@OptIn(ExperimentalForeignApi::class)
internal class OverlayWindowController(
    private val store: DebugConsoleStore,
    private val scope: CoroutineScope,
) : OverlayWindowHost {
    private enum class PanMode { NONE, BUBBLE, RESIZE }

    private var window: OverlayWindow? = null
    private var hostWindow: UIWindow? = null
    private var scene: UIWindowScene? = null
    private var uiJob: Job? = null
    private val observers = mutableListOf<NSObjectProtocol>()
    private var sceneObserver: NSObjectProtocol? = null
    private val panTarget = PanTarget(::onPan)
    private var panRecognizer: UIPanGestureRecognizer? = null
    private var panMode = PanMode.NONE
    private var panStartX = 0.0
    private var panStartY = 0.0
    private var panStartFraction = 0f
    private var lastPanEnd = 0.0
    private var keyboardTop: Double? = null
    private var attached = false
    private var generatingOrientation = false

    fun attach() {
        attached = true
        val center = NSNotificationCenter.defaultCenter
        // UIKit relayouts windows after rotation; reapplying immediately would use stale bounds.
        observers += center.addObserverForName(UIDeviceOrientationDidChangeNotification, null, NSOperationQueue.mainQueue) { _ ->
            dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 500L * NSEC_PER_MSEC.toLong()), dispatch_get_main_queue()) {
                applyFrame(animated = false)
            }
        }
        observers += center.addObserverForName(UIKeyboardWillChangeFrameNotification, null, NSOperationQueue.mainQueue) { note ->
            onKeyboardFrame(note)
        }
        observers += center.addObserverForName(UIKeyboardWillHideNotification, null, NSOperationQueue.mainQueue) { _ ->
            keyboardTop = null
            applyFrame(animated = true)
        }
        sceneObserver = center.addObserverForName(UISceneDidActivateNotification, null, NSOperationQueue.mainQueue) { note ->
            val activated = note?.`object` as? UIWindowScene
            if (window == null && activated != null) createWindow(activated)
        }
        // install() may run before UIApplicationMain (e.g. SwiftUI App.init), when UIApplication doesn't exist yet.
        dispatch_async(dispatch_get_main_queue()) {
            if (!attached) return@dispatch_async
            UIDevice.currentDevice.beginGeneratingDeviceOrientationNotifications()
            generatingOrientation = true
            if (window == null) activeScene()?.let(::createWindow)
        }
    }

    fun detach() {
        attached = false
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observers.clear()
        removeSceneObserver()
        if (generatingOrientation) UIDevice.currentDevice.endGeneratingDeviceOrientationNotifications()
        generatingOrientation = false
        uiJob?.cancel()
        uiJob = null
        releaseKey()
        window?.let { w ->
            panRecognizer?.let { w.rootViewController?.view?.removeGestureRecognizer(it) }
            w.setHidden(true)
            w.rootViewController = null
        }
        panRecognizer = null
        window = null
        hostWindow = null
        scene = null
    }

    override fun onBubbleTap() {
        // A finished pan can still deliver a tap to Compose; don't open the panel after a drag.
        if (panMode != PanMode.NONE || NSProcessInfo.processInfo.systemUptime - lastPanEnd < 0.3) return
        store.setPanelOpen(true)
    }

    override fun onSearchFocusChanged(focused: Boolean) {
        val w = window ?: return
        if (focused) {
            w.allowKey = true
            w.makeKeyWindow()
        } else {
            releaseKey()
        }
    }

    private fun removeSceneObserver() {
        sceneObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        sceneObserver = null
    }

    private fun activeScene(): UIWindowScene? = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun createWindow(target: UIWindowScene) {
        val controller = ComposeUIViewController(
            configure = {
                opaque = false
                // The host app shouldn't need CADisableMinimumFrameDurationOnPhone just for a debug overlay.
                enforceStrictPlistSanityCheck = false
                // The window itself moves above the keyboard; Compose's own lift would clip the panel header.
                onFocusBehavior = OnFocusBehavior.DoNothing
            },
        ) {
            WindowSizedOverlay(store, this)
        }
        controller.view.backgroundColor = UIColor.clearColor
        val recognizer = UIPanGestureRecognizer(panTarget, sel_registerName("pan:"))
        controller.view.addGestureRecognizer(recognizer)
        panRecognizer = recognizer

        val w = OverlayWindow(target)
        w.windowLevel = UIWindowLevelAlert + 1.0
        w.backgroundColor = UIColor.clearColor
        w.rootViewController = controller
        scene = target
        hostWindow = target.keyWindow ?: normalWindow(target)
        window = w
        removeSceneObserver()
        applyFrame(animated = false)
        // Not makeKeyAndVisible: the host window must stay key.
        w.setHidden(false)
        uiJob = scope.launch(Dispatchers.Main) {
            var wasOpen = store.ui.value.panelOpen
            store.ui.collect {
                if (!it.panelOpen && wasOpen) releaseKey()
                if (panMode == PanMode.NONE) applyFrame(animated = it.panelOpen == wasOpen)
                wasOpen = it.panelOpen
            }
        }
    }

    private fun releaseKey() {
        val w = window ?: return
        w.allowKey = false
        w.endEditing(true)
        if (w.isKeyWindow()) (hostWindow ?: scene?.let(::normalWindow))?.makeKeyWindow()
    }

    private fun normalWindow(target: UIWindowScene): UIWindow? = target.windows
        .filterIsInstance<UIWindow>()
        .firstOrNull { it !is OverlayWindow && it.windowLevel == UIWindowLevelNormal }

    private fun onPan(recognizer: UIPanGestureRecognizer) {
        val w = window ?: return
        val open = store.ui.value.panelOpen
        when (recognizer.state) {
            UIGestureRecognizerStateBegan -> {
                panMode = when {
                    !open -> PanMode.BUBBLE
                    recognizer.locationInView(w).useContents { y } <= ResizeHandleHeight.value -> PanMode.RESIZE
                    else -> PanMode.NONE
                }
                w.frame.useContents {
                    panStartX = origin.x
                    panStartY = origin.y
                }
                panStartFraction = store.ui.value.panelHeightFraction
            }
            UIGestureRecognizerStateChanged -> {
                // Translation in screen space; window-local deltas shrink because the window moves with the finger.
                val (tx, ty) = recognizer.translationInView(null).useContents { x to y }
                when (panMode) {
                    PanMode.BUBBLE -> {
                        val bounds = sceneBounds()
                        val size = BubbleSize.value.toDouble()
                        val x = (panStartX + tx).coerceIn(0.0, (bounds.width - size).coerceAtLeast(0.0))
                        val y = (panStartY + ty).coerceIn(0.0, (bounds.height - size).coerceAtLeast(0.0))
                        w.setFrame(CGRectMake(x, y, size, size))
                    }
                    PanMode.RESIZE -> {
                        val height = sceneBounds().height
                        if (height > 0.0) store.setPanelHeightFraction(panStartFraction - (ty / height).toFloat())
                        applyFrame(animated = false)
                    }
                    PanMode.NONE -> Unit
                }
            }
            UIGestureRecognizerStateEnded, UIGestureRecognizerStateCancelled, UIGestureRecognizerStateFailed -> {
                val mode = panMode
                panMode = PanMode.NONE
                if (mode == PanMode.NONE) return
                lastPanEnd = NSProcessInfo.processInfo.systemUptime
                if (mode == PanMode.BUBBLE) snapBubble(w)
            }
            else -> Unit
        }
    }

    private fun snapBubble(w: UIWindow) {
        val bounds = sceneBounds()
        val insets = hostSafeArea()
        val size = BubbleSize.value.toDouble()
        val minY = insets.top + BubbleMargin.value
        val maxY = bounds.height - insets.bottom - BubbleMargin.value - size
        w.frame.useContents {
            val onRight = origin.x + size / 2 > bounds.width / 2
            val fraction = if (maxY > minY) ((origin.y - minY) / (maxY - minY)).toFloat() else 0f
            store.setBubblePosition(onRight, fraction)
        }
        applyFrame(animated = true)
    }

    private fun onKeyboardFrame(note: NSNotification?) {
        val frame = (note?.userInfo?.get(UIKeyboardFrameEndUserInfoKey) as? NSValue)?.CGRectValue() ?: return
        val top = frame.useContents { origin.y }
        keyboardTop = if (top < sceneBounds().height) top else null
        applyFrame(animated = true)
    }

    private fun applyFrame(animated: Boolean) {
        val w = window ?: return
        val ui = store.ui.value
        // Collapsed: the pan owns the gesture. Open: Compose must keep receiving touches for scrolling.
        panRecognizer?.cancelsTouchesInView = !ui.panelOpen
        val frame = targetFrame(ui, w)
        if (animated) UIView.animateWithDuration(0.2, animations = { w.setFrame(frame) }) else w.setFrame(frame)
    }

    private fun targetFrame(ui: OverlayUiState, w: OverlayWindow): CValue<CGRect> {
        val bounds = sceneBounds()
        val insets = hostSafeArea()
        if (ui.panelOpen) {
            val panelHeight = bounds.height * ui.panelHeightFraction
            val kbTop = keyboardTop?.takeIf { w.allowKey }
            if (kbTop != null) {
                val h = minOf(panelHeight, kbTop - insets.top)
                return CGRectMake(0.0, kbTop - h, bounds.width, h)
            }
            return CGRectMake(0.0, bounds.height - panelHeight, bounds.width, panelHeight)
        }
        val size = BubbleSize.value.toDouble()
        val margin = BubbleMargin.value.toDouble()
        val minY = insets.top + margin
        val maxY = (bounds.height - insets.bottom - margin - size).coerceAtLeast(minY)
        val x = if (ui.bubbleOnRight) bounds.width - insets.right - margin - size else insets.left + margin
        return CGRectMake(x, minY + (maxY - minY) * ui.bubbleYFraction, size, size)
    }

    private data class Size(val width: Double, val height: Double)
    private data class Insets(val top: Double, val left: Double, val bottom: Double, val right: Double)

    private fun sceneBounds(): Size =
        scene?.coordinateSpace?.bounds?.useContents { Size(size.width, size.height) } ?: Size(0.0, 0.0)

    private fun hostSafeArea(): Insets {
        val host = hostWindow ?: scene?.let(::normalWindow) ?: return Insets(0.0, 0.0, 0.0, 0.0)
        return host.safeAreaInsets.useContents { Insets(top, left, bottom, right) }
    }
}
