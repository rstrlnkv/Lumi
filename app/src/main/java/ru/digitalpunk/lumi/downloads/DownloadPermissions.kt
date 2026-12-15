package ru.digitalpunk.lumi.downloads

/** What to ask at a "Download" tap. Storage on API 26-28 only; notifications once, on API 33+. Never both on one device. */
data class PermissionPlan(val askStorage: Boolean, val askNotifications: Boolean)

fun permissionPlan(sdk: Int, storageGranted: Boolean, notificationsGranted: Boolean, notificationsAsked: Boolean) = PermissionPlan(
    askStorage = sdk <= 28 && !storageGranted,
    askNotifications = sdk >= 33 && !notificationsGranted && !notificationsAsked,
)

/** "Lumi can't show download progress outside the app" shows once per process, while notifications are off. */
fun showNoNotificationHint(enabled: Boolean, shownThisProcess: Boolean) = !enabled && !shownThisProcess

/** A confirmed transfer waiting for the API 26–28 storage answer survives activity recreation. */
internal class StorageAnswer {
    private class Held(val start: () -> Unit, val refuse: () -> Unit)
    private var held: Held? = null

    fun hold(start: () -> Unit, refuse: () -> Unit): Boolean {
        // The platform returns only a request code. Never replace the owner of an outstanding request.
        if (held != null) {
            refuse()
            return false
        }
        held = Held(start, refuse)
        return true
    }

    fun resolve(granted: Boolean): Boolean {
        val download = held ?: return false
        held = null
        if (granted) download.start() else download.refuse()
        return granted
    }
}
