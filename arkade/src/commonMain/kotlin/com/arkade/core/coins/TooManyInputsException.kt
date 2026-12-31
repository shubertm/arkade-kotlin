package com.arkade.core.coins

class TooManyInputsException(
    maxInputsWeightUnits: Int,
) : Exception(
        "Funding this spend requires inputs whose combined weight does not exceeds $maxInputsWeightUnits WU; the Arkade server would reject the transaction as too large (TX_TOO_LARGE). Consolidate VTXOs first or send a smaller amount",
    )
