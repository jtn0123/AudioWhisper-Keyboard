/*
 * Copyright (C) 2021-2025 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.ime.keyboard

import android.content.Context
import androidx.lifecycle.MutableLiveData
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.ime.core.SubtypePreset
import dev.patrickgold.florisboard.ime.nlp.PunctuationRule
import dev.patrickgold.florisboard.ime.popup.PopupMappingComponent
import dev.patrickgold.florisboard.ime.text.composing.Composer
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class KeyboardManagerResources(context: Context, scope: CoroutineScope) {
    private val extensionManager by context.extensionManager()

    /**
     * The keyboard's, parsed on [scope]'s threads as soon as the extensions are read; null until
     * they are. The keyboard manager computes from these, so its keys never wait for the main
     * thread (E73, docs/fresh-process-start.md).
     */
    val current = parsedOffMain(extensionManager.keyboardExtensions.indexed, scope)

    // The settings screen's, posted to the main thread after each.
    val composers = MutableLiveData<Map<ExtensionComponentName, Composer>>(emptyMap())
    val currencySets = MutableLiveData<Map<ExtensionComponentName, CurrencySet>>(emptyMap())
    val layouts = MutableLiveData<Map<LayoutType, Map<ExtensionComponentName, LayoutArrangementComponent>>>(emptyMap())
    val popupMappings = MutableLiveData<Map<ExtensionComponentName, PopupMappingComponent>>(emptyMap())
    val punctuationRules = MutableLiveData<Map<ExtensionComponentName, PunctuationRule>>(emptyMap())
    val subtypePresets = MutableLiveData<List<SubtypePreset>>(emptyList())
    val anyChanged = MutableLiveData(Unit)

    init {
        scope.launch {
            current.filterNotNull().collect {
                subtypePresets.postValue(it.subtypePresets)
                composers.postValue(it.composers)
                currencySets.postValue(it.currencySets)
                layouts.postValue(it.layouts)
                popupMappings.postValue(it.popupMappings)
                punctuationRules.postValue(it.punctuationRules)
                anyChanged.postValue(Unit)
            }
        }
    }
}

/** [source]'s lists, each parsed on [scope]'s threads; null until it gives one. */
internal fun parsedOffMain(source: Flow<List<KeyboardExtension>?>, scope: CoroutineScope): StateFlow<KeyboardResources?> =
    source.filterNotNull().map(KeyboardResources::of).stateIn(scope, SharingStarted.Eagerly, null)

/** What the keyboard extensions give the keyboard, parsed together. */
class KeyboardResources private constructor(
    val composers: Map<ExtensionComponentName, Composer>,
    val currencySets: Map<ExtensionComponentName, CurrencySet>,
    val layouts: Map<LayoutType, Map<ExtensionComponentName, LayoutArrangementComponent>>,
    val popupMappings: Map<ExtensionComponentName, PopupMappingComponent>,
    val punctuationRules: Map<ExtensionComponentName, PunctuationRule>,
    val subtypePresets: List<SubtypePreset>,
) {
    companion object {
        fun of(keyboardExtensions: List<KeyboardExtension>): KeyboardResources {
            val localComposers = mutableMapOf<ExtensionComponentName, Composer>()
            val localCurrencySets = mutableMapOf<ExtensionComponentName, CurrencySet>()
            val localLayouts = mutableMapOf<LayoutType, MutableMap<ExtensionComponentName, LayoutArrangementComponent>>()
            val localPopupMappings = mutableMapOf<ExtensionComponentName, PopupMappingComponent>()
            val localPunctuationRules = mutableMapOf<ExtensionComponentName, PunctuationRule>()
            val localSubtypePresets = mutableListOf<SubtypePreset>()
            for (layoutType in LayoutType.entries) {
                localLayouts[layoutType] = mutableMapOf()
            }
            for (keyboardExtension in keyboardExtensions) {
                keyboardExtension.composers.forEach { composer ->
                    localComposers[ExtensionComponentName(keyboardExtension.meta.id, composer.id)] = composer
                }
                keyboardExtension.currencySets.forEach { currencySet ->
                    localCurrencySets[ExtensionComponentName(keyboardExtension.meta.id, currencySet.id)] = currencySet
                }
                keyboardExtension.layouts.forEach { (type, layoutComponents) ->
                    for (layoutComponent in layoutComponents) {
                        localLayouts[LayoutType.entries.first { it.id == type }]!![ExtensionComponentName(keyboardExtension.meta.id, layoutComponent.id)] = layoutComponent
                    }
                }
                keyboardExtension.popupMappings.forEach { popupMapping ->
                    localPopupMappings[ExtensionComponentName(keyboardExtension.meta.id, popupMapping.id)] = popupMapping
                }
                keyboardExtension.punctuationRules.forEach { punctuationRule ->
                    localPunctuationRules[ExtensionComponentName(keyboardExtension.meta.id, punctuationRule.id)] = punctuationRule
                }
                localSubtypePresets.addAll(keyboardExtension.subtypePresets)
            }
            return KeyboardResources(localComposers, localCurrencySets, localLayouts, localPopupMappings, localPunctuationRules,
                FlorisLocale.presetOrder(localSubtypePresets.map { it.locale }).map(localSubtypePresets::get))
        }
    }
}
