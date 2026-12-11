package pro.devapp.walkietalkiek.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.netbird.NetBirdState

@Composable
fun netBirdText(state: NetBirdState): String = when (state) {
    NetBirdState.Off -> stringResource(R.string.netbird_state_off)
    NetBirdState.NeedsKey -> stringResource(R.string.netbird_state_needs_key)
    NetBirdState.Connecting -> stringResource(R.string.netbird_state_connecting)
    is NetBirdState.Online -> stringResource(R.string.netbird_state_online, state.ip)
    is NetBirdState.Failed -> stringResource(R.string.netbird_state_failed, state.message)
}
