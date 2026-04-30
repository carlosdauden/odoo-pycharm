package com.odoo.odools.params

data class OverrideMarkerPositionDto(
    val line: Int = 0,
    val character: Int = 0
)

data class OverrideMarkerRangeDto(
    val start: OverrideMarkerPositionDto = OverrideMarkerPositionDto(),
    val end: OverrideMarkerPositionDto = OverrideMarkerPositionDto()
)

data class OverrideMarkerTargetDto(
    val uri: String? = null,
    val range: OverrideMarkerRangeDto = OverrideMarkerRangeDto()
)

data class OverrideMarkerDto(
    val line: Int = 0,
    val kind: String = "overrides",
    val targets: List<OverrideMarkerTargetDto> = emptyList()
)

data class OverrideMarkersParams(
    val uri: String? = null,
    val markers: List<OverrideMarkerDto> = emptyList()
)
