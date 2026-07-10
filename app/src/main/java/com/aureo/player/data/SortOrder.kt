package com.aureo.player.data

import androidx.annotation.StringRes
import com.aureo.player.R

/** Sort order for the folder browser. Folders always come before files. */
enum class SortOrder(@StringRes val labelRes: Int) {
    NAME_ASC(R.string.sort_name_asc),
    NAME_DESC(R.string.sort_name_desc),
    DATE_NEW(R.string.sort_date_new),
    DATE_OLD(R.string.sort_date_old),
}
