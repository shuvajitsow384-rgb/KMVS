package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.TABLET_DIALOG_MAX_WIDTH
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.KhataUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataInterestSettingsDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    var rateText by remember {
        mutableStateOf(KhataUtils.getGlobalInterestRate(context).toString())
    }
    var graceDaysText by remember {
        mutableStateOf(KhataUtils.getGlobalGraceDays(context).toString())
    }

    val tabletWidth = isTabletWidth()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tabletWidth) Modifier.widthIn(max = TABLET_DIALOG_MAX_WIDTH) else Modifier)
            .padding(16.dp)
            .testTag("khata_interest_settings_dialog"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Percent,
                        contentDescription = null,
                        tint = MaterialTheme.appColors.successGreen
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "গ্লোবাল খাতা সুদ সেটিং" else "Global Khata Interest Settings",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = if (tabletWidth) Modifier.size(TABLET_MIN_TOUCH_TARGET) else Modifier
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (isBn) {
                        "গ্রাহকদের বকেয়া বাকি টাকার ওপর ডিফল্ট মাসিক সুদ এবং অতিরিক্ত সময় (গ্রেস পিরিয়ড) নির্ধারণ করুন।"
                    } else {
                        "Set the default monthly interest rate and grace period days for customer credit balances."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Global Monthly Rate
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text(if (isBn) "ডিফল্ট মাসিক সুদের হার (%/মাস) *" else "Default Monthly Interest Rate (%/mo) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text(if (isBn) "যেমন: ২.০% প্রতি মাসে" else "e.g., 2.0% per month")
                    }
                )

                // Global Grace Days
                OutlinedTextField(
                    value = graceDaysText,
                    onValueChange = { graceDaysText = it },
                    label = { Text(if (isBn) "গ্রেস পিরিয়ড (দিন) *" else "Grace Period (days) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text(if (isBn) "এই দিনের মধ্যে কোনো সুদ যুক্ত হবে না (যেমন: ৩০ দিন)" else "No interest is charged within these days (e.g., 30 days)")
                    }
                )

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isBn) "💡 কীভাবে কাজ করে?" else "💡 How it works:",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isBn) {
                                "• কোনো নির্দিষ্ট গ্রাহকের আলাদা নিয়ম না থাকলে এটি প্রযোজ্য হবে।\n• যেসকল গ্রাহক 'সুদ ছাড় (Exempt)' হিসেবে চিহ্নিত তাদের ক্ষেত্রে সুদ কার্যকর হবে না।"
                            } else {
                                "• Applies automatically to customers who don't have custom rules set.\n• Customers flagged as 'Interest Exempt' will never be charged interest."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rate = rateText.toDoubleOrNull() ?: KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE
                    val days = graceDaysText.toIntOrNull() ?: KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS

                    KhataUtils.setGlobalInterestRate(context, rate)
                    KhataUtils.setGlobalGraceDays(context, days)
                    onSaved()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandGreen,
                    contentColor = Color.White
                ),
                modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save Settings", fontSize = adaptiveBodySize(14.sp))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
            ) {
                Text(if (isBn) "বাতিল" else "Cancel", fontSize = adaptiveBodySize(14.sp))
            }
        }
    )
}
