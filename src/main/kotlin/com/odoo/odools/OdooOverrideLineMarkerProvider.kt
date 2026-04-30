package com.odoo.odools

import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.codeInsight.navigation.NavigationGutterIconBuilder
import com.intellij.icons.AllIcons
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.python.psi.PyFunction
import java.net.URI

class OdooOverrideLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(
        elements: List<PsiElement>,
        result: MutableCollection<in LineMarkerInfo<*>>
    ) {
        val project = elements.firstOrNull()?.project ?: return
        val service = project.service<OdooOverrideMarkersService>()

        for (element in elements) {
            if (element !is PyFunction) continue

            val nameIdentifier = element.nameIdentifier ?: continue
            val containingFile = element.containingFile ?: continue
            val virtualFile = containingFile.virtualFile ?: continue
            val fileUri = virtualFile.url

            val allMarkers = service.getMarkersForUri(fileUri)
            if (allMarkers.isEmpty()) continue

            val document = PsiDocumentManager.getInstance(project).getDocument(containingFile) ?: continue

            val funcOffset = element.textOffset
            val funcLine = document.getLineNumber(funcOffset)

            // Collect ALL markers for this line (can have both "overrides" and "overriddenBy")
            val lineMarkers = allMarkers.filter { it.line == funcLine }
            if (lineMarkers.isEmpty()) continue

            for (marker in lineMarkers) {
                val targetElements = marker.targets.mapNotNull { target ->
                    val uriStr = target.uri
                    val path = try { URI(uriStr).path } catch (_: Exception) { return@mapNotNull null }
                    val vf = LocalFileSystem.getInstance().findFileByPath(path) ?: return@mapNotNull null
                    val targetDoc = FileDocumentManager.getInstance().getDocument(vf) ?: return@mapNotNull null
                    val targetLine = target.range.start.line
                    if (targetLine >= targetDoc.lineCount) return@mapNotNull null
                    val lineStart = targetDoc.getLineStartOffset(targetLine)
                    val psiFile = PsiManager.getInstance(project).findFile(vf) ?: return@mapNotNull null
                    // Skip leading whitespace to reach the "def" keyword, then get the PyFunction
                    var el = psiFile.findElementAt(lineStart)
                    if (el is PsiWhiteSpace) el = PsiTreeUtil.nextLeaf(el)
                    el?.let { PsiTreeUtil.getParentOfType(it, PyFunction::class.java, false) }
                }

                if (targetElements.isEmpty()) continue

                val icon = if (marker.kind == "overriddenBy") {
                    AllIcons.Gutter.OverridenMethod
                } else {
                    AllIcons.Gutter.OverridingMethod
                }
                val tooltip = if (marker.kind == "overriddenBy") "Is overridden in" else "Overrides method in"

                val lineMarker = NavigationGutterIconBuilder.create(icon)
                    .setTargets(targetElements)
                    .setTooltipTitle(tooltip)
                    .setAlignment(GutterIconRenderer.Alignment.LEFT)
                    .createLineMarkerInfo(nameIdentifier)

                result.add(lineMarker)
            }
        }
    }
}
