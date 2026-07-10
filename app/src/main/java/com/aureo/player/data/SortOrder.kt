package com.aureo.player.data

/** Sort order for the folder browser. Folders always come before files. */
enum class SortOrder(val label: String) {
    NAME_ASC("Nom (A→Z)"),
    NAME_DESC("Nom (Z→A)"),
    DATE_NEW("Plus récents"),
    DATE_OLD("Plus anciens"),
}
