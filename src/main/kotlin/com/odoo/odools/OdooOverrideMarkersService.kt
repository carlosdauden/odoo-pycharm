package com.odoo.odools

import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import java.util.concurrent.ConcurrentHashMap

@Service(Service.Level.PROJECT)
class OdooOverrideMarkersService {

    data class Position(val line: Int, val character: Int)
    data class Range(val start: Position, val end: Position)
    data class OverrideMarkerTarget(val uri: String, val range: Range)
    data class OverrideMarker(val line: Int, val kind: String, val targets: List<OverrideMarkerTarget>)

    private val markersByUri = ConcurrentHashMap<String, List<OverrideMarker>>()

    fun updateMarkers(uri: String, markers: List<OverrideMarker>) {
        markersByUri[uri] = markers
    }

    fun getMarkersForUri(uri: String): List<OverrideMarker> {
        return markersByUri[uri] ?: emptyList()
    }

    fun clearMarkersForUri(uri: String) {
        markersByUri.remove(uri)
    }

    companion object {
        fun getInstance(project: Project): OdooOverrideMarkersService =
            project.getService(OdooOverrideMarkersService::class.java)
    }
}
