package com.wealthorbit.android.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.wealthorbit.android.ui.learn.LearnCopy
import org.junit.Rule
import org.junit.Test

class LearnDisclosureComposeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsGroqDisclosure() {
        compose.setContent { Text(LearnCopy.GROQ_DISCLOSURE) }
        compose.onNodeWithText("Groq", substring = true).assertIsDisplayed()
    }
}
