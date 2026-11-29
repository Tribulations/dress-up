package com.dressup.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * What a text field shows, starting as [initial] (and again when [key] changes). A field must show what was typed at
 * once: if it shows the ViewModel's state instead, which comes back a moment later, fast typing loses letters.
 */
@Composable
fun rememberTypedText(initial: String, key: Any? = null): MutableState<String> = rememberSaveable(key) { mutableStateOf(initial) }
