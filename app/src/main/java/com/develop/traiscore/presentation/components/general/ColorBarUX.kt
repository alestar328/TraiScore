package com.develop.traiscore.presentation.components.general

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.develop.traiscore.presentation.theme.tsColors
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip

@Composable
fun ColorBarUX(
    selectedColor: Color = MaterialTheme.tsColors.ledCyan,
    onColorSelected: (Color) -> Unit = {}
){
    // Tonos muy separados entre sí y todos legibles con texto negro encima
    // (la cabecera de la sesión activa usa este color de fondo)
    val colors = listOf(
        MaterialTheme.tsColors.ledCyan,
        Color(0xFF2E9BFF),  // Azul
        Color(0xFF5C6BFF),  // Índigo
        Color(0xFFB645FF),  // Morado
        Color(0xFFFF2BB5),  // Magenta
        Color(0xFFFFB3C7),  // Rosa claro
        Color(0xFFFF3B30),  // Rojo
        Color(0xFFFF9100),  // Naranja
        Color(0xFFFFEA00),  // Amarillo
        Color(0xFF8EE000),  // Lima
        Color(0xFF00A84F),  // Verde
        Color(0xFF00897B),  // Verde azulado
        Color(0xFFA9714B),  // Marrón
        Color(0xFFFFFFFF)   // Blanco
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),  // Espacio entre filas
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        colors.chunked(5).forEach { rowColors ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                rowColors.forEach { color ->
                    ColorCircle(
                        color = color,
                        isSelected = color == selectedColor,
                        onClick = { onColorSelected(color) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorCircle(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable { onClick() }
            .background(color)
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                // El borde fino evita que el blanco se pierda en el tema claro
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                },
                shape = CircleShape
            )
    )
}
