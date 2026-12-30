package cardpotli.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import cardpotli.app.AppModel
import cardpotli.app.CardFace
import cardpotli.app.R
import kotlin.math.absoluteValue

@Composable
fun CardsScreen(model: AppModel, faces: List<CardFace>, onOpen: (String) -> Unit, onAdd: () -> Unit) = Page {
    TopBar(stringResource(R.string.cards_title)) {
        if (faces.size > 1) {
            if (model.showsCarousel) {
                ActionIcon(R.drawable.ic_stack, stringResource(R.string.view_stack)) { model.showCarousel(false) }
            } else {
                ActionIcon(R.drawable.ic_carousel, stringResource(R.string.view_carousel)) { model.showCarousel(true) }
            }
        }
    }
    Box(Modifier.weight(1f)) {
        when {
            faces.isEmpty() -> NoCards()
            model.showsCarousel -> Carousel(model, faces, onOpen)
            else -> Stack(faces, onOpen)
        }
    }
    WideButton(stringResource(R.string.add_card), Modifier.padding(horizontal = ScreenMargin, vertical = 12.dp), onClick = onAdd)
}

@Composable
private fun NoCards() = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenMargin),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(stringResource(R.string.cards_empty), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(R.string.cards_empty_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

/** Each card is drawn in full, but takes only a strip of space, so the next one covers the rest. */
@Composable
private fun Stack(faces: List<CardFace>, onOpen: (String) -> Unit) {
    // Two lines of text and the padding above them. Grows with the user's font size.
    val strip = with(LocalDensity.current) { maxOf(64.dp, 16.dp + 20.sp.toDp() + 16.sp.toDp()) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 8.dp, bottom = 20.dp),
    ) {
        itemsIndexed(faces, key = { _, face -> face.card.id }) { index, face ->
            val space = if (index ==
                faces.lastIndex
            ) {
                Modifier
            } else {
                Modifier.height(strip).wrapContentHeight(Alignment.Top, unbounded = true)
            }
            Box(Modifier.animateItem().zIndex(index.toFloat()).then(space)) {
                CardFaceView(face, inStack = true) { onOpen(face.card.id) }
            }
        }
    }
}

@Composable
private fun Carousel(model: AppModel, faces: List<CardFace>, onOpen: (String) -> Unit) {
    val pager = rememberPagerState { faces.size }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HorizontalPager(
            pager,
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
            pageSpacing = 12.dp,
            flingBehavior = PagerDefaults.flingBehavior(pager, PagerSnapDistance.atMost(5)),
            key = { faces[it].card.id },
        ) { page ->
            CardFaceView(
                faces[page],
                Modifier.graphicsLayer {
                    val distance = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f)
                    alpha = lerp(1f, 0.6f, distance)
                    scaleX = lerp(1f, 0.92f, distance)
                    scaleY = scaleX
                },
            ) { onOpen(faces[page].card.id) }
        }
        val current = pager.currentPage.coerceAtMost(faces.lastIndex)
        Text(
            stringResource(R.string.position, current + 1, faces.size),
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
        // A new key forgets the shown number as soon as another card is in the middle.
        key(faces[current].card.id) { CardSecretsPanel(model, faces[current]) }
    }
}
