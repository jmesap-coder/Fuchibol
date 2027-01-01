package com.fuchibol.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performScrollToNode

/**
 * Busca un texto en la lista vertical de la pantalla, bajando hasta él. Una lista perezosa solo compone lo que cabe:
 * en un día con muchos partidos, los de abajo no aparecen en el árbol aunque estén en la lista.
 */
fun ComposeTestRule.estaEnLaLista(texto: String): Boolean = try {
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction()).performScrollToNode(hasText(texto)); true
} catch (_: AssertionError) { false }
