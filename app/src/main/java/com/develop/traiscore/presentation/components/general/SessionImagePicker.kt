package com.develop.traiscore.presentation.components.general

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.develop.traiscore.R
import com.develop.traiscore.core.DefaultCategoryExer
import com.develop.traiscore.presentation.theme.tsColors

/**
 * Selector de la imagen de una sesión: las mismas imágenes que al crear una rutina,
 * más la pesa por defecto (null).
 */
@Composable
fun SessionImagePicker(
    selectedImage: DefaultCategoryExer?,
    onImageSelected: (DefaultCategoryExer?) -> Unit,
    modifier: Modifier = Modifier
) {
    val options: List<DefaultCategoryExer?> = listOf(null) + DefaultCategoryExer.values()
    val shape = RoundedCornerShape(12.dp)

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(options) { option ->
            val isSelected = option == selectedImage
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onImageSelected(option) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (option == null) {
                    Icon(
                        painter = painterResource(id = R.drawable.pesa_icon),
                        contentDescription = stringResource(id = R.string.new_session_default_image),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    SessionImage(
                        image = option,
                        contentDescription = stringResource(id = option.titleCat),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // Borde de selección por encima de la imagen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = 3.dp,
                            color = if (isSelected) {
                                MaterialTheme.tsColors.ledCyan
                            } else {
                                Color.Transparent
                            },
                            shape = shape
                        )
                )
            }
        }
    }
}

/**
 * Se carga con Coil y no con painterResource: los PNG son de 1024x1024 y
 * painterResource los decodifica a tamaño completo (decenas de MB cada uno).
 */
@Composable
fun SessionImage(
    image: DefaultCategoryExer,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    AsyncImage(
        model = image.imageCat,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}
