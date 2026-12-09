package com.arkade.core.events

import com.arkade.core.contracts.ArkContract

/**
 * Event raised when a new [ArkContract] is derived or imported into the wallet.
 *
 * @property contract The newly created or imported [ArkContract].
 */
data class NewContractActionEvent(
    val contract: ArkContract,
)
