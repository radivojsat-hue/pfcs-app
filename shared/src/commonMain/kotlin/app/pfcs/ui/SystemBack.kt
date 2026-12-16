package app.pfcs.ui

import androidx.compose.runtime.Composable

/** The phone's Back button or gesture (Android); does nothing where there is none. */
@Composable
expect fun SystemBack(enabled: Boolean, onBack: () -> Unit)
