// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.studyime.android.R

private data class PracticePrompt(
    val pinyin: String,
    val word: String,
    val colorSelector: (AppColors) -> Color,
    val textColorSelector: (AppColors) -> Color,
)

private val PracticePrompts = listOf(
    PracticePrompt("gongyuan", "公园", { it.coral }, { it.coral }),
    PracticePrompt("shijie", "世界", { it.mint }, { it.mintDeep }),
    PracticePrompt("kafei", "咖啡", { it.iris }, { it.iris }),
    PracticePrompt("xiguan", "习惯", { it.lilac }, { it.lilac }),
)

@Composable
internal fun PracticeScreen(
    clearSignal: Int,
    onToast: (String) -> Unit,
) {
    val c = LocalAppColors.current
    val largeText = LocalDensity.current.fontScale > 1.3f
    var practiceEditorRef by remember { mutableStateOf<EditText?>(null) }
    var secondaryEditorRef by remember { mutableStateOf<EditText?>(null) }
    var charCount by remember { mutableIntStateOf(0) }
    var noteFocused by remember { mutableStateOf(false) }
    var secondaryFocused by remember { mutableStateOf(false) }

    LaunchedEffect(clearSignal) {
        if (clearSignal > 0) {
            practiceEditorRef?.setText("")
            secondaryEditorRef?.setText("")
            charCount = 0
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 26.dp),
    ) {
        // Lead header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "呼起 Seep Type 键盘，试试下面这些词",
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                fontSize = 12.sp,
                color = c.subtle,
            )
            Text(
                text = "4 组示例",
                maxLines = 1,
                fontFamily = c.latinFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.mintDeep,
            )
        }

        Spacer(Modifier.height(10.dp))

        // 2x2 Prompt Chips Grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PracticePrompts.chunked(if (largeText) 1 else 2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { prompt ->
                        PromptChipCard(
                            pinyin = prompt.pinyin,
                            word = prompt.word,
                            dotColor = prompt.colorSelector(c),
                            pinyinColor = prompt.textColorSelector(c),
                            onClick = {
                                practiceEditorRef?.let { edit ->
                                    edit.requestFocus()
                                    val imm = edit.context.getSystemService(InputMethodManager::class.java)
                                    imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
                                }
                                onToast("已聚焦输入框 · 试试键入 ${prompt.pinyin}（${prompt.word}）")
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(13.dp))

        // Note Card
        val noteShape = RoundedCornerShape(24.dp)
        val noteBorder = if (noteFocused) c.mint.copy(alpha = 0.44f) else c.line
        val noteShadowColor = if (noteFocused) c.mintGlow else c.shadowColor
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 7.dp,
                    shape = noteShape,
                    ambientColor = noteShadowColor,
                    spotColor = noteShadowColor,
                ),
            shape = noteShape,
            color = c.surface,
            border = BorderStroke(1.dp, noteBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val cornerGlow = if (c.dark) Color(0x14EDCF75) else Color(0x1CFFDA66)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(cornerGlow, Color.Transparent),
                                center = Offset(size.width * 0.96f, size.height * 0.04f),
                                radius = size.width * 0.52f,
                            ),
                            radius = size.width * 0.52f,
                            center = Offset(size.width * 0.96f, size.height * 0.04f),
                        )
                    }
                    .padding(start = 18.dp, end = 18.dp, top = 17.dp, bottom = 14.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "周末的小计划",
                        modifier = Modifier.weight(1f),
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.inkStrong,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.surfaceSoft)
                                .border(1.dp, c.lineSoft, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "$charCount 字",
                                maxLines = 1,
                                fontFamily = c.latinFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.muted,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(c.goldBar),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = c.lineSoft, thickness = 1.dp)
                Spacer(Modifier.height(8.dp))

                // Primary Multi-line Native EditText (R.id.practice_editor)
                val inkArgb = c.ink.toArgb()
                val hintArgb = c.muted.toArgb()
                AndroidView(
                    factory = { context ->
                        EditText(context).apply {
                            id = R.id.practice_editor
                            hint = "写点今天的小事…\n例如：周六下午去公园散步，顺便喝杯咖啡。"
                            textSize = 15.5f
                            setLineSpacing(0f, 1.35f)
                            setPadding(0, 6, 0, 12)
                            background = null
                            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            imeOptions = EditorInfo.IME_ACTION_NONE
                            minLines = 5
                            gravity = Gravity.TOP or Gravity.START
                            setTextColor(inkArgb)
                            setHintTextColor(hintArgb)
                            setOnFocusChangeListener { _, hasFocus -> noteFocused = hasFocus }
                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                                override fun afterTextChanged(s: Editable?) {
                                    charCount = s?.toString()?.trim()?.length ?: 0
                                }
                            })
                            practiceEditorRef = this
                        }
                    },
                    update = { edit ->
                        practiceEditorRef = edit
                        edit.setTextColor(inkArgb)
                        edit.setHintTextColor(hintArgb)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp),
                )

                Spacer(Modifier.height(8.dp))

                // Note Tip Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(c.surfaceSoft)
                        .border(1.dp, c.lineSoft, RoundedCornerShape(13.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    AppVectorIcon(
                        kind = AppIconKind.Sparkle,
                        tint = c.mintDeep,
                        secondaryTint = c.goldBar,
                        size = 15.dp,
                    )
                    Text(
                        text = "点候选输入中文 · 长按候选可点「输入英文」",
                        fontSize = 11.5.sp,
                        color = c.subtle,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Secondary Single-Line Input Card (R.id.secondary_editor)
        val secShape = RoundedCornerShape(19.dp)
        val secBorder = if (secondaryFocused) c.iris.copy(alpha = 0.44f) else c.line
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 4.dp,
                    shape = secShape,
                    ambientColor = c.shadowColor,
                    spotColor = c.shadowColor,
                ),
            shape = secShape,
            color = c.surface,
            border = BorderStroke(1.dp, secBorder),
        ) {
            Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "单行输入测试",
                        modifier = Modifier.weight(1f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.subtle,
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.violetTint)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Done 完成键",
                            maxLines = 1,
                            fontFamily = c.latinFont,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.iris,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                val inkArgb = c.ink.toArgb()
                val hintArgb = c.muted.toArgb()
                AndroidView(
                    factory = { context ->
                        EditText(context).apply {
                            id = R.id.secondary_editor
                            hint = "也可以换个输入位置"
                            textSize = 15f
                            setPadding(0, 4, 0, 4)
                            background = null
                            inputType = InputType.TYPE_CLASS_TEXT
                            imeOptions = EditorInfo.IME_ACTION_DONE
                            setSingleLine(true)
                            setTextColor(inkArgb)
                            setHintTextColor(hintArgb)
                            setOnFocusChangeListener { _, hasFocus -> secondaryFocused = hasFocus }
                            secondaryEditorRef = this
                        }
                    },
                    update = { edit ->
                        secondaryEditorRef = edit
                        edit.setTextColor(inkArgb)
                        edit.setHintTextColor(hintArgb)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = "此页内容不保存，关闭后即可开始新的随手记。",
            fontSize = 11.sp,
            color = c.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PromptChipCard(
    pinyin: String,
    word: String,
    dotColor: Color,
    pinyinColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier
            .shadow(3.dp, shape, ambientColor = c.shadowColor, spotColor = c.shadowColor)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = c.surface,
        border = BorderStroke(1.dp, c.line),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = pinyin,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = c.latinFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = pinyinColor,
                )
            }
            Text(
                text = word,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.inkStrong,
            )
        }
    }
}
