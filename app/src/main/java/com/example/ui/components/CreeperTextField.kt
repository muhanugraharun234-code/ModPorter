package com.example.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle

/**
 * OutlinedTextField that triggers a Creeper explosion nearby whenever its text
 * is cleared via the clear button or deleted down to empty via backspace.
 */
@Composable
fun CreeperOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    val creeper = LocalCreeperExplosionController.current
    var fieldCenter by remember { mutableStateOf(Offset.Zero) }
    var clearButtonCenter by remember { mutableStateOf(Offset.Zero) }

    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            if (value.isNotEmpty() && next.isEmpty()) {
                creeper?.triggerAt(fieldCenter)
            }
            onValueChange(next)
        },
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = {
                        creeper?.triggerAt(
                            if (clearButtonCenter != Offset.Zero) clearButtonCenter else fieldCenter
                        )
                        onValueChange("")
                    },
                    modifier = Modifier.onGloballyPositioned { coords ->
                        clearButtonCenter = coords.boundsInRoot().center
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Hapus teks",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        singleLine = singleLine,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        modifier = modifier.onGloballyPositioned { coords ->
            fieldCenter = coords.boundsInRoot().center
        }
    )
}
