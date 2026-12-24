package com.wealthorbit.android.ui

import com.wealthorbit.android.ui.learn.LearnCopy
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnCopyTest {
    @Test
    fun groqDisclosureMentionsPortfolioAndGroq() {
        assertTrue(LearnCopy.GROQ_DISCLOSURE.contains("Groq"))
        assertTrue(LearnCopy.GROQ_DISCLOSURE.contains("portfolio"))
    }
}
