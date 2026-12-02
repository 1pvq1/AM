package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import com.example.androidmaiden.domain.usbtransfer.*
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class UsbPaneDragTest {
    /** Injects desktop pointer events against registered pane and folder bounds. */
    @Test
    fun droppingUsesOppositePaneAndPrefersVisibleFolder() {
        val drag = UsbPaneDrag()
        val item = UsbItem("file", "File.txt", isFolder = false)
        val copy = UsbDragCopy(UsbSide.MAC, "mac", "phone", UsbTransferMode.ADB, setOf(item.id))
        val destination = UsbDropTarget(UsbSide.ANDROID, "folder")
        val calls = mutableListOf<Pair<UsbDragCopy, UsbDropTarget>>()
        var clicked = 0
        val scene = ImageComposeScene(360, 160, density = Density(1f)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.size(180.dp, 160.dp).usbDropTarget(drag, UsbDropTarget(UsbSide.MAC))) {
                    Box(Modifier.size(90.dp, 60.dp)
                        .usbDragSource(drag, UsbSide.MAC, item, true, { _, _ -> copy }) { payload, target ->
                            calls += payload to target
                        }.clickable { clicked++ })
                }
                Box(Modifier.size(180.dp, 160.dp).usbDropTarget(drag, UsbDropTarget(UsbSide.ANDROID))) {
                    Box(Modifier.offset(20.dp, 30.dp).size(80.dp, 60.dp).usbDropTarget(drag, destination))
                }
            }
        }
        try {
            scene.render().close()
            scene.press(Offset(30f, 25f))
            scene.release(Offset(30f, 25f))
            assertEquals(1, clicked)
            scene.dragFrom(Offset(30f, 25f), Offset(230f, 60f))
            assertEquals(destination, drag.hover)
            scene.release(Offset(230f, 60f))
            scene.dragFrom(Offset(30f, 25f), Offset(320f, 125f))
            scene.release(Offset(320f, 125f))
            scene.dragFrom(Offset(30f, 25f), Offset(120f, 110f))
            scene.release(Offset(120f, 110f))
            assertEquals(listOf(copy to destination, copy to UsbDropTarget(UsbSide.ANDROID)), calls)
            assertEquals(1, clicked)
            assertNull(drag.hover)
        } finally {
            scene.close()
        }
    }

    /** Presses the primary mouse button at a position in the scene. */
    private fun ImageComposeScene.press(at: Offset) {
        sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse,
            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    }

    /** Releases the same button without a further movement. */
    private fun ImageComposeScene.release(at: Offset) {
        sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, button = PointerButton.Primary)
    }

    /** Drags from the file surface across the movement threshold and into the target. */
    private fun ImageComposeScene.dragFrom(from: Offset, to: Offset) {
        press(from)
        for (at in listOf(from + Offset(30f, 0f), to)) {
            sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true))
        }
    }
}
