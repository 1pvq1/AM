package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import com.example.androidmaiden.domain.usbtransfer.*

/** Identifies either the pane's open folder or a folder visible inside that pane. */
internal data class UsbDropTarget(val side: UsbSide, val folderId: String? = null)

/** Tracks pointer coordinates and targets for a drag confined to the transfer window. */
internal class UsbPaneDrag {
    private val targets = mutableMapOf<UsbDropTarget, LayoutCoordinates>()
    private var pointer: Offset? = null
    var copy by mutableStateOf<UsbDragCopy?>(null)
        private set
    var hover by mutableStateOf<UsbDropTarget?>(null)
        private set

    /** Registers the current layout coordinates of a visible drop target. */
    fun place(target: UsbDropTarget, coordinates: LayoutCoordinates) {
        targets[target] = coordinates
    }

    /** Removes an offscreen or disposed drop surface. */
    fun remove(target: UsbDropTarget) {
        targets.remove(target)
        if (hover == target) hover = null
    }

    /** Starts a drag with the exact items and session selected at press time. */
    fun start(copy: UsbDragCopy, point: Offset) {
        this.copy = copy
        move(point)
    }

    /** Highlights an opposite-pane folder before using the pane's open folder as a fallback. */
    fun move(point: Offset) {
        val destination = copy?.side?.opposite() ?: return
        pointer = point
        val pane = UsbDropTarget(destination)
        hover = if (targets[pane].contains(point)) {
            targets.entries.firstOrNull { (target, coordinates) ->
                target.side == destination && target.folderId != null && coordinates.contains(point)
            }?.key ?: pane
        } else null
    }

    /** Clears the drag overlay and submits the copy only if it is over a valid target. */
    fun finish(onDrop: (UsbDragCopy, UsbDropTarget) -> Unit) {
        pointer?.let(::move)
        val payload = copy
        val target = hover
        cancel()
        if (payload != null && target != null) onDrop(payload, target)
    }

    /** Clears feedback when a drag is interrupted or released outside the destination. */
    fun cancel() {
        copy = null
        hover = null
        pointer = null
    }

    /** Checks the visible bounds of a target in the same coordinate space as the pointer. */
    private fun LayoutCoordinates?.contains(point: Offset): Boolean =
        this?.isAttached == true && boundsInRoot().contains(point)
}

/** Registers a pane or visible folder for hit testing without changing its click behavior. */
internal fun Modifier.usbDropTarget(drag: UsbPaneDrag, target: UsbDropTarget): Modifier = composed {
    DisposableEffect(drag, target) {
        onDispose { drag.remove(target) }
    }
    onGloballyPositioned { drag.place(target, it) }
}

/** Starts copying only after the pointer crosses drag slop, leaving normal clicks intact. */
internal fun Modifier.usbDragSource(
    drag: UsbPaneDrag,
    side: UsbSide,
    file: UsbItem,
    enabled: Boolean,
    onStart: (UsbSide, UsbItem) -> UsbDragCopy?,
    onDrop: (UsbDragCopy, UsbDropTarget) -> Unit
): Modifier = composed {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentFile by rememberUpdatedState(file)
    val capture by rememberUpdatedState(onStart)
    val drop by rememberUpdatedState(onDrop)
    if (!enabled) return@composed this
    onGloballyPositioned { coordinates = it }
        .pointerInput(drag, side, file.id) {
            detectDragGestures(
                onDragStart = { local ->
                    val position = coordinates?.takeIf { it.isAttached }?.localToRoot(local)
                    val payload = capture(side, currentFile)
                    if (payload != null && position != null) drag.start(payload, position)
                },
                onDragEnd = { drag.finish(drop) },
                onDragCancel = drag::cancel
            ) { change, _ ->
                coordinates?.takeIf { it.isAttached }?.let { drag.move(it.localToRoot(change.position)) }
            }
        }
}
