package com.screentalk.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screentalk.ui.theme.AvatarOrange

/** "Guna Sai Kumar" → "GK" (first and last word), "Varun" → "V", blank → "". */
fun initials(name: String): String {
    val words = name.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
    return when (words.size) {
        0 -> ""
        1 -> words[0].take(1).uppercase()
        else -> (words.first().take(1) + words.last().take(1)).uppercase()
    }
}

/** The round orange avatar: the user's initials, or a person icon before they set a name. */
@Composable
fun ProfileAvatar(name: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).background(AvatarOrange, CircleShape), contentAlignment = Alignment.Center) {
        val text = initials(name)
        if (text.isEmpty()) {
            Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(size * ICON_SCALE))
        } else {
            Text(text, color = Color.White, fontWeight = FontWeight.Medium, fontSize = (size.value * TEXT_SCALE).sp)
        }
    }
}

private const val ICON_SCALE = 0.6f
private const val TEXT_SCALE = 0.38f
