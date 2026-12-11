package com.beenexus.core.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.beenexus.AppContainer
import com.beenexus.appContainer

/**
 * ViewModel с зависимостями из [AppContainer]. ViewModel переживает поворот экрана,
 * поэтому состояние экранов не теряется.
 */
@Composable
inline fun <reified VM : ViewModel> nexusViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = LocalContext.current.appContainer
    return viewModel(factory = viewModelFactory { initializer { create(container) } })
}
