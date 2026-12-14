package com.perustasi

import androidx.compose.ui.window.ComposeUIViewController
import com.perustasi.ui.App
import com.perustasi.ui.Bridge
import com.perustasi.ui.NativeBridge

/** Swift tarafı reklam ve abonelik köprüsünü (NativeBridge) verir. */
fun MainViewController(bridge: NativeBridge?): platform.UIKit.UIViewController {
    Bridge.impl = bridge
    return ComposeUIViewController { App() }
}
