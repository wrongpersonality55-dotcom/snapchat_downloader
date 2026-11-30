package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppError

@Composable
fun ErrorStateCard(
    error: AppError,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val (icon, titleRes, messageRes) = when (error) {
        AppError.InvalidLink -> Triple(
            Icons.Outlined.LinkOff,
            R.string.error_title_invalid_link,
            R.string.error_message_invalid_link
        )
        AppError.PrivateOrUnavailable -> Triple(
            Icons.Outlined.Lock,
            R.string.error_title_private_content,
            R.string.error_message_private_content
        )
        AppError.NoInternet -> Triple(
            Icons.Outlined.CloudOff,
            R.string.error_title_no_internet,
            R.string.error_message_no_internet
        )
        AppError.WifiOnlyRequired -> Triple(
            Icons.Outlined.WifiOff,
            R.string.error_title_wifi_only,
            R.string.error_message_wifi_only
        )
        AppError.StorageFull -> Triple(
            Icons.Outlined.SdStorage,
            R.string.error_title_storage_full,
            R.string.error_message_storage_full
        )
        AppError.Generic -> Triple(
            Icons.Outlined.ErrorOutline,
            R.string.error_title_generic,
            R.string.error_message_generic
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("error_state_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(22.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(messageRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (onRetry != null && error != AppError.InvalidLink && error != AppError.PrivateOrUnavailable) {
                OutlinedButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.testTag("error_retry_button")
                ) {
                    Text(
                        text = stringResource(R.string.error_action_retry),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
