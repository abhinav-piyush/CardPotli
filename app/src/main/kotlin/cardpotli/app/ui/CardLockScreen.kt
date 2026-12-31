package cardpotli.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cardpotli.app.AppModel
import cardpotli.app.R
import cardpotli.core.card.Card
import cardpotli.core.card.CardLock
import cardpotli.core.card.OpenedCard

/**
 * Gives one card a PIN or password of its own, changes it or takes it away.
 *
 * @param opened the card if it has its own lock now, which only its PIN or password can give
 */
@Composable
fun CardLockScreen(model: AppModel, card: Card, opened: OpenedCard?, onBack: () -> Unit) {
    var choosing by remember { mutableStateOf<CardLock?>(null) }
    var isRemoving by remember { mutableStateOf(false) }
    var isDone by remember { mutableStateOf(false) }
    val hadLock = remember { card.lock != null }
    val working = if (model.isBusy) stringResource(R.string.own_lock_working) else null
    val failure = model.message?.let { stringResource(it) }
    val back = {
        when {
            model.isBusy -> Unit
            choosing != null -> choosing = null
            else -> onBack()
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(Unit) { model.clearMessage() }
    val change = { lock: CardLock?, secret: ByteArray? ->
        isRemoving = lock == null
        model.changeCardLock(card.id, opened, lock, secret) { isDone = true }
    }
    when {
        isDone && isRemoving -> DonePage(R.string.own_lock_removed, R.string.own_lock_removed_text, onBack)

        isDone -> DonePage(
            R.string.own_lock_done,
            R.string.own_lock_done_text,
            onBack,
            if (card.lock == CardLock.PASSWORD) R.string.own_lock_try_password else R.string.own_lock_try_pin,
        ) { SmallCard(card) }

        choosing == CardLock.PIN -> ChoosePin(
            stringResource(R.string.card_pin_choose),
            stringResource(R.string.card_pin_rules),
            working,
            failure,
            back,
        ) { change(CardLock.PIN, it) }

        choosing == CardLock.PASSWORD -> NewPassword(
            stringResource(R.string.card_password_choose),
            stringResource(R.string.password_rules),
            stringResource(R.string.own_lock_set),
            working,
            failure,
            back,
        ) { change(CardLock.PASSWORD, it) }

        else -> FormPage(
            stringResource(R.string.own_lock),
            back,
            buttons = {
                WideButton(stringResource(if (hadLock) R.string.own_lock_new_pin else R.string.own_lock_use_pin), enabled = !model.isBusy) {
                    choosing = CardLock.PIN
                }
                WideButton(
                    stringResource(if (hadLock) R.string.own_lock_new_password else R.string.own_lock_use_password),
                    enabled = !model.isBusy,
                    quiet = true,
                ) { choosing = CardLock.PASSWORD }
                if (hadLock) {
                    WideButton(stringResource(R.string.own_lock_remove), enabled = !model.isBusy, quiet = true) {
                        change(null, null)
                    }
                }
            },
        ) {
            SmallCard(card.copy(lock = CardLock.PIN))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.own_lock_forgotten), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.own_lock_forgotten_text), style = MaterialTheme.typography.bodyLarge)
            }
            Text(stringResource(R.string.own_lock_does), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.own_lock_which), style = MaterialTheme.typography.bodyLarge)
            if (!hadLock && model.lastBackup != null) {
                Text(stringResource(R.string.own_lock_backups), style = MaterialTheme.typography.bodyLarge)
            }
            if (working != null || failure != null) LockNote(failure, working, 0, TextAlign.Start)
        }
    }
}
