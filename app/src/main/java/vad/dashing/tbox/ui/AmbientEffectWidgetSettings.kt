package vad.dashing.tbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vad.dashing.tbox.AMBIENT_EFFECT_DENSITY_MAX
import vad.dashing.tbox.AMBIENT_EFFECT_DENSITY_MIN
import vad.dashing.tbox.AMBIENT_EFFECT_DENSITY_STEP
import vad.dashing.tbox.AMBIENT_EFFECT_FPS_OPTIONS
import vad.dashing.tbox.AMBIENT_EFFECT_SIZE_MAX
import vad.dashing.tbox.AMBIENT_EFFECT_SIZE_MIN
import vad.dashing.tbox.AMBIENT_EFFECT_SIZE_STEP
import vad.dashing.tbox.AMBIENT_EFFECT_SPEED_MAX
import vad.dashing.tbox.AMBIENT_EFFECT_SPEED_MIN
import vad.dashing.tbox.AMBIENT_EFFECT_SPEED_STEP
import vad.dashing.tbox.AmbientEffectKind
import vad.dashing.tbox.R
import vad.dashing.tbox.ambientEffectOpacityFromTransparencyPercent
import vad.dashing.tbox.ambientEffectTransparencyPercent
import vad.dashing.tbox.normalizeAmbientEffectDensity
import vad.dashing.tbox.normalizeAmbientEffectFps
import vad.dashing.tbox.normalizeAmbientEffectSize
import vad.dashing.tbox.normalizeAmbientEffectSpeed
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmbientEffectWidgetSettingsSection(
    state: WidgetSelectionDialogState,
    modifier: Modifier = Modifier,
) {
    if (!state.isAmbientEffectWidgetSelected) return
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.widget_ambient_effect_kind),
            style = MaterialTheme.typography.tboxButton,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AmbientEffectKind.entries.forEach { kind ->
                FilterChip(
                    selected = state.ambientEffectKind == kind,
                    onClick = { state.ambientEffectKind = kind },
                    enabled = state.togglesEnabled,
                    label = { Text(stringResource(ambientEffectKindLabelRes(kind))) },
                )
            }
        }
        SettingSliderInt(
            value = ambientEffectTransparencyPercent(state.ambientEffectOpacity),
            onValueChange = { state.ambientEffectOpacity = ambientEffectOpacityFromTransparencyPercent(it) },
            text = stringResource(R.string.widget_ambient_effect_transparency),
            description = stringResource(R.string.widget_ambient_effect_transparency_desc),
            minValue = 0,
            maxValue = 85,
            enabled = state.togglesEnabled,
            step = 5,
        )
        SettingSliderInt(
            value = state.ambientEffectDensity,
            onValueChange = { state.ambientEffectDensity = normalizeAmbientEffectDensity(it) },
            text = stringResource(R.string.widget_ambient_effect_density_value, state.ambientEffectDensity),
            description = stringResource(R.string.widget_ambient_effect_density_desc),
            minValue = AMBIENT_EFFECT_DENSITY_MIN,
            maxValue = AMBIENT_EFFECT_DENSITY_MAX,
            enabled = state.togglesEnabled,
            step = AMBIENT_EFFECT_DENSITY_STEP,
        )
        SettingSliderInt(
            value = state.ambientEffectSpeed,
            onValueChange = { state.ambientEffectSpeed = normalizeAmbientEffectSpeed(it) },
            text = stringResource(R.string.widget_ambient_effect_speed_value, state.ambientEffectSpeed),
            description = stringResource(R.string.widget_ambient_effect_speed_desc),
            minValue = AMBIENT_EFFECT_SPEED_MIN,
            maxValue = AMBIENT_EFFECT_SPEED_MAX,
            enabled = state.togglesEnabled,
            step = AMBIENT_EFFECT_SPEED_STEP,
        )
        SettingSliderInt(
            value = state.ambientEffectSize,
            onValueChange = { state.ambientEffectSize = normalizeAmbientEffectSize(it) },
            text = stringResource(R.string.widget_ambient_effect_size_value, state.ambientEffectSize),
            description = stringResource(R.string.widget_ambient_effect_size_desc),
            minValue = AMBIENT_EFFECT_SIZE_MIN,
            maxValue = AMBIENT_EFFECT_SIZE_MAX,
            enabled = state.togglesEnabled,
            step = AMBIENT_EFFECT_SIZE_STEP,
        )
        Text(
            text = stringResource(R.string.widget_ambient_effect_fps),
            style = MaterialTheme.typography.tboxButton,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        Text(
            text = stringResource(R.string.widget_ambient_effect_fps_desc),
            style = MaterialTheme.typography.tboxCaption,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AMBIENT_EFFECT_FPS_OPTIONS.forEach { fps ->
                FilterChip(
                    selected = state.ambientEffectFps == fps,
                    onClick = { state.ambientEffectFps = normalizeAmbientEffectFps(fps) },
                    enabled = state.togglesEnabled,
                    label = { Text(stringResource(R.string.widget_ambient_effect_fps_value, fps)) },
                )
            }
        }
    }
}

internal fun ambientEffectKindLabelRes(kind: AmbientEffectKind): Int = when (kind) {
    AmbientEffectKind.SNOW -> R.string.widget_ambient_effect_snow
    AmbientEffectKind.BUTTERFLIES -> R.string.widget_ambient_effect_butterflies
    AmbientEffectKind.RAIN -> R.string.widget_ambient_effect_rain
    AmbientEffectKind.LEAVES -> R.string.widget_ambient_effect_leaves
    AmbientEffectKind.FIREFLIES -> R.string.widget_ambient_effect_fireflies
    AmbientEffectKind.BUBBLES -> R.string.widget_ambient_effect_bubbles
    AmbientEffectKind.SPARKS -> R.string.widget_ambient_effect_sparks
    AmbientEffectKind.FOG -> R.string.widget_ambient_effect_fog
    AmbientEffectKind.STARS -> R.string.widget_ambient_effect_stars
    AmbientEffectKind.PETALS -> R.string.widget_ambient_effect_petals
    AmbientEffectKind.HEARTS -> R.string.widget_ambient_effect_hearts
}
