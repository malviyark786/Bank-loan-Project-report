package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ConsultantProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.loanReportDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "loan_report_pro_prefs"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val CONSULTANT_NAME = stringPreferencesKey("consultant_name")
        val FIRM_NAME = stringPreferencesKey("firm_name")
        val QUALIFICATION = stringPreferencesKey("qualification")
        val PHONE = stringPreferencesKey("phone")
        val EMAIL = stringPreferencesKey("email")
        val ADDRESS = stringPreferencesKey("address")
        val LOGO_PATH = stringPreferencesKey("logo_path")
        val SIGNATURE_PATH = stringPreferencesKey("signature_path")
    }

    private fun tlRateKey(industryId: String) = doublePreferencesKey("rate_tl_$industryId")
    private fun odRateKey(industryId: String) = doublePreferencesKey("rate_od_$industryId")

    val consultantProfileFlow: Flow<ConsultantProfile> = context.loanReportDataStore.data.map { prefs ->
        ConsultantProfile(
            consultantName = prefs[Keys.CONSULTANT_NAME] ?: "",
            firmName = prefs[Keys.FIRM_NAME] ?: "",
            qualification = prefs[Keys.QUALIFICATION] ?: "Project Finance & CMA Consultant",
            phone = prefs[Keys.PHONE] ?: "",
            email = prefs[Keys.EMAIL] ?: "",
            officeAddress = prefs[Keys.ADDRESS] ?: "",
            logoFilePath = prefs[Keys.LOGO_PATH] ?: "",
            signatureFilePath = prefs[Keys.SIGNATURE_PATH] ?: ""
        )
    }

    val customIndustryRatesFlow: Flow<Map<String, Pair<Double, Double>>> =
        context.loanReportDataStore.data.map { prefs ->
            buildMap {
                IndustryTemplateLibrary.templates.forEach { tpl ->
                    val tl = prefs[tlRateKey(tpl.id)] ?: tpl.defaultInterestRate
                    val od = prefs[odRateKey(tpl.id)] ?: tpl.defaultOdInterestRate
                    put(tpl.id, tl to od)
                }
            }
        }

    suspend fun saveConsultantProfile(profile: ConsultantProfile) {
        context.loanReportDataStore.edit { prefs ->
            prefs[Keys.CONSULTANT_NAME] = profile.consultantName
            prefs[Keys.FIRM_NAME] = profile.firmName
            prefs[Keys.QUALIFICATION] = profile.qualification
            prefs[Keys.PHONE] = profile.phone
            prefs[Keys.EMAIL] = profile.email
            prefs[Keys.ADDRESS] = profile.officeAddress
            prefs[Keys.LOGO_PATH] = profile.logoFilePath
            prefs[Keys.SIGNATURE_PATH] = profile.signatureFilePath
        }
    }

    suspend fun saveIndustryDefaultRates(industryId: String, tlRate: Double, odRate: Double) {
        context.loanReportDataStore.edit { prefs ->
            prefs[tlRateKey(industryId)] = tlRate.coerceIn(1.0, 36.0)
            prefs[odRateKey(industryId)] = odRate.coerceIn(1.0, 36.0)
        }
    }

    suspend fun resetAllIndustryRates() {
        context.loanReportDataStore.edit { prefs ->
            IndustryTemplateLibrary.templates.forEach { tpl ->
                prefs.remove(tlRateKey(tpl.id))
                prefs.remove(odRateKey(tpl.id))
            }
        }
    }
}
