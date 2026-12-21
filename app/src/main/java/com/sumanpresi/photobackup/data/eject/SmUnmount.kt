package com.sumanpresi.photobackup.data.eject

/**
 * Unmounts one drive with Android's "sm" tool, however the commands are run: inside Shizuku
 * ([EjectService]) or over the phone's own ADB service ([AdbEject]). Both have the ADB shell's
 * right to unmount storage. Pure Kotlin around [run], so it is unit-tested.
 */
object SmUnmount {

    /**
     * Unmounts the drive whose file-system UUID is [uuid] and waits (up to 10 s) until Android
     * reports it is no longer mounted. [run] runs one shell command line and returns its output.
     * Answers "ok", "notfound" or "failed:<why>".
     */
    fun unmount(uuid: String?, run: (String) -> String, sleep: (Long) -> Unit = { Thread.sleep(it) }): String {
        val id = SmVolumes.findId(run("sm list-volumes public"), uuid) ?: return "notfound"
        // The id comes from sm's own output ("public:8,1"); refuse anything else before it reaches a shell.
        if (!ID.matches(id)) return "failed:unexpected volume id"
        val out = run("sm unmount $id")
        repeat(20) { // Android unmounts in the background: check every 0.5 s for up to 10 s
            if (SmVolumes.isOff(SmVolumes.stateOf(run("sm list-volumes public"), id))) return "ok"
            sleep(500)
        }
        val why = out.trim()
        return "failed:" + when {
            why.isEmpty() -> "still mounted"
            why.length > 120 -> why.substring(0, 120)
            else -> why
        }
    }

    private val ID = Regex("public:[0-9]+,[0-9]+")
}
