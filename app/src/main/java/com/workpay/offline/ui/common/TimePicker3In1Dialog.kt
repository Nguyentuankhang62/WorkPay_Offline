package com.workpay.offline.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import kotlinx.coroutines.launch

private val QuickPresetMinutes = listOf(
    6 * 60, 7 * 60, 7 * 60 + 30, 8 * 60, 11 * 60 + 30,
    12 * 60, 13 * 60, 14 * 60, 17 * 60, 18 * 60, 21 * 60, 22 * 60
)

/**
 * Hộp thoại chọn giờ 3 trong 1:
 * 1) Lướt cuộn bánh xe (Wheel Scroll có khấc dừng SnapFling) cho Giờ (00..23) & Phút (00..59).
 * 2) Tự nhập số trực tiếp từ bàn phím (HH : MM).
 * 3) Chạm chọn nhanh các mốc giờ phổ biến.
 */
@Composable
fun TimePicker3In1Dialog(
    title: String,
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val (initHour, initMinute) = remember(initialMinuteOfDay) {
        TimePickerMath.splitToHourAndMinute(initialMinuteOfDay)
    }

    var isKeyboardMode by remember { mutableStateOf(false) }
    var selectedHour by remember(initHour) { mutableIntStateOf(initHour) }
    var selectedMinute by remember(initMinute) { mutableIntStateOf(initMinute) }

    var typedHour by remember(initHour) { mutableStateOf("%02d".format(initHour)) }
    var typedMinute by remember(initMinute) { mutableStateOf("%02d".format(initMinute)) }

    // Bộ đồng bộ 2 chiều giữa bánh xe cuộn, ô nhập phím và chip chọn nhanh
    val applyMinuteValue: (Int) -> Unit = { totalMin ->
        val (h, m) = TimePickerMath.splitToHourAndMinute(totalMin)
        selectedHour = h
        selectedMinute = m
        typedHour = "%02d".format(h)
        typedMinute = "%02d".format(m)
    }

    val parsedKeyboardMinute = if (isKeyboardMode) {
        TimePickerMath.parseTypedHourMinute(typedHour, typedMinute)
    } else {
        selectedHour * 60 + selectedMinute
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1
                )
                // Thanh Segmented chuyển chế độ Lướt cuộn | Tự nhập số
                Surface(
                    shape = WorkPayShapes.chip,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(WorkPaySpacing.xxs),
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
                    ) {
                        ModeTabItem(
                            selected = !isKeyboardMode,
                            label = "Lướt cuộn",
                            icon = WorkPayIcons.WheelScroll,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                TimePickerMath.parseTypedHourMinute(typedHour, typedMinute)?.let {
                                    applyMinuteValue(it)
                                }
                                isKeyboardMode = false
                            }
                        )
                        ModeTabItem(
                            selected = isKeyboardMode,
                            label = "Tự nhập số",
                            icon = WorkPayIcons.KeyboardInput,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                typedHour = "%02d".format(selectedHour)
                                typedMinute = "%02d".format(selectedMinute)
                                isKeyboardMode = true
                            }
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.md)
            ) {
                if (!isKeyboardMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WheelNumberColumn(
                            count = 24,
                            selectedValue = selectedHour,
                            onValueSelected = { h ->
                                selectedHour = h
                                typedHour = "%02d".format(h)
                            },
                            modifier = Modifier.width(88.dp)
                        )
                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineLarge,
                            modifier = Modifier.padding(horizontal = WorkPaySpacing.sm)
                        )
                        WheelNumberColumn(
                            count = 60,
                            selectedValue = selectedMinute,
                            onValueSelected = { m ->
                                selectedMinute = m
                                typedMinute = "%02d".format(m)
                            },
                            modifier = Modifier.width(88.dp)
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = typedHour,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }.take(2)
                                    typedHour = digits
                                    TimePickerMath.parseTypedHourMinute(digits, typedMinute)?.let { valid ->
                                        val (h, m) = TimePickerMath.splitToHourAndMinute(valid)
                                        selectedHour = h
                                        selectedMinute = m
                                    }
                                },
                                label = { Text("Giờ (0-23)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(108.dp)
                            )
                            Text(
                                text = ":",
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.padding(horizontal = WorkPaySpacing.sm)
                            )
                            OutlinedTextField(
                                value = typedMinute,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }.take(2)
                                    typedMinute = digits
                                    TimePickerMath.parseTypedHourMinute(typedHour, digits)?.let { valid ->
                                        val (h, m) = TimePickerMath.splitToHourAndMinute(valid)
                                        selectedHour = h
                                        selectedMinute = m
                                    }
                                },
                                label = { Text("Phút (0-59)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(108.dp)
                            )
                        }
                        if (parsedKeyboardMinute == null) {
                            Text(
                                text = "Nhập giờ từ 00–23 và phút từ 00–59",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                // Dải chọn nhanh các mốc giờ phổ biến
                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)) {
                    Text(
                        text = "Chọn nhanh:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        val activeTotal = parsedKeyboardMinute ?: (selectedHour * 60 + selectedMinute)
                        QuickPresetMinutes.forEach { preset ->
                            val isSelected = activeTotal == preset
                            Surface(
                                shape = WorkPayShapes.badge,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(WorkPayShapes.badge)
                                    .clickable { applyMinuteValue(preset) }
                            ) {
                                Text(
                                    text = Formatters.formatMinuteOfDay(preset),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = parsedKeyboardMinute != null,
                onClick = { parsedKeyboardMinute?.let(onConfirm) },
                shape = WorkPayShapes.button
            ) {
                Text("Xong")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun ModeTabItem(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = WorkPayShapes.badge,
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .clip(WorkPayShapes.badge)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WheelNumberColumn(
    count: Int,
    selectedValue: Int,
    onValueSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val itemHeight = 44.dp
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedValue.coerceIn(0, count - 1))
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()

    val centeredIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, count - 1) }
    }

    // Khi người dùng bấm chip chọn nhanh bên ngoài, cuộn bánh xe tới đúng vị trí mới
    LaunchedEffect(selectedValue) {
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != selectedValue) {
            listState.scrollToItem(selectedValue.coerceIn(0, count - 1))
        }
    }

    // Khi người dùng lướt bánh xe dừng lại, cập nhật giá trị giờ/phút
    LaunchedEffect(centeredIndex, listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && centeredIndex != selectedValue) {
            onValueSelected(centeredIndex)
        }
    }

    Box(
        modifier = modifier
            .height(itemHeight * 3)
            .clip(WorkPayShapes.card)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        // Khung đánh dấu dòng đang chọn ở chính giữa bánh xe
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .height(itemHeight)
                .clip(WorkPayShapes.chip)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), WorkPayShapes.chip)
        )

        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(count) { index ->
                val isCenter = index == centeredIndex
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable {
                            onValueSelected(index)
                            scope.launch { listState.animateScrollToItem(index) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "%02d".format(index),
                        style = if (isCenter) MaterialTheme.typography.headlineMedium
                        else MaterialTheme.typography.titleMedium,
                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCenter) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
