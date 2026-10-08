package dev.backgrounded.ui.photopicker

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.backgrounded.R

@Composable
internal fun GalleryPreview(
    name: String,
    image: Bitmap?,
    modifier: Modifier,
    selected: Boolean? = null,
    onToggle: () -> Unit = {},
    directory: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
        if (directory) {
            Icon(
                painterResource(R.drawable.ic_gallery_folder),
                null,
                Modifier.align(Alignment.Center).size(48.dp),
                tint = Color.White,
            )
        } else {
            image?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = contentScale) }
        }
        Text(
            name,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 6.dp, vertical = 4.dp),
        )
        if (selected != null) {
            // Half-size visuals retain the 48 dp accessible touch target.
            Box(
                Modifier.align(Alignment.TopEnd).size(48.dp)
                    .toggleable(selected, role = Role.Checkbox, onValueChange = { onToggle() }),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(24.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape),
                ) {
                    Checkbox(
                        selected,
                        onCheckedChange = null,
                        modifier = Modifier.align(Alignment.Center).graphicsLayer(scaleX = 0.5f, scaleY = 0.5f),
                    )
                }
            }
        }
    }
}
