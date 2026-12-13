package com.creativeworkbench.writer.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange

/**
 * 选中文字时用第二根手指滚屏（1.4.2）。
 *
 * 系统默认：TextView / BasicTextField 只用第一根指针做选区拖动，第二根指针的 MOVE 会被丢掉，
 * 于是「按住选择手柄、另一根手指滚」在原生系统里永远滚不动。编辑器（BodyEditText）早就
 * 自己处理了这件事，但 Compose 的输入框（笔记、AI 结果框、导入框）没有。
 *
 * 做法：在 Initial 阶段截获多指事件，只要有两根手指按下且发生位移，就消费掉这批事件、
 * 把位移交给外层滚动容器；单指仍然完全交给输入框（选区、光标、长按不受影响）。
 */
fun Modifier.multiFingerScrollWhileSelecting(state: ScrollState): Modifier = this.pointerInput(state) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size < 2) continue
            var dy = 0f
            // 只消费第二根及以后的指针：第一根要继续拖选区手柄，吃掉就扩不了选
            val primaryId = event.changes.firstOrNull()?.id?.value
            event.changes.forEach { change ->
                if (change.id.value != primaryId) {
                    dy += change.positionChange().y
                    change.consume()
                }
            }
            if (dy != 0f) state.dispatchRawDelta(-dy)
        }
    }
}

/** LazyColumn 版本：LazyListState 也是 ScrollableState，用非挂起的 dispatchRawDelta。 */
fun Modifier.multiFingerScrollWhileSelecting(state: LazyListState): Modifier = this.pointerInput(state) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size < 2) continue
            var dy = 0f
            // 同 ScrollState 版本：只消费第二指，第一指留给选区拖动
            val primaryId = event.changes.firstOrNull()?.id?.value
            event.changes.forEach { change ->
                if (change.id.value != primaryId) {
                    dy += change.positionChange().y
                    change.consume()
                }
            }
            if (dy != 0f) state.dispatchRawDelta(-dy)
        }
    }
}
