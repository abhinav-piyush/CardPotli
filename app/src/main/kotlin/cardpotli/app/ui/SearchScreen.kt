package cardpotli.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cardpotli.app.CardFace

@Composable
fun SearchScreen(faces: List<CardFace>, onOpen: (String) -> Unit) = Column {
    for (face in faces) TextButton({ onOpen(face.card.id) }) { Text(face.card.title) }
}
