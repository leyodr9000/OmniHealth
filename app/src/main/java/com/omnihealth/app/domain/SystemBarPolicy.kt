package com.omnihealth.app.domain

const val EDGE_TO_EDGE_ENFORCED_API = 35

/** Legacy window color setters are meaningful only before Android 15 edge-to-edge enforcement. */
fun shouldSetLegacySystemBarColors(sdkInt: Int): Boolean = sdkInt < EDGE_TO_EDGE_ENFORCED_API
