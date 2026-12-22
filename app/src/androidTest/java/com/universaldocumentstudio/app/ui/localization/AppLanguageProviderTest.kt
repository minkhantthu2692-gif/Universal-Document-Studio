package com.universaldocumentstudio.app.ui.localization

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLanguageProviderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appContext = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun explicitPreferenceResolvesTranslatedResources() {
        val english = expectedTitle(LanguagePreference.ENGLISH)
        val myanmar = expectedTitle(LanguagePreference.MYANMAR)
        assertNotEquals(english, myanmar)

        composeRule.setContent {
            ProvideAppLanguage(preference = LanguagePreference.MYANMAR) {
                Text(stringResource(R.string.language_title))
            }
        }

        composeRule.onNodeWithText(myanmar).assertIsDisplayed()
    }

    @Test
    fun changingPreferenceUpdatesStringsWithoutRestart() {
        var preference by mutableStateOf(LanguagePreference.ENGLISH)
        composeRule.setContent {
            ProvideAppLanguage(preference = preference) {
                Text(stringResource(R.string.language_title))
            }
        }

        composeRule.onNodeWithText(expectedTitle(LanguagePreference.ENGLISH)).assertIsDisplayed()

        composeRule.runOnIdle {
            preference = LanguagePreference.MYANMAR
        }

        composeRule.onNodeWithText(expectedTitle(LanguagePreference.MYANMAR)).assertIsDisplayed()
    }

    private fun expectedTitle(preference: LanguagePreference): String {
        val locale = resolveLanguageLocale(preference) ?: return ""
        val configuration = Configuration(appContext.resources.configuration).apply {
            setLocale(locale)
        }
        return appContext.createConfigurationContext(configuration)
            .resources
            .getString(R.string.language_title)
    }
}
