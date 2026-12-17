package com.youversion.platform.detekt.fixtures

import androidx.lifecycle.ViewModel

class CompiledSizeViewModel : ViewModel() {
    class State(
        val items: List<Int> = emptyList(),
    ) {
        val size: Int get() = items.size
    }
}
