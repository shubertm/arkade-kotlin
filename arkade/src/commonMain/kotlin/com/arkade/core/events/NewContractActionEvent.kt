package com.arkade.core.events

import com.arkade.core.contracts.ArkContract

data class NewContractActionEvent(
    val contract: ArkContract,
)
