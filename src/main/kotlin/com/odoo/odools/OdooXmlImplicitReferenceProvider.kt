package com.odoo.odools

import com.intellij.model.Pointer
import com.intellij.model.Symbol
import com.intellij.model.psi.ImplicitReferenceProvider
import com.intellij.model.psi.PsiSymbolReference
import com.intellij.navigation.NavigatableSymbol
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.platform.backend.navigation.NavigationRequest
import com.intellij.platform.backend.navigation.NavigationTarget
import com.intellij.platform.backend.presentation.TargetPresentation
import com.intellij.platform.lsp.api.LspServerManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.xml.XmlAttribute
import com.intellij.psi.xml.XmlAttributeValue
import org.eclipse.lsp4j.DefinitionParams
import org.eclipse.lsp4j.LocationLink
import org.eclipse.lsp4j.Position

class OdooXmlImplicitReferenceProvider : ImplicitReferenceProvider {

    override fun getImplicitReference(element: PsiElement, absoluteOffset: Int): PsiSymbolReference? {
        val attrValue: XmlAttributeValue = when (element) {
            is XmlAttributeValue -> element
            else -> element.parent as? XmlAttributeValue ?: return null
        }
        val attr = attrValue.parent as? XmlAttribute ?: return null
        if (attr.name != "name" && attr.name != "ref") return null

        val containingFile = element.containingFile ?: return null
        val virtualFile = containingFile.virtualFile ?: return null
        if (virtualFile.extension?.lowercase() != "xml") return null

        val project = element.project
        val servers = LspServerManager.getInstance(project)
            .getServersForProvider(OdooLSLspServerSupportProvider::class.java)
        val server = servers.firstOrNull() ?: return null

        val document = FileDocumentManager.getInstance().getDocument(virtualFile) ?: return null
        val line = document.getLineNumber(absoluteOffset)
        val lineStart = document.getLineStartOffset(line)
        val character = absoluteOffset - lineStart

        val params = DefinitionParams(
            server.getDocumentIdentifier(virtualFile),
            Position(line, character)
        )

        val result = try {
            server.sendRequestSync(500) { lsp ->
                lsp.textDocumentService.definition(params)
            }
        } catch (_: Exception) {
            return null
        } ?: return null

        val locationLinks: List<LocationLink> = when {
            result.isRight -> result.right ?: return null
            result.isLeft -> result.left?.map { loc ->
                val attrRange = attrValue.textRange
                LocationLink().apply {
                    targetUri = loc.uri
                    targetRange = loc.range
                    targetSelectionRange = loc.range
                    originSelectionRange = run {
                        val sl = document.getLineNumber(attrRange.startOffset)
                        val el = document.getLineNumber(attrRange.endOffset)
                        org.eclipse.lsp4j.Range(
                            Position(sl, attrRange.startOffset - document.getLineStartOffset(sl)),
                            Position(el, attrRange.endOffset - document.getLineStartOffset(el))
                        )
                    }
                }
            } ?: return null
            else -> return null
        }

        if (locationLinks.isEmpty()) return null

        val osr = locationLinks.first().originSelectionRange
        val highlightRange = if (osr != null) {
            val startOff = document.getLineStartOffset(osr.start.line) + osr.start.character
            val endOff = document.getLineStartOffset(osr.end.line) + osr.end.character
            TextRange(startOff, endOff)
        } else {
            attrValue.textRange
        }

        val symbols = locationLinks.mapNotNull { link -> createSymbol(project, link) }
        if (symbols.isEmpty()) return null

        return OdooXmlSymbolReference(containingFile, highlightRange, symbols)
    }

    private fun createSymbol(project: Project, link: LocationLink): OdooLspSymbol? {
        val targetFile = VirtualFileManager.getInstance().findFileByUrl(link.targetUri) ?: return null
        val targetDoc = FileDocumentManager.getInstance().getDocument(targetFile) ?: return null
        val targetPsi = PsiManager.getInstance(project).findFile(targetFile) ?: return null
        val selRange = link.targetSelectionRange
        val targetLine = selRange.start.line
        if (targetLine >= targetDoc.lineCount) return null
        val targetOffset = targetDoc.getLineStartOffset(targetLine) + selRange.start.character
        val targetElement = targetPsi.findElementAt(targetOffset) ?: targetPsi
        return OdooLspSymbol(targetElement)
    }
}

private class OdooXmlSymbolReference(
    private val file: PsiFile,
    private val absoluteHighlightRange: TextRange,
    private val symbols: List<OdooLspSymbol>
) : PsiSymbolReference {
    // getElement() returns PsiFile (startOffset=0), so getRangeInElement() equals the absolute range
    override fun getElement(): PsiElement = file
    override fun getRangeInElement(): TextRange = absoluteHighlightRange
    override fun resolveReference(): Collection<Symbol> = symbols
}

private class OdooLspSymbol(private val target: PsiElement) : NavigatableSymbol {
    override fun createPointer(): Pointer<out Symbol> = Pointer { this }

    override fun getNavigationTargets(project: Project): Collection<NavigationTarget> =
        listOf(OdooLspNavigationTarget(target))

    override fun equals(other: Any?) = other is OdooLspSymbol && target == other.target
    override fun hashCode() = target.hashCode()
}

private class OdooLspNavigationTarget(private val target: PsiElement) : NavigationTarget {
    override fun createPointer(): Pointer<out NavigationTarget> = Pointer { this }

    override fun computePresentation(): TargetPresentation =
        TargetPresentation.builder(target.containingFile?.name ?: "definition").presentation()

    override fun navigationRequest(): NavigationRequest {
        val file = target.containingFile
            ?: return NavigationRequest.sourceNavigationRequest(target.project, target.containingFile!!.virtualFile, target.textOffset)!!
        val range = target.textRange ?: TextRange(target.textOffset, target.textOffset)
        return NavigationRequest.sourceNavigationRequest(file, range)!!
    }

    override fun equals(other: Any?) = other is OdooLspNavigationTarget && target == other.target
    override fun hashCode() = target.hashCode()
}
