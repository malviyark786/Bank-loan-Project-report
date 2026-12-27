package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContactPhone
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.FormatUtils
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.ReportSection
import com.example.ui.theme.LedgerNumberStyle

private val CoverTitlePresets = listOf(
    "Detailed Project Report",
    "MSME Bank Loan Proposal",
    "PMMY Mudra Loan DPR",
    "PMEGP Project Report"
)

private val LoanSchemePresets = listOf(
    "MSME General",
    "PMMY Mudra",
    "PMEGP",
    "CGTMSE",
    "Stand-Up India",
    "CMEGP"
)

private val PopularBankPresets = listOf(
    "State Bank of India",
    "Bank of Baroda",
    "HDFC Bank",
    "Canara Bank",
    "Punjab National Bank",
    "SIDBI"
)

private val ConstitutionOptions = listOf(
    "Proprietorship",
    "Partnership",
    "LLP",
    "Private Limited"
)

private val BusinessStageOptions = listOf(
    "New Enterprise",
    "Expansion / Modernization",
    "Existing — Working Capital"
)

/**
 * Counts how many common Cover Page & Applicant KYC details are filled in.
 */
fun countFilledCoverAndApplicantFields(input: ProjectInput): Pair<Int, Int> {
    val fields = listOf(
        input.applicantBusinessName,
        input.proprietorName,
        input.submittedToBank,
        input.bankBranchName,
        input.projectLocation,
        input.businessAddress,
        input.mobileNumber,
        input.emailAddress,
        input.promoterQualification,
        input.panNumber.ifBlank { input.udyamNumber.ifBlank { input.gstNumber } }
    )
    return fields.count { it.isNotBlank() } to fields.size
}

/**
 * Miniature Editorial Cover Page Preview card embedded on Section 1 of ReportScreen
 * and at the top of CoverPageEditorDialog.
 */
@Composable
fun CoverPagePreviewBanner(
    reportTitle: String,
    businessName: String,
    industryName: String,
    submittedTo: String,
    loanScheme: String,
    location: String,
    dateLabel: String,
    loanAmountFormatted: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            // Deep Navy Banking Cover Band
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF0A223E),
                                Color(0xFF12365E),
                                Color(0xFF0D4E4A)
                            )
                        )
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color(0x2EF2CA63),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, Color(0x88F2CA63))
                        ) {
                            Text(
                                text = loanScheme.ifBlank { "MSME GENERAL" }.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    Text(
                        text = reportTitle.ifBlank { "Detailed Project Report" },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = businessName.ifBlank { "Proposed $industryName Enterprise" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFE2E8F0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = industryName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Burnished Gold Accent Rule
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0xFFC59B27))
            )
            // Bottom Meta Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SUBMITTED TO",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = submittedTo.ifBlank { "Add Bank & Branch" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (submittedTo.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(modifier = Modifier.weight(0.9f)) {
                    Text(
                        text = "LOCATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = location.ifBlank { "Add City / State" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (location.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "LOAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = loanAmountFormatted,
                        style = LedgerNumberStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

/**
 * Clean structured Applicant & Promoter KYC Summary table for ReportScreen Section 2.
 */
@Composable
fun ApplicantKycSummaryGrid(
    input: ProjectInput,
    industryName: String,
    modifier: Modifier = Modifier
) {
    val submittedTo = listOf(input.submittedToBank, input.bankBranchName)
        .filter { it.isNotBlank() }
        .joinToString(" — ")
    val contact = listOf(input.mobileNumber, input.emailAddress)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
    val regs = listOfNotNull(
        input.panNumber.takeIf { it.isNotBlank() }?.let { "PAN: ${it.uppercase()}" },
        input.gstNumber.takeIf { it.isNotBlank() }?.let { "GST: ${it.uppercase()}" },
        input.udyamNumber.takeIf { it.isNotBlank() }?.let { "Udyam: ${it.uppercase()}" }
    ).joinToString("  |  ")

    val rows = listOf(
        "Enterprise Name" to input.applicantBusinessName.ifBlank { "Proposed $industryName Enterprise" },
        "Proprietor / Promoter" to input.proprietorName.ifBlank { "Not added yet — tap Edit Applicant Details" },
        "Constitution & Stage" to "${input.constitution}  •  ${input.businessStage.ifBlank { "New Enterprise" }}",
        "Qualification / Exp." to input.promoterQualification.ifBlank { "Not specified" },
        "Submitted To Bank" to submittedTo.ifBlank { "Proposed Lending Bank / Branch" },
        "Premises & Location" to listOf(input.businessAddress, input.projectLocation)
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Not added yet" },
        "Contact & Email" to contact.ifBlank { "Not added yet" },
        "PAN / GST / Udyam" to regs.ifBlank { "Optional KYC registrations" }
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEachIndexed { idx, (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(0.42f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.58f)
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

/**
 * Spacious, beautified Cover Page Editor Modal giving dedicated room for all common
 * cover page details (Report Title, Business Name, Submitted To Bank & Branch, Loan Scheme,
 * Project Location, Prepared Date, plus optional custom Cover Note).
 */
@Composable
fun CoverPageEditorDialog(
    input: ProjectInput,
    report: ProjectReportOutput,
    currentCoverOverride: String?,
    onSave: (updatedInput: ProjectInput, customCoverNarrative: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var reportTitle by remember { mutableStateOf(input.reportTitle) }
    var businessName by remember { mutableStateOf(input.applicantBusinessName) }
    var submittedToBank by remember { mutableStateOf(input.submittedToBank) }
    var bankBranchName by remember { mutableStateOf(input.bankBranchName) }
    var loanSchemeName by remember { mutableStateOf(input.loanSchemeName.ifBlank { "MSME General" }) }
    var projectLocation by remember { mutableStateOf(input.projectLocation) }
    var reportPreparedDate by remember { mutableStateOf(input.reportPreparedDate) }
    var customNote by remember { mutableStateOf(currentCoverOverride.orEmpty()) }

    val previewSubmitted = listOf(submittedToBank, bankBranchName)
        .filter { it.isNotBlank() }
        .joinToString(" — ")

    EditorialModalShell(
        badge = "SECTION 01  •  COVER PAGE",
        title = "Edit Cover Page Details",
        subtitle = "Customize the title page, lending bank, branch, scheme & location for PDF reports",
        onDismiss = onDismiss,
        footerContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        reportTitle = ""
                        loanSchemeName = "MSME General"
                        reportPreparedDate = ""
                        customNote = ""
                    },
                    modifier = Modifier.testTag("cover_editor_reset")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        onClick = {
                            onSave(
                                input.copy(
                                    reportTitle = reportTitle.trim(),
                                    applicantBusinessName = businessName.trim(),
                                    submittedToBank = submittedToBank.trim(),
                                    bankBranchName = bankBranchName.trim(),
                                    loanSchemeName = loanSchemeName.trim().ifBlank { "MSME General" },
                                    projectLocation = projectLocation.trim(),
                                    reportPreparedDate = reportPreparedDate.trim()
                                ),
                                customNote.trim().takeIf { it.isNotBlank() }
                            )
                        },
                        modifier = Modifier.testTag("cover_editor_save")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Cover")
                    }
                }
            }
        }
    ) {
        // Live Banking Cover Preview
        CoverPagePreviewBanner(
            reportTitle = reportTitle,
            businessName = businessName,
            industryName = report.template.name,
            submittedTo = previewSubmitted,
            loanScheme = loanSchemeName,
            location = projectLocation.ifBlank { input.businessAddress },
            dateLabel = reportPreparedDate.ifBlank { report.generatedDateLabel },
            loanAmountFormatted = FormatUtils.formatInrCompact(report.meansOfFinance.totalBankExposure)
        )

        // Group 1: Document Title & Enterprise Identity
        EditorGroupCard(
            icon = Icons.Default.Description,
            title = "Document Title & Enterprise",
            subtitle = "Appears prominently in the top Navy banner of your PDF cover"
        ) {
            OutlinedTextField(
                value = reportTitle,
                onValueChange = { reportTitle = it },
                label = { Text("Cover Report Title") },
                placeholder = { Text("Detailed Project Report") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_report_title_input")
            )
            QuickPickChipRow(
                options = CoverTitlePresets,
                selectedValue = reportTitle.ifBlank { "Detailed Project Report" },
                onSelect = { reportTitle = it }
            )
            OutlinedTextField(
                value = businessName,
                onValueChange = { businessName = it },
                label = { Text("Enterprise / Business Name") },
                placeholder = { Text("e.g., Shree Ganesh Food Industries") },
                leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_business_name_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = projectLocation,
                    onValueChange = { projectLocation = it },
                    label = { Text("Project Location") },
                    placeholder = { Text("City, State") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("cover_location_input")
                )
                OutlinedTextField(
                    value = reportPreparedDate,
                    onValueChange = { reportPreparedDate = it },
                    label = { Text("Report Date") },
                    placeholder = { Text(report.generatedDateLabel) },
                    leadingIcon = { Icon(Icons.Default.CalendarToday, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("cover_date_input")
                )
            }
        }

        // Group 2: Bank Submission & Scheme Details
        EditorGroupCard(
            icon = Icons.Default.AccountBalance,
            title = "Submitted To (Lending Bank & Scheme)",
            subtitle = "Highlighted in the submission strip on Cover Page & Applicant Profile"
        ) {
            OutlinedTextField(
                value = submittedToBank,
                onValueChange = { submittedToBank = it },
                label = { Text("Bank / Financial Institution Name") },
                placeholder = { Text("e.g., State Bank of India") },
                leadingIcon = { Icon(Icons.Default.AccountBalance, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_bank_name_input")
            )
            QuickPickChipRow(
                options = PopularBankPresets,
                selectedValue = submittedToBank,
                onSelect = { submittedToBank = it }
            )
            OutlinedTextField(
                value = bankBranchName,
                onValueChange = { bankBranchName = it },
                label = { Text("Branch Name / SME Cell") },
                placeholder = { Text("e.g., Commercial SME Branch, Pune") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_branch_name_input")
            )
            Text(
                text = "Loan Scheme / Credit Programme",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            QuickPickChipRow(
                options = LoanSchemePresets,
                selectedValue = loanSchemeName,
                onSelect = { loanSchemeName = it }
            )
            OutlinedTextField(
                value = loanSchemeName,
                onValueChange = { loanSchemeName = it },
                label = { Text("Custom Scheme Name (Editable)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_scheme_input")
            )
        }

        // Group 3: Optional Custom Cover Page Text Override
        EditorGroupCard(
            icon = Icons.Default.Edit,
            title = "Optional Cover Page Narrative Override",
            subtitle = "Leave blank to auto-sync cleanly from the fields above"
        ) {
            OutlinedTextField(
                value = customNote,
                onValueChange = { customNote = it },
                label = { Text("Custom Cover Summary (Optional)") },
                placeholder = { Text("Auto-generated from project & bank details above...") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_custom_note_input")
            )
        }
    }
}

/**
 * Spacious, beautified Applicant & Promoter Details Editor Modal giving dedicated room
 * for enterprise constitution, business stage, promoter info, qualification/experience,
 * contact details, premises address, and statutory registrations (PAN, GSTIN, Udyam).
 */
@Composable
fun ApplicantDetailsEditorDialog(
    input: ProjectInput,
    currentApplicantNote: String?,
    onSave: (updatedInput: ProjectInput, customApplicantNote: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var businessName by remember { mutableStateOf(input.applicantBusinessName) }
    var proprietorName by remember { mutableStateOf(input.proprietorName) }
    var constitution by remember { mutableStateOf(input.constitution.ifBlank { "Proprietorship" }) }
    var businessStage by remember { mutableStateOf(input.businessStage.ifBlank { "New Enterprise" }) }
    var qualification by remember { mutableStateOf(input.promoterQualification) }
    var mobileNumber by remember { mutableStateOf(input.mobileNumber) }
    var emailAddress by remember { mutableStateOf(input.emailAddress) }
    var businessAddress by remember { mutableStateOf(input.businessAddress) }
    var projectLocation by remember { mutableStateOf(input.projectLocation) }
    var panNumber by remember { mutableStateOf(input.panNumber) }
    var gstNumber by remember { mutableStateOf(input.gstNumber) }
    var udyamNumber by remember { mutableStateOf(input.udyamNumber) }
    var customNote by remember { mutableStateOf(currentApplicantNote.orEmpty()) }

    val filledCount = listOf(
        businessName, proprietorName, qualification, mobileNumber,
        emailAddress, businessAddress, projectLocation, panNumber, gstNumber, udyamNumber
    ).count { it.isNotBlank() }

    EditorialModalShell(
        badge = "SECTION 02  •  APPLICANT KYC ($filledCount/10 FILLED)",
        title = "Edit Applicant & Promoter Details",
        subtitle = "Enter borrower KYC, promoter profile, premises address & MSME registrations",
        onDismiss = onDismiss,
        footerContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = {
                        onSave(
                            input.copy(
                                applicantBusinessName = businessName.trim(),
                                proprietorName = proprietorName.trim(),
                                constitution = constitution,
                                businessStage = businessStage,
                                promoterQualification = qualification.trim(),
                                mobileNumber = mobileNumber.trim(),
                                emailAddress = emailAddress.trim(),
                                businessAddress = businessAddress.trim(),
                                projectLocation = projectLocation.trim(),
                                panNumber = panNumber.trim().uppercase(),
                                gstNumber = gstNumber.trim().uppercase(),
                                udyamNumber = udyamNumber.trim().uppercase()
                            ),
                            customNote.trim().takeIf { it.isNotBlank() }
                        )
                    },
                    modifier = Modifier.testTag("applicant_editor_save")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Applicant Details")
                }
            }
        }
    ) {
        // Group 1: Enterprise Identity & Constitution
        EditorGroupCard(
            icon = Icons.Default.Business,
            title = "Enterprise Identity & Constitution",
            subtitle = "Legal structure and stage of the proposed unit"
        ) {
            OutlinedTextField(
                value = businessName,
                onValueChange = { businessName = it },
                label = { Text("Name of Enterprise / Firm *") },
                placeholder = { Text("e.g., Shree Ganesh Precision Works") },
                leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_business_name_input")
            )
            Text(
                text = "Legal Constitution",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            QuickPickChipRow(
                options = ConstitutionOptions,
                selectedValue = constitution,
                onSelect = { constitution = it }
            )
            Text(
                text = "Project Stage",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            QuickPickChipRow(
                options = BusinessStageOptions,
                selectedValue = businessStage,
                onSelect = { businessStage = it }
            )
        }

        // Group 2: Promoter / Proprietor Profile
        EditorGroupCard(
            icon = Icons.Default.Person,
            title = "Promoter & Management Profile",
            subtitle = "Key applicant name, educational background & industry experience"
        ) {
            OutlinedTextField(
                value = proprietorName,
                onValueChange = { proprietorName = it },
                label = { Text("Proprietor / Managing Partner / Director") },
                placeholder = { Text("e.g., Rajesh Kumar Sharma") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_proprietor_input")
            )
            OutlinedTextField(
                value = qualification,
                onValueChange = { qualification = it },
                label = { Text("Qualification & Relevant Experience") },
                placeholder = { Text("e.g., B.Com Graduate • 6 Years Operations Experience") },
                leadingIcon = { Icon(Icons.Default.School, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_qualification_input")
            )
        }

        // Group 3: Contact & Premises Address
        EditorGroupCard(
            icon = Icons.Default.ContactPhone,
            title = "Contact & Business Premises",
            subtitle = "Unit address, city/state, mobile & email for bank correspondence"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it },
                    label = { Text("Mobile Number") },
                    placeholder = { Text("+91 98765 43210") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("applicant_mobile_input")
                )
                OutlinedTextField(
                    value = emailAddress,
                    onValueChange = { emailAddress = it },
                    label = { Text("Email Address") },
                    placeholder = { Text("owner@firm.in") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("applicant_email_input")
                )
            }
            OutlinedTextField(
                value = businessAddress,
                onValueChange = { businessAddress = it },
                label = { Text("Registered / Factory / Shop Address") },
                placeholder = { Text("Plot No., Industrial Area / Street, Landmark, PIN") },
                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_address_input")
            )
            OutlinedTextField(
                value = projectLocation,
                onValueChange = { projectLocation = it },
                label = { Text("City / District / State") },
                placeholder = { Text("e.g., Pune, Maharashtra") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_city_state_input")
            )
        }

        // Group 4: Statutory Registrations (Optional)
        EditorGroupCard(
            icon = Icons.Default.VerifiedUser,
            title = "Statutory & MSME Registrations (Optional)",
            subtitle = "Included in the Applicant KYC table on the generated PDF report"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = panNumber,
                    onValueChange = { panNumber = it.uppercase().take(10) },
                    label = { Text("PAN Number") },
                    placeholder = { Text("ABCDE1234F") },
                    leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("applicant_pan_input")
                )
                OutlinedTextField(
                    value = gstNumber,
                    onValueChange = { gstNumber = it.uppercase().take(15) },
                    label = { Text("GSTIN") },
                    placeholder = { Text("27ABCDE1234F1Z5") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("applicant_gst_input")
                )
            }
            OutlinedTextField(
                value = udyamNumber,
                onValueChange = { udyamNumber = it.uppercase().take(24) },
                label = { Text("Udyam / MSME Registration No.") },
                placeholder = { Text("UDYAM-MH-26-0012345") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_udyam_input")
            )
        }

        // Group 5: Optional Additional Applicant Remarks
        EditorGroupCard(
            icon = Icons.Default.Edit,
            title = "Additional Promoter / Background Note (Optional)",
            subtitle = "Appended below the KYC table in Section 2 of the PDF"
        ) {
            OutlinedTextField(
                value = customNote,
                onValueChange = { customNote = it },
                label = { Text("Promoter Background / Collateral Note") },
                placeholder = { Text("Optional remarks about prior track record, family business support, or premises...") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("applicant_custom_note_input")
            )
        }
    }
}

/**
 * Upgraded, spacious editorial narrative editor for Sections 3–22 of the Project Report.
 */
@Composable
fun BeautifiedSectionEditorDialog(
    section: ReportSection,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(section.id) { mutableStateOf(section.narrative) }
    val wordCount = remember(draft) {
        draft.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    EditorialModalShell(
        badge = "SECTION ${section.number.toString().padStart(2, '0')}  •  $wordCount WORDS",
        title = "Edit ${section.title}",
        subtitle = "Customize this section's narrative for your bank submission — all numbers remain reconciled",
        onDismiss = onDismiss,
        footerContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("section_editor_reset")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restore Default")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        onClick = { onSave(draft) },
                        modifier = Modifier.testTag("section_editor_save")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Section")
                    }
                }
            }
        }
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Section ${section.number} Narrative Text") },
            minLines = 8,
            maxLines = 18,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("section_editor_field")
        )
    }
}

/**
 * Shared spacious full-width Editorial Banking Modal container with Deep Navy header,
 * Burnished Gold accent stripe, scrollable body, and sticky footer.
 */
@Composable
private fun EditorialModalShell(
    badge: String,
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    footerContent: @Composable () -> Unit,
    bodyContent: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 660.dp)
                .fillMaxHeight(0.90f)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Deep Navy Editorial Modal Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFF0A223E), Color(0xFF143C68))
                            )
                        )
                        .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                color = Color(0x2EF2CA63),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFDE68A),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close editor",
                                tint = Color.White
                            )
                        }
                    }
                }
                // Gold Accent Rule
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0xFFC59B27))
                )

                // Spacious Scrollable Workspace
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    bodyContent()
                }

                // Sticky Footer Bar
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        footerContent()
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorGroupCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun QuickPickChipRow(
    options: List<String>,
    selectedValue: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val selected = selectedValue.equals(option, ignoreCase = true)
            FilterChip(
                selected = selected,
                onClick = { onSelect(option) },
                leadingIcon = if (selected) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp)) }
                } else null,
                label = { Text(option, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

/**
 * Compact Cover & Applicant Showcase Card used on InputScreen so users can jump straight into
 * the spacious Cover Page or Applicant Details editors from the main form.
 */
@Composable
fun CoverAndApplicantLauncherCard(
    input: ProjectInput,
    onEditCoverPage: () -> Unit,
    onEditApplicantDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (filledCount, totalCount) = remember(input) { countFilledCoverAndApplicantFields(input) }
    val bankLine = listOf(input.submittedToBank, input.bankBranchName)
        .filter { it.isNotBlank() }
        .joinToString(" — ")
    val locationLine = input.projectLocation.ifBlank { input.businessAddress }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cover Page & Applicant KYC Details",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Bank, branch, scheme, promoter, address, PAN / GST / Udyam",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "$filledCount/$totalCount filled",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Live summary tags of entered details
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SummaryTagChip(label = "Scheme: ${input.loanSchemeName.ifBlank { "MSME General" }}")
                SummaryTagChip(label = input.constitution)
                if (bankLine.isNotBlank()) SummaryTagChip(label = "Bank: $bankLine")
                if (input.proprietorName.isNotBlank()) SummaryTagChip(label = "Promoter: ${input.proprietorName}")
                if (locationLine.isNotBlank()) SummaryTagChip(label = locationLine.take(28))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onEditCoverPage,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("input_edit_cover_page_button")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cover Page", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = onEditApplicantDetails,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("input_edit_applicant_details_button")
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Applicant KYC", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SummaryTagChip(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
