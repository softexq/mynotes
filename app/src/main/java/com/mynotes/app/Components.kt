package com.mynotes.app

import android.view.Gravity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun IconTap(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = Colors.text,
    onClick: () -> Unit,
) {
    Box(modifier.size(size).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint)
    }
}

@Composable
fun PopupMenu(expanded: Boolean, dismiss: () -> Unit, items: List<Pair<String, () -> Unit>>, checked: String? = null) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = dismiss,
        modifier = Modifier.width(232.dp),
        offset = DpOffset((-10).dp, 0.dp),
        shape = RoundedCornerShape(26.dp),
        containerColor = Colors.menu,
    ) {
        for ((label, action) in items) {
            Box(
                Modifier.fillMaxWidth().height(45.dp).clickable { dismiss(); action() }.padding(horizontal = 24.dp),
                Alignment.CenterStart,
            ) { Text(label, color = if (label == checked) Colors.accent else Colors.text, fontSize = 16.sp) }
        }
    }
}

/** The question card at the bottom of the screen: a message over two buttons. */
@Composable
fun Confirm(
    message: String,
    action: String,
    dismiss: () -> Unit,
    confirm: () -> Unit,
    danger: Boolean = false,
    cancel: String = "Cancel",
    onCancel: () -> Unit = {},
) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val margin = with(LocalDensity.current) { 14.dp.roundToPx() }
        SideEffect {
            window?.setGravity(Gravity.BOTTOM)
            window?.attributes = window?.attributes?.also { it.y = margin }
        }
        Column(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Colors.popup),
        ) {
            Text(
                message, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp), Colors.text,
                fontSize = 16.5.sp, lineHeight = 23.sp,
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 14.dp).height(42.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogButton(cancel, Colors.text) { dismiss(); onCancel() }
                Box(Modifier.size(1.dp, 18.dp).background(Colors.divider))
                DialogButton(action, if (danger) Colors.danger else Colors.text) { dismiss(); confirm() }
            }
        }
    }
}

@Composable
private fun RowScope.DialogButton(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(onClick = onClick), Alignment.Center) {
        Text(label, color = color, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}

@Composable
fun Pill(label: String, color: Color = Colors.manageButton, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(CircleShape).background(color).clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        Alignment.Center,
    ) { Text(label, color = Colors.text, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
}

fun formatDate(time: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val pattern = when {
        now.get(Calendar.YEAR) != then.get(Calendar.YEAR) -> "d MMM yyyy"
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) -> "HH:mm"
        else -> "d MMM"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(time))
}
