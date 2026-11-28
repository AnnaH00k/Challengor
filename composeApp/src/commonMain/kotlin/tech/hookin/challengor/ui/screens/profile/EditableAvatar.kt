package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Camera
import com.adamglin.phosphoricons.regular.Image
import com.adamglin.phosphoricons.regular.Trash
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.diary.rememberPhotoPicker

/**
 * The user's own profile picture: tap it to take a photo, choose one from the gallery or remove it.
 * [onPicked] gets the image bytes (`null` if unreadable) and a callback for an error message.
 */
@Composable
fun EditableAvatar(
    name: String,
    picture: ProfileImage?,
    onPicked: (bytes: ByteArray?, onError: (String) -> Unit) -> Unit,
    onRemove: () -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberPhotoPicker { bytes ->
        error = null
        onPicked(bytes) { error = it }
    }
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(Modifier.clip(CircleShape).clickable { menuOpen = true }) {
                Avatar(name, size = 80.dp, picture = picture)
            }
            // Small camera badge so it's clear the picture can be changed.
            Surface(
                shape = CircleShape,
                color = colors.primary,
                contentColor = colors.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .border(2.dp, colors.background, CircleShape),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(PhosphorIcons.Regular.Camera, contentDescription = "Change profile picture", modifier = Modifier.size(14.dp))
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                picker.takePhoto?.let { takePhoto ->
                    DropdownMenuItem(
                        text = { Text("Take photo") },
                        leadingIcon = { Icon(PhosphorIcons.Regular.Camera, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            takePhoto()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Choose from gallery") },
                    leadingIcon = { Icon(PhosphorIcons.Regular.Image, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        picker.chooseFromGallery()
                    },
                )
                if (picture != null) {
                    DropdownMenuItem(
                        text = { Text("Remove picture") },
                        leadingIcon = { Icon(PhosphorIcons.Regular.Trash, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRemove()
                        },
                    )
                }
            }
        }
        error?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = colors.error, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
