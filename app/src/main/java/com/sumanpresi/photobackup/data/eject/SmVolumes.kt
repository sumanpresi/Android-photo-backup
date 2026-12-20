package com.sumanpresi.photobackup.data.eject

/**
 * Reads the output of Android's "sm list-volumes public" (one volume per line: id, state, fsUuid,
 * for example "public:8,1 mounted 1A2B-3C4D"). Pure Kotlin, so it is unit-tested.
 * Ported from FoldDesk OS (androidintegration/eject).
 */
object SmVolumes {

    /** The volume id ("public:8,1") of the drive whose file-system UUID is [uuid], or null. */
    fun findId(listOutput: String?, uuid: String?): String? {
        if (listOutput == null || uuid.isNullOrEmpty()) return null
        return listOutput.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { p -> p.size >= 3 && p[0].startsWith("public:") && p[2].equals(uuid, ignoreCase = true) }
            ?.get(0)
    }

    /** The state ("mounted", "unmounted", "ejecting"...) of volume [id], or null when it is not listed. */
    fun stateOf(listOutput: String?, id: String?): String? {
        if (listOutput == null || id == null) return null
        return listOutput.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { p -> p.size >= 2 && p[0] == id }
            ?.get(1)
    }

    /** Is the drive no longer mounted (unmounted, being ejected, or gone)? */
    fun isOff(state: String?): Boolean =
        state == null || !(state == "mounted" || state == "mounted_read_only" || state == "checking")
}
