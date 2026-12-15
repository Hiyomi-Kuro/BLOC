package com.android.bloc.comm.navigation

import android.app.Activity
import android.view.View
import cn.a10miaomiao.bilimiao.compose.base.ComposePage
import com.android.bloc.MainActivity

fun Activity.openBottomSheet(page: ComposePage) {
    (this as? MainActivity)?.openBottomSheet(page)
}
