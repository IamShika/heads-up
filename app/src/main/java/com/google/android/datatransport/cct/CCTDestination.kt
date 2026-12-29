package com.google.android.datatransport.cct

import com.google.android.datatransport.Encoding
import com.google.android.datatransport.runtime.EncodedDestination

/**
 * Stands in for Google's usage reporting, which is left out of this app on purpose (see app/build.gradle.kts).
 * The face library insists on a class with this exact name. No sender exists for it, so nothing is ever sent.
 */
class CCTDestination private constructor() : EncodedDestination {
    override fun getName() = "none"
    override fun getExtras(): ByteArray? = null
    override fun getSupportedEncodings(): Set<Encoding> = setOf(Encoding.of("proto"))

    companion object {
        @JvmField val INSTANCE = CCTDestination()
    }
}
