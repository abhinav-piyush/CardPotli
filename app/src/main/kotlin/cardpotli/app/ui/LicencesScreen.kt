package cardpotli.app.ui

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cardpotli.app.R

/** What the release APK contains, checked against its dependency tree and the class list of R8. */
private enum class Included(@param:StringRes val title: Int, @param:StringRes val owner: Int, val licence: Licence) {
    ANDROIDX(R.string.licences_androidx, R.string.licences_androidx_owner, Licence.APACHE),
    MATERIAL(R.string.licences_material, R.string.licences_androidx_owner, Licence.APACHE),
    KOTLIN(R.string.licences_kotlin, R.string.licences_kotlin_owner, Licence.APACHE),
    BOUNCY_CASTLE(R.string.licences_bouncycastle, R.string.licences_bouncycastle_owner, Licence.MIT),
}

private enum class Licence(@param:StringRes val title: Int, @param:RawRes val text: Int) {
    APACHE(R.string.licences_apache, R.raw.licence_apache),
    MIT(R.string.licences_mit, R.raw.licence_bouncycastle),
}

@Composable
fun LicencesScreen(onBack: () -> Unit) = Page {
    val resources = LocalResources.current
    val texts = remember {
        Licence.entries.associateWith { licence ->
            resources.openRawResource(licence.text).bufferedReader().use { it.readText() }.trim().split("\n\n")
        }
    }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    TopBar(stringResource(R.string.licences), onBack)
    LazyColumn(contentPadding = PaddingValues(ScreenMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.licences_intro), style = MaterialTheme.typography.bodyLarge) }
        item {
            Surface(shape = MaterialTheme.shapes.medium) {
                Column {
                    for (part in Included.entries) {
                        SettingRow(
                            stringResource(part.title),
                            stringResource(part.owner) + "\n" + stringResource(part.licence.title),
                            end = {},
                        )
                    }
                }
            }
        }
        for ((licence, paragraphs) in texts) {
            item {
                Text(
                    stringResource(licence.title),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            items(paragraphs) { Text(it, color = quiet, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
