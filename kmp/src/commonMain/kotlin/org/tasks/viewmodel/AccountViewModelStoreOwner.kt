package org.tasks.viewmodel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun rememberAccountViewModelStoreOwner(hasAccount: Boolean): ViewModelStoreOwner {
    val owner = viewModel { AccountViewModelStoreOwner() }
    LaunchedEffect(hasAccount) {
        if (!hasAccount) {
            owner.viewModelStore.clear()
        }
    }
    return owner
}

class AccountViewModelStoreOwner : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    override fun onCleared() {
        viewModelStore.clear()
    }
}
