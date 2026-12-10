package com.mmplayer.android.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.Modifier
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.Checkbox as M3Checkbox
import androidx.compose.material3.FilledTonalButton as M3FilledTonalButton
import androidx.compose.material3.IconButton as M3IconButton
import androidx.compose.material3.IconToggleButton as M3IconToggleButton
import androidx.compose.material3.OutlinedButton as M3OutlinedButton
import androidx.compose.material3.Switch as M3Switch
import androidx.compose.material3.TextButton as M3TextButton

/*
 * Same-package wrappers: they take precedence over the material3.* star import, so every button in the app
 * gets the shared D-pad focus look (scale + accent ring) without touching each call site.
 */

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    M3IconButton(onClick, Modifier.tvFocus(CircleShape, 1.12f).then(modifier), enabled, content = content)

@Composable
fun IconToggleButton(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    M3IconToggleButton(checked, onCheckedChange, Modifier.tvFocus(CircleShape, 1.12f).then(modifier), enabled, content = content)

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding, content: @Composable RowScope.() -> Unit) =
    M3TextButton(onClick, Modifier.tvFocus(RoundedCornerShape(50)).then(modifier), enabled, contentPadding = contentPadding, content = content)

@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    M3Button(onClick, Modifier.tvFocus(RoundedCornerShape(50)).then(modifier), enabled, contentPadding = contentPadding, content = content)

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    M3FilledTonalButton(onClick, Modifier.tvFocus(RoundedCornerShape(50)).then(modifier), enabled, contentPadding = contentPadding, content = content)

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    M3OutlinedButton(onClick, Modifier.tvFocus(RoundedCornerShape(50)).then(modifier), enabled, contentPadding = contentPadding, content = content)

@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    M3Switch(checked, onCheckedChange, Modifier.tvFocus(CircleShape, 1.1f).then(modifier), enabled = enabled)

@Composable
fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) =
    M3Checkbox(checked, onCheckedChange, Modifier.tvFocus(CircleShape, 1.1f).then(modifier), enabled = enabled)
