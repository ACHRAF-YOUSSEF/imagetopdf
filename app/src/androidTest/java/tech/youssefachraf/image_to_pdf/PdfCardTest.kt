package tech.youssefachraf.image_to_pdf

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tech.youssefachraf.image_to_pdf.ui.home.components.PdfCard
import tech.youssefachraf.image_to_pdf.ui.theme.ImagetopdfTheme
import tech.youssefachraf.image_to_pdf.utils.PdfFileInfo

@RunWith(AndroidJUnit4::class)
class PdfCardTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun narrowCardWrapsTheNameAndKeepsSizeOnOneLine() {
        val name = "3g 4g séance de travaux pratiques décembre 2026.pdf"
        var openedEditor = false
        compose.setContent {
            ImagetopdfTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                    Box(Modifier.width(280.dp)) {
                        PdfCard(
                            pdfInfo = PdfFileInfo(Uri.EMPTY, name, 5, 16_400_000, 1_763_400_000_000),
                            onClick = {},
                            onShare = {},
                            onRename = {},
                            onDelete = {},
                            onOpen = {},
                            onEdit = { openedEditor = true },
                            onToggleFavorite = {},
                        )
                    }
                }
            }
        }
        val titleLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(name, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayouts) }
        assertEquals(2, titleLayouts.single().lineCount)

        val sizeLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("16.4 MB", useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(sizeLayouts) }
        assertEquals(1, sizeLayouts.single().lineCount)
        val sizeLayout = sizeLayouts.single()
        assertFalse(
            "File size is clipped in ${sizeLayout.size}, with text width ${sizeLayout.getLineRight(0)} " +
                "and height ${sizeLayout.multiParagraph.height}",
            sizeLayout.hasVisualOverflow,
        )

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Edit pages").performClick()
        compose.runOnIdle { assertTrue(openedEditor) }
    }
}
