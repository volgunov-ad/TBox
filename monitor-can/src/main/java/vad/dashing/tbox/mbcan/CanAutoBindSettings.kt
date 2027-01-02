package vad.dashing.tbox.mbcan

import kotlinx.coroutines.flow.Flow
import vad.dashing.tbox.HeadUnitCanMode

/** Settings needed to auto-bind mbCAN/VHAL without depending on [vad.dashing.tbox.SettingsManager]. */
interface CanAutoBindSettings {
    val canAutoBindEnabledFlow: Flow<Boolean>
    val canAutoBindLockedFlow: Flow<Boolean>
    val canAutoBindLastResultFlow: Flow<String>
    val headUnitCanModeFlow: Flow<HeadUnitCanMode>

    suspend fun saveHeadUnitCanMode(mode: HeadUnitCanMode)
    suspend fun saveCanAutoBindLocked(locked: Boolean)
    suspend fun saveCanAutoBindLastResult(result: String)
    suspend fun saveCanAutoBindLastPrimaryMode(mode: HeadUnitCanMode?)
}
