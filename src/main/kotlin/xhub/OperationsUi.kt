package xhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun OpsTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = TextPri, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = TextSec, fontSize = 12.sp)
    }
}

internal fun Modifier.opsCard() = fillMaxWidth().clip(RoundedCornerShape(12.dp))
    .background(Panel).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(12.dp)

@Composable
internal fun OpsInput(
    text: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    multiline: Boolean = false,
    enabled: Boolean = true,
) {
    BasicTextField(
        value = text,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = !multiline,
        maxLines = if (multiline) 4 else 1,
        textStyle = TextStyle(color = TextPri, fontSize = 13.sp),
        cursorBrush = SolidColor(Accent),
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(PanelHi)
            .border(1.dp, Line, RoundedCornerShape(8.dp)).padding(9.dp),
        decorationBox = { field ->
            Box {
                if (text.isEmpty()) Text(placeholder, color = TextSec, fontSize = 13.sp)
                field()
            }
        },
    )
}
