package pro.devapp.walkietalkiek.ui.contacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.koin.androidx.compose.koinViewModel
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing

/**
 * This phone's QR code on its own: shown, shared as an image, or scanned by another phone.
 * Reached from the profile, the contacts list and the add-contact screen.
 */
@Composable
fun MyCodeScreen(viewModel: AddContactViewModel = koinViewModel()) {
    val address by viewModel.address.collectAsState()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Text(stringResource(R.string.mycode_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.mycode_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MyCodePanel(address, viewModel)
    }
}
