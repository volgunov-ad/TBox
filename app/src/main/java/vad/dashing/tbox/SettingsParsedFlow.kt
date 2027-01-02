package vad.dashing.tbox

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Parses a value stored inside a shared source only when its stored form changes.
 *
 * DataStore emits the whole preferences on a write to any key, so [raw] picks what [parse]
 * depends on and unrelated writes stop there. Both run on [dispatcher], not on the collector
 * (ViewModels collect on the main thread). The second [distinctUntilChanged] drops rewrites
 * that parse to the same result.
 */
internal fun <S, R, T> Flow<S>.parsedOnChange(
    raw: (S) -> R,
    parse: (R) -> T,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<T> = map { raw(it) }
    .distinctUntilChanged()
    .map { parse(it) }
    .distinctUntilChanged()
    .flowOn(dispatcher)
