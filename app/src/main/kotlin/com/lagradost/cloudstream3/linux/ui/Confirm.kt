package com.lagradost.cloudstream3.linux.ui

import javafx.scene.control.Alert
import javafx.scene.control.ButtonBar
import javafx.scene.control.ButtonType

/** "Delete …?" before anything is deleted or removed, so a click by mistake loses nothing. Cancel is the default. */
object Confirm {
    fun ask(title: String, text: String, action: String = "Delete", run: () -> Unit) {
        val ok = ButtonType(action, ButtonBar.ButtonData.OK_DONE)
        val cancel = ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE)
        val alert = Alert(Alert.AlertType.CONFIRMATION, text, ok, cancel).apply {
            headerText = title
            this.title = title
            dialogPane.stylesheets += Confirm::class.java.getResource("/ui/theme.css")!!.toExternalForm()
            (dialogPane.lookupButton(ok) as? javafx.scene.control.Button)?.isDefaultButton = false
            (dialogPane.lookupButton(cancel) as? javafx.scene.control.Button)?.isDefaultButton = true
        }
        if (alert.showAndWait().orElse(cancel) == ok) run()
    }
}
