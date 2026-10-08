package dev.backgrounded.core.image

import dev.backgrounded.domain.model.BackgroundPair
import dev.backgrounded.domain.model.PairSetup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** App-local setup clipboard lasts for this process, including navigation between albums. */
@Singleton
class PairSetupClipboard
    @Inject
    constructor() {
        private val mutableSetup = MutableStateFlow<PairSetup?>(null)
        val setup = mutableSetup.asStateFlow()

        fun copy(pair: BackgroundPair) {
            mutableSetup.value = PairSetup.from(pair)
        }
    }
