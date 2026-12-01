package vad.dashing.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.voice.api.ApiCatalog
import vad.dashing.voice.api.CatalogAction
import vad.dashing.voice.api.CatalogSignal
import vad.dashing.voice.api.CatalogWriteOption
import vad.dashing.voice.api.CatalogWriteSchema

class PhraseIntentResolverTest {
    private val heat = CatalogWriteSchema(
        kind = CatalogWriteSchema.KIND_BINARY,
        options = listOf(
            CatalogWriteOption("off", "off"),
            CatalogWriteOption("on", "on"),
        ),
    )

    private val signal = CatalogSignal(
        id = "steering_wheel_heat",
        label = "Обогрев руля",
        unit = "",
        valueType = "state",
        sources = listOf("head_unit"),
        voiceAliasesRu = listOf("обогрев руля"),
    )

    private val action = CatalogAction(
        type = "can_command",
        bus = "vehicle",
        propertyId = 55,
        label = "Обогрев руля",
        safety = "confirm",
        voiceAliasesRu = listOf("обогрев руля"),
        operations = listOf("set"),
        signalId = "steering_wheel_heat",
        write = heat,
    )

    private val catalog = ApiCatalog(
        catalogVersion = 1,
        signals = listOf(signal),
        actionTypes = listOf(action),
    )

    private val queryStub = LocalIntentClassifier { _, _, _ ->
        VoiceIntent.QuerySignal(signal, "обогрев руля", 900)
    }

    @Test
    fun commandCue_reachesAliasMatcherAheadOfClassifierQuery() {
        val resolved = PhraseIntentResolver.resolve(
            phrase = "включи обогрев руля",
            catalog = catalog,
            automations = emptyList(),
            localEnabled = true,
            classifier = queryStub,
            aliases = AliasNluMatcher(),
        )
        assertTrue(resolved.intent is VoiceIntent.InvokeAction)
        assertEquals(55, (resolved.intent as VoiceIntent.InvokeAction).action.propertyId)
        assertEquals(PhraseIntentResolver.SOURCE_ALIAS, resolved.source)

        val off = PhraseIntentResolver.resolve(
            phrase = "выключи обогрев руля",
            catalog = catalog,
            automations = emptyList(),
            localEnabled = true,
            classifier = queryStub,
            aliases = AliasNluMatcher(),
        )
        assertTrue(off.intent is VoiceIntent.InvokeAction)
        assertEquals(55, (off.intent as VoiceIntent.InvokeAction).action.propertyId)
        assertEquals(PhraseIntentResolver.SOURCE_ALIAS, off.source)
    }

    @Test
    fun withoutCommandCue_classifierQueryIsKept() {
        val resolved = PhraseIntentResolver.resolve(
            phrase = "сколько обогрев руля",
            catalog = catalog,
            automations = emptyList(),
            localEnabled = true,
            classifier = queryStub,
            aliases = AliasNluMatcher(),
        )
        assertTrue(resolved.intent is VoiceIntent.QuerySignal)
        assertEquals(PhraseIntentResolver.SOURCE_LOCAL, resolved.source)
    }

    @Test
    fun localDisabled_stillUsesAliasMatcher() {
        val resolved = PhraseIntentResolver.resolve(
            phrase = "включи обогрев руля",
            catalog = catalog,
            automations = emptyList(),
            localEnabled = false,
            classifier = queryStub,
            aliases = AliasNluMatcher(),
        )
        assertTrue(resolved.intent is VoiceIntent.InvokeAction)
        assertEquals(PhraseIntentResolver.SOURCE_ALIAS, resolved.source)
    }
}
