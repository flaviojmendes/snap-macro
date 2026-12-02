package com.snapmacro.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.snapmacro.data.remote.BarcodeServingBasis
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.ui.components.BrutalActionButton
import com.snapmacro.ui.components.brutalBorderColor
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalRed
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.Color

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MacroReviewSheet(
    review: CapturePhase.Review,
    onUpdateField: (
        mealName: String?,
        mealSlot: MealSlot?,
        caloriesText: String?,
        proteinText: String?,
        carbsText: String?,
        fatText: String?,
    ) -> Unit,
    onUpdateBarcodeServing: (basis: BarcodeServingBasis?, servingsText: String?) -> Unit = { _, _ -> },
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { if (!review.isSubmitting) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Review Meal Macros",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            OutlinedTextField(
                value = review.mealName,
                onValueChange = { onUpdateField(it, null, null, null, null, null) },
                label = { Text("Meal Name") },
                singleLine = true,
                enabled = !review.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "Meal of the Day",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MealSlot.entries.forEach { slot ->
                    val selected = review.mealSlot == slot
                    FilterChip(
                        selected = selected,
                        enabled = !review.isSubmitting,
                        onClick = { onUpdateField(null, slot, null, null, null, null) },
                        label = { Text(slot.displayName) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }

            review.barcodeContext?.let { barcodeCtx ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Serving Size & Quantity",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        if (barcodeCtx.product.hasServingOption && barcodeCtx.product.hasPer100gOption) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(
                                    BarcodeServingBasis.PER_SERVING,
                                    BarcodeServingBasis.PER_100G,
                                ).forEach { basis ->
                                    val selected = barcodeCtx.basis == basis
                                    FilterChip(
                                        selected = selected,
                                        enabled = !review.isSubmitting,
                                        onClick = { onUpdateBarcodeServing(basis, null) },
                                        label = { Text(barcodeCtx.product.basisLabel(basis)) },
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Unit: ${barcodeCtx.product.basisLabel(barcodeCtx.basis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = barcodeCtx.servingsText,
                                onValueChange = { onUpdateBarcodeServing(null, it) },
                                label = { Text("Servings") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                enabled = !review.isSubmitting,
                                modifier = Modifier.width(104.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                listOf("0.5", "1", "1.5", "2").forEach { preset ->
                                    val isPreset = barcodeCtx.servingsText.trim() == preset
                                    FilterChip(
                                        selected = isPreset,
                                        enabled = !review.isSubmitting,
                                        onClick = { onUpdateBarcodeServing(null, preset) },
                                        label = { Text("${preset}×") },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = review.caloriesText,
                    onValueChange = { onUpdateField(null, null, it, null, null, null) },
                    label = { Text("Calories (kcal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !review.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = review.proteinText,
                    onValueChange = { onUpdateField(null, null, null, it, null, null) },
                    label = { Text("Protein (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !review.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = review.carbsText,
                    onValueChange = { onUpdateField(null, null, null, null, it, null) },
                    label = { Text("Carbs (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !review.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = review.fatText,
                    onValueChange = { onUpdateField(null, null, null, null, null, it) },
                    label = { Text("Fat (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !review.isSubmitting,
                    modifier = Modifier.weight(1f),
                )
            }

            if (review.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Portion Assumptions",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = review.notes,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            if (review.validationError != null) {
                Text(
                    text = review.validationError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !review.isSubmitting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = if (review.barcodeContext != null) "Rescan" else "Retake",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                BrutalActionButton(
                    onClick = onSubmit,
                    enabled = !review.isSubmitting,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    borderColor = BrutalInk,
                    shadowColor = BrutalInk,
                    shadowOffset = 2.dp,
                    modifier = Modifier.weight(1.8f),
                ) {
                    if (review.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Logging...", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Log to MyFitnessPal", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
